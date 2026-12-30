package com.example.sync

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.FinanceiroDao
import com.example.data.NotificationRecordEntity
import com.example.data.SyncBatchEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/**
 * Testes de sincronização idempotente com MockWebServer e Room em memória (dados FICTICIOS).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DriveSyncMockWebServerTest {

  private lateinit var server: MockWebServer
  private lateinit var db: AppDatabase
  private lateinit var dao: FinanceiroDao
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var prefs: AppPreferencesStore
  private lateinit var driveApi: DriveApiClient

  private class FakeTokenProvider(
    private val sequence: List<SilentTokenResult>,
  ) : DriveTokenProvider {
    private val index = AtomicInteger(0)
    var invalidateCount: Int = 0
      private set

    override suspend fun getAccessTokenSilently(): SilentTokenResult {
      val idx = index.getAndIncrement().coerceAtMost(sequence.lastIndex)
      return sequence[idx]
    }

    override fun invalidateCachedToken() {
      invalidateCount++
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

    tempDir = Files.createTempDirectory("financeiro_sync_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val ds = PreferenceDataStoreFactory.create(
      scope = prefsScope,
      produceFile = { File(tempDir, "test_prefs.preferences_pb") },
    )
    prefs = AppPreferencesStore(ds)

    val baseUrl = server.url("/").toString().trimEnd('/')
    driveApi = DriveApiClient(baseUrl = baseUrl, httpClient = OkHttpClient())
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

  private fun criarRegistroFicticio(id: String = "id-ficticio-1"): NotificationRecordEntity {
    return NotificationRecordEntity(
      id = id,
      conteudoHash = "hash-ficticio-$id",
      chaveNotificacao = "chave-ficticia-$id",
      banco = "inter",
      pacote = "br.com.intermedium",
      quandoMs = 1894701872123L,
      dataHora = "2030-01-15T10:04:32.123-03:00",
      valorCentavos = 12345L,
      moeda = "BRL",
      sinal = -1,
      tipo = "compra",
      situacao = "efetivada",
      estabelecimento = "LOJA FICTICIA",
      titulo = "Compra aprovada",
      texto = "Compra de R$ 123,45 em LOJA FICTICIA",
      revisar = false,
      motivosRevisaoJson = "[]",
      criadoEmMs = 1894701872500L,
      loteId = null,
    )
  }

  @Test
  fun `upload com sucesso gera id cria pasta e marca lote enviado`() = runTest {
    dao.inserirRegistro(criarRegistroFicticio())
    val tokens = FakeTokenProvider(listOf(SilentTokenResult.Token("token-ficticio")))
    val engine = SyncEngine(
      dao = dao,
      prefs = prefs,
      tokenProvider = tokens,
      driveApi = driveApi,
      nowProvider = { 1894701900000L },
      uuidProvider = { "00000000-0000-4000-8000-000000000001" },
    )

    // 1. findAppFolder -> vazia
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[]}"""))
    // 2. createAppFolder
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"folder-ficticia","name":"Financeiro Notificações"}"""))
    // 3. generateIds
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ids":["file-ficticio-1"]}"""))
    // 4. upload multipart
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"file-ficticio-1","name":"ok.json"}"""))

    val result = engine.syncPending()
    assertEquals(SyncRunResult.Success(batchesSent = 1, recordsSent = 1), result)

    val batch = dao.buscarLotePorId("00000000-0000-4000-8000-000000000001")
    assertNotNull(batch)
    assertEquals(SyncBatchEntity.STATUS_ENVIADO, batch!!.status)
    assertEquals("file-ficticio-1", batch.driveFileId)
    assertTrue(batch.payloadJson.contains("\"schemaVersion\":1"))
    assertEquals("folder-ficticia", prefs.getDriveFolderId())
  }

  @Test
  fun `retomada apos app encerrado antes da confirmacao reenvia mesmo id e conteudo e resolve 409`() = runTest {
    val loteId = "00000000-0000-4000-8000-000000000002"
    val reg = criarRegistroFicticio("id-ficticio-crash")
    dao.inserirRegistro(reg)
    val lotePendente = SyncBatchEntity(
      loteId = loteId,
      driveFileId = "file-reservado-99",
      nomeArquivo = "notificacoes-v1-20300115T130500Z-$loteId.json",
      geradoEm = "2030-01-15T13:05:00Z",
      geradoEmMs = 1894701900000L,
      status = SyncBatchEntity.STATUS_PENDENTE,
      tentativas = 1,
      ultimoErro = null,
      enviadoEmMs = null,
      payloadJson = """{"schemaVersion":1,"loteId":"$loteId","geradoEm":"2030-01-15T13:05:00Z","registros":[]}""",
    )
    dao.criarLoteEAssociarRegistros(lotePendente, listOf(reg.id))
    prefs.setDriveFolder("folder-ficticia", "Financeiro Notificações")

    val tokens = FakeTokenProvider(listOf(SilentTokenResult.Token("token-ficticio")))
    val engine = SyncEngine(dao = dao, prefs = prefs, tokenProvider = tokens, driveApi = driveApi)

    // 1. verifyFolderAccessible
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"folder-ficticia","name":"Financeiro Notificações","trashed":false}"""))
    // 2. upload retorna 409 porque já havia subido antes de o app morrer
    server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":{"code":409}}"""))
    // 3. files.get confirma que file-reservado-99 existe
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"file-reservado-99","trashed":false}"""))

    val result = engine.syncPending()
    assertEquals(SyncRunResult.Success(batchesSent = 1, recordsSent = 1), result)

    val updated = dao.buscarLotePorId(loteId)
    assertEquals(SyncBatchEntity.STATUS_ENVIADO, updated!!.status)

    // Verifica que não chamou generateIds — reutilizou o mesmo ID reservado!
    val req1 = server.takeRequest()
    val req2 = server.takeRequest()
    val req3 = server.takeRequest()
    assertTrue(req1.path!!.contains("/drive/v3/files/folder-ficticia"))
    assertTrue(req2.path!!.contains("/upload/drive/v3/files"))
    assertTrue(req2.body.readUtf8().contains("file-reservado-99"))
    assertTrue(req3.path!!.contains("/drive/v3/files/file-reservado-99"))
  }

  @Test
  fun `erro 401 invalida token renova uma vez e se persistir exige reconexao preservando fila`() = runTest {
    dao.inserirRegistro(criarRegistroFicticio("id-ficticio-401"))
    prefs.setDriveFolder("folder-ficticia", "Financeiro Notificações")

    val tokens = FakeTokenProvider(
      listOf(
        SilentTokenResult.Token("token-expirado"),
        SilentTokenResult.Token("token-ainda-invalido"),
      )
    )
    val engine = SyncEngine(dao = dao, prefs = prefs, tokenProvider = tokens, driveApi = driveApi)

    server.enqueue(MockResponse().setResponseCode(401))
    server.enqueue(MockResponse().setResponseCode(401))

    val result = engine.syncPending()
    assertTrue(result is SyncRunResult.NeedsReconnection)
    assertEquals(1, tokens.invalidateCount)
    assertEquals(1, dao.buscarRegistrosSemLote(10).size)
  }

  @Test
  fun `erro 429 retorna retry e preserva lote pendente`() = runTest {
    dao.inserirRegistro(criarRegistroFicticio("id-ficticio-429"))
    prefs.setDriveFolder("folder-ficticia", "Financeiro Notificações")
    val tokens = FakeTokenProvider(listOf(SilentTokenResult.Token("token-ficticio")))
    val engine = SyncEngine(
      dao = dao,
      prefs = prefs,
      tokenProvider = tokens,
      driveApi = driveApi,
      uuidProvider = { "00000000-0000-4000-8000-000000000429" },
    )

    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"folder-ficticia","name":"Financeiro Notificações","trashed":false}"""))
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ids":["file-429"]}"""))
    server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"code":429}}"""))

    val result = engine.syncPending()
    assertTrue(result is SyncRunResult.Retry)
    assertEquals(SyncBatchEntity.STATUS_PENDENTE, dao.buscarLotePorId("00000000-0000-4000-8000-000000000429")!!.status)
  }

  @Test
  fun `erro 500 retorna retry e preserva lote pendente`() = runTest {
    dao.inserirRegistro(criarRegistroFicticio("id-ficticio-500"))
    prefs.setDriveFolder("folder-ficticia", "Financeiro Notificações")
    val tokens = FakeTokenProvider(listOf(SilentTokenResult.Token("token-ficticio")))
    val engine = SyncEngine(
      dao = dao,
      prefs = prefs,
      tokenProvider = tokens,
      driveApi = driveApi,
      uuidProvider = { "00000000-0000-4000-8000-000000000500" },
    )

    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"folder-ficticia","name":"Financeiro Notificações","trashed":false}"""))
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ids":["file-500"]}"""))
    server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":{"code":500}}"""))

    val result = engine.syncPending()
    assertTrue(result is SyncRunResult.Retry)
    assertEquals(SyncBatchEntity.STATUS_PENDENTE, dao.buscarLotePorId("00000000-0000-4000-8000-000000000500")!!.status)
  }

  @Test
  fun `pasta ausente 404 nao recria silenciosamente e falha de forma visivel`() = runTest {
    dao.inserirRegistro(criarRegistroFicticio("id-ficticio-404"))
    prefs.setDriveFolder("folder-excluida", "Financeiro Notificações")
    val tokens = FakeTokenProvider(listOf(SilentTokenResult.Token("token-ficticio")))
    val engine = SyncEngine(dao = dao, prefs = prefs, tokenProvider = tokens, driveApi = driveApi)

    server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"code":404}}"""))

    val result = engine.syncPending()
    assertTrue(result is SyncRunResult.Failed)
    // Garante que apenas 1 requisição (GET na pasta) foi feita — sem recriação silenciosa.
    assertEquals(1, server.requestCount)
    assertEquals(1, dao.buscarRegistrosSemLote(10).size)
  }
}
