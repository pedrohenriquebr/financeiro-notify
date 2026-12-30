package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ConfigRepository
import com.example.data.EstadoRepository
import com.example.domain.ResumoOficial
import com.example.domain.SaldosOficiais
import com.example.domain.TransacaoOficial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class ContasUiState(
  val carregando: Boolean = true,
  /** null sem retrato importado. */
  val saldos: SaldosOficiais? = null,
  /** Todas as transações do retrato, da mais nova para a mais antiga. */
  val transacoes: List<TransacaoOficial> = emptyList(),
) {
  /** [contaId] vazio = transações sem conta. */
  fun daConta(contaId: String): List<TransacaoOficial> =
    transacoes.filter { it.transacao.contaId.orEmpty() == contaId }
}

/** Telas Contas e Conta, somente leitura. Não há saldo corrente: ajustes de saldo não chegam. */
class ContasViewModel(
  estadoRepository: EstadoRepository,
  configRepository: ConfigRepository,
) : ViewModel() {

  val uiState: StateFlow<ContasUiState> = combine(
    estadoRepository.observarRetrato(),
    configRepository.observarCategorias(),
  ) { retrato, categorias ->
    val meta = retrato.meta
    ContasUiState(
      carregando = false,
      saldos = meta?.let { SaldosOficiais(it.conciliadoAte, retrato.contas) },
      transacoes = ResumoOficial.calcular(retrato.transacoes, retrato.contas, categorias).transacoes,
    )
  }
    .flowOn(Dispatchers.Default)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContasUiState())

  class Factory(
    private val estadoRepository: EstadoRepository,
    private val configRepository: ConfigRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      ContasViewModel(estadoRepository, configRepository) as T
  }
}
