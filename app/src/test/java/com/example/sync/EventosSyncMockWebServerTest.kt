package com.example.sync

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.DecisoesDao
import com.example.data.DecisoesRepository
import com.example.data.EventoDecisaoEntity
import com.example.data.FinanceiroDao
import com.example.data.NotificationRecordEntity
import com.example.data.SyncBatchEntity
import com.example.domain.NaturezaMovimento
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Envio dos eventos de decisão com MockWebServer e Room em memória (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EventosSyncMockWebServerTest {

  private lateinit var server: MockWebServer
  private lateinit var db: AppDatabase
  private lateinit var dao: FinanceiroDao
  private lateinit var decisoesDao: DecisoesDao
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var prefs: AppPreferencesStore
  private lateinit var driveApi: DriveApiClient
  private lateinit var tokens: FakeTokenProvider
  private lateinit var syncEngine: SyncEngine

  private class FakeTokenProvider : DriveTokenProvider {
    var resultado: SilentTokenResult = SilentTokenResult.Token("token-ficticio")
    var renovacoes = 0

    override suspend fun getAccessTokenSilently(): SilentTokenResult = resultado

    override fun invalidateCachedToken() {
      renovacoes++
    }
  }

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()

    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    dao = db.financeiroDao()
    decisoesDao = db.decisoesDao()

    tempDir = Files.createTempDirectory("financeiro_eventos_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val ds = PreferenceDataStoreFactory.create(
      scope = prefsScope,
      produceFile = { File(tempDir, "eventos_prefs.preferences_pb") },
    )
    prefs = AppPreferencesStore(ds)

    driveApi = DriveApiClient(
      baseUrl = server.url("/").toString().trimEnd('/'),
      httpClient = OkHttpClient(),
    )
    tokens = FakeTokenProvider()
    syncEngine = SyncEngine(dao = dao, prefs = prefs, tokenProvider = tokens, driveApi = driveApi)
  }

  @After
  fun tearDown() {
    server.shutdown()
    db.close()
    prefsScope.cancel()
    // Espera o DataStore terminar a escrita em andamento antes de apagar a
    // pasta: apagar no meio vazava excecao assincrona para o teste seguinte
    // (flake conhecido que derrubou a release 1.11.0 nos testes unitarios).
    runBlocking { prefsScope.coroutineContext[Job]?.join() }
    tempDir.deleteRecursively()
  }

  @Test
  fun `decisao do painel sobe num arquivo proprio e sai da fila uma vez`() = runTest {
    usarPastaSalva()
    val outbox = DecisaoOutbox(prefs, { setOf("alerta") })
    outbox.enfileirar("alerta", "a1", "acao-ficticia", id = "d1")
    responderPasta()
    responderIdReservado("file-p")
    responderUpload("file-p")
    val motor = EventosSyncEngine(
      dao = decisoesDao,
      prefs = prefs,
      tokenProvider = tokens,
      driveApi = driveApi,
      garantirPasta = { syncEngine.ensureFolder(it) },
      outboxPainel = outbox,
    )

    val primeiro = motor.enviarPendentes()
    val segundo = motor.enviarPendentes()

    assertEquals(SyncRunResult.Success(batchesSent = 1, recordsSent = 1), primeiro)
    assertEquals(SyncRunResult.Success(batchesSent = 0, recordsSent = 0), segundo)
    assertTrue(outbox.pendentes().isEmpty())
    assertTrue(corpoDoUpload(requisicoes().last()).contains("\"decisoesPainel\""))
  }

  @Test
  fun `marca enviado so depois do upload e respeita a ordem por sequencia`() = runTest {
    usarPastaSalva()
    listOf(3L, 1L, 2L).forEach { decisoesDao.inserirEvento(evento(it)) }
    responderPasta()
    responderIdReservado("file-1")
    responderUpload("file-1")

    val resultado = engine().enviarPendentes()

    assertEquals(SyncRunResult.Success(batchesSent = 1, recordsSent = 3), resultado)
    assertTrue(eventosSalvos().all { it.statusEnvio == EventoDecisaoEntity.STATUS_ENVIADO })
    assertTrue(eventosSalvos().all { it.enviadoEmMs == AGORA })
    assertEquals(0, decisoesDao.observarContagemPorStatus(EventoDecisaoEntity.STATUS_PENDENTE).first())
    assertEquals(3, decisoesDao.observarContagemPorStatus(EventoDecisaoEntity.STATUS_ENVIADO).first())
    assertEquals(AGORA, prefs.snapshotFlow.first().ultimoEnvioEventosMs)
    assertNull("Não altera o status dos lotes", prefs.snapshotFlow.first().lastSyncSuccessAtMs)

    val corpo = corpoDoUpload(requisicoes().last())
    val arquivo = arquivoEnviado(corpo)
    assertEquals(listOf(1L, 2L, 3L), arquivo.eventos.map { it.sequencia })
    assertTrue(corpo.contains("\"name\":\"eventos-decisao-v1-${arquivo.arquivoId}.json\""))
    assertFalse(corpo.contains("notificacoes-v1-"))
  }

  @Test
  fun `divide os pendentes em arquivos com limite de eventos`() = runTest {
    usarPastaSalva()
    val total = EventosSyncEngine.MAX_EVENTOS_POR_ARQUIVO + 1
    (1L..total).forEach { decisoesDao.inserirEvento(evento(it)) }
    responderPasta()
    responderIdReservado("file-1")
    responderUpload("file-1")
    responderIdReservado("file-2")
    responderUpload("file-2")

    val resultado = engine().enviarPendentes()

    assertEquals(SyncRunResult.Success(batchesSent = 2, recordsSent = total), resultado)
    val enviados = requisicoes().filter { it.ehUpload() }.map { arquivoEnviado(corpoDoUpload(it)) }
    assertEquals(listOf(total - 1, 1), enviados.map { it.eventos.size })
    assertEquals(total.toLong(), enviados.last().eventos.single().sequencia)
  }

  @Test
  fun `app morto entre o upload e a marcacao reenvia o mesmo arquivo mesmo com evento novo`() = runTest {
    usarPastaSalva()
    decisoesDao.inserirEvento(evento(1L))
    decisoesDao.inserirEvento(evento(2L))
    responderPasta()
    responderIdReservado("file-1")
    responderUpload("file-1")

    // O relógio só é lido depois da confirmação do upload: falhar nele simula a morte do app.
    val interrompido = runCatching {
      engine(relogio = { throw IllegalStateException("app encerrado") }).enviarPendentes()
    }

    assertTrue(interrompido.isFailure)
    assertTrue(eventosSalvos().all { it.statusEnvio == EventoDecisaoEntity.STATUS_PENDENTE })
    val primeiroUpload = corpoDoUpload(requisicoes().last())

    decisoesDao.inserirEvento(evento(3L))
    responderPasta()
    server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":{"code":409}}"""))
    server.enqueue(MockResponse().setBody("""{"id":"file-1","trashed":false}"""))
    responderIdReservado("file-2")
    responderUpload("file-2")

    val resultado = engine().enviarPendentes()

    assertEquals(SyncRunResult.Success(batchesSent = 2, recordsSent = 3), resultado)
    val uploads = requisicoes().filter { it.ehUpload() }.map { corpoDoUpload(it) }
    assertEquals(2, uploads.size)
    assertEquals(jsonEnviado(primeiroUpload), jsonEnviado(uploads[0]))
    assertTrue(uploads[0].contains("\"id\":\"file-1\""))
    assertEquals(listOf(3L), arquivoEnviado(uploads[1]).eventos.map { it.sequencia })
    assertTrue(eventosSalvos().all { it.statusEnvio == EventoDecisaoEntity.STATUS_ENVIADO })
  }

  @Test
  fun `conflito sem arquivo no Drive mantem pendente e repete o conteudo com outro id`() = runTest {
    usarPastaSalva()
    decisoesDao.inserirEvento(evento(1L))
    responderPasta()
    responderIdReservado("file-1")
    server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":{"code":409}}"""))
    server.enqueue(MockResponse().setBody("""{"id":"file-1","trashed":true}"""))

    assertTrue(engine().enviarPendentes() is SyncRunResult.Retry)
    assertEquals(EventoDecisaoEntity.STATUS_PENDENTE, eventosSalvos().single().statusEnvio)
    val primeiroUpload = corpoDoUpload(requisicoes().single { it.ehUpload() })

    responderPasta()
    responderIdReservado("file-2")
    responderUpload("file-2")

    assertEquals(SyncRunResult.Success(1, 1), engine().enviarPendentes())
    val segundoUpload = corpoDoUpload(requisicoes().single { it.ehUpload() })
    assertEquals(jsonEnviado(primeiroUpload), jsonEnviado(segundoUpload))
    assertTrue(segundoUpload.contains("\"id\":\"file-2\""))
  }

  @Test
  fun `falha nos eventos mantem pendente com erro visivel e nao afeta o lote`() = runTest {
    usarPastaSalva()
    dao.inserirRegistro(registro())
    decisoesDao.inserirEvento(evento(1L))
    responderPasta()
    responderIdReservado("file-eventos")
    server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":{"code":500}}"""))

    assertTrue(engine().enviarPendentes() is SyncRunResult.Retry)

    val salvo = eventosSalvos().single()
    assertEquals(EventoDecisaoEntity.STATUS_PENDENTE, salvo.statusEnvio)
    assertNull(salvo.enviadoEmMs)
    assertNotNull(prefs.snapshotFlow.first().ultimoErroEventos)
    assertNull(prefs.snapshotFlow.first().lastSyncError)

    responderPasta()
    responderIdReservado("file-lote")
    responderUpload("file-lote")

    assertEquals(SyncRunResult.Success(1, 1), syncEngine.syncPending())
    assertNotNull("O sucesso do lote não esconde o erro", prefs.snapshotFlow.first().ultimoErroEventos)
  }

  @Test
  fun `falha no lote de captura nao impede o envio dos eventos`() = runTest {
    usarPastaSalva()
    dao.inserirRegistro(registro())
    decisoesDao.inserirEvento(evento(1L))
    responderPasta()
    responderIdReservado("file-lote")
    server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":{"code":500}}"""))

    assertTrue(syncEngine.syncPending() is SyncRunResult.Retry)

    responderPasta()
    responderIdReservado("file-eventos")
    responderUpload("file-eventos")

    assertEquals(SyncRunResult.Success(1, 1), engine().enviarPendentes())
    assertEquals(SyncBatchEntity.STATUS_PENDENTE, dao.listarLotesPendentes().single().status)
    assertNotNull("O sucesso dos eventos não esconde o erro", prefs.snapshotFlow.first().lastSyncError)
  }

  @Test
  fun `401 persistente renova uma vez, pede reconexao e preserva os eventos`() = runTest {
    usarPastaSalva()
    decisoesDao.inserirEvento(evento(1L))
    server.enqueue(MockResponse().setResponseCode(401))
    server.enqueue(MockResponse().setResponseCode(401))

    assertTrue(engine().enviarPendentes() is SyncRunResult.NeedsReconnection)

    assertEquals(1, tokens.renovacoes)
    assertTrue(prefs.snapshotFlow.first().driveReconnectRequired)
    assertEquals(EventoDecisaoEntity.STATUS_PENDENTE, eventosSalvos().single().statusEnvio)
  }

  @Test
  fun `sem pendentes nao faz requisicao`() = runTest {
    assertEquals(SyncRunResult.Success(0, 0), engine().enviarPendentes())
    assertEquals(0, server.requestCount)
  }

  @Test
  fun `cada decisao gravada agenda o envio e falha no agendamento nao perde a decisao`() = runTest {
    var agendamentos = 0
    val repository = DecisoesRepository(
      dao = decisoesDao,
      prefs = prefs,
      aoGravarEvento = {
        agendamentos++
        throw IllegalStateException("WorkManager indisponível")
      },
    )
    val registro = registro()

    repository.registrarIgnorado(registro)
    repository.registrarDesfeito(registro)
    repository.registrarClassificacao(registro, NaturezaMovimento.GASTO)
    assertEquals(3, agendamentos)

    // Grupo já decidido: nada é gravado, então nada é agendado.
    assertNull(
      repository.registrarClassificacaoSeSemDecisao(registro, NaturezaMovimento.GASTO, null, null, null)
    )
    assertEquals(3, agendamentos)

    repository.registrarDesfeito(registro)
    assertNotNull(
      repository.registrarClassificacaoSeSemDecisao(registro, NaturezaMovimento.GASTO, null, null, null)
    )
    assertEquals(5, agendamentos)
    assertEquals(5, eventosSalvos().size)
  }

  private fun engine(relogio: () -> Long = { AGORA }) = EventosSyncEngine(
    dao = decisoesDao,
    prefs = prefs,
    tokenProvider = tokens,
    driveApi = driveApi,
    garantirPasta = { syncEngine.ensureFolder(it) },
    nowProvider = relogio,
  )

  private suspend fun eventosSalvos() = decisoesDao.observarEventos().first()

  private suspend fun usarPastaSalva() = prefs.setDriveFolder("folder-ficticia", "Pasta Ficticia")

  private fun responderPasta() = server.enqueue(
    MockResponse().setBody("""{"id":"folder-ficticia","name":"Pasta Ficticia","trashed":false}""")
  )

  private fun responderIdReservado(id: String) =
    server.enqueue(MockResponse().setBody("""{"ids":["$id"]}"""))

  private fun responderUpload(id: String) =
    server.enqueue(MockResponse().setBody("""{"id":"$id","name":"ok.json"}"""))

  private var requisicoesLidas = 0

  /** Requisições recebidas desde a última chamada. */
  private fun requisicoes(): List<RecordedRequest> {
    val novas = List(server.requestCount - requisicoesLidas) { server.takeRequest() }
    requisicoesLidas = server.requestCount
    return novas
  }

  private fun RecordedRequest.ehUpload() = path!!.startsWith("/upload/")

  private fun corpoDoUpload(requisicao: RecordedRequest): String {
    assertTrue(requisicao.ehUpload())
    return requisicao.body.readUtf8()
  }

  /** Só o JSON do arquivo, sem os metadados nem o separador aleatório do multipart. */
  private fun jsonEnviado(corpo: String): String =
    corpo.substring(corpo.indexOf("{\"schemaVersion\""), corpo.lastIndexOf('}') + 1)

  private fun arquivoEnviado(corpo: String): ArquivoEventosV1 =
    Json.decodeFromString(jsonEnviado(corpo))

  private fun evento(sequencia: Long) = EventoDecisaoEntity(
    eventoId = "evento-ficticio-$sequencia",
    dispositivoId = "dispositivo-ficticio",
    sequencia = sequencia,
    criadoEmMs = 1_894_712_700_000L + sequencia,
    tipo = "ignorado",
    registroId = "registro-ficticio-$sequencia",
    chaveNotificacao = "chave-ficticia-$sequencia",
    grupoId = "grupo-ficticio-$sequencia",
    natureza = null,
    categoriaId = null,
    categoriaNome = null,
    configVersao = null,
    nota = null,
  )

  private fun registro() = NotificationRecordEntity(
    id = "id-ficticio",
    conteudoHash = "hash-ficticio",
    chaveNotificacao = "chave-ficticia",
    banco = "inter",
    pacote = "br.com.intermedium",
    quandoMs = 1_894_712_700_000L,
    dataHora = "2030-01-15T10:05:00.000-03:00",
    valorCentavos = 12_345L,
    moeda = "BRL",
    sinal = -1,
    tipo = "compra",
    situacao = "efetivada",
    estabelecimento = "LOJA FICTICIA",
    titulo = "Compra aprovada",
    texto = "Compra de R$ 123,45 em LOJA FICTICIA",
    revisar = false,
    motivosRevisaoJson = "[]",
    criadoEmMs = 1_894_712_700_500L,
    loteId = null,
  )

  private companion object {
    const val AGORA = 1_894_712_800_000L
  }
}
