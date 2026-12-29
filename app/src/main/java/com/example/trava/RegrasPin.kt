package com.example.trava

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.serialization.Serializable

/** O que se grava da trava. Nunca contém o PIN. */
@Serializable
data class TravaPinPrefs(
  val hash: String,
  val sal: String,
  val iteracoes: Int,
  /** Minutos em segundo plano até bloquear; 0 = imediato. */
  val tempoMin: Int = 0,
  val falhas: Int = 0,
  /** Espera total imposta pela última falha. */
  val esperaMs: Long = 0,
  /** elapsedRealtime e contagem de inicializações de quando a espera começou. */
  val esperaInicioMs: Long = 0,
  val esperaBoot: Int = 0,
)

object RegrasPin {
  const val ITERACOES = 310_000
  val TEMPOS_MIN = listOf(0, 1, 5, 15)
  private const val TAMANHO_SAL = 16
  private const val BITS_HASH = 256
  private const val TENTATIVAS_LIVRES = 4
  private val ESPERAS_MS = longArrayOf(30_000, 60_000, 300_000, 900_000, 1_800_000)

  fun formatoValido(pin: String): Boolean = pin.length in 4..8 && pin.all { it in '0'..'9' }

  /** Caro de propósito: chamar fora da thread principal. */
  fun criar(pin: String, tempoMin: Int = 0, iteracoes: Int = ITERACOES): TravaPinPrefs {
    require(formatoValido(pin))
    val sal = ByteArray(TAMANHO_SAL).also { SecureRandom().nextBytes(it) }
    return TravaPinPrefs(
      hash = codificar(derivar(pin, sal, iteracoes)),
      sal = codificar(sal),
      iteracoes = iteracoes,
      tempoMin = tempoMin,
    )
  }

  /** Caro de propósito: chamar fora da thread principal. */
  fun confere(pin: String, prefs: TravaPinPrefs): Boolean {
    if (!formatoValido(pin)) return false
    val decoder = Base64.getDecoder()
    return MessageDigest.isEqual(
      derivar(pin, decoder.decode(prefs.sal), prefs.iteracoes),
      decoder.decode(prefs.hash),
    )
  }

  /** [decorridoMs] é o tempo em segundo plano. */
  fun deveBloquear(decorridoMs: Long, tempoMin: Int): Boolean = decorridoMs >= tempoMin * 60_000L

  /** Espera imposta depois de [falhas] erros seguidos. */
  fun esperaAposFalhas(falhas: Int): Long {
    if (falhas <= TENTATIVAS_LIVRES) return 0
    return ESPERAS_MS[minOf(falhas - TENTATIVAS_LIVRES - 1, ESPERAS_MS.lastIndex)]
  }

  /**
   * Depois de reiniciar o aparelho o elapsedRealtime zera: a espera recomeça inteira. O relógio
   * de parede não entra na conta, então mudar a data não adianta.
   */
  fun reancorar(prefs: TravaPinPrefs, agoraMs: Long, boot: Int): TravaPinPrefs =
    if (prefs.esperaMs > 0 && (boot != prefs.esperaBoot || agoraMs < prefs.esperaInicioMs)) {
      prefs.copy(esperaInicioMs = agoraMs, esperaBoot = boot)
    } else {
      prefs
    }

  fun esperaRestanteMs(prefs: TravaPinPrefs, agoraMs: Long, boot: Int): Long {
    val atual = reancorar(prefs, agoraMs, boot)
    return (atual.esperaMs - (agoraMs - atual.esperaInicioMs)).coerceAtLeast(0)
  }

  private fun derivar(pin: String, sal: ByteArray, iteracoes: Int): ByteArray {
    val spec = PBEKeySpec(pin.toCharArray(), sal, iteracoes, BITS_HASH)
    return try {
      SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }

  private fun codificar(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
}
