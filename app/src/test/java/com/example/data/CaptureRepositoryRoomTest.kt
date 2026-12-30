package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.ZoneOffset

/**
 * Testes de captura, deduplicação e limpeza manual usando Room real em memória (dados FICTICIOS).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CaptureRepositoryRoomTest {

  private lateinit var db: AppDatabase
  private lateinit var dao: FinanceiroDao
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var prefs: AppPreferencesStore
  private lateinit var repository: CaptureRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    dao = db.financeiroDao()

    tempDir = Files.createTempDirectory("financeiro_cap_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val ds = PreferenceDataStoreFactory.create(
      scope = prefsScope,
      produceFile = { File(tempDir, "cap_prefs.preferences_pb") },
    )
    prefs = AppPreferencesStore(ds)
    repository = CaptureRepository(
      dao = dao,
      prefs = prefs,
      zoneIdProvider = { ZoneOffset.ofHours(-3) },
      nowProvider = { 1894701900000L },
    )
  }

  @After
  fun tearDown() {
    db.close()
    prefsScope.cancel()
    // Espera o DataStore terminar a escrita em andamento antes de apagar a
    // pasta: apagar no meio vazava excecao assincrona para o teste seguinte
    // (flake conhecido que derrubou a release 1.11.0 nos testes unitarios).
    runBlocking { prefsScope.coroutineContext[Job]?.join() }
    tempDir.deleteRecursively()
  }

  @Test
  fun `pacote nao monitorado nao grava nada nem incrementa descartes`() = runTest {
    val outcome = repository.processIncoming(
      RawNotificationPayload(
        pacote = "com.outro.app.ficticio",
        sbnKey = "k1",
        notificationWhenMs = 1894701800000L,
        postTimeMs = 1894701800000L,
        titulo = "Compra aprovada",
        texto = "Compra de R$ 50,00 em LOJA FICTICIA",
      )
    )
    assertEquals(CaptureOutcome.IgnoredUnmonitored, outcome)
    assertEquals(0, dao.observarUltimos50().first().size)
    assertEquals(0, prefs.snapshotFlow.first().discardCounts.values.sum())
  }

  @Test
  fun `reenvio da mesma notificacao nao duplica e atualizacao com texto diferente gera novo registro`() = runTest {
    val base = RawNotificationPayload(
      pacote = "br.com.intermedium",
      sbnKey = "key-ficticia-inter-1",
      notificationWhenMs = 1894701800000L,
      postTimeMs = 1894701800000L,
      titulo = "Compra aprovada",
      texto = "Compra de R$ 50,00 em LOJA FICTICIA",
    )
    val first = repository.processIncoming(base)
    val repeat = repository.processIncoming(base)
    val updated = repository.processIncoming(base.copy(texto = "Compra de R$ 50,00 em LOJA FICTICIA (confirmada)"))

    assertTrue(first is CaptureOutcome.Saved)
    assertEquals(CaptureOutcome.IgnoredDuplicateOrUnchanged, repeat)
    assertTrue(updated is CaptureOutcome.Saved)
    assertNotEquals((first as CaptureOutcome.Saved).id, (updated as CaptureOutcome.Saved).id)

    val stored = dao.observarUltimos50().first()
    assertEquals(2, stored.size)
    assertEquals(stored[0].chaveNotificacao, stored[1].chaveNotificacao)
  }

  @Test
  fun `limpeza manual de 90 dias remove apenas enviados antigos e preserva pendentes e erros`() = runTest {
    val now = 2_000_000_000_000L
    val oldSentTime = now - (100L * 24L * 60L * 60L * 1000L)
    val recentSentTime = now - (10L * 24L * 60L * 60L * 1000L)

    fun rec(id: String, loteId: String?) = NotificationRecordEntity(
      id = id,
      conteudoHash = "h-$id",
      chaveNotificacao = "c-$id",
      banco = "inter",
      pacote = "br.com.intermedium",
      quandoMs = now,
      dataHora = "2030-01-15T10:00:00.000-03:00",
      valorCentavos = 1000L,
      moeda = "BRL",
      sinal = -1,
      tipo = "compra",
      situacao = "efetivada",
      estabelecimento = "LOJA FICTICIA",
      titulo = "Compra",
      texto = "Compra R$ 10,00",
      revisar = false,
      motivosRevisaoJson = "[]",
      criadoEmMs = now,
      loteId = loteId,
    )

    dao.inserirLote(
      SyncBatchEntity("lote-enviado-antigo", "f1", "a.json", "2030-01-01T00:00:00Z", oldSentTime, SyncBatchEntity.STATUS_ENVIADO, 1, null, oldSentTime, "{}")
    )
    dao.inserirLote(
      SyncBatchEntity("lote-enviado-recente", "f2", "b.json", "2030-01-01T00:00:00Z", recentSentTime, SyncBatchEntity.STATUS_ENVIADO, 1, null, recentSentTime, "{}")
    )
    dao.inserirLote(
      SyncBatchEntity("lote-pendente-antigo", "f3", "c.json", "2030-01-01T00:00:00Z", oldSentTime, SyncBatchEntity.STATUS_PENDENTE, 1, null, null, "{}")
    )
    dao.inserirLote(
      SyncBatchEntity("lote-erro-antigo", "f4", "d.json", "2030-01-01T00:00:00Z", oldSentTime, SyncBatchEntity.STATUS_ERRO, 1, "erro", null, "{}")
    )

    dao.inserirRegistro(rec("r-antigo", "lote-enviado-antigo"))
    dao.inserirRegistro(rec("r-recente", "lote-enviado-recente"))
    dao.inserirRegistro(rec("r-pendente", "lote-pendente-antigo"))
    dao.inserirRegistro(rec("r-erro", "lote-erro-antigo"))
    dao.inserirRegistro(rec("r-sem-lote", null))

    assertEquals(1, repository.countOldSentForCleanup(now))
    val removed = repository.cleanupOldSent(now)
    assertEquals(1, removed)

    val remainingIds = dao.observarUltimos50().first().map { it.id }.toSet()
    assertEquals(setOf("r-recente", "r-pendente", "r-erro", "r-sem-lote"), remainingIds)
  }
}
