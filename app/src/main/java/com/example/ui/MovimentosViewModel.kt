package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.DecisoesRepository
import com.example.data.FinanceiroDao
import com.example.domain.PeriodoMes
import com.example.domain.ResumoMovimentos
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
import java.time.ZoneId

data class MovimentosUiState(
  val mes: YearMonth,
  val podeAvancar: Boolean = false,
  /** null enquanto o mês está sendo carregado. */
  val resumo: ResumoMovimentos? = null,
)

/** Aba Movimentos: somente leitura sobre as capturas locais e as decisões vigentes. */
class MovimentosViewModel(
  private val dao: FinanceiroDao,
  private val decisoesRepository: DecisoesRepository,
) : ViewModel() {

  private val mesFlow = MutableStateFlow(YearMonth.now())

  @OptIn(ExperimentalCoroutinesApi::class)
  val uiState: StateFlow<MovimentosUiState> = mesFlow
    .flatMapLatest { mes ->
      val periodo = PeriodoMes.de(mes, ZoneId.systemDefault())
      val carregando = MovimentosUiState(mes = mes, podeAvancar = mes < YearMonth.now())
      combine(
        dao.observarPorPeriodo(
          inicioMs = periodo.inicioMs - ResumoMovimentos.CONTEXTO_ANTERIOR_MS,
          fimMs = periodo.fimMs,
        ),
        decisoesRepository.observarDecisoesVigentes(),
      ) { registros, decisoes ->
        carregando.copy(resumo = ResumoMovimentos.calcular(registros, periodo, decisoes))
      }
        .onStart { emit(carregando) }
    }
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = MovimentosUiState(mes = mesFlow.value),
    )

  fun mesAnterior() {
    mesFlow.value = mesFlow.value.minusMonths(1)
  }

  fun proximoMes() {
    if (mesFlow.value < YearMonth.now()) {
      mesFlow.value = mesFlow.value.plusMonths(1)
    }
  }

  class Factory(
    private val dao: FinanceiroDao,
    private val decisoesRepository: DecisoesRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(MovimentosViewModel::class.java)) {
        return MovimentosViewModel(dao, decisoesRepository) as T
      }
      throw IllegalArgumentException("ViewModel desconhecido: ${modelClass.name}")
    }
  }
}
