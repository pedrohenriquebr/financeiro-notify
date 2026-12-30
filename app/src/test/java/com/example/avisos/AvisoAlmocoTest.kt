package com.example.avisos

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigEstadoEntity
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoRepository
import com.example.data.LembreteAlmocoRepository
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
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Publicação e agendamento do lembrete de almoço, com Room em memória (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AvisoAlmocoTest {

  private class AgendaFalsa : AgendaLembrete {
    val agendados = mutableListOf<ZonedDateTime>()
    var cancelamentos = 0

    override fun agendar(quando: ZonedDateTime, agora: ZonedDateTime) {
      agendados += quando
    }

    override fun cancelarTudo() {
      cancelamentos++
      agendados.clear()
    }
  }

  private lateinit var manager: NotificationManager
  private lateinit var db: AppDatabase
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var prefs: AppPreferencesStore
  private lateinit var decisoes: DecisoesRepository
  private lateinit var lembretes: LembreteAlmocoRepository
  private lateinit var aviso: AvisoAlmoco
  private val agenda = AgendaFalsa()

  /** O dia das capturas de DadosFicticios, uma terça-feira. */
  private val hoje = LocalDate.of(2030, 1, 15)
  private var agora = instante(hoje, 12)

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    manager = context.getSystemService(NotificationManager::class.java)
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    tempDir = Files.createTempDirectory("financeiro_aviso_almoco_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(
        scope = prefsScope,
        produceFile = { File(tempDir, "aviso_almoco_prefs.preferences_pb") },
      )
    )
    decisoes = DecisoesRepository(db.decisoesDao(), prefs)
    lembretes = LembreteAlmocoRepository(db.lembreteAlmocoDao())
    aviso = AvisoAlmoco(
      context = context,
      dao = db.financeiroDao(),
      lembreteRepository = lembretes,
      decisoesRepository = decisoes,
      configRepository = ConfigRepository(db.configDao(), db.decisoesDao(), decisoes),
      estadoRepository = EstadoRepository(db.estadoDao()),
      limitesRepository = LimitesRepository(db.limitesDao()),
      prefs = prefs,
      agenda = agenda,
      relogio = { agora },
    )
    aviso.criarCanal()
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
  fun `gasto a revisar pergunta e depois de confirmado mostra o valor`() = runTest {
    importarCategoria()
    val compra = registro("a", valor = 3_000L)
    db.financeiroDao().inserirRegistro(compra)

    assertTrue(aviso.disparar(hoje))
    assertEquals("Já almoçou?", titulo(ativo()!!))

    decisoes.registrarClassificacao(
      registro = compra,
      natureza = NaturezaMovimento.GASTO,
      categoriaId = "alim",
      categoriaNome = "Alimentação",
    )
    aviso.disparar(hoje)

    val publicado = ativo()!!
    assertEquals("almoco", publicado.channelId)
    assertEquals("Lembrete de almoço", titulo(publicado))
    assertEquals("Alimentação hoje: R$ 30.", texto(publicado))
    assertEquals(Notification.VISIBILITY_PRIVATE, publicado.visibility)
    assertEquals("Lembrete de almoço", titulo(publicado.publicVersion))
    assertNull(texto(publicado.publicVersion))

    prefs.setAvisosOcultarValores(true)
    aviso.aoMudarOcultarValores()
    assertEquals("O gasto de hoje já está registrado.", texto(ativo()!!))
  }

  @Test
  fun `cada disparo agenda o seguinte, mesmo sem avisar`() = runTest {
    aviso.disparar(hoje)
    assertEquals(listOf(instante(hoje.plusDays(1), 12)), agenda.agendados)

    // Quinta não está na lista: o disparo atrasado de quarta não avisa, mas agenda sexta.
    manager.cancelAll()
    agora = instante(hoje.plusDays(2), 12)
    assertTrue(aviso.disparar(hoje.plusDays(1)))
    assertNull(ativo())
    assertEquals(instante(hoje.plusDays(3), 12), agenda.agendados.last())
  }

  @Test
  fun `cedo no proprio dia pede para tentar de novo`() = runTest {
    agora = instante(hoje, 10)

    assertFalse(aviso.disparar(hoje))
    // O de um dia anterior termina: o de hoje tem agendamento próprio.
    assertTrue(aviso.disparar(hoje.minusDays(1)))
    assertNull(ativo())
  }

  @Test
  fun `reprogramar troca o agendamento e desligar so cancela`() = runTest {
    aviso.garantirAgendamento()
    assertEquals(0, agenda.cancelamentos)

    lembretes.setHorario(LocalTime.of(13, 0))
    aviso.reprogramar()
    assertEquals(listOf(instante(hoje, 13)), agenda.agendados)

    lembretes.setLigado(false)
    aviso.reprogramar()
    assertEquals(emptyList<ZonedDateTime>(), agenda.agendados)
    assertEquals(2, agenda.cancelamentos)

    aviso.disparar(hoje)
    assertNull(ativo())
  }

  @Test
  fun `sem permissao nao publica, mas continua agendando`() = runTest {
    shadowOf(manager).setNotificationsEnabled(false)

    aviso.disparar(hoje)

    assertNull(ativo())
    assertEquals(1, agenda.agendados.size)
  }

  private suspend fun importarCategoria() = db.configDao().trocarConfiguracao(
    estado = ConfigEstadoEntity(configVersao = 1L, geradoEm = "2030-01-01T00:00:00Z", importadoEmMs = 1L),
    categorias = listOf(
      ConfigCategoriaEntity("alim", "Alimentação", null, "despesa", "variavel", false),
    ),
    orcamento = emptyList(),
    metas = emptyList(),
  )

  private fun instante(data: LocalDate, hora: Int): ZonedDateTime =
    data.atTime(hora, 0).atZone(ZoneOffset.ofHours(-3))

  private fun ativo(): Notification? =
    manager.activeNotifications.firstOrNull { it.id == AvisoAlmoco.ID_AVISO }?.notification

  private fun titulo(aviso: Notification): String? =
    aviso.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()

  private fun texto(aviso: Notification): String? =
    aviso.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
}
