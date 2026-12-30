package com.example.avisos

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AlertaLimiteEntity
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigEstadoEntity
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoRepository
import com.example.data.LimiteEntity
import com.example.data.LimitesRepository
import com.example.domain.DadosFicticios.registro
import com.example.domain.NaturezaMovimento
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Alerta de limite publicado a partir das decisões, com Room em memória (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AvisosLimiteTest {

  private lateinit var context: Context
  private lateinit var manager: NotificationManager
  private lateinit var db: AppDatabase
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var prefs: AppPreferencesStore
  private lateinit var decisoes: DecisoesRepository
  private lateinit var configRepository: ConfigRepository
  private lateinit var avisos: AvisosLimite

  /** O dia das capturas de DadosFicticios. */
  private val hoje = LocalDate.of(2030, 1, 15)
  private var agora = instante(12, hoje)
  private val agendados = mutableListOf<Long>()

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    manager = context.getSystemService(NotificationManager::class.java)
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    tempDir = Files.createTempDirectory("financeiro_avisos_limite_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(
        scope = prefsScope,
        produceFile = { File(tempDir, "avisos_limite_prefs.preferences_pb") },
      )
    )
    decisoes = DecisoesRepository(db.decisoesDao(), prefs)
    configRepository = ConfigRepository(db.configDao(), db.decisoesDao(), decisoes)
    avisos = AvisosLimite(
      context = context,
      dao = db.financeiroDao(),
      alertasDao = db.alertasLimiteDao(),
      decisoesRepository = decisoes,
      configRepository = configRepository,
      estadoRepository = EstadoRepository(db.estadoDao()),
      limitesRepository = LimitesRepository(db.limitesDao()),
      prefs = prefs,
      agendarEntrega = { agendados += it },
      relogio = { agora },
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
  fun `decisao que cruza o limiar publica um alerta sem dados na versao publica`() = runTest {
    criarLimite()

    gastar("a", 12_000L)

    val aviso = alertaAtivo()!!
    assertEquals("limites", aviso.channelId)
    assertEquals("Almoço fora passou do limite da semana: R$ 120 de R$ 100.", texto(aviso))
    assertEquals(Notification.VISIBILITY_PRIVATE, aviso.visibility)
    assertEquals(
      "Alerta de limite",
      aviso.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
    )
    assertNull(texto(aviso.publicVersion))

    manager.cancelAll()
    gastar("b", 1_000L)
    assertNull(alertaAtivo())
  }

  @Test
  fun `ignorar e corrigir sem aumentar o gasto nao alertam`() = runTest {
    val compra = registro("a", valor = 12_000L)
    db.financeiroDao().inserirRegistro(compra)
    decisoes.registrarClassificacao(compra, NaturezaMovimento.GASTO)
    // Criado depois do gasto: nada é retroativo.
    criarLimite()

    avisos.aoDecidir(decisoes.registrarClassificacao(compra, NaturezaMovimento.GASTO))
    avisos.aoDecidir(decisoes.registrarIgnorado(compra))

    assertNull(alertaAtivo())
    assertEquals(emptyList<AlertaLimiteEntity>(), db.alertasLimiteDao().listar())
  }

  @Test
  fun `confirmar pelo aviso de categorizar avalia os limites`() = runTest {
    criarLimite()
    db.configDao().trocarConfiguracao(
      estado = ConfigEstadoEntity(configVersao = 7L, geradoEm = "2030-01-01T00:00:00Z", importadoEmMs = 1L),
      categorias = listOf(
        ConfigCategoriaEntity("cat-cafe", "Café", null, "despesa", "variavel", false)
      ),
      orcamento = emptyList(),
      metas = emptyList(),
    )
    db.financeiroDao().inserirRegistro(registro("a", valor = 8_000L))
    val categorizar = AvisosCategorizar(
      context = context,
      dao = db.financeiroDao(),
      decisoesRepository = decisoes,
      configRepository = configRepository,
      estadoRepository = EstadoRepository(db.estadoDao()),
      prefs = prefs,
      aoConfirmar = avisos::aoDecidir,
    )
    categorizar.criarCanal()

    categorizar.confirmar("a", "cat-cafe")

    assertEquals("Almoço fora: 80% do limite da semana.", texto(alertaAtivo()!!))
    // O "Café salvo" continua no aviso próprio.
    assertEquals(
      setOf(AvisosCategorizar.ID_AVISO, AvisosLimite.ID_AVISO),
      manager.activeNotifications.map { it.id }.toSet(),
    )
  }

  @Test
  fun `ocultar valores tira nome e valor do alerta novo e do que ja esta na barra`() = runTest {
    criarLimite()
    gastar("a", 8_000L)
    prefs.setAvisosOcultarValores(true)
    avisos.aoMudarOcultarValores()
    assertNull(texto(alertaAtivo()!!))

    manager.cancelAll()
    gastar("b", 4_000L)
    assertNull(texto(alertaAtivo()!!))
  }

  @Test
  fun `no silencio agenda para as 8h e entrega uma vez`() = runTest {
    criarLimite()
    agora = instante(23, hoje)
    gastar("a", 8_000L)
    assertNull(alertaAtivo())
    assertEquals(listOf(Duration.ofHours(9).toMillis()), agendados)

    assertFalse(avisos.entregarAdiados())
    assertNull(alertaAtivo())

    agora = instante(8, hoje.plusDays(1))
    assertTrue(avisos.entregarAdiados())
    assertEquals("Almoço fora: 80% do limite da semana.", texto(alertaAtivo()!!))

    manager.cancelAll()
    assertTrue(avisos.entregarAdiados())
    assertNull(alertaAtivo())
  }

  @Test
  fun `adiado de limite excluido nao e entregue`() = runTest {
    criarLimite()
    agora = instante(23, hoje)
    gastar("a", 8_000L)
    db.limitesDao().excluir("semana")

    agora = instante(8, hoje.plusDays(1))
    avisos.entregarAdiados()

    assertNull(alertaAtivo())
    assertEquals(emptyList<AlertaLimiteEntity>(), db.alertasLimiteDao().listar())
  }

  @Test
  fun `sem permissao nao publica nem conta como enviado`() = runTest {
    criarLimite()
    shadowOf(manager).setNotificationsEnabled(false)

    gastar("a", 8_000L)

    assertNull(alertaAtivo())
    assertEquals(emptyList<AlertaLimiteEntity>(), db.alertasLimiteDao().listar())
  }

  @Test
  fun `toque no alerta leva a aba Limites`() {
    val intent = DestinoAviso.LIMITES.intent(context)

    assertEquals(DestinoAviso.LIMITES, DestinoAviso.de(intent))
    // Extras não diferenciam PendingIntents; a action precisa ser outra.
    assertFalse(intent.filterEquals(DestinoAviso(registroId = null).intent(context)))
  }

  private suspend fun gastar(id: String, valor: Long) {
    val registro = registro(id, valor = valor)
    db.financeiroDao().inserirRegistro(registro)
    avisos.aoDecidir(decisoes.registrarClassificacao(registro, NaturezaMovimento.GASTO))
  }

  /** Semanal de R$ 100, em qualquer categoria. */
  private suspend fun criarLimite() = db.limitesDao().salvar(
    limite = LimiteEntity(
      id = "semana",
      nome = "Almoço fora",
      periodo = "semanal",
      valorCentavos = 10_000L,
      alertas = true,
      limiares = "80,100",
      modoMeta = "nenhuma",
      metaFixaCentavos = null,
      tetoMetaCentesimos = null,
      ativo = true,
      metaDesktopId = null,
      prazoMeta = null,
      criadoEmMs = 1L,
    ),
    categorias = emptyList(),
  )

  private fun instante(hora: Int, data: LocalDate): ZonedDateTime =
    data.atTime(hora, 0).atZone(ZoneOffset.ofHours(-3))

  private fun alertaAtivo(): Notification? =
    manager.activeNotifications.firstOrNull { it.id == AvisosLimite.ID_AVISO }?.notification

  private fun texto(aviso: Notification): String? =
    aviso.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
}
