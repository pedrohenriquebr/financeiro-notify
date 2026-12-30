package com.example.data

import com.example.domain.DecisaoNaoAplicada
import com.example.domain.DecisoesDesktop
import com.example.domain.ResumoImportacaoEstado
import com.example.domain.SaldosOficiais
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement
import java.time.YearMonth

/** Resultado de [EstadoRepository.importarAutomatico]. Só [Importado] grava. */
sealed interface ResultadoImportacaoEstado {
  data object Importado : ResultadoImportacaoEstado
  data object IgnoradoVersaoIgual : ResultadoImportacaoEstado
  data object IgnoradoVersaoAntiga : ResultadoImportacaoEstado

  /** Ver [ResumoImportacaoEstado.ehQuedaBrusca]; o usuário decide pela importação manual. */
  data class PrecisaConfirmacaoQuedaBrusca(
    val transacoesAntes: Int,
    val transacoesDepois: Int,
  ) : ResultadoImportacaoEstado
}

/** Retrato oficial importado do desktop. Só desce: o celular não altera contas nem transações. */
class EstadoRepository(
  private val dao: EstadoDao,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
  /** Chamado depois de cada retrato gravado, manual ou automático. Falhar nele não desfaz nada. */
  private val aoImportar: suspend () -> Unit = {},
  /** Recebe o campo "painel" do retrato gravado. Falhar nele não desfaz nada. */
  private val guardarPainel: suspend (JsonElement?) -> Unit = {},
) {

  /** null antes da primeira importação. */
  fun observarMeta(): Flow<EstadoMetaEntity?> = dao.observarMeta()

  /** null antes da primeira importação. */
  fun observarSaldos(): Flow<SaldosOficiais?> = dao.observarMeta().map {
    val retrato = dao.lerRetratoSemTransacoes()
    retrato.meta?.let { meta ->
      SaldosOficiais(conciliadoAte = meta.conciliadoAte, contas = retrato.contas)
    }
  }

  /** Contas e transações do [mes]; null antes da primeira importação. */
  fun observarMes(mes: YearMonth): Flow<EstadoLocal?> = dao.observarMeta().map {
    dao.lerPeriodo(
      inicio = mes.atDay(1).toString(),
      fim = mes.plusMonths(1).atDay(1).toString(),
    ).takeIf { retrato -> retrato.meta != null }
  }

  /** Retrato inteiro, para o vínculo com as capturas; vazio antes da primeira importação. */
  fun observarRetrato(): Flow<EstadoLocal> = dao.observarMeta().map { dao.lerRetrato() }

  /** Decisões do celular segundo o retrato atual; vazio se ele não as traz. */
  fun observarDecisoesDesktop(): Flow<DecisoesDesktop> = dao.observarEventos().map { eventos ->
    val porSituacao = eventos.groupBy { it.situacao }
    fun naoAplicadas(situacao: String) = porSituacao[situacao].orEmpty()
      .map { DecisaoNaoAplicada(it.eventoId, it.motivo.orEmpty()) }
    DecisoesDesktop(
      aplicadas = porSituacao[EstadoEventoEntity.APLICADO].orEmpty().map { it.eventoId },
      pendentes = naoAplicadas(EstadoEventoEntity.PENDENTE),
      rejeitadas = naoAplicadas(EstadoEventoEntity.REJEITADO),
    )
  }

  /** Compara [novo] com o retrato atual, sem gravar. Recusa versão igual ou mais antiga. */
  suspend fun resumir(novo: EstadoMobileV1): ResumoImportacaoEstado {
    val atual = dao.lerRetrato()
    EstadoContract.exigirVersaoMaisNova(novo.estadoVersao, atual.meta?.estadoVersao)
    return ResumoImportacaoEstado.calcular(atual, novo)
  }

  /** Troca atômica; em caso de exceção, o retrato anterior permanece. */
  suspend fun importar(novo: EstadoMobileV1) {
    dao.trocarRetrato(meta(novo), contas(novo), transacoes(novo), eventos(novo))
    avisarImportacao(novo)
  }

  /**
   * Para o canal automático (CanalAutomatico). [novo] já deve ter passado por
   * [EstadoContract.interpretar]. Versão igual ou mais antiga e queda brusca não lançam nem gravam;
   * falha na gravação lança e mantém o retrato anterior. Depois de
   * [ResultadoImportacaoEstado.Importado], cabe ao chamador atualizar os avisos da barra
   * (AvisosCategorizar.atualizar), como faz a importação manual.
   */
  suspend fun importarAutomatico(novo: EstadoMobileV1): ResultadoImportacaoEstado {
    val resultado =
      dao.trocarRetratoSemConfirmacao(meta(novo), contas(novo), transacoes(novo), eventos(novo))
    if (resultado == ResultadoImportacaoEstado.Importado) avisarImportacao(novo)
    return resultado
  }

  private suspend fun avisarImportacao(novo: EstadoMobileV1) {
    semDesfazer { guardarPainel(novo.painel) }
    semDesfazer(aoImportar)
  }

  private suspend fun semDesfazer(acao: suspend () -> Unit) {
    try {
      acao()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // O retrato já está gravado.
    }
  }

  private fun meta(novo: EstadoMobileV1) = EstadoMetaEntity(
    estadoVersao = novo.estadoVersao,
    geradoEm = novo.geradoEm,
    conciliadoAte = novo.conciliadoAte,
    importadoEmMs = nowProvider(),
  )

  private fun contas(novo: EstadoMobileV1) = novo.contas.map {
    EstadoContaEntity(
      id = it.id,
      apelido = it.apelido,
      banco = it.banco,
      saldoCentavos = it.saldoCentavos,
      conciliadoAte = it.conciliadoAte,
    )
  }

  private fun transacoes(novo: EstadoMobileV1) = novo.transacoes.map {
    EstadoTransacaoEntity(
      id = it.id,
      data = it.data,
      valorCentavos = it.valorCentavos,
      descricao = it.descricao,
      categoriaId = it.categoriaId,
      contaId = it.contaId,
      transferencia = it.transferencia,
      origem = it.origem,
    )
  }

  private fun eventos(novo: EstadoMobileV1): List<EstadoEventoEntity> {
    fun naoAplicados(lista: List<EventoNaoAplicadoV1>, situacao: String) =
      lista.map { EstadoEventoEntity(it.eventoId, situacao, it.motivo) }
    val aplicados = novo.eventosAplicados.map {
      EstadoEventoEntity(it, EstadoEventoEntity.APLICADO, motivo = null)
    }
    return aplicados +
      naoAplicados(novo.eventosRejeitados, EstadoEventoEntity.REJEITADO) +
      naoAplicados(novo.eventosPendentes, EstadoEventoEntity.PENDENTE)
  }
}
