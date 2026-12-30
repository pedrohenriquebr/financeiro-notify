package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.EstadoContaEntity
import com.example.data.EstadoTransacaoEntity

/** Saldos do retrato do desktop, como vieram: o celular não os recalcula. */
data class SaldosOficiais(
  /** Data ISO do retrato inteiro; cada conta tem a sua. */
  val conciliadoAte: String?,
  val contas: List<EstadoContaEntity>,
) {
  val totalCentavos: Long get() = contas.sumOf { it.saldoCentavos }
}

data class TransacaoOficial(
  val transacao: EstadoTransacaoEntity,
  /** Apelido da conta; null quando a transação não tem conta. */
  val conta: String?,
  /** null quando não há categoria ou ela não está na configuração importada. */
  val categoria: String?,
) {
  /** Prévia legada em quarentena no desktop: está no retrato, mas não é lançamento oficial. */
  val emQuarentena: Boolean
    get() = transacao.origem == EstadoTransacaoEntity.ORIGEM_PREVIA_QUARENTENA

  /** Rótulo da fonte no cartão; sem origem (retrato antigo) ou outra origem, segue "Oficial". */
  val rotuloFonte: String get() = if (emQuarentena) "Prévia em quarentena" else "Oficial"
}

/**
 * Transações oficiais de um mês, vindas do retrato do desktop.
 * Não se mistura com [ResumoMovimentos], que é a prévia das capturas: nunca somar os dois.
 */
data class ResumoOficial(
  val transacoes: List<TransacaoOficial>,
  val entradasCentavos: Long,
  /** Magnitude das saídas (nunca negativa). */
  val saidasCentavos: Long,
) {
  /** Transferências aparecem na lista, mas não entram nos totais. */
  val quantidadeTransferencias: Int get() = transacoes.count { it.transacao.transferencia }

  companion object {
    /** [transacoes] já vem recortada no mês e na ordem de exibição. */
    fun calcular(
      transacoes: List<EstadoTransacaoEntity>,
      contas: List<EstadoContaEntity>,
      categorias: List<ConfigCategoriaEntity>,
    ): ResumoOficial {
      val apelidos = contas.associate { it.id to it.apelido }
      val nomes = categorias.associate { it.id to it.nome }

      var entradas = 0L
      var saidas = 0L
      for (transacao in transacoes) {
        if (transacao.transferencia) continue
        val valor = transacao.valorCentavos
        if (valor > 0) entradas += valor else saidas -= valor
      }

      return ResumoOficial(
        transacoes = transacoes.map { transacao ->
          TransacaoOficial(
            transacao = transacao,
            conta = transacao.contaId?.let { apelidos[it] },
            categoria = transacao.categoriaId?.let { nomes[it] },
          )
        },
        entradasCentavos = entradas,
        saidasCentavos = saidas,
      )
    }
  }
}
