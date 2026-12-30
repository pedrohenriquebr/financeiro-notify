package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigRegraEntity
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoContaEntity
import com.example.data.EstadoRepository
import com.example.data.EstadoTransacaoEntity
import com.example.data.EventoDecisaoEntity
import com.example.data.FinanceiroDao
import com.example.data.NotificationRecordEntity
import com.example.domain.EscolhaCategoria
import com.example.domain.GrupoAvisos
import com.example.domain.MotorRegras
import com.example.domain.Movimento
import com.example.domain.NaturezaMovimento
import com.example.domain.OpcaoCategoria
import com.example.domain.Pendencia
import com.example.domain.Pendencias
import com.example.domain.PeriodoMes
import com.example.domain.ResumoMovimentos
import com.example.domain.ResumoOficial
import com.example.domain.TipoEventoDecisao
import com.example.domain.TransacaoOficial
import com.example.domain.VinculoOficial
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** O que o seletor de categoria precisa para um aviso. */
data class EscolhaUiState(
  /** false antes da primeira importação: só a natureza pode ser salva. */
  val configImportada: Boolean = false,
  val categorias: List<ConfigCategoriaEntity> = emptyList(),
  val sugestao: OpcaoCategoria? = null,
  val recentes: List<OpcaoCategoria> = emptyList(),
  /** true = [sugestao] vem de uma regra do desktop, e não da última decisão no estabelecimento. */
  val sugestaoDeRegra: Boolean = false,
  /** Natureza da regra, já marcada ao abrir; null = padrão pelo tipo do aviso. */
  val naturezaSugerida: NaturezaMovimento? = null,
)

data class RevisarUiState(
  val carregando: Boolean = true,
  /** Pendências na ordem de atendimento; as adiadas ficam no fim. */
  val fila: List<Pendencia> = emptyList(),
  /** A pendência na tela; null quando não há nada para revisar. */
  val atual: Pendencia? = null,
  val escolha: EscolhaUiState = EscolhaUiState(),
  /** Pendências decididas com sucesso nesta sessão; desfazer faz recuar. */
  val decididas: Int = 0,
) {
  val total: Int get() = fila.size
}

data class DetalheUiState(
  val carregando: Boolean = true,
  /** null se a captura não existe mais (limpeza de enviados). */
  val movimento: Movimento? = null,
  val escolha: EscolhaUiState = EscolhaUiState(),
  /** Transação do extrato que já representa este aviso; null quando não há vínculo. */
  val oficial: TransacaoOficial? = null,
)

/** Mensagem após uma ação; [desfazer] preenchido oferece o botão Desfazer. */
data class AvisoDecisao(
  val mensagem: String,
  val desfazer: NotificationRecordEntity? = null,
)

/** Fila de Revisar, Detalhe de um aviso e gravação das decisões. */
class RevisarViewModel(
  private val dao: FinanceiroDao,
  private val decisoesRepository: DecisoesRepository,
  private val configRepository: ConfigRepository,
  private val estadoRepository: EstadoRepository,
  /** Após cada tentativa de gravar uma decisão, com o evento gravado ou null se falhou. */
  private val aoDecidir: suspend (EventoDecisaoEntity?) -> Unit = {},
) : ViewModel() {

  private data class Dados(
    val registros: List<NotificationRecordEntity>,
    val vigentes: Map<String, EventoDecisaoEntity>,
    val categorias: List<ConfigCategoriaEntity>,
    val configImportada: Boolean,
    /** Transação oficial por grupo; grupo vinculado não é pendência. */
    val vinculos: Map<String, EstadoTransacaoEntity>,
    val regras: List<ConfigRegraEntity>,
    val contas: List<EstadoContaEntity>,
  )

  /** [foco]: grupo que deve ir para a tela assim que estiver na fila. */
  private data class OrdemFila(val adiados: List<String> = emptyList(), val foco: String? = null)

  /** Tudo num único fluxo, para que a sugestão exibida seja sempre a do aviso exibido. */
  private val dados: Flow<Dados> = combine(
    dao.observarPorPeriodo(inicioMs = 0L, fimMs = Long.MAX_VALUE),
    decisoesRepository.observarDecisoesVigentes(),
    combine(configRepository.observarCategorias(), configRepository.observarRegras()) { c, r -> c to r },
    configRepository.observarEstado(),
    estadoRepository.observarRetrato(),
  ) { registros, vigentes, (categorias, regras), estado, retrato ->
    Dados(
      registros = registros,
      vigentes = vigentes,
      categorias = categorias,
      configImportada = estado != null,
      vinculos = VinculoOficial.calcular(
        registros,
        retrato.transacoes,
        retrato.contas,
        ZoneId.systemDefault(),
      ),
      regras = regras,
      contas = retrato.contas,
    )
  }

  private val ordem = MutableStateFlow(OrdemFila())
  private val detalheId = MutableStateFlow<String?>(null)
  private val decididas = MutableStateFlow<Set<String>>(emptySet())

  private val _avisos = Channel<AvisoDecisao>(Channel.BUFFERED)
  val avisos: Flow<AvisoDecisao> = _avisos.receiveAsFlow()

  private var gravacao: Job? = null

  /**
   * A pendência na tela só muda quando é decidida ou adiada: uma captura nova entra na fila sem
   * trocar o aviso que o usuário está classificando.
   */
  val uiState: StateFlow<RevisarUiState> = combine(dados, ordem, decididas, ::Triple)
    .scan(RevisarUiState()) { anterior, (dados, ordem, feitas) ->
      val pendencias = Pendencias.derivar(dados.registros, dados.vigentes, dados.vinculos.keys)
      val fila = Pendencias.ordenarFila(pendencias, ordem.adiados)
      val atual = fila.firstOrNull { it.grupoId == ordem.foco }
        ?: fila.firstOrNull { it.grupoId == anterior.atual?.grupoId }
        ?: fila.firstOrNull()
      RevisarUiState(
        carregando = false,
        fila = fila,
        atual = atual,
        escolha = montarEscolha(dados, atual?.registro),
        decididas = feitas.size,
      )
    }
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = RevisarUiState(),
    )

  @OptIn(ExperimentalCoroutinesApi::class)
  val detalheState: StateFlow<DetalheUiState> = detalheId
    .flatMapLatest { id ->
      if (id == null) {
        flowOf(DetalheUiState())
      } else {
        dados.map { montarDetalhe(it, id) }.onStart { emit(DetalheUiState()) }
      }
    }
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = DetalheUiState(),
    )

  /** null fecha o detalhe. */
  fun abrirDetalhe(registroId: String?) {
    detalheId.value = registroId
  }

  /** "Decidir depois": manda para o fim da fila, sem gravar evento. */
  fun decidirDepois(pendencia: Pendencia) {
    val adiados = ordem.value.adiados - pendencia.grupoId + pendencia.grupoId
    val proxima = Pendencias.ordenarFila(uiState.value.fila, adiados)
      .firstOrNull { it.grupoId != pendencia.grupoId }
    ordem.value = OrdemFila(adiados = adiados, foco = proxima?.grupoId)
  }

  fun confirmar(
    registro: NotificationRecordEntity,
    natureza: NaturezaMovimento,
    categoria: OpcaoCategoria?,
  ) = gravarDecisao(registro) {
    decisoesRepository.registrarClassificacao(
      registro = registro,
      natureza = natureza,
      categoriaId = categoria?.id,
      categoriaNome = categoria?.nome,
      configVersao = configRepository.observarEstado().first()?.configVersao,
    )
  }

  fun ignorar(registro: NotificationRecordEntity) = gravarDecisao(registro) {
    decisoesRepository.registrarIgnorado(registro)
  }

  /** O grupo volta a ficar sem decisão, mesmo que a decisão desfeita fosse uma correção. */
  fun desfazer(registro: NotificationRecordEntity) {
    viewModelScope.launch {
      gravar(AvisoDecisao("Decisão desfeita"), contar = false) {
        val evento = decisoesRepository.registrarDesfeito(registro)
        ordem.value = ordem.value.copy(foco = evento.grupoId)
        evento
      }
    }
  }

  /** Ignora toques enquanto a gravação anterior não termina. */
  private fun gravarDecisao(
    registro: NotificationRecordEntity,
    acao: suspend () -> EventoDecisaoEntity,
  ) {
    if (gravacao?.isActive == true) return
    // Correção feita no Detalhe não é avanço: só conta o que estava na fila.
    val grupoId = GrupoAvisos.grupoId(registro)
    val pendente = uiState.value.fila.any { it.grupoId == grupoId }
    gravacao = viewModelScope.launch {
      gravar(AvisoDecisao("Salvo no celular", desfazer = registro), contar = pendente, acao)
    }
  }

  private suspend fun gravar(
    sucesso: AvisoDecisao,
    contar: Boolean,
    acao: suspend () -> EventoDecisaoEntity,
  ) {
    val evento = try {
      acao()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      null
    }
    if (evento != null) {
      if (evento.tipo == TipoEventoDecisao.DESFEITO.codigo) {
        decididas.update { it - evento.grupoId }
      } else if (contar) {
        decididas.update { it + evento.grupoId }
      }
    }
    _avisos.send(
      if (evento != null) sucesso else AvisoDecisao("Não foi possível salvar. Tente de novo.")
    )
    try {
      aoDecidir(evento)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // A decisão já está gravada; o aviso antigo não consegue substituí-la.
    }
  }

  /**
   * A regra do desktop vence a última decisão no estabelecimento, mas só enquanto o grupo não tem
   * decisão. Regra de transferência não oferece atalho; ver SugestaoRegra.transferencia.
   */
  private fun montarEscolha(dados: Dados, registro: NotificationRecordEntity?): EscolhaUiState {
    val daRegra = registro
      ?.takeIf { GrupoAvisos.grupoId(it) !in dados.vigentes }
      ?.let { MotorRegras.sugerir(it, dados.regras, dados.categorias, dados.contas) }
    val sugestao = if (daRegra != null) {
      daRegra.categoria.takeUnless { daRegra.transferencia }
    } else {
      EscolhaCategoria.sugerir(
        categorias = dados.categorias,
        estabelecimento = registro?.estabelecimento,
        decisoesVigentes = dados.vigentes.values,
        registros = dados.registros,
      )
    }
    return EscolhaUiState(
      configImportada = dados.configImportada,
      categorias = dados.categorias,
      sugestao = sugestao,
      recentes = EscolhaCategoria.recentes(dados.categorias, dados.vigentes.values),
      sugestaoDeRegra = daRegra != null,
      naturezaSugerida = daRegra?.natureza,
    )
  }

  private fun montarDetalhe(dados: Dados, registroId: String): DetalheUiState {
    val registro = dados.registros.firstOrNull { it.id == registroId }
      ?: return DetalheUiState(carregando = false)
    // Os avisos da mesma chave bastam para reconhecer repetição com a regra dos totais.
    val movimento = ResumoMovimentos.calcular(
      registros = dados.registros.filter { it.chaveNotificacao == registro.chaveNotificacao },
      periodo = PeriodoMes(registro.quandoMs, registro.quandoMs + 1),
      decisoes = dados.vigentes,
      vinculados = dados.vinculos.keys,
    ).movimentos.first { it.registro.id == registroId }
    return DetalheUiState(
      carregando = false,
      movimento = movimento,
      escolha = montarEscolha(dados, registro),
      oficial = dados.vinculos[GrupoAvisos.grupoId(registro)]?.let {
        ResumoOficial.calcular(listOf(it), dados.contas, dados.categorias).transacoes.single()
      },
    )
  }

  class Factory(
    private val dao: FinanceiroDao,
    private val decisoesRepository: DecisoesRepository,
    private val configRepository: ConfigRepository,
    private val estadoRepository: EstadoRepository,
    private val aoDecidir: suspend (EventoDecisaoEntity?) -> Unit = {},
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(RevisarViewModel::class.java)) {
        return RevisarViewModel(
          dao = dao,
          decisoesRepository = decisoesRepository,
          configRepository = configRepository,
          estadoRepository = estadoRepository,
          aoDecidir = aoDecidir,
        ) as T
      }
      throw IllegalArgumentException("ViewModel desconhecido: ${modelClass.name}")
    }
  }
}
