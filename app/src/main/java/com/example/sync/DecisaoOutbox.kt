package com.example.sync

import com.example.data.AppPreferencesStore
import com.example.parser.NotificationIdentity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID

/** Decisão do painel, no formato do contrato. [id] é um UUID e garante a idempotência. */
@Serializable
data class DecisaoPainelV1(
  val id: String,
  val tipo: String,
  val alvoId: String,
  val acao: String,
  val criadaEm: String,
)

/**
 * Arquivo de eventos que leva decisões do painel. Usa o mesmo prefixo dos demais, com "eventos"
 * vazio: o desktop que não conhece "decisoesPainel" ignora o campo.
 */
@Serializable
data class ArquivoDecisoesPainelV1(
  val schemaVersion: Int,
  val arquivoId: String,
  val dispositivoId: String,
  val geradoEm: String,
  val eventos: List<EventoDecisaoV1>,
  val decisoesPainel: List<DecisaoPainelV1>,
)

/** Fila persistida; [reservaIds] e [driveFileId] repetem o mesmo arquivo após uma queda. */
@Serializable
data class FilaPainel(
  val itens: List<DecisaoPainelV1> = emptyList(),
  val reservaIds: List<String> = emptyList(),
  val driveFileId: String? = null,
)

/**
 * Fila de envio das decisões do painel. Não define ações; só aceita e envia os tipos que o
 * desktop listou em decisoesAceitas.
 */
class DecisaoOutbox(
  private val prefs: AppPreferencesStore,
  private val decisoesAceitas: suspend () -> Set<String>,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {

  /** Devolve null, sem gravar, se o desktop não aceita o tipo. Repetir o [id] não duplica. */
  suspend fun enfileirar(
    tipo: String,
    alvoId: String,
    acao: String,
    id: String = UUID.randomUUID().toString(),
  ): DecisaoPainelV1? {
    if (tipo !in decisoesAceitas()) return null
    val decisao = DecisaoPainelV1(id, tipo, alvoId, acao, Instant.ofEpochMilli(nowProvider()).toString())
    val fila = prefs.editarFilaPainel { fila ->
      if (fila.itens.any { it.id == id }) fila else fila.copy(itens = fila.itens + decisao)
    }
    return fila.itens.first { it.id == id }
  }

  suspend fun pendentes(): List<DecisaoPainelV1> = prefs.getFilaPainel().itens

  /**
   * Próximo arquivo: o reservado, se houver, ou os próximos itens de tipo aceito. Os de tipo
   * não aceito ficam na fila sem bloquear os outros.
   */
  suspend fun proximoEnvio(): FilaPainel? {
    val fila = prefs.getFilaPainel()
    if (fila.itens.isEmpty()) return null
    if (fila.reservaIds.isNotEmpty()) {
      val reservados = fila.itens.filter { it.id in fila.reservaIds }
      if (reservados.isNotEmpty()) return fila.copy(itens = reservados)
    }
    val aceitas = decisoesAceitas()
    val prontas = fila.itens.filter { it.tipo in aceitas }.take(EventosSyncEngine.MAX_EVENTOS_POR_ARQUIVO)
    return if (prontas.isEmpty()) null else FilaPainel(itens = prontas)
  }

  suspend fun reservar(ids: List<String>, driveFileId: String?) {
    prefs.editarFilaPainel { it.copy(reservaIds = ids, driveFileId = driveFileId) }
  }

  /** O Drive confirmou o arquivo: os itens saem da fila. */
  suspend fun confirmar(ids: List<String>) {
    prefs.editarFilaPainel { fila -> FilaPainel(itens = fila.itens.filterNot { it.id in ids }) }
  }

  companion object {
    private val json = Json { encodeDefaults = true }

    /** Determinístico: os mesmos itens geram os mesmos bytes. */
    fun montar(itens: List<DecisaoPainelV1>, dispositivoId: String) = ArquivoDecisoesPainelV1(
      schemaVersion = ArquivoEventosV1.SCHEMA_VERSION,
      arquivoId = NotificationIdentity.sha256Hex(itens.joinToString("\n") { it.id }),
      dispositivoId = dispositivoId,
      geradoEm = itens.maxOf { Instant.parse(it.criadaEm) }.toString(),
      eventos = emptyList(),
      decisoesPainel = itens,
    )

    fun serializar(arquivo: ArquivoDecisoesPainelV1): String = json.encodeToString(arquivo)
  }
}
