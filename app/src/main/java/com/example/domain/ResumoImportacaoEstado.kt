package com.example.domain

import com.example.data.EstadoLocal
import com.example.data.EstadoMobileV1

/** O que muda se o retrato for importado; exibido antes da confirmação. */
data class ResumoImportacaoEstado(
  val versaoAtual: Long?,
  val versaoNova: Long,
  val contasAntes: Int,
  val contasDepois: Int,
  val transacoesAntes: Int,
  val transacoesDepois: Int,
  /** Data ISO do retrato novo; null = sem conciliação registrada. */
  val conciliadoAte: String?,
) {
  /** Ver [ehQuedaBrusca]. */
  val quedaBrusca: Boolean get() = ehQuedaBrusca(transacoesAntes, transacoesDepois)

  companion object {
    /** Com menos transações que isso no retrato atual, a variação não é alarmada. */
    const val MINIMO_PARA_QUEDA_BRUSCA = 20

    /**
     * Queda brusca: havia pelo menos [MINIMO_PARA_QUEDA_BRUSCA] transações e o retrato novo tem
     * menos da metade delas (exatamente a metade não conta).
     */
    fun ehQuedaBrusca(antes: Int, depois: Int): Boolean =
      antes >= MINIMO_PARA_QUEDA_BRUSCA && depois * 2 < antes

    fun calcular(atual: EstadoLocal, novo: EstadoMobileV1): ResumoImportacaoEstado =
      ResumoImportacaoEstado(
        versaoAtual = atual.meta?.estadoVersao,
        versaoNova = novo.estadoVersao,
        contasAntes = atual.contas.size,
        contasDepois = novo.contas.size,
        transacoesAntes = atual.transacoes.size,
        transacoesDepois = novo.transacoes.size,
        conciliadoAte = novo.conciliadoAte,
      )
  }
}
