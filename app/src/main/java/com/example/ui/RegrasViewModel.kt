package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ConfigRepository
import com.example.data.EstadoRepository
import com.example.data.FinanceiroDao
import com.example.domain.RegraListada
import com.example.domain.RegrasImportadas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

data class RegrasUiState(
  val carregando: Boolean = true,
  val regras: List<RegraListada> = emptyList(),
  /** Capturas na janela considerada; 0 = sem histórico. */
  val capturasRecentes: Int = 0,
  /** Por ID da regra, só as ativas; null enquanto conta. */
  val acertos: Map<String, Int>? = null,
  /** Apelido por ID das contas do retrato. */
  val contas: Map<String, String> = emptyMap(),
)

/** Tela de regras, somente leitura. A busca é da tela; ver [RegrasImportadas.filtrar]. */
class RegrasViewModel(
  private val dao: FinanceiroDao,
  private val configRepository: ConfigRepository,
  private val estadoRepository: EstadoRepository,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

  /** A janela é recalculada a cada nova assinatura. */
  private val capturas = flow {
    emitAll(
      dao.observarRecentes(
        inicioMs = nowProvider() - RegrasImportadas.JANELA_MS,
        limite = RegrasImportadas.MAX_CAPTURAS,
      )
    )
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  val uiState: StateFlow<RegrasUiState> = combine(
    configRepository.observarRegras(),
    configRepository.observarCategorias(),
    capturas,
    // Só as contas: é o que as regras com conta precisam.
    estadoRepository.observarSaldos().map { it?.contas.orEmpty() },
  ) { regras, categorias, registros, contas ->
    Triple(RegrasImportadas.listar(regras, categorias), registros, contas)
  }
    .transformLatest { (itens, registros, contas) ->
      val parcial = RegrasUiState(
        carregando = false,
        regras = itens,
        capturasRecentes = registros.size,
        contas = contas.associate { it.id to it.apelido },
      )
      // A lista aparece antes; a contagem pode demorar com muitas regras regex.
      emit(parcial)
      if (itens.isEmpty() || registros.isEmpty()) return@transformLatest
      val acertos = coroutineScope {
        itens.filter { it.regra.ativa }.associate {
          ensureActive()
          it.regra.id to RegrasImportadas.contarAcertos(it.regra, registros, contas)
        }
      }
      emit(parcial.copy(acertos = acertos))
    }
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = RegrasUiState(),
    )

  class Factory(
    private val dao: FinanceiroDao,
    private val configRepository: ConfigRepository,
    private val estadoRepository: EstadoRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(RegrasViewModel::class.java)) {
        return RegrasViewModel(dao, configRepository, estadoRepository) as T
      }
      throw IllegalArgumentException("ViewModel desconhecido: ${modelClass.name}")
    }
  }
}
