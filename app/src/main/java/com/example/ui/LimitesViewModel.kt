package com.example.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigMetaEntity
import com.example.data.ConfigOrcamentoEntity
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.DividasRepository
import com.example.data.EstadoRepository
import com.example.data.FinanceiroDao
import com.example.data.LimitesRepository
import com.example.domain.CalculoLimites
import com.example.domain.FormularioLimite
import com.example.domain.Limite
import com.example.domain.ModeloLimite
import com.example.domain.OrcamentoRegistrado
import com.example.domain.PainelLimites
import com.example.domain.VinculoOficial
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

data class LimitesUiState(
  val carregando: Boolean = true,
  val configImportada: Boolean = false,
  /** Inclui as arquivadas. */
  val categorias: List<ConfigCategoriaEntity> = emptyList(),
  val painel: PainelLimites = PainelLimites(),
  /** Dívida de períodos anteriores por ID de limite; não entra em nenhuma conta do [painel]. */
  val dividas: Map<String, Long> = emptyMap(),
)

/** Limite aberto para criar ou editar. */
data class EdicaoLimite(
  val formulario: FormularioLimite,
  /** Só depois de tentar salvar, para não acusar campos ainda não preenchidos. */
  val mostrarErros: Boolean = false,
  /** Como o formulário foi aberto, para saber se há o que descartar. */
  val original: FormularioLimite = formulario,
) {
  val alterado: Boolean get() = formulario != original
}

/** Aba Limites: painel do dia, criação e edição. Nada aqui altera a configuração do desktop. */
class LimitesViewModel(
  dao: FinanceiroDao,
  decisoesRepository: DecisoesRepository,
  configRepository: ConfigRepository,
  estadoRepository: EstadoRepository,
  private val limitesRepository: LimitesRepository,
  /** Data, hora e fuso do aparelho. */
  private val relogio: () -> ZonedDateTime = { ZonedDateTime.now() },
  private val dividasRepository: DividasRepository? = null,
) : ViewModel() {

  private data class Hoje(val data: LocalDate, val zoneId: ZoneId)

  private data class Configuracao(
    val importada: Boolean,
    val categorias: List<ConfigCategoriaEntity>,
    val orcamento: List<ConfigOrcamentoEntity>,
    val metas: List<ConfigMetaEntity>,
  )

  /** Com a tela aberta, acompanha a virada do dia e a troca de fuso. */
  private val hoje: Flow<Hoje> = flow {
    while (true) {
      val agora = relogio()
      emit(Hoje(agora.toLocalDate(), agora.zone))
      delay(INTERVALO_RELOGIO_MS)
    }
  }.distinctUntilChanged()

  /** Todas as capturas, como em Revisar, para as abas concordarem sobre as disputas de vínculo. */
  private val gastos = combine(
    dao.observarPorPeriodo(inicioMs = 0L, fimMs = Long.MAX_VALUE),
    decisoesRepository.observarDecisoesVigentes(),
    estadoRepository.observarRetrato(),
    configRepository.observarCategorias(),
    hoje,
  ) { registros, decisoes, retrato, categorias, hoje ->
    val vinculados = VinculoOficial.gruposVinculados(registros, retrato)
    hoje to CalculoLimites.lancamentos(
      registros = registros,
      decisoes = decisoes,
      vinculados = vinculados,
      oficiais = retrato.transacoes,
      categorias = categorias,
      zoneId = hoje.zoneId,
    )
  }

  private val configuracao: Flow<Configuracao> = combine(
    configRepository.observarEstado(),
    configRepository.observarCategorias(),
    configRepository.observarOrcamento(),
    configRepository.observarMetas(),
  ) { estado, categorias, orcamento, metas ->
    Configuracao(estado != null, categorias, orcamento, metas)
  }

  /** Único cálculo do painel: a aba Limites e o card do Início coletam este mesmo estado. */
  val uiState: StateFlow<LimitesUiState> = combine(
    combine(
      gastos,
      configuracao,
      limitesRepository.observarLimites(),
    ) { (hoje, lancamentos), config, limites ->
      LimitesUiState(
        carregando = false,
        configImportada = config.importada,
        categorias = config.categorias,
        painel = CalculoLimites.painel(
          limites = limites,
          lancamentos = lancamentos,
          categorias = config.categorias,
          orcamento = config.orcamento,
          metas = config.metas,
          hoje = hoje.data,
        ),
      )
    }.onEach { fecharPeriodos() },
    dividasRepository?.observarDividas() ?: flowOf(emptyMap()),
  ) { state, dividas -> state.copy(dividas = dividas) }
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = LimitesUiState(),
    )

  /**
   * null = nenhum limite aberto para edição. É estado do Compose, e não StateFlow, porque alimenta
   * campos de texto: um fluxo chega um quadro depois e pode perder o que está sendo digitado.
   */
  var edicao: EdicaoLimite? by mutableStateOf(null)
    private set

  /** Pergunta aberta antes de descartar o que foi alterado. */
  var confirmarDescarte: Boolean by mutableStateOf(false)
    private set

  private val _mensagens = Channel<String>(Channel.BUFFERED)
  val mensagens: Flow<String> = _mensagens.receiveAsFlow()

  private var gravacao: Job? = null

  fun criar(modelo: ModeloLimite) = abrir(modelo.formulario)

  fun editar(limite: Limite) = abrir(FormularioLimite.de(limite))

  fun configurarMeta(meta: ConfigMetaEntity) = abrir(FormularioLimite.daMeta(meta))

  fun criarDoOrcamento(orcamento: OrcamentoRegistrado) =
    abrir(FormularioLimite.doOrcamento(orcamento.item, orcamento.categoriaNome))

  fun alterar(formulario: FormularioLimite) {
    edicao = edicao?.copy(formulario = formulario)
  }

  /** Voltar e Cancelar: só pergunta se algo mudou. */
  fun pedirFechar() {
    if (edicao?.alterado == true) confirmarDescarte = true else fechar()
  }

  fun continuarEditando() {
    confirmarDescarte = false
  }

  /** Fecha sem salvar. */
  fun fechar() {
    edicao = null
    confirmarDescarte = false
  }

  fun salvar() {
    val atual = edicao ?: return
    if (atual.formulario.erros().isNotEmpty()) {
      edicao = atual.copy(mostrarErros = true)
      return
    }
    gravar("Limite salvo no celular") { limitesRepository.salvar(atual.formulario) }
  }

  /** Exclui o limite aberto. */
  fun excluir() {
    val id = edicao?.formulario?.id ?: return
    gravar("Limite excluído") {
      limitesRepository.excluir(id)
      dividasRepository?.excluir(id)
    }
  }

  fun abaterDivida(limiteId: String, centavos: Long) = registrarAbatimento {
    if (it.abater(limiteId, centavos)) "Abatimento registrado" else "A dívida mudou. Confira o valor."
  }

  fun zerarDivida(limiteId: String) = registrarAbatimento {
    it.zerar(limiteId)
    "Dívida zerada"
  }

  private fun registrarAbatimento(acao: suspend (DividasRepository) -> String) {
    val repository = dividasRepository ?: return
    viewModelScope.launch {
      _mensagens.send(
        try {
          acao(repository)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          "Não foi possível salvar. Tente de novo."
        }
      )
    }
  }

  private suspend fun fecharPeriodos() {
    try {
      dividasRepository?.atualizar()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // A tela não depende da dívida; a próxima mudança tenta de novo.
    }
  }

  private fun abrir(formulario: FormularioLimite) {
    edicao = EdicaoLimite(formulario)
    confirmarDescarte = false
  }

  /** Ignora toques enquanto a gravação anterior não termina; em caso de erro, nada se perde. */
  private fun gravar(sucesso: String, acao: suspend () -> Unit) {
    if (gravacao?.isActive == true) return
    gravacao = viewModelScope.launch {
      val mensagem = try {
        acao()
        fechar()
        sucesso
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        "Não foi possível salvar. Tente de novo."
      }
      _mensagens.send(mensagem)
    }
  }

  class Factory(
    private val dao: FinanceiroDao,
    private val decisoesRepository: DecisoesRepository,
    private val configRepository: ConfigRepository,
    private val estadoRepository: EstadoRepository,
    private val limitesRepository: LimitesRepository,
    private val dividasRepository: DividasRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(LimitesViewModel::class.java)) {
        return LimitesViewModel(
          dao = dao,
          decisoesRepository = decisoesRepository,
          configRepository = configRepository,
          estadoRepository = estadoRepository,
          limitesRepository = limitesRepository,
          dividasRepository = dividasRepository,
        ) as T
      }
      throw IllegalArgumentException("ViewModel desconhecido: ${modelClass.name}")
    }
  }

  private companion object {
    const val INTERVALO_RELOGIO_MS = 60_000L
  }
}
