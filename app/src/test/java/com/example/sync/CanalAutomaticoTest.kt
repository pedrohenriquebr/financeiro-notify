package com.example.sync

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.CanalAutomaticoPrefs
import com.example.data.ConfigContract
import com.example.data.ConfigFixture
import com.example.data.ConfigRecusadaException
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoContract
import com.example.data.EstadoFixture
import com.example.data.EstadoMobileV1
import com.example.data.EstadoRecusadoException
import com.example.data.EstadoRepository
import com.example.data.QuedaBruscaPendente
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/** Canal automático com Drive falso (MockWebServer) e Room em memória (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CanalAutomaticoTest {

  private lateinit var server: MockWebServer
  private lateinit var drive: DriveFalso
  private lateinit var db: AppDatabase
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var prefs: AppPreferencesStore
  private lateinit var driveApi: DriveApiClient
  private lateinit var estadoRepository: EstadoRepository
  private lateinit var canal: CanalAutomatico

  private var lembretesReprogramados = 0
  private var avisosAtualizados = 0

  private class ArquivoFalso(val nome: String, var conteudo: String)

  /** Só o que o canal usa da API do Drive. */
  private class DriveFalso : Dispatcher() {
    val arquivos = ConcurrentHashMap<String, ArquivoFalso>()
    @Volatile var statusForcado: Int? = null
    @Volatile var ultimaBusca: String? = null
    private var proximoId = 0

    override fun dispatch(request: RecordedRequest): MockResponse {
      statusForcado?.let { return MockResponse().setResponseCode(it) }
      val url = request.requestUrl!!
      return when {
        url.encodedPath.startsWith("/upload/") -> criar(request.body.readUtf8())
        url.encodedPath.endsWith("/generateIds") -> json("""{"ids":["arquivo-${++proximoId}"]}""")
        url.queryParameter("alt") == "media" ->
          arquivos[url.pathSegments.last()]?.let { json(it.conteudo) }
            ?: MockResponse().setResponseCode(404)
        else -> buscar(url.queryParameter("q").orEmpty())
      }
    }

    private fun buscar(consulta: String): MockResponse {
      ultimaBusca = consulta
      val achados = arquivos.filterValues { consulta.contains("name = '${it.nome}'") }
        .map { (id, arquivo) -> """{"id":"$id","name":"${arquivo.nome}"}""" }
      return json("""{"files":[${achados.joinToString(",")}]}""")
    }

    private fun criar(corpo: String): MockResponse {
      val id = Regex(""""id":"([^"]+)"""").find(corpo)!!.groupValues[1]
      val nome = Regex(""""name":"([^"]+)"""").find(corpo)!!.groupValues[1]
      val conteudo = Regex("""\{"schemaVersion".*\}""").find(corpo)!!.value
      if (arquivos.containsKey(id)) return MockResponse().setResponseCode(409)
      arquivos[id] = ArquivoFalso(nome, conteudo)
      return json("""{"id":"$id","name":"$nome"}""")
    }

    private fun json(corpo: String) = MockResponse().setBody(corpo)
  }

  @Before
  fun setUp() {
    drive = DriveFalso()
    server = MockWebServer()
    server.dispatcher = drive
    server.start()

    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    tempDir = Files.createTempDirectory("financeiro_canal_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(
        scope = prefsScope,
        produceFile = { File(tempDir, "canal_prefs.preferences_pb") },
      )
    )
    driveApi = DriveApiClient(
      baseUrl = server.url("/").toString().trimEnd('/'),
      httpClient = OkHttpClient(),
    )
    val decisoes = DecisoesRepository(db.decisoesDao(), prefs, nowProvider = { AGORA })
    estadoRepository = EstadoRepository(db.estadoDao(), nowProvider = { AGORA })
    canal = CanalAutomatico(
      prefs = prefs,
      tokenProvider = object : DriveTokenProvider {
        override suspend fun getAccessTokenSilently() = SilentTokenResult.Token("token-ficticio")
        override fun invalidateCachedToken() = Unit
      },
      driveApi = driveApi,
      garantirPasta = { DriveApiResult.Success(DriveFolderInfo(PASTA, "Pasta Ficticia")) },
      configRepository =
        ConfigRepository(db.configDao(), db.decisoesDao(), decisoes, nowProvider = { AGORA }),
      estadoRepository = estadoRepository,
      aoImportarConfig = { lembretesReprogramados++ },
      aoImportarEstado = { avisosAtualizados++ },
      nowProvider = { AGORA },
    )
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
  fun `criar caixas duas vezes nao duplica`() = runTest {
    criarCaixas()
    val primeira = prefs.getCanal()
    assertTrue(primeira.caixasCriadas)
    assertFalse("Criar as caixas não liga o automático", primeira.ligado)
    assertEquals(AGORA, primeira.caixasVerificadasEmMs)
    assertEquals(
      setOf("config-mobile-atual.json", "estado-mobile-atual.json"),
      drive.arquivos.values.map { it.nome }.toSet(),
    )

    criarCaixas()
    assertEquals(primeira, prefs.getCanal())

    // Reinstalação: sem os IDs salvos, as caixas são achadas pelo nome.
    prefs.editarCanal { CanalAutomaticoPrefs() }
    criarCaixas()
    assertEquals(primeira.caixaConfigId, prefs.getCanal().caixaConfigId)
    assertEquals(primeira.caixaEstadoId, prefs.getCanal().caixaEstadoId)
    assertEquals(2, drive.arquivos.size)
  }

  @Test
  fun `sem Drive conectado nao cria caixas e o erro vira texto`() = runTest {
    assertTrue(canal.garantirCaixas() is ResultadoCanal.Falha)

    assertNotNull(prefs.getCanal().erroCaixas)
    assertEquals(0, server.requestCount)
  }

  @Test
  fun `caixa recriada desliga o automatico`() = runTest {
    criarCaixas()
    canal.setLigado(true)
    drive.arquivos.remove(checkNotNull(prefs.getCanal().caixaEstadoId))

    criarCaixas()

    assertFalse(prefs.getCanal().ligado)
    assertEquals(2, drive.arquivos.size)
  }

  @Test
  fun `chave desligada nao baixa nada e so liga com as caixas criadas`() = runTest {
    assertFalse(canal.setLigado(true))
    assertFalse(prefs.getCanal().ligado)

    criarCaixas()
    publicar(ConfigFixture.texto(), EstadoFixture.texto())
    val antes = server.requestCount

    assertEquals(ResultadoCanal.Concluido, canal.atualizar())
    assertEquals(antes, server.requestCount)
    assertNull(db.configDao().buscarEstado())
    assertNull(db.estadoDao().buscarMeta())

    assertTrue(canal.setLigado(true))
  }

  @Test
  fun `placeholder e ignorado pelo canal e recusado pelos contratos`() = runTest {
    CaixaCanal.entries.forEach { caixa ->
      assertTrue(CaixaCanal.aguardandoPublicacao(caixa.conteudoInicial))
      assertThrows(ConfigRecusadaException::class.java) {
        ConfigContract.interpretar(caixa.conteudoInicial)
      }
      assertThrows(EstadoRecusadoException::class.java) {
        EstadoContract.interpretar(caixa.conteudoInicial)
      }
    }
    assertFalse(CaixaCanal.aguardandoPublicacao(ConfigFixture.texto()))
    assertFalse(CaixaCanal.aguardandoPublicacao("não é JSON"))

    ligarComCaixas()
    assertEquals(ResultadoCanal.Concluido, canal.atualizar())

    assertNull(db.configDao().buscarEstado())
    assertNull(db.estadoDao().buscarMeta())
    assertNull(prefs.getCanal().ultimoErro)
    assertEquals(0, lembretesReprogramados + avisosAtualizados)
  }

  @Test
  fun `versao nova e importada e a mesma versao depois e ignorada`() = runTest {
    ligarComCaixas()
    publicar(ConfigFixture.texto(), EstadoFixture.texto())

    assertEquals(ResultadoCanal.Concluido, canal.atualizar())
    assertEquals(12L, db.configDao().buscarEstado()?.configVersao)
    assertEquals(7L, db.estadoDao().buscarMeta()?.estadoVersao)
    assertEquals("versão 12 importada", prefs.getCanal().resultadoConfig)
    assertEquals("versão 7 importada", prefs.getCanal().resultadoEstado)
    assertEquals(AGORA, prefs.getCanal().ultimaImportacaoMs)

    val anterior = db.estadoDao().lerRetrato()
    assertEquals(ResultadoCanal.Concluido, canal.atualizar())
    assertEquals(anterior, db.estadoDao().lerRetrato())
    assertTrue(prefs.getCanal().resultadoConfig.orEmpty().contains("ignorada"))
    assertTrue(prefs.getCanal().resultadoEstado.orEmpty().contains("ignorada"))
    assertEquals("Só a importação reprograma", 1, lembretesReprogramados)
    assertEquals("Só a importação atualiza os avisos", 1, avisosAtualizados)
  }

  @Test
  fun `queda brusca fica pendente e so a confirmacao importa`() = runTest {
    ligarComCaixas()
    estadoRepository.importar(comTransacoes(versao = 7L, total = 20))
    publicar(estado = Json.encodeToString(comTransacoes(versao = 8L, total = 9)))

    assertEquals(ResultadoCanal.Concluido, canal.atualizar())
    val pendente = QuedaBruscaPendente(estadoVersao = 8L, transacoesAntes = 20, transacoesDepois = 9)
    assertEquals(pendente, prefs.getCanal().quedaBrusca)
    assertEquals(20, db.estadoDao().contarTransacoes())
    assertEquals(0, avisosAtualizados)

    assertEquals(ResultadoCanal.Concluido, canal.confirmarQuedaBrusca(pendente))
    assertEquals(9, db.estadoDao().contarTransacoes())
    assertNull(prefs.getCanal().quedaBrusca)
    assertEquals(1, avisosAtualizados)
  }

  @Test
  fun `confirmacao nao vale para um retrato diferente do que estava na tela`() = runTest {
    ligarComCaixas()
    estadoRepository.importar(comTransacoes(versao = 7L, total = 20))
    publicar(estado = Json.encodeToString(comTransacoes(versao = 8L, total = 9)))
    canal.atualizar()
    val vista = checkNotNull(prefs.getCanal().quedaBrusca)

    publicar(estado = Json.encodeToString(comTransacoes(versao = 9L, total = 1)))

    assertTrue(canal.confirmarQuedaBrusca(vista) is ResultadoCanal.Falha)
    assertEquals(20, db.estadoDao().contarTransacoes())
    assertEquals(QuedaBruscaPendente(9L, 20, 1), prefs.getCanal().quedaBrusca)
  }

  @Test
  fun `falha de rede ou de autorizacao pede nova tentativa e nao apaga nada`() = runTest {
    ligarComCaixas()
    publicar(ConfigFixture.texto(), EstadoFixture.texto())
    canal.atualizar()
    val anterior = db.estadoDao().lerRetrato()
    val caixas = prefs.getCanal()

    listOf(500, 401).forEach { status ->
      drive.statusForcado = status
      assertTrue(canal.atualizar() is ResultadoCanal.TentarDeNovo)
      assertNotNull(prefs.getCanal().ultimoErro)
    }
    assertEquals(anterior, db.estadoDao().lerRetrato())
    assertEquals(caixas, prefs.getCanal().copy(ultimoErro = null))

    drive.statusForcado = null
    assertEquals(ResultadoCanal.Concluido, canal.atualizar())
    assertNull(prefs.getCanal().ultimoErro)
  }

  @Test
  fun `configuracao recusada nao impede o retrato`() = runTest {
    ligarComCaixas()
    publicar(config = """{"schemaVersion":1}""", estado = EstadoFixture.texto())

    assertTrue(canal.atualizar() is ResultadoCanal.Falha)

    assertTrue(prefs.getCanal().ultimoErro.orEmpty().startsWith("Configuração: "))
    assertNull(db.configDao().buscarEstado())
    assertEquals(7L, db.estadoDao().buscarMeta()?.estadoVersao)
  }

  @Test
  fun `download respeita o limite de tamanho`() = runTest {
    drive.arquivos["arquivo-x"] = ArquivoFalso("x.json", "a".repeat(100))

    assertEquals(
      DriveApiResult.Success("a".repeat(100)),
      driveApi.downloadText("token-ficticio", "arquivo-x", maxBytes = 100),
    )
    assertTrue(
      driveApi.downloadText("token-ficticio", "arquivo-x", maxBytes = 99)
        is DriveApiResult.PermanentError
    )
  }

  @Test
  fun `busca por nome escapa aspas e barras`() = runTest {
    assertEquals(
      DriveApiResult.Success(emptyList<String>()),
      driveApi.findFilesByName("token-ficticio", PASTA, "d'água\\x.json"),
    )
    assertEquals(
      "'$PASTA' in parents and name = 'd\\'água\\\\x.json' and trashed = false",
      drive.ultimaBusca,
    )
  }

  private suspend fun criarCaixas() {
    prefs.setDriveFolder(PASTA, "Pasta Ficticia")
    assertEquals(ResultadoCanal.Concluido, canal.garantirCaixas())
  }

  private suspend fun ligarComCaixas() {
    criarCaixas()
    assertTrue(canal.setLigado(true))
  }

  /** Troca o conteúdo mantendo o ID, como a conta de serviço faz. */
  private suspend fun publicar(config: String? = null, estado: String? = null) {
    val salvo = prefs.getCanal()
    config?.let { drive.arquivos.getValue(salvo.caixaConfigId!!).conteudo = it }
    estado?.let { drive.arquivos.getValue(salvo.caixaEstadoId!!).conteudo = it }
  }

  private fun comTransacoes(versao: Long, total: Int): EstadoMobileV1 {
    val base = EstadoContract.interpretar(EstadoFixture.texto())
    val modelo = base.transacoes.first()
    return base.copy(
      estadoVersao = versao,
      transacoes = (1..total).map { modelo.copy(id = "tx-$it") },
    )
  }

  private companion object {
    const val AGORA = 1_894_712_800_000L
    const val PASTA = "pasta-ficticia"
  }
}
