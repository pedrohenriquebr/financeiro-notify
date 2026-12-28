package com.example.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.domain.NaturezaMovimento
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Importação da configuração com Room em memória (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConfigRepositoryRoomTest {

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var decisoes: DecisoesRepository
  private lateinit var repository: ConfigRepository
  private lateinit var importador: ConfigImportador

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    tempDir = Files.createTempDirectory("financeiro_config_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(
        scope = prefsScope,
        produceFile = { File(tempDir, "config_prefs.preferences_pb") },
      )
    )
    decisoes = DecisoesRepository(db.decisoesDao(), prefs, nowProvider = { AGORA })
    repository = ConfigRepository(db.configDao(), db.decisoesDao(), decisoes, nowProvider = { AGORA })
    importador = ConfigImportador(context.contentResolver, repository)
  }

  @After
  fun tearDown() {
    db.close()
    prefsScope.cancel()
    tempDir.deleteRecursively()
  }

  @Test
  fun `previa nao grava e a confirmacao grava tudo`() = runTest {
    val previa = importador.preparar(arquivo(ConfigFixture.texto()))
    assertEquals(3, previa.resumo.novas.size)
    assertNull(repository.observarEstado().first())
    assertEquals(emptyList<ConfigCategoriaEntity>(), repository.observarCategorias().first())

    repository.importar(previa.config)

    assertEquals(
      ConfigEstadoEntity(configVersao = 12L, geradoEm = "2026-12-28T12:00:00Z", importadoEmMs = AGORA),
      repository.observarEstado().first(),
    )
    assertEquals(4, repository.observarCategorias().first().size)
    assertEquals(90_000L, repository.observarOrcamento().first().single().planejadoCentavos)
    assertEquals("2027-12-31", repository.observarMetas().first().single().prazo)
  }

  @Test
  fun `importacao nova substitui a anterior por inteiro`() = runTest {
    val fixture = importarFixture()
    repository.importar(
      fixture.copy(
        configVersao = 13L,
        categorias = fixture.categorias.take(1),
        orcamento = emptyList(),
        metas = emptyList(),
      )
    )

    val atual = db.configDao().lerConfiguracao()
    assertEquals(13L, atual.estado?.configVersao)
    assertEquals(listOf("Alimentação"), atual.categorias.map { it.nome })
    assertEquals(emptyList<ConfigOrcamentoEntity>(), atual.orcamento)
    assertEquals(emptyList<ConfigMetaEntity>(), atual.metas)
  }

  @Test
  fun `arquivo invalido mantem a configuracao anterior`() = runTest {
    importarFixture()
    val anterior = db.configDao().lerConfiguracao()

    val invalido = ConfigFixture.texto()
      .replace("\"configVersao\": 12", "\"configVersao\": 13")
      .replace("\"mes\": 1", "\"mes\": 13")
    assertNotNull(recusa { importador.preparar(arquivo(invalido)) })

    assertEquals(anterior, db.configDao().lerConfiguracao())
  }

  @Test
  fun `versao igual ou mais antiga e recusada na previa e na gravacao`() = runTest {
    val fixture = importarFixture()
    val anterior = db.configDao().lerConfiguracao()

    listOf(12L, 11L).forEach { versao ->
      val config = fixture.copy(configVersao = versao, metas = emptyList())
      assertNotNull(recusa { repository.resumir(config) })
      assertNotNull(recusa { repository.importar(config) })
    }

    assertEquals(anterior, db.configDao().lerConfiguracao())
  }

  @Test
  fun `falha no meio da troca desfaz tudo`() = runTest {
    val fixture = importarFixture()
    val anterior = db.configDao().lerConfiguracao()

    // Meta repetida, sem passar pela validação: falha depois de apagar e inserir categorias.
    val comFalha = fixture.copy(configVersao = 13L, metas = fixture.metas + fixture.metas)
    val erro = runCatching { repository.importar(comFalha) }.exceptionOrNull()

    assertNotNull(erro)
    assertEquals(anterior, db.configDao().lerConfiguracao())
  }

  @Test
  fun `sugestao e recentes usam as decisoes gravadas`() = runTest {
    val config = importarFixture()
    val cafe = config.categorias.first { it.nome == "Café" }
    val registro = registro()
    db.financeiroDao().inserirRegistro(registro)
    decisoes.registrarClassificacao(
      registro = registro,
      natureza = NaturezaMovimento.GASTO,
      categoriaId = cafe.id,
      categoriaNome = cafe.nome,
      configVersao = config.configVersao,
    )

    assertEquals(cafe.id, repository.observarSugestao("padaria ficticia").first()?.id)
    assertNull(repository.observarSugestao("Outra loja").first())
    assertEquals(listOf(cafe.id), repository.observarRecentes().first().map { it.id })
  }

  private suspend fun importarFixture(): ConfigMobileV1 {
    val config = ConfigContract.interpretar(ConfigFixture.texto())
    repository.importar(config)
    return config
  }

  private suspend fun recusa(bloco: suspend () -> Unit): ConfigRecusadaException? = try {
    bloco()
    null
  } catch (e: ConfigRecusadaException) {
    e
  }

  private fun arquivo(conteudo: String): Uri {
    val uri = Uri.parse("content://documentos.ficticios/config")
    shadowOf(context.contentResolver).registerInputStream(uri, conteudo.byteInputStream())
    return uri
  }

  private fun registro() = NotificationRecordEntity(
    id = "r-1",
    conteudoHash = "h-1",
    chaveNotificacao = "grupo-a",
    banco = "inter",
    pacote = "br.com.exemplo",
    quandoMs = AGORA,
    dataHora = "2030-01-15T10:00:00-03:00",
    valorCentavos = 1_000L,
    moeda = "BRL",
    sinal = -1,
    tipo = "compra",
    situacao = "efetivada",
    estabelecimento = "PADARIA FICTÍCIA",
    titulo = "Compra",
    texto = "Compra R$ 10,00",
    revisar = false,
    motivosRevisaoJson = "[]",
    criadoEmMs = AGORA,
  )

  private companion object {
    const val AGORA = 1_894_701_800_000L
  }
}
