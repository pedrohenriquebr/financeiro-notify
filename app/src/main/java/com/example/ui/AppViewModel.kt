package com.example.ui

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.AppPrefsSnapshot
import com.example.data.AvisosPrefs
import com.example.data.CanalAutomaticoPrefs
import com.example.data.ConfigEstadoEntity
import com.example.data.ConfigMobileV1
import com.example.data.ConfigRecusadaException
import com.example.data.EstadoMetaEntity
import com.example.data.EstadoMobileV1
import com.example.data.EstadoRecusadoException
import com.example.data.EventoDecisaoEntity
import com.example.data.MonitoredApp
import com.example.data.NotificationRecordEntity
import com.example.data.QuedaBruscaPendente
import com.example.domain.DecisoesDesktop
import com.example.domain.DiaSemana
import com.example.domain.ResumoImportacao
import com.example.domain.ResumoImportacaoEstado
import com.example.domain.SaldosOficiais
import com.example.sync.InteractiveAuthResult
import com.example.sync.ResultadoCanal
import com.example.sync.SyncRunResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime

enum class ServiceStatusKind {
  PERMISSION_MISSING,
  PERMISSION_GRANTED_DISCONNECTED,
  CONNECTED,
}

data class AppUiState(
  val permissionGranted: Boolean = false,
  val listenerConnected: Boolean = false,
  val serviceStatus: ServiceStatusKind = ServiceStatusKind.PERMISSION_MISSING,
  val lastConnectedAtMs: Long? = null,
  val lastDisconnectedAtMs: Long? = null,
  val lastCaptureAtMs: Long? = null,
  val pendingCount: Int = 0,
  val sentCount: Int = 0,
  val errorCount: Int = 0,
  val lastSyncSuccessAtMs: Long? = null,
  val lastSyncError: String? = null,
  val driveReconnectRequired: Boolean = false,
  val driveFolderId: String? = null,
  val driveFolderName: String? = null,
  val driveFolderError: String? = null,
  val monitoredApps: List<MonitoredApp> = MonitoredApp.PADRAO,
  val discardCounts: Map<String, Int> = emptyMap(),
  val recentRecords: List<NotificationRecordEntity> = emptyList(),
  val showSensitiveValues: Boolean = false,
  val oldSentCountForCleanup: Int = 0,
  val isWorking: Boolean = false,
  val feedbackMessage: String? = null,
  val avisos: AvisosPrefs = AvisosPrefs(),
  /** false quando o Android bloqueia os avisos do app ou do canal. */
  val avisosPermitidos: Boolean = false,
  val decisoesEnvio: DecisoesEnvioUiState = DecisoesEnvioUiState(),
  val canal: CanalAutomaticoPrefs = CanalAutomaticoPrefs(),
)

/** Envio dos eventos de decisão ao Drive. */
data class DecisoesEnvioUiState(
  val pendentes: Int = 0,
  val enviadas: Int = 0,
  val ultimoEnvioMs: Long? = null,
  val ultimoErro: String? = null,
)

/** Seção "Configuração do desktop" em Ajustes. */
data class ConfigUiState(
  /** Configuração em uso; null antes da primeira importação. */
  val atual: ConfigEstadoEntity? = null,
  val ocupado: Boolean = false,
  /** Preenchido enquanto aguarda Confirmar ou Cancelar. */
  val resumo: ResumoImportacao? = null,
  val erro: String? = null,
)

/** Seção "Estado do desktop" em Ajustes. */
data class EstadoUiState(
  /** Retrato em uso; null antes da primeira importação. */
  val atual: EstadoMetaEntity? = null,
  val ocupado: Boolean = false,
  /** Preenchido enquanto aguarda Confirmar ou Cancelar. */
  val resumo: ResumoImportacaoEstado? = null,
  val erro: String? = null,
  /** Destino das decisões segundo o retrato em uso. */
  val decisoes: DecisoesDesktop = DecisoesDesktop(),
)

sealed interface UiEvent {
  data class LaunchDriveAuthorization(val pendingIntent: PendingIntent) : UiEvent
  data class ToastMessage(val message: String) : UiEvent
}

private enum class PendingDriveAction {
  NONE,
  ENSURE_FOLDER,
  CREATE_NEW_FOLDER,
  TEST_CONNECTION,
}

class AppViewModel(private val container: AppContainer) : ViewModel() {

  private val permissionGrantedFlow = MutableStateFlow(false)
  private val showSensitiveFlow = MutableStateFlow(false)
  private val isWorkingFlow = MutableStateFlow(false)
  private val feedbackFlow = MutableStateFlow<String?>(null)
  private val oldSentCountFlow = MutableStateFlow(0)
  private val avisosPermitidosFlow = MutableStateFlow(false)

  private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 4)
  val events: SharedFlow<UiEvent> = _events.asSharedFlow()

  private var pendingDriveAction = PendingDriveAction.NONE

  private data class AuxUiState(
    val permissionGranted: Boolean,
    val showSensitive: Boolean,
    val isWorking: Boolean,
    val feedback: String?,
    val oldSentCount: Int,
  )

  private val auxStateFlow = combine(
    permissionGrantedFlow,
    showSensitiveFlow,
    isWorkingFlow,
    feedbackFlow,
    oldSentCountFlow,
  ) { granted, showSensitive, working, feedback, oldCount ->
    AuxUiState(
      permissionGranted = granted,
      showSensitive = showSensitive,
      isWorking = working,
      feedback = feedback,
      oldSentCount = oldCount,
    )
  }

  private data class Contagens(
    val pendentes: Int,
    val enviados: Int,
    val erros: Int,
    val decisoesPendentes: Int,
    val decisoesEnviadas: Int,
  )

  private val countsFlow = combine(
    container.dao.observarContagemPendentes(),
    container.dao.observarContagemEnviados(),
    container.dao.observarContagemErros(),
    container.database.decisoesDao().observarContagemPorStatus(EventoDecisaoEntity.STATUS_PENDENTE),
    container.database.decisoesDao().observarContagemPorStatus(EventoDecisaoEntity.STATUS_ENVIADO),
  ) { pendentes, enviados, erros, decisoesPendentes, decisoesEnviadas ->
    Contagens(pendentes, enviados, erros, decisoesPendentes, decisoesEnviadas)
  }

  val uiState: StateFlow<AppUiState> = combine(
    container.preferencesStore.snapshotFlow,
    countsFlow,
    container.dao.observarUltimos50(),
    auxStateFlow,
    avisosPermitidosFlow,
  ) { prefs: AppPrefsSnapshot, counts, records, aux, avisosPermitidos ->
    val status = when {
      !aux.permissionGranted -> ServiceStatusKind.PERMISSION_MISSING
      prefs.listenerConnected -> ServiceStatusKind.CONNECTED
      else -> ServiceStatusKind.PERMISSION_GRANTED_DISCONNECTED
    }

    AppUiState(
      permissionGranted = aux.permissionGranted,
      listenerConnected = prefs.listenerConnected,
      serviceStatus = status,
      lastConnectedAtMs = prefs.lastConnectedAtMs,
      lastDisconnectedAtMs = prefs.lastDisconnectedAtMs,
      lastCaptureAtMs = prefs.lastCaptureAtMs,
      pendingCount = counts.pendentes,
      sentCount = counts.enviados,
      errorCount = counts.erros,
      lastSyncSuccessAtMs = prefs.lastSyncSuccessAtMs,
      lastSyncError = prefs.lastSyncError,
      driveReconnectRequired = prefs.driveReconnectRequired,
      driveFolderId = prefs.driveFolderId,
      driveFolderName = prefs.driveFolderName,
      driveFolderError = prefs.driveFolderError,
      monitoredApps = prefs.monitoredApps,
      discardCounts = prefs.discardCounts,
      recentRecords = records,
      showSensitiveValues = aux.showSensitive,
      oldSentCountForCleanup = aux.oldSentCount,
      isWorking = aux.isWorking,
      feedbackMessage = aux.feedback,
      avisos = prefs.avisos,
      avisosPermitidos = avisosPermitidos,
      decisoesEnvio = DecisoesEnvioUiState(
        pendentes = counts.decisoesPendentes,
        enviadas = counts.decisoesEnviadas,
        ultimoEnvioMs = prefs.ultimoEnvioEventosMs,
        ultimoErro = prefs.ultimoErroEventos,
      ),
      canal = prefs.canal,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = AppUiState(),
  )

  private val lembretePermitidoFlow = MutableStateFlow(true)

  val lembreteState: StateFlow<LembreteUiState> = combine(
    container.lembreteAlmocoRepository.observar(),
    lembretePermitidoFlow,
  ) { lembrete, permitido ->
    LembreteUiState(lembrete, permitido)
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = LembreteUiState(),
  )

  /** Arquivo já validado, à espera da confirmação. */
  private var configPendente: ConfigMobileV1? = null
  private val importacaoFlow = MutableStateFlow(ConfigUiState())

  val configState: StateFlow<ConfigUiState> = combine(
    container.configRepository.observarEstado(),
    importacaoFlow,
  ) { atual, importacao ->
    importacao.copy(atual = atual)
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = ConfigUiState(),
  )

  /** Lê e valida o arquivo escolhido; só prepara o resumo, sem gravar. */
  fun prepararImportacaoConfig(uri: Uri) {
    if (importacaoFlow.value.ocupado) return
    configPendente = null
    importacaoFlow.value = ConfigUiState(ocupado = true)
    viewModelScope.launch {
      importacaoFlow.value = try {
        val previa = container.configImportador.preparar(uri)
        configPendente = previa.config
        ConfigUiState(resumo = previa.resumo)
      } catch (e: CancellationException) {
        throw e
      } catch (e: ConfigRecusadaException) {
        ConfigUiState(erro = e.message)
      } catch (e: Exception) {
        ConfigUiState(erro = "Não foi possível preparar a importação. Nada foi alterado.")
      }
    }
  }

  fun confirmarImportacaoConfig() {
    val config = configPendente ?: return
    configPendente = null
    importacaoFlow.value = ConfigUiState(ocupado = true)
    viewModelScope.launch {
      importacaoFlow.value = try {
        container.configRepository.importar(config)
        emitMessage("Configuração versão ${config.configVersao} importada.")
        ConfigUiState()
      } catch (e: CancellationException) {
        throw e
      } catch (e: ConfigRecusadaException) {
        ConfigUiState(erro = e.message)
      } catch (e: Exception) {
        ConfigUiState(erro = "Falha ao gravar. A configuração anterior foi mantida.")
      }
      reprogramarLembrete()
    }
  }

  fun cancelarImportacaoConfig() {
    configPendente = null
    importacaoFlow.value = ConfigUiState()
  }

  /** Retrato já validado, à espera da confirmação. */
  private var estadoPendente: EstadoMobileV1? = null
  private val importacaoEstadoFlow = MutableStateFlow(EstadoUiState())

  val estadoState: StateFlow<EstadoUiState> = combine(
    container.estadoRepository.observarMeta(),
    importacaoEstadoFlow,
    container.estadoRepository.observarDecisoesDesktop(),
  ) { atual, importacao, decisoes ->
    importacao.copy(atual = atual, decisoes = decisoes)
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = EstadoUiState(),
  )

  /** null sem retrato importado. */
  val saldosState: StateFlow<SaldosOficiais?> = container.estadoRepository.observarSaldos().stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = null,
  )

  /** Lê e valida o arquivo escolhido; só prepara o resumo, sem gravar. */
  fun prepararImportacaoEstado(uri: Uri) {
    if (importacaoEstadoFlow.value.ocupado) return
    estadoPendente = null
    importacaoEstadoFlow.value = EstadoUiState(ocupado = true)
    viewModelScope.launch {
      importacaoEstadoFlow.value = try {
        val previa = container.estadoImportador.preparar(uri)
        estadoPendente = previa.estado
        EstadoUiState(resumo = previa.resumo)
      } catch (e: CancellationException) {
        throw e
      } catch (e: EstadoRecusadoException) {
        EstadoUiState(erro = e.message)
      } catch (e: Exception) {
        EstadoUiState(erro = "Não foi possível preparar a importação. Nada foi alterado.")
      }
    }
  }

  fun confirmarImportacaoEstado() {
    val estado = estadoPendente ?: return
    estadoPendente = null
    importacaoEstadoFlow.value = EstadoUiState(ocupado = true)
    viewModelScope.launch {
      importacaoEstadoFlow.value = try {
        container.estadoRepository.importar(estado)
        emitMessage("Retrato versão ${estado.estadoVersao} importado.")
        EstadoUiState()
      } catch (e: CancellationException) {
        throw e
      } catch (e: EstadoRecusadoException) {
        EstadoUiState(erro = e.message)
      } catch (e: Exception) {
        EstadoUiState(erro = "Falha ao gravar. O retrato anterior foi mantido.")
      }
      try {
        // O gasto que está no aviso da barra pode já constar no retrato novo.
        container.avisosCategorizar.atualizar()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // O retrato já está resolvido; falhar em acertar o aviso não muda isso.
      }
    }
  }

  fun cancelarImportacaoEstado() {
    estadoPendente = null
    importacaoEstadoFlow.value = EstadoUiState()
  }

  /** Cria as caixas que faltam, ou só confere as que existem. O erro também fica no cartão. */
  fun criarCaixas() = operarCanal(sucesso = "Caixas prontas no Google Drive.") {
    container.canalAutomatico.garantirCaixas()
  }

  /** Importa de verdade o retrato com queda brusca que o usuário viu no cartão. */
  fun confirmarQuedaBrusca(queda: QuedaBruscaPendente) =
    operarCanal(sucesso = "Retrato versão ${queda.estadoVersao} importado.") {
      container.canalAutomatico.confirmarQuedaBrusca(queda)
    }

  private fun operarCanal(sucesso: String, operacao: suspend () -> ResultadoCanal) {
    if (isWorkingFlow.value) return
    isWorkingFlow.value = true
    viewModelScope.launch {
      try {
        when (val resultado = operacao()) {
          ResultadoCanal.Concluido -> emitMessage(sucesso)
          is ResultadoCanal.TentarDeNovo -> emitMessage(resultado.mensagem)
          is ResultadoCanal.Falha -> emitMessage(resultado.mensagem)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        emitMessage("Não foi possível concluir a operação do canal.")
      } finally {
        isWorkingFlow.value = false
      }
    }
  }

  fun setCanalLigado(ligado: Boolean) {
    viewModelScope.launch {
      val mudou = container.canalAutomatico.setLigado(ligado)
      when {
        !mudou -> emitMessage("Crie as caixas antes de ligar o automático.")
        ligado -> container.syncScheduler.agendarCanal()
        else -> container.syncScheduler.cancelarCanal()
      }
    }
  }

  fun updatePermissionState(granted: Boolean) {
    permissionGrantedFlow.value = granted
  }

  /** O usuário pode mudar isso fora do app; reler sempre que a tela voltar. */
  fun atualizarPermissaoAvisos() {
    avisosPermitidosFlow.value = container.avisosCategorizar.permitidos()
    lembretePermitidoFlow.value = container.avisoAlmoco.permitidos()
  }

  fun setAvisosLigado(ligado: Boolean) {
    viewModelScope.launch {
      container.preferencesStore.setAvisosLigado(ligado)
      container.avisosCategorizar.atualizar()
    }
  }

  fun setAvisosOcultarValores(ocultar: Boolean) {
    viewModelScope.launch {
      container.preferencesStore.setAvisosOcultarValores(ocultar)
      container.avisosCategorizar.atualizar()
      container.avisosLimite.aoMudarOcultarValores()
      container.avisoAlmoco.aoMudarOcultarValores()
    }
  }

  fun setLembreteLigado(ligado: Boolean) =
    editarLembrete { container.lembreteAlmocoRepository.setLigado(ligado) }

  fun setLembreteHorario(horario: LocalTime) =
    editarLembrete { container.lembreteAlmocoRepository.setHorario(horario) }

  fun alternarDiaLembrete(dia: DiaSemana) =
    editarLembrete { container.lembreteAlmocoRepository.alternarDia(dia) }

  /** Não muda o lembrete atual; só deixa a próxima importação trocá-lo. */
  fun liberarLembreteParaImportacao() {
    viewModelScope.launch { container.lembreteAlmocoRepository.liberarImportacao() }
  }

  private fun editarLembrete(acao: suspend () -> Unit) {
    viewModelScope.launch {
      acao()
      reprogramarLembrete()
    }
  }

  /** O lembrete já está gravado; se falhar aqui, abrir o app de novo agenda o próximo. */
  private suspend fun reprogramarLembrete() {
    try {
      container.avisoAlmoco.reprogramar()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // Nada a desfazer.
    }
  }

  fun toggleSensitiveVisibility() {
    showSensitiveFlow.value = !showSensitiveFlow.value
  }

  fun clearFeedback() {
    feedbackFlow.value = null
  }

  fun refreshOldSentCount() {
    viewModelScope.launch {
      oldSentCountFlow.value = runCatching {
        container.captureRepository.countOldSentForCleanup()
      }.getOrDefault(0)
    }
  }

  fun syncNow() {
    container.syncScheduler.enqueueSyncNow()
    emitMessage("Sincronização enfileirada.")
  }

  fun connectOrReconnectDrive() {
    startDriveInteractiveAction(PendingDriveAction.ENSURE_FOLDER)
  }

  fun createNewDriveFolder() {
    startDriveInteractiveAction(PendingDriveAction.CREATE_NEW_FOLDER)
  }

  fun testDriveConnection() {
    viewModelScope.launch {
      isWorkingFlow.value = true
      try {
        when (val result = container.syncEngine.testConnectionWithoutResidue()) {
          is SyncRunResult.Success -> emitMessage("Conexão com o Drive validada sem criar arquivos.")
          is SyncRunResult.NeedsReconnection -> {
            startDriveInteractiveAction(PendingDriveAction.TEST_CONNECTION)
          }
          is SyncRunResult.Retry -> emitMessage(result.message)
          is SyncRunResult.Failed -> emitMessage(result.message)
          SyncRunResult.AlreadyRunning -> emitMessage("Sincronização já em andamento.")
        }
      } finally {
        isWorkingFlow.value = false
      }
    }
  }

  private fun startDriveInteractiveAction(action: PendingDriveAction) {
    viewModelScope.launch {
      isWorkingFlow.value = true
      pendingDriveAction = action
      try {
        when (val auth = container.driveAuthManager.authorizeForUserAction()) {
          is InteractiveAuthResult.Token -> {
            completeDriveActionWithToken(auth.accessToken, action)
          }
          is InteractiveAuthResult.NeedsResolution -> {
            _events.emit(UiEvent.LaunchDriveAuthorization(auth.pendingIntent))
          }
          is InteractiveAuthResult.Error -> {
            pendingDriveAction = PendingDriveAction.NONE
            container.preferencesStore.setSyncError(auth.userMessage)
            emitMessage(auth.userMessage)
          }
        }
      } finally {
        isWorkingFlow.value = false
      }
    }
  }

  fun onDriveAuthorizationActivityResult(data: Intent?) {
    viewModelScope.launch {
      isWorkingFlow.value = true
      val action = pendingDriveAction
      pendingDriveAction = PendingDriveAction.NONE
      try {
        when (val result = container.driveAuthManager.parseIntentResult(data)) {
          is InteractiveAuthResult.Token -> {
            completeDriveActionWithToken(result.accessToken, action)
          }
          is InteractiveAuthResult.Error -> {
            container.preferencesStore.setSyncError(result.userMessage)
            emitMessage(result.userMessage)
          }
          is InteractiveAuthResult.NeedsResolution -> {
            emitMessage("Autorização não concluída.")
          }
        }
      } finally {
        isWorkingFlow.value = false
      }
    }
  }

  private suspend fun completeDriveActionWithToken(token: String, action: PendingDriveAction) {
    container.preferencesStore.setDriveReconnectRequired(false)
    val forceNew = action == PendingDriveAction.CREATE_NEW_FOLDER
    when (val folderRes = container.syncEngine.ensureFolder(token, forceCreateNew = forceNew)) {
      is com.example.sync.DriveApiResult.Success -> {
        container.preferencesStore.setSyncError(null)
        val msg = when (action) {
          PendingDriveAction.CREATE_NEW_FOLDER -> "Nova pasta criada no Google Drive."
          PendingDriveAction.TEST_CONNECTION -> "Conexão validada sem criar arquivos."
          else -> "Google Drive conectado e pasta verificada."
        }
        emitMessage(msg)
        if (action == PendingDriveAction.ENSURE_FOLDER) {
          container.syncScheduler.enqueueSyncNow()
        }
      }
      is com.example.sync.DriveApiResult.FolderMissingOrTrashed -> {
        container.preferencesStore.setSyncError(folderRes.userMessage)
        emitMessage(folderRes.userMessage)
      }
      is com.example.sync.DriveApiResult.Unauthorized401 -> {
        container.preferencesStore.setDriveReconnectRequired(true)
        emitMessage("Autorização expirada. Tente reconectar.")
      }
      is com.example.sync.DriveApiResult.RetryableError -> {
        container.preferencesStore.setSyncError(folderRes.userMessage)
        emitMessage(folderRes.userMessage)
      }
      is com.example.sync.DriveApiResult.PermanentError -> {
        container.preferencesStore.setSyncError(folderRes.userMessage)
        emitMessage(folderRes.userMessage)
      }
      com.example.sync.DriveApiResult.Conflict409 -> {
        emitMessage("Pasta verificada.")
      }
    }
  }

  fun toggleMonitoredApp(app: MonitoredApp, active: Boolean) {
    viewModelScope.launch {
      container.preferencesStore.upsertMonitoredApp(app.copy(ativo = active))
    }
  }

  fun upsertMonitoredApp(pacote: String, banco: String) {
    val pkg = pacote.trim()
    val slug = banco.trim().lowercase()
    if (pkg.isEmpty() || slug.isEmpty()) return
    viewModelScope.launch {
      container.preferencesStore.upsertMonitoredApp(
        MonitoredApp(pacote = pkg, banco = slug, ativo = true)
      )
      emitMessage("App monitorado salvo.")
    }
  }

  fun removeMonitoredApp(pacote: String) {
    viewModelScope.launch {
      container.preferencesStore.removeMonitoredApp(pacote)
      emitMessage("App removido da lista.")
    }
  }

  fun executeManualCleanup() {
    viewModelScope.launch {
      isWorkingFlow.value = true
      try {
        val removidos = container.captureRepository.cleanupOldSent()
        oldSentCountFlow.value = container.captureRepository.countOldSentForCleanup()
        emitMessage("$removidos registro(s) enviado(s) com mais de 90 dias foram removidos.")
      } finally {
        isWorkingFlow.value = false
      }
    }
  }

  private fun emitMessage(message: String) {
    feedbackFlow.value = message
    _events.tryEmit(UiEvent.ToastMessage(message))
  }

  class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(AppViewModel::class.java)) {
        return AppViewModel(container) as T
      }
      throw IllegalArgumentException("ViewModel desconhecido: ${modelClass.name}")
    }
  }
}
