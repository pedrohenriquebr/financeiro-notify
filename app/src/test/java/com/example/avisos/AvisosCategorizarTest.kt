package com.example.avisos

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.BuildConfig
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.CaptureOutcome
import com.example.data.CaptureRepository
import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigEstadoEntity
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoRepository
import com.example.data.EventoDecisaoEntity
import com.example.data.MonitoredApp
import com.example.data.NotificationRecordEntity
import com.example.domain.DadosFicticios.registro
import com.example.domain.DadosFicticios.regra
import com.example.domain.NaturezaMovimento
import com.example.listener.RawNotificationPayload
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Aviso publicado e confirmação, com Room em memória (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AvisosCategorizarTest {

  private lateinit var context: Context
  private lateinit var manager: NotificationManager
  private lateinit var db: AppDatabase
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var prefs: AppPreferencesStore
  private lateinit var decisoes: DecisoesRepository
  private lateinit var avisos: AvisosCategorizar

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    manager = context.getSystemService(NotificationManager::class.java)
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    tempDir = Files.createTempDirectory("financeiro_avisos_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(
        scope = prefsScope,
        produceFile = { File(tempDir, "avisos_prefs.preferences_pb") },
      )
    )
    decisoes = DecisoesRepository(db.decisoesDao(), prefs)
    avisos = AvisosCategorizar(
      context = context,
      dao = db.financeiroDao(),
      decisoesRepository = decisoes,
      configRepository = ConfigRepository(db.configDao(), db.decisoesDao(), decisoes),
      estadoRepository = EstadoRepository(db.estadoDao()),
      prefs = prefs,
      sdkInt = 36,
      horaProvider = { 12 },
    )
    avisos.criarCanal()
  }

  @After
  fun tearDown() {
    manager.cancelAll()
    db.close()
    prefsScope.cancel()
    // Espera o DataStore terminar a escrita em andamento antes de apagar a
    // pasta: apagar no meio vazava excecao assincrona para o teste seguinte
    // (flake conhecido que derrubou a release 1.11.0 nos testes unitarios).
    runBlocking { prefsScope.coroutineContext[Job]?.join() }
    tempDir.deleteRecursively()
  }

  @Test
  fun `versao publica nao tem valor, nome nem categoria`() = runTest {
    prepararSugestao()
    capturar(registro("novo", valor = 800L))

    val aviso = avisoAtivo()
    assertEquals("R$ 8,00 · LOJA FICTICIA", titulo(aviso))
    assertEquals(listOf("Confirmar: Café", "Outra"), aviso.actions.map { it.title.toString() })
    assertTrue(aviso.actions[0].isAuthenticationRequired)
    assertEquals(Notification.VISIBILITY_PRIVATE, aviso.visibility)
    assertTrue(aviso.flags and Notification.FLAG_LOCAL_ONLY != 0)

    val publica = aviso.publicVersion
    assertEquals("Movimento para revisar", titulo(publica))
    assertNull(publica.extras.getCharSequence(Notification.EXTRA_TEXT))
    assertTrue(publica.actions.isNullOrEmpty())
  }

  @Test
  fun `dois gastos usam o mesmo aviso, que volta ao normal quando um e decidido`() = runTest {
    val primeiro = registro("a")
    val segundo = registro("b", valor = 2_500L)
    capturar(primeiro)
    capturar(segundo)
    assertEquals("2 gastos para revisar", titulo(avisoAtivo()))

    decisoes.registrarIgnorado(primeiro)
    avisos.atualizar()
    assertEquals("R$ 25,00 · LOJA FICTICIA", titulo(avisoAtivo()))

    decisoes.registrarIgnorado(segundo)
    avisos.atualizar()
    assertEquals(0, manager.activeNotifications.size)
  }

  @Test
  fun `entrada e preferencia desligada nao publicam aviso`() = runTest {
    capturar(registro("entrada", sinal = 1, tipo = "pix_recebido"))
    prefs.setAvisosLigado(false)
    capturar(registro("saida"))
    assertEquals(0, manager.activeNotifications.size)
  }

  @Test
  fun `confirmar grava gasto uma vez e mostra confirmacao curta`() = runTest {
    prepararSugestao()
    val novo = registro("novo", valor = 800L)
    capturar(novo)

    avisos.confirmar("novo", "cat-cafe")
    val confirmacao = avisoAtivo()
    assertEquals("Café salvo", titulo(confirmacao))
    assertEquals(AvisosCategorizar.DURACAO_CONFIRMACAO_MS, confirmacao.timeoutAfter)

    avisos.confirmar("novo", "cat-cafe")

    val evento = eventosDe(novo).single()
    assertEquals("classificacao_definida", evento.tipo)
    assertEquals("gasto", evento.natureza)
    assertEquals("cat-cafe", evento.categoriaId)
    assertEquals("Café", evento.categoriaNome)
    assertEquals(7L, evento.configVersao)
  }

  @Test
  fun `regra importada aparece no aviso e so grava ao confirmar`() = runTest {
    prepararSugestao()
    db.configDao().inserirRegras(listOf(regra("regra-1", "*UBER*", "cat-cafe")))
    val novo = registro("novo", estabelecimento = null)
      .copy(texto = "Compra aprovada de R$ 12,00 em UBER* TRIP no dia 28/12")
    capturar(novo)

    assertEquals(listOf("Confirmar: Café", "Outra"), avisoAtivo().actions.map { it.title.toString() })
    assertEquals(emptyList<EventoDecisaoEntity>(), eventosDe(novo))

    avisos.confirmar("novo", "cat-cafe")
    assertEquals("gasto", eventosDe(novo).single().natureza)
  }

  @Test
  fun `confirmar nao substitui decisao tomada na tela e retira o aviso`() = runTest {
    prepararSugestao()
    val novo = registro("novo", valor = 800L)
    capturar(novo)
    decisoes.registrarClassificacao(novo, NaturezaMovimento.TRANSFERENCIA_PROPRIA)

    avisos.confirmar("novo", "cat-cafe")

    assertEquals("transferencia_propria", eventosDe(novo).single().natureza)
    assertEquals(0, manager.activeNotifications.size)
  }

  @Test
  fun `confirmar categoria que nao existe mais nao grava`() = runTest {
    val novo = registro("novo")
    capturar(novo)
    avisos.confirmar("novo", "cat-removida")
    assertEquals(emptyList<EventoDecisaoEntity>(), eventosDe(novo))
    assertEquals(listOf("Categorizar"), avisoAtivo().actions.map { it.title.toString() })
  }

  @Test
  fun `captura avisa depois de gravar e ignora o proprio pacote`() = runTest {
    prefs.saveMonitoredApps(
      MonitoredApp.PADRAO + MonitoredApp(BuildConfig.APPLICATION_ID, MonitoredApp.SLUG_INTER)
    )
    val avisados = mutableListOf<NotificationRecordEntity?>()
    val captura = CaptureRepository(
      dao = db.financeiroDao(),
      prefs = prefs,
      avisarCaptura = {
        avisados += db.financeiroDao().buscarRegistroPorId(it.id)
        error("falha ficticia ao avisar")
      },
    )
    val payload = RawNotificationPayload(
      pacote = "br.com.intermedium",
      sbnKey = "chave-ficticia",
      notificationWhenMs = 1_894_701_800_000L,
      postTimeMs = 1_894_701_800_000L,
      titulo = "Compra aprovada",
      texto = "Compra de R$ 50,00 em LOJA FICTICIA",
    )

    val proprio = captura.processIncoming(payload.copy(pacote = BuildConfig.APPLICATION_ID))
    assertEquals(CaptureOutcome.IgnoredUnmonitored, proprio)
    assertTrue(avisados.isEmpty())

    assertTrue(captura.processIncoming(payload) is CaptureOutcome.Saved)
    assertEquals(1, avisados.size)
    assertFalse(null in avisados)
  }

  @Test
  fun `intent do aviso leva ao detalhe ou a Revisar`() {
    assertEquals(DestinoAviso("a"), DestinoAviso.de(DestinoAviso("a").intent(context)))
    assertEquals(DestinoAviso(null), DestinoAviso.de(DestinoAviso(null).intent(context)))
    assertNull(DestinoAviso.de(Intent(Intent.ACTION_MAIN)))
  }

  private suspend fun capturar(registro: NotificationRecordEntity) {
    db.financeiroDao().inserirRegistro(registro)
    avisos.aoCapturar(registro)
  }

  /** Um gasto anterior no mesmo estabelecimento, já decidido como Café. */
  private suspend fun prepararSugestao() {
    db.configDao().trocarConfiguracao(
      estado = ConfigEstadoEntity(configVersao = 7L, geradoEm = "2030-01-01T00:00:00Z", importadoEmMs = 1L),
      categorias = listOf(
        ConfigCategoriaEntity("cat-cafe", "Café", null, "despesa", "variavel", false)
      ),
      orcamento = emptyList(),
      metas = emptyList(),
    )
    val anterior = registro("anterior")
    db.financeiroDao().inserirRegistro(anterior)
    decisoes.registrarClassificacao(anterior, NaturezaMovimento.GASTO, "cat-cafe", "Café", 7L)
  }

  private suspend fun eventosDe(registro: NotificationRecordEntity): List<EventoDecisaoEntity> =
    db.decisoesDao().observarEventos().first().filter { it.registroId == registro.id }

  private fun avisoAtivo(): Notification = manager.activeNotifications.single().notification

  private fun titulo(aviso: Notification): String? =
    aviso.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
}
