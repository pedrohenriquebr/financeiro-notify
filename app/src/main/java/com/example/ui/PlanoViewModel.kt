package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ConfigRepository
import com.example.data.EstadoRepository
import com.example.domain.OrcamentoOficial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import java.time.YearMonth

data class PlanoUiState(
  val mes: YearMonth,
  val carregando: Boolean = true,
  val temRetrato: Boolean = false,
  val configImportada: Boolean = false,
  /** null sem retrato ou sem configuração. */
  val orcamento: OrcamentoOficial? = null,
)

/** Plano → Mês: planejado × realizado oficial, com navegação por mês. */
class PlanoViewModel(
  private val estadoRepository: EstadoRepository,
  private val configRepository: ConfigRepository,
) : ViewModel() {

  private val mesFlow = MutableStateFlow(YearMonth.now())

  @OptIn(ExperimentalCoroutinesApi::class)
  val uiState: StateFlow<PlanoUiState> = mesFlow
    .flatMapLatest { mes ->
      combine(
        estadoRepository.observarMes(mes),
        configRepository.observarEstado(),
        configRepository.observarCategorias(),
        configRepository.observarOrcamento(),
      ) { retrato, config, categorias, orcamento ->
        PlanoUiState(
          mes = mes,
          carregando = false,
          temRetrato = retrato != null,
          configImportada = config != null,
          orcamento = if (retrato != null && config != null) {
            OrcamentoOficial.calcular(retrato.transacoes, categorias, orcamento, mes)
          } else {
            null
          },
        )
      }
        .onStart { emit(PlanoUiState(mes = mes)) }
    }
    .flowOn(Dispatchers.Default)
    .stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5_000),
      PlanoUiState(mes = mesFlow.value),
    )

  fun mesAnterior() {
    mesFlow.value = mesFlow.value.minusMonths(1)
  }

  fun proximoMes() {
    mesFlow.value = mesFlow.value.plusMonths(1)
  }

  class Factory(
    private val estadoRepository: EstadoRepository,
    private val configRepository: ConfigRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      PlanoViewModel(estadoRepository, configRepository) as T
  }
}
