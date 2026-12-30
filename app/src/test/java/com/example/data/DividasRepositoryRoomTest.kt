package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.domain.DadosFicticios.registro
import com.example.domain.FormularioLimite
import com.example.domain.NaturezaMovimento
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Dívida visível do Room ao abatimento, com reabertura (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DividasRepositoryRoomTest {

  private lateinit var db: AppDatabase
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var decisoes: DecisoesRepository
  private lateinit var limites: LimitesRepository
  private var agora = ZonedDateTime.of(2030, 1, 15, 12, 0, 0, 0, ZoneOffset.ofHours(-3))

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    tempDir = Files.createTempDirectory("financeiro_dividas_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(
        scope = prefsScope,
        produceFile = { File(tempDir, "dividas_prefs.preferences_pb") },
      )
    )
    decisoes = DecisoesRepository(db.decisoesDao(), prefs)
    limites = LimitesRepository(db.limitesDao())
  }

  @After
  fun tearDown() {
    if (::prefsScope.isInitialized) {
      prefsScope.cancel()
      runBlocking { prefsScope.coroutineContext[Job]?.join() }
    }
    if (::db.isInitialized) db.close()
    if (::tempDir.isInitialized) tempDir.deleteRecursively()
  }

  /** Cada chamada é como o app aberto de novo sobre o mesmo banco. */
  private fun abrir() = DividasRepository(
    dao = db.periodosLimiteDao(),
    financeiroDao = db.financeiroDao(),
    decisoesRepository = decisoes,
    configRepository = ConfigRepository(db.configDao(), db.decisoesDao(), decisoes),
    estadoRepository = EstadoRepository(db.estadoDao()),
    limitesRepository = limites,
    relogio = { agora },
  )

  @Test
  fun `reabrir nao duplica e o abatimento so reduz o registro`() = runTest {
    val id = dividaDeQuinhentos()
    abrir().atualizar()
    abrir().atualizar()
    assertEquals(mapOf(id to 500L), abrir().observarDividas().first())

    val registrosAntes = db.financeiroDao().observarUltimos50().first()
    assertFalse(abrir().abater(id, 0L))
    assertFalse(abrir().abater(id, 501L))
    assertTrue(abrir().abater(id, 200L))
    abrir().atualizar()
    assertEquals(mapOf(id to 300L), abrir().observarDividas().first())

    abrir().zerar(id)
    abrir().atualizar()
    assertEquals(emptyMap<String, Long>(), abrir().observarDividas().first())
    assertEquals(registrosAntes, db.financeiroDao().observarUltimos50().first())
    assertEquals(500L, limites.observarLimites().first().single().valorCentavos)
  }

  @Test
  fun `abatimento consome primeiro o periodo mais antigo e excluir apaga`() = runTest {
    val id = dividaDeQuinhentos()
    gastar("fevereiro", agora)
    agora = agora.plusMonths(1)
    abrir().atualizar()
    assertEquals(mapOf(id to 1_000L), abrir().observarDividas().first())

    assertTrue(abrir().abater(id, 700L))
    assertEquals(
      listOf(500L, 200L),
      db.periodosLimiteDao().listar().filter { it.fechado }.map { it.abatidoCentavos },
    )

    abrir().excluir(id)
    assertEquals(emptyList<PeriodoLimiteEntity>(), db.periodosLimiteDao().listar())
  }

  /** Limite mensal de R$ 5,00 com R$ 10,00 gastos em janeiro, já fechado. */
  private suspend fun dividaDeQuinhentos(): String {
    limites.salvar(FormularioLimite(nome = "Exemplo", valor = "5"))
    gastar("janeiro", agora)
    abrir().atualizar()
    agora = agora.plusMonths(1)
    abrir().atualizar()
    return limites.observarLimites().first().single().id
  }

  private suspend fun gastar(id: String, quando: ZonedDateTime) {
    val compra = registro(id, quandoMs = quando.toInstant().toEpochMilli())
    db.financeiroDao().inserirRegistro(compra)
    decisoes.registrarClassificacao(compra, NaturezaMovimento.GASTO)
  }
}
