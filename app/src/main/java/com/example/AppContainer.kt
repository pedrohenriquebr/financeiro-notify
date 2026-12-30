package com.example

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.example.avisos.AlertasLimiteWorker
import com.example.avisos.AvisoAlmoco
import com.example.avisos.AvisosCategorizar
import com.example.avisos.AvisosLimite
import com.example.avisos.LembreteAlmocoWorker
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.ArmazemChaveAndroid
import com.example.data.CaptureRepository
import com.example.data.ConfigImportador
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.DividasRepository
import com.example.data.EstadoImportador
import com.example.data.EstadoRepository
import com.example.data.FinanceiroDao
import com.example.data.LembreteAlmocoRepository
import com.example.data.LimitesRepository
import com.example.data.PainelRepository
import com.example.domain.ConteudoCifrado
import com.example.itau.pdf.PdfBoxTextExtractor
import com.example.itau.pdf.PdfTextExtractor
import com.example.sync.CifraDoCanal
import com.example.sync.CanalAutomatico
import com.example.sync.DecisaoOutbox
import com.example.sync.DriveApiClient
import com.example.sync.DriveAuthManager
import com.example.sync.EnvioExtrato
import com.example.sync.EventosSyncEngine
import com.example.sync.SyncEngine
import com.example.sync.SyncScheduler
import com.example.trava.TravaPin
import com.example.trava.TravaPinStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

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

  /** Só a tela usa; receivers e workers não passam pela trava. */
  val trava: TravaPin by lazy {
    TravaPin(
      store = TravaPinStore(appContext),
      escopo = CoroutineScope(SupervisorJob() + Dispatchers.Default),
      agoraMs = SystemClock::elapsedRealtime,
      boot = { Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0) },
    )
  }

  val decisoesRepository: DecisoesRepository = DecisoesRepository(
    dao = database.decisoesDao(),
    prefs = preferencesStore,
    aoGravarEvento = { syncScheduler.enqueueAfterDecision() },
  )

  val configRepository: ConfigRepository = ConfigRepository(
    dao = database.configDao(),
    decisoesDao = database.decisoesDao(),
    decisoesRepository = decisoesRepository,
    // Só é chamada depois que o container está montado.
    aoImportar = { aposImportar() },
  )

  val cifraDoCanal: CifraDoCanal = CifraDoCanal(
    prefs = preferencesStore,
    armazem = ArmazemChaveAndroid(),
    tokenProvider = driveAuthManager,
    driveApi = driveApiClient,
    // Só é chamada depois que o container está montado.
    garantirPasta = { token -> syncEngine.ensureFolder(token) },
  )

  val configImportador: ConfigImportador = ConfigImportador(
    contentResolver = appContext.contentResolver,
    repository = configRepository,
    abridor = cifraDoCanal,
    aoLerConfig = cifraDoCanal::registrarDesktop,
  )

  /** Cache do bloco painel do desktop; nenhuma tela o usa ainda. */
  val painelRepository: PainelRepository = PainelRepository(preferencesStore)

  val estadoRepository: EstadoRepository = EstadoRepository(
    dao = database.estadoDao(),
    aoImportar = { aposImportar() },
    guardarPainel = painelRepository::aoImportar,
  )

  val estadoImportador: EstadoImportador = EstadoImportador(
    contentResolver = appContext.contentResolver,
    repository = estadoRepository,
    abridor = cifraDoCanal,
  )

  val limitesRepository: LimitesRepository = LimitesRepository(dao = database.limitesDao())

  val dividasRepository: DividasRepository = DividasRepository(
    dao = database.periodosLimiteDao(),
    financeiroDao = dao,
    decisoesRepository = decisoesRepository,
    configRepository = configRepository,
    estadoRepository = estadoRepository,
    limitesRepository = limitesRepository,
  )

  private suspend fun aposImportar() {
    // A dívida não depende de aviso permitido, e a falha dela não impede o alerta.
    try {
      dividasRepository.atualizar()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // Fica para a próxima abertura do app.
    }
    avisosLimite.reavaliar()
  }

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
    cifrador = { cifraDoCanal.cifrador(ConteudoCifrado.EVENTOS) },
    outboxPainel = DecisaoOutbox(preferencesStore, painelRepository::decisoesAceitas),
  )

  val envioExtrato: EnvioExtrato = EnvioExtrato(
    prefs = preferencesStore,
    tokenProvider = driveAuthManager,
    driveApi = driveApiClient,
    garantirPasta = { token -> syncEngine.ensureFolder(token) },
    cifrador = { cifraDoCanal.cifrador(ConteudoCifrado.EXTRATO) },
  )

  val pdfTextExtractor: PdfTextExtractor by lazy { PdfBoxTextExtractor(appContext) }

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
    abridor = cifraDoCanal,
    aoLerConfig = cifraDoCanal::registrarDesktop,
  )
}
