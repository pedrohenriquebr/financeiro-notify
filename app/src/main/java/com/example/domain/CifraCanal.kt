package com.example.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Recusa total do envelope ou da chave. A mensagem pode ir para a tela: nunca traz conteúdo. */
class CifraRecusadaException(mensagem: String) : Exception(mensagem)

/** A privada do aparelho, sem expor onde ela está: só faz o ECDH. */
fun interface ChavePrivadaCanal {
  fun acordar(publica: PublicKey): ByteArray
}

enum class ConteudoCifrado(val codigo: String) {
  CONFIG("config"),
  ESTADO("estado"),
  EVENTOS("eventos"),
  EXTRATO("extrato"),
}

/**
 * Envelope "canal-cifrado-v1": ECDH P-256 com par efêmero, HKDF-SHA256 e AES-256-GCM, sem AAD.
 * Sem Android, Drive ou disco. Qualquer falha é recusa total; nada é devolvido pela metade.
 */
object CifraCanal {
  const val TIPO = "canal-cifrado-v1"
  const val ALGORITMO = "ECDH-P256+HKDF-SHA256+AES-256-GCM"
  private const val INFO = "financeiro-canal-v1:"
  private const val BYTES_SALT = 16
  private const val BYTES_IV = 12
  private const val BITS_TAG = 128

  private val CAMPOS = setOf(
    "schemaVersion", "tipo", "algoritmo", "conteudoTipo",
    "chavePublicaEfemera", "salt", "iv", "ciphertext",
  )

  /** Início fixo do SPKI de um ponto P-256 não comprimido; depois vêm X e Y, 32 bytes cada. */
  private val PREFIXO_SPKI = hex("3059301306072a8648ce3d020106082a8648ce3d03010703420004")
  private val P = BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16)
  private val B = BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16)

  private val aleatorio = SecureRandom()

  /** Tamanho máximo do envelope de um conteúdo que respeita [limite]: base64 e campos fixos. */
  fun limiteCifrado(limite: Int): Int = limite / 3 * 4 + 4 + 4 * 1024

  fun gerarParSoftware(): KeyPair = KeyPairGenerator.getInstance("EC")
    .apply { initialize(ECGenParameterSpec("secp256r1"), aleatorio) }
    .generateKeyPair()

  fun chaveSoftware(privada: PrivateKey) = ChavePrivadaCanal { publica ->
    KeyAgreement.getInstance("ECDH").run {
      init(privada)
      doPhase(publica, true)
      generateSecret()
    }
  }

  fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

  /** Só a forma canônica: alfabeto padrão, com padding e sem quebras. */
  fun deBase64(texto: String): ByteArray {
    val bytes = try {
      Base64.getDecoder().decode(texto)
    } catch (e: IllegalArgumentException) {
      recusar("Base64 inválido.")
    }
    if (base64(bytes) != texto) recusar("Base64 inválido.")
    return bytes
  }

  /** Aceita só SPKI de ponto não comprimido que pertença à curva P-256. */
  fun lerPublica(spkiBase64: String): PublicKey {
    val spki = deBase64(spkiBase64)
    val inicio = PREFIXO_SPKI.size
    if (spki.size != inicio + 64 || !spki.copyOfRange(0, inicio).contentEquals(PREFIXO_SPKI)) {
      recusar("Chave pública inválida.")
    }
    val x = BigInteger(1, spki.copyOfRange(inicio, inicio + 32))
    val y = BigInteger(1, spki.copyOfRange(inicio + 32, inicio + 64))
    // A curva tem cofator 1: estar na equação basta.
    val direita = x.pow(3).subtract(x.multiply(BigInteger.valueOf(3))).add(B).mod(P)
    if (x >= P || y >= P || y.multiply(y).mod(P) != direita) recusar("Chave pública inválida.")
    return try {
      KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spki))
    } catch (e: Exception) {
      recusar("Chave pública inválida.")
    }
  }

  /** SHA-256 do SPKI, em hex, em grupos de quatro. */
  fun fingerprint(spkiBase64: String): String =
    MessageDigest.getInstance("SHA-256").digest(deBase64(spkiBase64))
      .joinToString("") { "%02x".format(it) }
      .chunked(4)
      .joinToString(" ")

  /** HKDF-SHA256 (RFC 5869). */
  fun hkdf(segredo: ByteArray, salt: ByteArray, info: ByteArray, tamanho: Int): ByteArray {
    require(tamanho in 1..255 * 32)
    val prk = hmac(if (salt.isEmpty()) ByteArray(32) else salt, segredo)
    var bloco = ByteArray(0)
    var saida = ByteArray(0)
    var contador = 1
    while (saida.size < tamanho) {
      bloco = hmac(prk, bloco + info + byteArrayOf(contador.toByte()))
      saida += bloco
      contador++
    }
    return saida.copyOf(tamanho)
  }

  fun cifrar(conteudo: ByteArray, tipo: ConteudoCifrado, destinoSpkiBase64: String): String {
    val destino = lerPublica(destinoSpkiBase64)
    try {
      val efemero = gerarParSoftware()
      val salt = ByteArray(BYTES_SALT).also(aleatorio::nextBytes)
      val iv = ByteArray(BYTES_IV).also(aleatorio::nextBytes)
      val segredo = chaveSoftware(efemero.private).acordar(destino)
      val cifrado = aes(Cipher.ENCRYPT_MODE, segredo, salt, iv, tipo).doFinal(conteudo)
      return buildJsonObject {
        put("schemaVersion", 1)
        put("tipo", TIPO)
        put("algoritmo", ALGORITMO)
        put("conteudoTipo", tipo.codigo)
        put("chavePublicaEfemera", base64(efemero.public.encoded))
        put("salt", base64(salt))
        put("iv", base64(iv))
        put("ciphertext", base64(cifrado))
      }.toString()
    } catch (e: CifraRecusadaException) {
      throw e
    } catch (e: Exception) {
      recusar("Não foi possível cifrar neste celular.")
    }
  }

  /** true se o texto se apresenta como envelope; quem decide se é válido é [decifrar]. */
  fun pareceEnvelope(texto: String): Boolean {
    // Atalho para não montar a árvore de um retrato grande em claro.
    if (!texto.contains("\"ciphertext\"") && !texto.contains(TIPO)) return false
    val objeto = lerObjeto(texto) ?: return false
    return "ciphertext" in objeto || (objeto["tipo"] as? JsonPrimitive)?.content == TIPO
  }

  fun decifrar(texto: String, esperado: ConteudoCifrado, chave: ChavePrivadaCanal): ByteArray {
    val objeto = lerObjeto(texto) ?: recusar("Envelope cifrado inválido.")
    if (objeto.keys != CAMPOS) recusar("Envelope cifrado com campos inesperados.")
    val versao = objeto["schemaVersion"] as? JsonPrimitive
    if (versao == null || versao.isString || versao.intOrNull != 1) {
      recusar("Versão de envelope não suportada.")
    }
    if (campo(objeto["tipo"]) != TIPO || campo(objeto["algoritmo"]) != ALGORITMO) {
      recusar("Tipo de envelope não suportado.")
    }
    if (campo(objeto["conteudoTipo"]) != esperado.codigo) {
      recusar("O envelope cifrado é de outro tipo de arquivo.")
    }
    val efemera = lerPublica(campo(objeto["chavePublicaEfemera"]))
    val salt = deBase64(campo(objeto["salt"]))
    val iv = deBase64(campo(objeto["iv"]))
    val cifrado = deBase64(campo(objeto["ciphertext"]))
    if (salt.size != BYTES_SALT || iv.size != BYTES_IV || cifrado.size < BITS_TAG / 8) {
      recusar("Envelope cifrado com tamanhos inválidos.")
    }
    return try {
      aes(Cipher.DECRYPT_MODE, chave.acordar(efemera), salt, iv, esperado).doFinal(cifrado)
    } catch (e: Exception) {
      recusar("Não foi possível decifrar: arquivo alterado ou cifrado para outra chave.")
    }
  }

  private fun aes(
    modo: Int,
    segredo: ByteArray,
    salt: ByteArray,
    iv: ByteArray,
    tipo: ConteudoCifrado,
  ): Cipher {
    check(segredo.size == 32)
    val chave = hkdf(segredo, salt, (INFO + tipo.codigo).toByteArray(Charsets.UTF_8), 32)
    return Cipher.getInstance("AES/GCM/NoPadding").apply {
      init(modo, SecretKeySpec(chave, "AES"), GCMParameterSpec(BITS_TAG, iv))
    }
  }

  private fun hmac(chave: ByteArray, dados: ByteArray): ByteArray =
    Mac.getInstance("HmacSHA256").run {
      init(SecretKeySpec(chave, "HmacSHA256"))
      doFinal(dados)
    }

  private fun lerObjeto(texto: String): JsonObject? = runCatching {
    Json.parseToJsonElement(texto.removePrefix("\uFEFF")) as? JsonObject
  }.getOrNull()

  private fun campo(valor: JsonElement?): String =
    (valor as? JsonPrimitive)?.takeIf { it.isString }?.content
      ?: recusar("Envelope cifrado inválido.")

  private fun hex(texto: String): ByteArray =
    texto.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

  private fun recusar(mensagem: String): Nothing = throw CifraRecusadaException(mensagem)
}
