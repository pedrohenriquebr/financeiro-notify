package com.example.domain

import com.example.data.NotificationRecordEntity
import com.example.parser.TipoTransacao

/** Regras puras da escolha de natureza em Revisar e no Detalhe. */
object EscolhaNatureza {

  /**
   * Opção que já vem marcada. Pix e pagamento ficam sem marcação de propósito: podem ser
   * transferência própria ou fatura, e marcar "gasto" levaria à contagem em dobro.
   */
  fun inicial(registro: NotificationRecordEntity): NaturezaMovimento? = when (registro.tipo) {
    TipoTransacao.COMPRA.codigo, TipoTransacao.ESTORNO.codigo -> NaturezaMovimento.GASTO
    TipoTransacao.APLICACAO.codigo -> NaturezaMovimento.RESERVA
    else -> null
  }

  /** Natureza usada no atalho da categoria sugerida quando nenhuma foi marcada. */
  fun peloSinal(registro: NotificationRecordEntity): NaturezaMovimento? =
    inicial(registro) ?: when (registro.sinal) {
      -1 -> NaturezaMovimento.GASTO
      1 -> NaturezaMovimento.RECEITA
      else -> null
    }

  /** Transferência própria e fatura não têm categoria: não são gasto nem receita. */
  fun aceitaCategoria(natureza: NaturezaMovimento): Boolean = when (natureza) {
    NaturezaMovimento.TRANSFERENCIA_PROPRIA, NaturezaMovimento.PAGAMENTO_FATURA -> false
    else -> true
  }

  /** Vale quando há categorias importadas; sem elas, a natureza basta. */
  fun exigeCategoria(natureza: NaturezaMovimento): Boolean =
    natureza == NaturezaMovimento.GASTO || natureza == NaturezaMovimento.RECEITA
}
