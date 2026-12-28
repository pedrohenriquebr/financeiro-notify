package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoRepository
import com.example.data.FinanceiroDao
import com.example.domain.PeriodoMes
import com.example.domain.ResumoMovimentos
import com.example.domain.ResumoOficial
import com.example.domain.VinculoOficial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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

/** O que a aba Movimentos mostra. As duas fontes nunca aparecem juntas nem são somadas. */
enum class FonteMovimentos {
  /** Capturas de notificações; as que já estão no extrato aparecem, mas não somam. */
  PREVIAS,

  /** Transações do retrato importado do desktop. */
  OFICIAIS,
}

data class OficiaisUiState(
  val mes: YearMonth,
  val podeAvancar: Boolean = false,
  val carregando: Boolean = true,
  /** null depois de carregar = nenhum retrato importado. */
  val resumo: ResumoOficial? = null,
)

/**
 * Aba Movimentos, somente leitura: prévias (capturas locais e decisões vigentes) e oficiais
 * (retrato do desktop) em estados separados, que só compartilham o mês escolhido.
 */
class MovimentosViewModel(
  private val dao: FinanceiroDao,
  private val decisoesRepository: DecisoesRepository,
  private val estadoRepository: EstadoRepository,
  private val configRepository: ConfigRepository,
) : ViewModel() {

  private val mesFlow = MutableStateFlow(YearMonth.now())

  private val fonteFlow = MutableStateFlow(FonteMovimentos.PREVIAS)
  val fonte: StateFlow<FonteMovimentos> = fonteFlow.asStateFlow()

  /** Usa todas as capturas, como em Revisar, para as duas abas concordarem sobre as disputas. */
  private val gruposVinculados: Flow<Set<String>> = combine(
    dao.observarPorPeriodo(inicioMs = 0L, fimMs = Long.MAX_VALUE),
    estadoRepository.observarRetrato(),
  ) { registros, retrato -> VinculoOficial.gruposVinculados(registros, retrato) }
    .distinctUntilChanged()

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
        gruposVinculados,
      ) { registros, decisoes, vinculados ->
        carregando.copy(
          resumo = ResumoMovimentos.calcular(registros, periodo, decisoes, vinculados)
        )
      }
        .onStart { emit(carregando) }
    }
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = MovimentosUiState(mes = mesFlow.value),
    )

  @OptIn(ExperimentalCoroutinesApi::class)
  val oficiaisState: StateFlow<OficiaisUiState> = mesFlow
    .flatMapLatest { mes ->
      val inicial = OficiaisUiState(mes = mes, podeAvancar = mes < YearMonth.now())
      combine(
        estadoRepository.observarMes(mes),
        configRepository.observarCategorias(),
      ) { retrato, categorias ->
        inicial.copy(
          carregando = false,
          resumo = retrato?.let {
            ResumoOficial.calcular(it.transacoes, it.contas, categorias)
          },
        )
      }
        .onStart { emit(inicial) }
    }
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = OficiaisUiState(mes = mesFlow.value),
    )

  fun escolherFonte(fonte: FonteMovimentos) {
    fonteFlow.value = fonte
  }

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
    private val estadoRepository: EstadoRepository,
    private val configRepository: ConfigRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(MovimentosViewModel::class.java)) {
        return MovimentosViewModel(
          dao = dao,
          decisoesRepository = decisoesRepository,
          estadoRepository = estadoRepository,
          configRepository = configRepository,
        ) as T
      }
      throw IllegalArgumentException("ViewModel desconhecido: ${modelClass.name}")
    }
  }
}
