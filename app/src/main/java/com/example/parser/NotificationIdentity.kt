package com.example.parser

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Identidade, hashing SHA-256 sem ambiguidade (via array JSON) e formatação de datas/nomes de lote.
 * Kotlin puro (sem dependências Android).
 */
object NotificationIdentity {

  private val FORMATADOR_DATA_HORA_LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX")
  private val FORMATADOR_UTC_ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")
    .withZone(ZoneOffset.UTC)
  private val FORMATADOR_NOME_ARQUIVO_UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    .withZone(ZoneOffset.UTC)

  private val HEX_CHARS = "0123456789abcdef".toCharArray()

  /**
   * quando = notification.when; se menor ou igual a zero, usa sbn.postTime.
   */
  fun resolverQuandoMs(notificationWhenMs: Long, postTimeMs: Long): Long {
    return if (notificationWhenMs > 0L) notificationWhenMs else postTimeMs
  }

  /**
   * id = SHA-256 (hex) sobre UTF-8 de array JSON:
   * [pacote, sbnKey, quandoMs, tituloNormalizado, textoNormalizado]
   */
  fun gerarId(
    pacote: String,
    sbnKey: String,
    quandoMs: Long,
    titulo: String?,
    texto: String?,
  ): String {
    val payload = buildJsonArray {
      add(JsonPrimitive(pacote))
      add(JsonPrimitive(sbnKey))
      add(JsonPrimitive(quandoMs))
      add(JsonPrimitive(TextNormalizer.normalizar(titulo)))
      add(JsonPrimitive(TextNormalizer.normalizar(texto)))
    }
    return sha256Hex(Json.encodeToString(payload))
  }

  /**
   * conteudoHash = SHA-256 (hex) de [banco, valorCentavos, textoNormalizado].
   * Usado apenas para o consumidor sinalizar suspeitas de duplicata; nunca descarta no app.
   */
  fun gerarConteudoHash(
    banco: String,
    valorCentavos: Long?,
    texto: String?,
  ): String {
    val payload = buildJsonArray {
      add(JsonPrimitive(banco))
      add(if (valorCentavos != null) JsonPrimitive(valorCentavos) else JsonNull)
      add(JsonPrimitive(TextNormalizer.normalizar(texto)))
    }
    return sha256Hex(Json.encodeToString(payload))
  }

  /**
   * chaveNotificacao = SHA-256 (hex) de sbn.key.
   */
  fun gerarChaveNotificacaoHash(sbnKey: String): String = sha256Hex(sbnKey)

  fun formatarDataHoraIso(quandoMs: Long, zoneId: ZoneId): String {
    return Instant.ofEpochMilli(quandoMs)
      .atZone(zoneId)
      .format(FORMATADOR_DATA_HORA_LOCAL)
  }

  fun formatarGeradoEmUtc(instant: Instant): String = FORMATADOR_UTC_ISO.format(instant)

  fun nomeArquivoLote(geradoEmUtc: Instant, loteId: String): String {
    val timestamp = FORMATADOR_NOME_ARQUIVO_UTC.format(geradoEmUtc)
    return "notificacoes-v1-$timestamp-$loteId.json"
  }

  fun sha256Hex(entrada: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
      .digest(entrada.toByteArray(StandardCharsets.UTF_8))
    val chars = CharArray(digest.size * 2)
    for (i in digest.indices) {
      val v = digest[i].toInt() and 0xFF
      chars[i * 2] = HEX_CHARS[v ushr 4]
      chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
    }
    return String(chars)
  }
}
