package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ConfigRepository
import com.example.data.EstadoRepository
import com.example.domain.AnaliseOficial
import com.example.domain.GastoPorCategoria
import com.example.domain.MesOficial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.YearMonth

enum class ParteAnalise(val rotulo: String) { CATEGORIAS("Categorias"), MESES("Meses") }

data class AnaliseUiState(
  val mes: YearMonth,
  val carregando: Boolean = true,
  val temRetrato: Boolean = false,
  val configImportada: Boolean = false,
  /** Do [mes] escolhido, do maior gasto para o menor. */
  val categorias: List<GastoPorCategoria> = emptyList(),
  /** Os últimos meses com transação no retrato, do mais antigo ao mais novo. */
  val meses: List<MesOficial> = emptyList(),
)

/** Análise do retrato do desktop, somente leitura. */
class AnaliseViewModel(
  estadoRepository: EstadoRepository,
  configRepository: ConfigRepository,
  mesInicial: YearMonth = YearMonth.now(),
) : ViewModel() {

  private val mesFlow = MutableStateFlow(mesInicial)

  val uiState: StateFlow<AnaliseUiState> = combine(
    mesFlow,
    estadoRepository.observarRetrato(),
    configRepository.observarEstado(),
    configRepository.observarCategorias(),
  ) { mes, retrato, config, categorias ->
    val doMes = retrato.transacoes.filter { it.data.startsWith(mes.toString()) }
    AnaliseUiState(
      mes = mes,
      carregando = false,
      temRetrato = retrato.meta != null,
      configImportada = config != null,
      categorias = AnaliseOficial.porCategoria(doMes, categorias),
      meses = AnaliseOficial.porMes(retrato.transacoes, categorias),
    )
  }
    .flowOn(Dispatchers.Default)
    .stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5_000),
      AnaliseUiState(mes = mesInicial),
    )

  fun mesAnterior() {
    mesFlow.value = mesFlow.value.minusMonths(1)
  }

  fun proximoMes() {
    if (mesFlow.value < YearMonth.now()) mesFlow.value = mesFlow.value.plusMonths(1)
  }

  class Factory(
    private val estadoRepository: EstadoRepository,
    private val configRepository: ConfigRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      AnaliseViewModel(estadoRepository, configRepository) as T
  }
}
