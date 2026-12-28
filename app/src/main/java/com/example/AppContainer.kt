package com.example

import android.content.Context
import com.example.avisos.AlertasLimiteWorker
import com.example.avisos.AvisoAlmoco
import com.example.avisos.AvisosCategorizar
import com.example.avisos.AvisosLimite
import com.example.avisos.LembreteAlmocoWorker
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.CaptureRepository
import com.example.data.ConfigImportador
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoImportador
import com.example.data.EstadoRepository
import com.example.data.FinanceiroDao
import com.example.data.LembreteAlmocoRepository
import com.example.data.LimitesRepository
import com.example.sync.CanalAutomatico
import com.example.sync.DriveApiClient
import com.example.sync.DriveAuthManager
import com.example.sync.EventosSyncEngine
import com.example.sync.SyncEngine
import com.example.sync.SyncScheduler

/**
 * Injeção de dependências manual (sem Hilt/Dagger).
 */
class AppContainer(context: Context) {
  private val appContext = context.applicationContext

  val database: AppDatabase = AppDatabase.criar(appContext)
  val dao: FinanceiroDao = database.financeiroDao()
  val preferencesStore: AppPreferencesStore = AppPreferencesStore(appContext)
  val syncScheduler: SyncScheduler = SyncScheduler(appContext)
  val driveAuthManager: DriveAuthManager = DriveAuthManager(appContext)
  val driveApiClient: DriveApiClient = DriveApiClient()

  val decisoesRepository: DecisoesRepository = DecisoesRepository(
    dao = database.decisoesDao(),
    prefs = preferencesStore,
    aoGravarEvento = { syncScheduler.enqueueAfterDecision() },
  )

  val configRepository: ConfigRepository = ConfigRepository(
    dao = database.configDao(),
    decisoesDao = database.decisoesDao(),
    decisoesRepository = decisoesRepository,
  )

  val configImportador: ConfigImportador = ConfigImportador(
    contentResolver = appContext.contentResolver,
    repository = configRepository,
  )

  val estadoRepository: EstadoRepository = EstadoRepository(dao = database.estadoDao())

  val estadoImportador: EstadoImportador = EstadoImportador(
    contentResolver = appContext.contentResolver,
    repository = estadoRepository,
  )

  val limitesRepository: LimitesRepository = LimitesRepository(dao = database.limitesDao())

  val avisosLimite: AvisosLimite = AvisosLimite(
    context = appContext,
    dao = dao,
    alertasDao = database.alertasLimiteDao(),
    decisoesRepository = decisoesRepository,
    configRepository = configRepository,
    estadoRepository = estadoRepository,
    limitesRepository = limitesRepository,
    prefs = preferencesStore,
    agendarEntrega = { atrasoMs -> AlertasLimiteWorker.agendar(appContext, atrasoMs) },
  )

  val lembreteAlmocoRepository: LembreteAlmocoRepository =
    LembreteAlmocoRepository(dao = database.lembreteAlmocoDao())

  val avisoAlmoco: AvisoAlmoco = AvisoAlmoco(
    context = appContext,
    dao = dao,
    lembreteRepository = lembreteAlmocoRepository,
    decisoesRepository = decisoesRepository,
    configRepository = configRepository,
    estadoRepository = estadoRepository,
    limitesRepository = limitesRepository,
    prefs = preferencesStore,
    agenda = LembreteAlmocoWorker.agenda(appContext),
  )

  val avisosCategorizar:AvisosCategorizar = AvisosCategorizar(
    context = appContext,
    dao = dao,
    decisoesRepository = decisoesRepository,
    configRepository = configRepository,
    estadoRepository = estadoRepository,
    prefs = preferencesStore,
    aoConfirmar = avisosLimite::aoDecidir,
  )

  val captureRepository: CaptureRepository = CaptureRepository(
    dao = dao,
    prefs = preferencesStore,
    onRecordSaved = { syncScheduler.enqueueAfterCapture() },
    avisarCaptura = avisosCategorizar::aoCapturar,
  )

  val syncEngine: SyncEngine = SyncEngine(
    dao = dao,
    prefs = preferencesStore,
    tokenProvider = driveAuthManager,
    driveApi = driveApiClient,
  )

  val eventosSyncEngine: EventosSyncEngine = EventosSyncEngine(
    dao = database.decisoesDao(),
    prefs = preferencesStore,
    tokenProvider = driveAuthManager,
    driveApi = driveApiClient,
    garantirPasta = { token -> syncEngine.ensureFolder(token) },
  )

  /** Depois de importar, faz o mesmo que a importação manual em AppViewModel. */
  val canalAutomatico: CanalAutomatico = CanalAutomatico(
    prefs = preferencesStore,
    tokenProvider = driveAuthManager,
    driveApi = driveApiClient,
    garantirPasta = { token -> syncEngine.ensureFolder(token) },
    configRepository = configRepository,
    estadoRepository = estadoRepository,
    aoImportarConfig = { avisoAlmoco.reprogramar() },
    aoImportarEstado = { avisosCategorizar.atualizar() },
  )
}
