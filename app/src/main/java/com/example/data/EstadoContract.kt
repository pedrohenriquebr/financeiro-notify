package com.example.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * Retrato do estado oficial exportado pelo desktop (schemaVersion 1): contas com saldo e transações.
 * Campos desconhecidos são ignorados e não são gravados.
 */
@Serializable
data class EstadoMobileV1(
  val schemaVersion: Int,
  val estadoVersao: Long,
  val geradoEm: String,
  val conciliadoAte: String? = null,
  val contas: List<ContaEstadoV1>,
  val transacoes: List<TransacaoEstadoV1>,
  /*
   * Destino das decisões enviadas pelo celular. O desktop omite as listas vazias, e arquivos
   * anteriores a elas continuam válidos.
   */
  val eventosAplicados: List<String> = emptyList(),
  val eventosRejeitados: List<EventoNaoAplicadoV1> = emptyList(),
  val eventosPendentes: List<EventoNaoAplicadoV1> = emptyList(),
  /** Bloco opcional, lido à parte por [PainelContract] para nunca recusar o retrato. */
  val painel: JsonElement? = null,
)

/** Decisão rejeitada ou ainda pendente no desktop. */
@Serializable
data class EventoNaoAplicadoV1(
  val eventoId: String,
  val motivo: String,
)

@Serializable
data class ContaEstadoV1(
  val id: String,
  val apelido: String,
  val banco: String? = null,
  val saldoCentavos: Long,
  val conciliadoAte: String? = null,
)

@Serializable
data class TransacaoEstadoV1(
  val id: String,
  val data: String,
  /** Com sinal: negativo = saída. */
  val valorCentavos: Long,
  val descricao: String,
  val categoriaId: String? = null,
  val contaId: String? = null,
  val transferencia: Boolean,
  /**
   * Código de origem (Origin) da transação no desktop; 4 = prévia legada em quarentena.
   * Ausente (null) em retratos anteriores ao campo: vale o comportamento de sempre.
   */
  val origem: Int? = null,
)

/** Arquivo recusado. A mensagem é exibida ao usuário; nada foi alterado. */
class EstadoRecusadoException(mensagem: String) : Exception(mensagem)

/** Leitura e validação do arquivo, sem Android nem banco. */
object EstadoContract {
  const val SCHEMA_VERSION = 1

  private val json = Json { ignoreUnknownKeys = true }

  /** Lido antes do restante, para que um formato futuro receba a mensagem certa. */
  @Serializable
  private data class Cabecalho(val schemaVersion: Int? = null)

  /** Devolve o retrato já validado ou lança [EstadoRecusadoException]. */
  fun interpretar(texto: String): EstadoMobileV1 {
    val conteudo = texto.removePrefix("\uFEFF")
    val estado = try {
      val schema = json.decodeFromString<Cabecalho>(conteudo).schemaVersion
        ?: recusar("O arquivo não é um retrato do desktop.")
      if (schema != SCHEMA_VERSION) {
        recusar("Formato $schema não suportado: este app lê somente o formato $SCHEMA_VERSION.")
      }
      json.decodeFromString<EstadoMobileV1>(conteudo)
    } catch (e: SerializationException) {
      // A mensagem original traz trechos do arquivo; não repassar.
      recusar("O arquivo não é um retrato do desktop ou está incompleto.")
    }
    validar(estado)
    return estado
  }

  /** [atual] é null antes da primeira importação. */
  fun exigirVersaoMaisNova(nova: Long, atual: Long?) {
    if (atual == null || nova > atual) return
    recusar(
      if (nova == atual) {
        "A versão $nova já está importada."
      } else {
        "O arquivo é da versão $nova, mais antiga que a atual ($atual)."
      }
    )
  }

  private fun validar(estado: EstadoMobileV1) {
    exigir(estado.estadoVersao > 0) { "A versão do retrato é inválida." }
    exigir(instanteValido(estado.geradoEm)) { "A data de geração do arquivo é inválida." }
    exigir(estado.conciliadoAte == null || dataValida(estado.conciliadoAte)) {
      "A data de conciliação do retrato é inválida."
    }
    validarContas(estado.contas)
    validarTransacoes(estado)
    validarEventos(estado)
  }

  /** Um evento aparece uma única vez, em uma única lista. */
  private fun validarEventos(estado: EstadoMobileV1) {
    val naoAplicados = estado.eventosRejeitados + estado.eventosPendentes
    val ids = HashSet<String>()
    (estado.eventosAplicados + naoAplicados.map { it.eventoId }).forEach {
      exigir(it.isNotBlank()) { "Há decisão sem ID." }
      exigir(ids.add(it)) { "Há decisões com ID repetido." }
    }
    exigir(naoAplicados.all { it.motivo.isNotBlank() }) {
      "Há decisão rejeitada ou pendente sem motivo."
    }
  }

  private fun validarContas(contas: List<ContaEstadoV1>) {
    val ids = HashSet<String>()
    contas.forEach {
      exigir(it.id.isNotBlank() && it.apelido.isNotBlank()) { "Há conta sem ID ou sem apelido." }
      exigir(ids.add(it.id)) { "Há contas com ID repetido." }
      exigir(it.conciliadoAte == null || dataValida(it.conciliadoAte)) {
        "A conta \"${it.apelido}\" tem data de conciliação inválida."
      }
    }
  }

  /**
   * categoriaId não é conferido: a configuração é importada à parte e pode estar atrasada.
   * As mensagens citam só o ID, porque a descrição fica oculta por padrão no app.
   */
  private fun validarTransacoes(estado: EstadoMobileV1) {
    val idsContas = estado.contas.map { it.id }.toSet()
    val ids = HashSet<String>()
    estado.transacoes.forEach {
      exigir(it.id.isNotBlank()) { "Há transação sem ID." }
      exigir(ids.add(it.id)) { "Há transações com ID repetido." }
      exigir(dataValida(it.data)) { "A transação \"${it.id}\" tem data inválida." }
      exigir(it.contaId == null || it.contaId in idsContas) {
        "A transação \"${it.id}\" usa uma conta que não existe no arquivo."
      }
    }
  }

  private fun instanteValido(texto: String): Boolean =
    runCatching { OffsetDateTime.parse(texto) }.isSuccess

  /** Exige exatamente aaaa-mm-dd, pois as datas são comparadas como texto no banco. */
  private fun dataValida(texto: String): Boolean =
    texto.length == 10 && runCatching { LocalDate.parse(texto) }.isSuccess

  private inline fun exigir(condicao: Boolean, mensagem: () -> String) {
    if (!condicao) recusar(mensagem())
  }

  private fun recusar(mensagem: String): Nothing = throw EstadoRecusadoException(mensagem)
}
