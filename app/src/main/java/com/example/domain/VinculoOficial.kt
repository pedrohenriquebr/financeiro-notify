package com.example.domain

import com.example.data.EstadoContaEntity
import com.example.data.EstadoLocal
import com.example.data.EstadoTransacaoEntity
import com.example.data.NotificationRecordEntity
import com.example.parser.SituacaoTransacao
import com.example.parser.TextNormalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Vínculo entre um grupo de avisos ([GrupoAvisos.grupoId]) e a transação oficial que já o
 * representa no retrato do desktop. É calculado a cada leitura e nunca gravado: um retrato novo
 * pode criar ou desfazer vínculos.
 *
 * Tudo precisa bater: valor em centavos com o mesmo sinal, data a até [JANELA_DIAS] dias e conta
 * compatível com o banco do aviso. Além disso, o par precisa ser único nos dois sentidos. Na
 * dúvida não há vínculo e o grupo continua pendente.
 *
 * - Avisos sem valor, sem sinal, fora de BRL, negados ou agendados não vinculam nem disputam.
 * - Avisos em revisão pelo parser podem vincular: o extrato resolve a dúvida.
 * - Grupos já decididos ou ignorados também disputam, pois continuam sendo o mesmo movimento.
 * - Transferências oficiais podem vincular (ex.: Pix entre contas próprias). Elas ficam fora dos
 *   totais oficiais, e o aviso vinculado também sai da prévia: não era gasto nem receita.
 */
object VinculoOficial {

  const val JANELA_DIAS = 3L

  private val SITUACOES_SEM_MOVIMENTO =
    setOf(SituacaoTransacao.NEGADA.codigo, SituacaoTransacao.AGENDADA.codigo)

  private val SEPARADORES = Regex("[^a-z0-9]+")

  /**
   * Transação oficial por grupoId; grupo sem vínculo fica fora do mapa.
   *
   * [registros] deve trazer todas as capturas, não só as do mês: uma disputa pode estar do outro
   * lado da virada.
   */
  fun calcular(
    registros: List<NotificationRecordEntity>,
    transacoes: List<EstadoTransacaoEntity>,
    contas: List<EstadoContaEntity>,
    zoneId: ZoneId,
  ): Map<String, EstadoTransacaoEntity> {
    if (transacoes.isEmpty()) return emptyMap()
    val oficiaisPorValor = transacoes.groupBy { it.valorCentavos }
    val nomesPorConta = contas.associate { it.id to nomesDaConta(it) }

    val movimentosPorGrupo = registros
      .filter { podeVincular(it) }
      .groupBy { GrupoAvisos.grupoId(it) }
      .mapValues { (_, avisos) -> ResumoMovimentos.avisosContados(avisos).ifEmpty { avisos } }

    val candidatasPorGrupo = movimentosPorGrupo.mapValues { (_, movimentos) ->
      movimentos
        .flatMap { registro ->
          oficiaisPorValor[valorComSinal(registro)].orEmpty().filter { oficial ->
            val nomesDaConta = oficial.contaId?.let { nomesPorConta[it] }.orEmpty()
            dataProxima(registro, oficial, zoneId) && contaCompativel(registro.banco, nomesDaConta)
          }
        }
        .distinctBy { it.id }
    }
    val disputas = candidatasPorGrupo.values.flatten().groupingBy { it.id }.eachCount()

    val vinculos = mutableMapOf<String, EstadoTransacaoEntity>()
    for ((grupoId, candidatas) in candidatasPorGrupo) {
      // Um grupo com dois movimentos contados não cabe numa única transação oficial.
      if (movimentosPorGrupo.getValue(grupoId).size != 1) continue
      val oficial = candidatas.singleOrNull() ?: continue
      if (disputas[oficial.id] == 1) vinculos[grupoId] = oficial
    }
    return vinculos
  }

  /** Os grupoId vinculados ao [retrato], no fuso do aparelho. */
  fun gruposVinculados(
    registros: List<NotificationRecordEntity>,
    retrato: EstadoLocal,
  ): Set<String> =
    calcular(registros, retrato.transacoes, retrato.contas, ZoneId.systemDefault()).keys

  private fun podeVincular(registro: NotificationRecordEntity): Boolean {
    val valor = registro.valorCentavos
    return valor != null &&
      valor > 0L &&
      (registro.sinal == 1 || registro.sinal == -1) &&
      registro.moeda == "BRL" &&
      registro.situacao !in SITUACOES_SEM_MOVIMENTO
  }

  /** Só para registros aceitos por [podeVincular]. */
  private fun valorComSinal(registro: NotificationRecordEntity): Long =
    (registro.valorCentavos ?: 0L) * (registro.sinal ?: 0)

  private fun dataProxima(
    registro: NotificationRecordEntity,
    oficial: EstadoTransacaoEntity,
    zoneId: ZoneId,
  ): Boolean {
    val captura = Instant.ofEpochMilli(registro.quandoMs).atZone(zoneId).toLocalDate()
    return abs(ChronoUnit.DAYS.between(captura, LocalDate.parse(oficial.data))) <= JANELA_DIAS
  }

  /** O banco da captura corresponde ao banco ou ao apelido da conta; usado também em [MotorRegras]. */
  internal fun contaCompativel(banco: String, conta: EstadoContaEntity): Boolean =
    contaCompativel(banco, nomesDaConta(conta))

  private fun nomesDaConta(conta: EstadoContaEntity): List<String> =
    listOfNotNull(conta.banco, conta.apelido).map { normalizarNome(it) }

  /** Compara palavras inteiras: "inter" está em "Banco Inter", mas não em "Internacional". */
  private fun contaCompativel(banco: String, nomesDaConta: List<String>): Boolean {
    val captura = normalizarNome(banco)
    if (captura.isEmpty()) return false
    return nomesDaConta.any { nome ->
      nome.isNotEmpty() && (contemPalavras(nome, captura) || contemPalavras(captura, nome))
    }
  }

  private fun contemPalavras(texto: String, trecho: String): Boolean =
    " $texto ".contains(" $trecho ")

  private fun normalizarNome(nome: String): String =
    TextNormalizer.paraBuscaSemAcento(nome).replace(SEPARADORES, " ").trim()
}
