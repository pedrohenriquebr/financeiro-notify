package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.DecisoesRepository
import com.example.data.EstadoRepository
import com.example.data.EventoDecisaoEntity
import com.example.data.FinanceiroDao
import com.example.data.NotificationRecordEntity
import com.example.domain.DecisaoNaoAplicada
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class ItemDecisaoDesktop(
  val eventoId: String,
  /** Como veio do desktop; null em decisão aplicada. */
  val motivo: String? = null,
  /** null se o evento não está neste celular. */
  val evento: EventoDecisaoEntity? = null,
  /** null se o registro já não existe; sem ele não há Detalhe para abrir. */
  val registro: NotificationRecordEntity? = null,
)

data class DecisoesDesktopUiState(
  val carregando: Boolean = true,
  val rejeitadas: List<ItemDecisaoDesktop> = emptyList(),
  val pendentes: List<ItemDecisaoDesktop> = emptyList(),
  val aplicadas: List<ItemDecisaoDesktop> = emptyList(),
) {
  val vazio: Boolean get() = rejeitadas.isEmpty() && pendentes.isEmpty() && aplicadas.isEmpty()
}

/** Situação, no desktop, das decisões do celular segundo o retrato atual. Somente leitura. */
class DecisoesDesktopViewModel(
  dao: FinanceiroDao,
  decisoesRepository: DecisoesRepository,
  estadoRepository: EstadoRepository,
) : ViewModel() {

  val uiState: StateFlow<DecisoesDesktopUiState> = combine(
    estadoRepository.observarDecisoesDesktop(),
    decisoesRepository.observarEventos(),
    dao.observarPorPeriodo(inicioMs = 0L, fimMs = Long.MAX_VALUE),
  ) { desktop, eventos, registros ->
    val eventoPorId = eventos.associateBy { it.eventoId }
    val registroPorId = registros.associateBy { it.id }
    fun item(eventoId: String, motivo: String?): ItemDecisaoDesktop {
      val evento = eventoPorId[eventoId]
      return ItemDecisaoDesktop(eventoId, motivo, evento, evento?.let { registroPorId[it.registroId] })
    }
    fun ordenar(itens: List<ItemDecisaoDesktop>) =
      itens.sortedByDescending { it.evento?.criadoEmMs ?: Long.MIN_VALUE }
    fun naoAplicadas(lista: List<DecisaoNaoAplicada>) =
      ordenar(lista.map { item(it.eventoId, it.motivo) })
    DecisoesDesktopUiState(
      carregando = false,
      rejeitadas = naoAplicadas(desktop.rejeitadas),
      pendentes = naoAplicadas(desktop.pendentes),
      aplicadas = ordenar(desktop.aplicadas.map { item(it, motivo = null) }),
    )
  }
    .flowOn(Dispatchers.Default)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DecisoesDesktopUiState())

  class Factory(
    private val dao: FinanceiroDao,
    private val decisoesRepository: DecisoesRepository,
    private val estadoRepository: EstadoRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      DecisoesDesktopViewModel(dao, decisoesRepository, estadoRepository) as T
  }
}
