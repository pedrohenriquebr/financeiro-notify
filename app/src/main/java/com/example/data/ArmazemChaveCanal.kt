package com.example.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.annotation.RequiresApi
import com.example.domain.ChavePrivadaCanal
import com.example.domain.CifraCanal
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Onde a privada do canal mora. Interface para os testes usarem chave só em software. */
interface ArmazemChaveCanal {
  fun gerar(): ParCanal
  fun abrir(par: ParCanal): ChavePrivadaCanal
  fun apagar(par: ParCanal)
}

/**
 * API 31+: par no AndroidKeyStore, com autoteste. Antes disso, ou se o aparelho falhar no
 * autoteste: par em software, guardado cifrado e usado na memória. Nunca registra chaves em log.
 */
class ArmazemChaveAndroid : ArmazemChaveCanal {

  override fun gerar(): ParCanal {
    val alias = "canal-cifra-" + UUID.randomUUID()
    val geradoEm = Instant.now().toString()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      try {
        return ParCanal(
          publicaSpki = gerarNoAndroid(alias),
          alias = alias,
          protegidaPeloAndroid = true,
          geradoEm = geradoEm,
        )
      } catch (e: Exception) {
        // Há aparelhos que anunciam o acordo de chaves e falham ao usar: cai no software.
        runCatching { keyStore().deleteEntry(alias) }
      }
    }
    return gerarEmSoftware(alias, geradoEm)
  }

  override fun abrir(par: ParCanal): ChavePrivadaCanal {
    if (par.protegidaPeloAndroid) {
      val privada = keyStore().getKey(par.alias, null) as PrivateKey
      return acordoNoAndroid(privada)
    }
    val cifra = Cipher.getInstance(AES).apply {
      init(
        Cipher.DECRYPT_MODE,
        keyStore().getKey(par.alias, null) as SecretKey,
        GCMParameterSpec(128, CifraCanal.deBase64(checkNotNull(par.iv))),
      )
    }
    val pkcs8 = cifra.doFinal(CifraCanal.deBase64(checkNotNull(par.privadaCifrada)))
    return try {
      CifraCanal.chaveSoftware(
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
      )
    } finally {
      pkcs8.fill(0)
    }
  }

  override fun apagar(par: ParCanal) {
    runCatching { keyStore().deleteEntry(par.alias) }
  }

  @RequiresApi(Build.VERSION_CODES.S)
  private fun gerarNoAndroid(alias: String): String {
    val par = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID)
      .apply {
        initialize(
          KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_AGREE_KEY)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .build()
        )
      }
      .generateKeyPair()
    val publica = CifraCanal.base64(par.public.encoded)
    val outro = CifraCanal.gerarParSoftware()
    val ida = acordoNoAndroid(par.private).acordar(outro.public)
    val volta = CifraCanal.chaveSoftware(outro.private).acordar(CifraCanal.lerPublica(publica))
    check(ida.size == 32 && ida.contentEquals(volta))
    return publica
  }

  private fun acordoNoAndroid(privada: PrivateKey) = ChavePrivadaCanal { publica ->
    KeyAgreement.getInstance("ECDH", ANDROID).run {
      init(privada)
      doPhase(publica, true)
      generateSecret()
    }
  }

  private fun gerarEmSoftware(alias: String, geradoEm: String): ParCanal {
    val embrulho = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID).run {
      init(
        KeyGenParameterSpec.Builder(
          alias,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(256)
          .build()
      )
      generateKey()
    }
    val par = CifraCanal.gerarParSoftware()
    val pkcs8 = par.private.encoded
    try {
      // O IV é escolhido pelo KeyStore.
      val cifra = Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, embrulho) }
      return ParCanal(
        publicaSpki = CifraCanal.base64(par.public.encoded),
        alias = alias,
        protegidaPeloAndroid = false,
        geradoEm = geradoEm,
        privadaCifrada = CifraCanal.base64(cifra.doFinal(pkcs8)),
        iv = CifraCanal.base64(cifra.iv),
      )
    } finally {
      pkcs8.fill(0)
    }
  }

  private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID).apply { load(null) }

  private companion object {
    const val ANDROID = "AndroidKeyStore"
    const val AES = "AES/GCM/NoPadding"
  }
}
