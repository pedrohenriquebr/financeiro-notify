package com.example.data

import com.example.domain.ResumoImportacaoEstado
import com.example.domain.SaldosOficiais
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.YearMonth

/** Retrato oficial importado do desktop. Só desce: o celular não altera contas nem transações. */
class EstadoRepository(
  private val dao: EstadoDao,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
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

  /** Compara [novo] com o retrato atual, sem gravar. Recusa versão igual ou mais antiga. */
  suspend fun resumir(novo: EstadoMobileV1): ResumoImportacaoEstado {
    val atual = dao.lerRetrato()
    EstadoContract.exigirVersaoMaisNova(novo.estadoVersao, atual.meta?.estadoVersao)
    return ResumoImportacaoEstado.calcular(atual, novo)
  }

  /** Troca atômica; em caso de exceção, o retrato anterior permanece. */
  suspend fun importar(novo: EstadoMobileV1) {
    dao.trocarRetrato(
      meta = EstadoMetaEntity(
        estadoVersao = novo.estadoVersao,
        geradoEm = novo.geradoEm,
        conciliadoAte = novo.conciliadoAte,
        importadoEmMs = nowProvider(),
      ),
      contas = novo.contas.map {
        EstadoContaEntity(
          id = it.id,
          apelido = it.apelido,
          banco = it.banco,
          saldoCentavos = it.saldoCentavos,
          conciliadoAte = it.conciliadoAte,
        )
      },
      transacoes = novo.transacoes.map {
        EstadoTransacaoEntity(
          id = it.id,
          data = it.data,
          valorCentavos = it.valorCentavos,
          descricao = it.descricao,
          categoriaId = it.categoriaId,
          contaId = it.contaId,
          transferencia = it.transferencia,
        )
      },
    )
  }
}
