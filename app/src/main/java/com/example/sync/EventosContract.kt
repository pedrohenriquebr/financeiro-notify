package com.example.sync

import com.example.data.EventoDecisaoEntity
import com.example.parser.NotificationIdentity
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

/**
 * Contrato Eventos v1: decisões do usuário enviadas ao Drive em arquivos imutáveis.
 * Campos nulos são sempre serializados explicitamente.
 *
 * Os dois tipos de arquivo ficam na mesma pasta e se distinguem pelo prefixo do nome:
 * - `notificacoes-v1-<timestamp>-<loteId>.json`: lote de capturas ([LoteNotificacoesV1]);
 * - `eventos-decisao-v1-<arquivoId>.json`: decisões (este contrato).
 */
@Serializable
data class ArquivoEventosV1(
  val schemaVersion: Int = SCHEMA_VERSION,
  val arquivoId: String,
  val dispositivoId: String,
  /** Instante do evento mais recente do arquivo, não o do envio; ver [EventosContract.montar]. */
  val geradoEm: String,
  val eventos: List<EventoDecisaoV1>,
) {
  companion object {
    const val SCHEMA_VERSION = 1
  }
}

@Serializable
data class EventoDecisaoV1(
  val eventoId: String,
  val sequencia: Long,
  val criadoEm: String,
  val tipo: String,
  val registroId: String,
  val grupoId: String,
  val chaveNotificacao: String,
  val natureza: String?,
  val categoriaId: String?,
  val categoriaNome: String?,
  val configVersao: Long?,
  val nota: String?,
)

object EventosContract {
  const val PREFIXO_ARQUIVO = "eventos-decisao-v1-"

  @OptIn(ExperimentalSerializationApi::class)
  private val json: Json = Json {
    explicitNulls = true
    encodeDefaults = true
    prettyPrint = false
  }

  /**
   * Monta o arquivo de forma determinística: o mesmo conjunto de eventos gera sempre os mesmos
   * bytes, em qualquer ordem de entrada. Por isso geradoEm vem dos eventos, não do relógio.
   */
  fun montar(eventos: List<EventoDecisaoEntity>): ArquivoEventosV1 {
    require(eventos.isNotEmpty()) { "Arquivo de eventos vazio." }
    val dispositivoId = eventos.first().dispositivoId
    require(eventos.all { it.dispositivoId == dispositivoId }) {
      "Arquivo de eventos com mais de um dispositivo."
    }
    val ordenados = eventos.sortedBy { it.sequencia }
    return ArquivoEventosV1(
      arquivoId = arquivoId(ordenados.map { it.eventoId }),
      dispositivoId = dispositivoId,
      geradoEm = formatarIso(ordenados.maxOf { it.criadoEmMs }),
      eventos = ordenados.map { it.paraContrato() },
    )
  }

  fun serializar(arquivo: ArquivoEventosV1): String = json.encodeToString(arquivo)

  fun nomeArquivo(arquivoId: String): String = "$PREFIXO_ARQUIVO$arquivoId.json"

  /** SHA-256 (hex) dos eventoIds em ordem de sequência, separados por quebra de linha. */
  private fun arquivoId(eventoIds: List<String>): String =
    NotificationIdentity.sha256Hex(eventoIds.joinToString("\n"))

  /** ISO-8601 em UTC; preserva os milissegundos, omitidos apenas quando são zero. */
  private fun formatarIso(ms: Long): String = Instant.ofEpochMilli(ms).toString()

  private fun EventoDecisaoEntity.paraContrato() = EventoDecisaoV1(
    eventoId = eventoId,
    sequencia = sequencia,
    criadoEm = formatarIso(criadoEmMs),
    tipo = tipo,
    registroId = registroId,
    grupoId = grupoId,
    chaveNotificacao = chaveNotificacao,
    natureza = natureza,
    categoriaId = categoriaId,
    categoriaNome = categoriaNome,
    configVersao = configVersao,
    nota = nota,
  )
}
