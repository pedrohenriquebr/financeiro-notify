package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.domain.GrupoAvisos
import com.example.domain.NaturezaMovimento
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Eventos de decisão e sua proteção na limpeza, com Room em memória (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DecisoesRepositoryRoomTest {

  private lateinit var db: AppDatabase
  private lateinit var dao: FinanceiroDao
  private lateinit var decisoesDao: DecisoesDao
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var prefs: AppPreferencesStore
  private lateinit var repository: DecisoesRepository

  private var agoraMs = 2_000_000_000_000L

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    dao = db.financeiroDao()
    decisoesDao = db.decisoesDao()

    tempDir = Files.createTempDirectory("financeiro_decisoes_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val ds = PreferenceDataStoreFactory.create(
      scope = prefsScope,
      produceFile = { File(tempDir, "decisoes_prefs.preferences_pb") },
    )
    prefs = AppPreferencesStore(ds)
    repository = DecisoesRepository(dao = decisoesDao, prefs = prefs, nowProvider = { agoraMs })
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
  fun `decisao vale para todos os registros do grupo`() = runTest {
    val primeiro = registro("r-1", chave = "grupo-a")
    val repetido = registro("r-2", chave = "grupo-a")
    val outro = registro("r-3", chave = "grupo-b")
    listOf(primeiro, repetido, outro).forEach { dao.inserirRegistro(it) }

    val evento = repository.registrarClassificacao(
      registro = primeiro,
      natureza = NaturezaMovimento.GASTO,
      categoriaId = "cat-ficticia",
      categoriaNome = "Categoria Exemplo",
      configVersao = 7L,
      nota = "nota de exemplo",
    )

    assertEquals("r-1", evento.registroId)
    assertEquals("gasto", evento.natureza)
    assertEquals(EventoDecisaoEntity.STATUS_PENDENTE, evento.statusEnvio)
    assertNull(evento.enviadoEmMs)

    val vigentes = repository.observarDecisoesVigentes().first()
    val gravados = dao.observarUltimos50().first().associateBy { it.id }
    assertEquals(evento, vigentes[GrupoAvisos.grupoId(gravados.getValue("r-1"))])
    assertEquals(evento, vigentes[GrupoAvisos.grupoId(gravados.getValue("r-2"))])
    assertNull(vigentes[GrupoAvisos.grupoId(gravados.getValue("r-3"))])
  }

  @Test
  fun `corrigir ignorar e desfazer geram novos eventos sem alterar os anteriores`() = runTest {
    val registro = registro("r-1", chave = "grupo-a")

    val original = repository.registrarClassificacao(registro, NaturezaMovimento.GASTO)
    agoraMs += 1000L
    val correcao = repository.registrarClassificacao(registro, NaturezaMovimento.TRANSFERENCIA_PROPRIA)
    assertEquals(correcao, repository.observarDecisoesVigentes().first()[GrupoAvisos.grupoId(registro)])

    agoraMs += 1000L
    val ignorado = repository.registrarIgnorado(registro)
    assertNull(ignorado.natureza)
    assertEquals(ignorado, repository.observarDecisoesVigentes().first()[GrupoAvisos.grupoId(registro)])

    agoraMs += 1000L
    val desfeito = repository.registrarDesfeito(registro)
    assertNull(desfeito.natureza)
    assertNull(repository.observarDecisoesVigentes().first()[GrupoAvisos.grupoId(registro)])

    assertEquals(
      listOf(original, correcao, ignorado, desfeito),
      decisoesDao.observarEventos().first(),
    )
  }

  @Test
  fun `vigentes antes do evento ignoram os posteriores mesmo com o relogio atrasado`() = runTest {
    val a = registro("r-1", chave = "grupo-a")
    val b = registro("r-2", chave = "grupo-b")
    val primeiro = repository.registrarClassificacao(a, NaturezaMovimento.GASTO)
    agoraMs -= 60_000L
    val segundo = repository.registrarClassificacao(b, NaturezaMovimento.GASTO)
    val correcao = repository.registrarClassificacao(b, NaturezaMovimento.RESERVA)

    val (antes, agora) = repository.vigentesAntesEAgora(segundo)

    assertEquals(mapOf(primeiro.grupoId to primeiro), antes)
    assertEquals(mapOf(primeiro.grupoId to primeiro, correcao.grupoId to correcao), agora)
  }

  @Test
  fun `sequencia cresce entre grupos e o dispositivo permanece o mesmo`() = runTest {
    val eventos = listOf(
      repository.registrarClassificacao(registro("r-1", "grupo-a"), NaturezaMovimento.GASTO),
      repository.registrarIgnorado(registro("r-2", "grupo-b")),
      repository.registrarDesfeito(registro("r-1", "grupo-a")),
    )

    assertEquals(listOf(1L, 2L, 3L), eventos.map { it.sequencia })
    assertEquals(setOf(prefs.obterOuCriarDispositivoId()), eventos.map { it.dispositivoId }.toSet())
    assertEquals(3, eventos.map { it.eventoId }.toSet().size)
  }

  @Test
  fun `registros concorrentes nao repetem sequencia`() = runTest {
    val eventos = (1..20).map { i ->
      async(Dispatchers.IO) { repository.registrarIgnorado(registro("r-$i", "grupo-$i")) }
    }.awaitAll()

    assertEquals((1L..20L).toList(), eventos.map { it.sequencia }.sorted())
    assertEquals(1, eventos.map { it.dispositivoId }.toSet().size)
  }

  @Test
  fun `relogio atrasado nao faz a decisao antiga prevalecer`() = runTest {
    val registro = registro("r-1", chave = "grupo-a")
    val original = repository.registrarClassificacao(registro, NaturezaMovimento.GASTO)
    agoraMs -= 60_000L
    val correcao = repository.registrarClassificacao(registro, NaturezaMovimento.RECEITA)

    assertEquals(original.criadoEmMs, correcao.criadoEmMs)
    assertEquals(correcao, repository.observarDecisoesVigentes().first()[GrupoAvisos.grupoId(registro)])
  }

  @Test
  fun `limpeza preserva grupo com decisao pendente e libera depois do envio`() = runTest {
    val captura = CaptureRepository(dao = dao, prefs = prefs, nowProvider = { agoraMs })
    inserirLoteAntigo()
    val decidido = registro("r-decidido", "grupo-decidido", loteId = "lote-antigo")
    dao.inserirRegistro(decidido)
    dao.inserirRegistro(registro("r-mesmo-grupo", "grupo-decidido", loteId = "lote-antigo"))
    dao.inserirRegistro(registro("r-sem-decisao", "grupo-livre", loteId = "lote-antigo"))
    val evento = repository.registrarClassificacao(decidido, NaturezaMovimento.GASTO)

    assertEquals(1, captura.countOldSentForCleanup())
    assertEquals(1, captura.cleanupOldSent())
    assertEquals(
      setOf("r-decidido", "r-mesmo-grupo"),
      dao.observarUltimos50().first().map { it.id }.toSet(),
    )
    assertTrue(dao.buscarLotePorId("lote-antigo") != null)
    assertEquals(listOf(evento), decisoesDao.observarEventos().first())

    assertEquals(1, decisoesDao.marcarEnviados(listOf(evento.eventoId), agoraMs))

    assertEquals(2, captura.countOldSentForCleanup())
    assertEquals(2, captura.cleanupOldSent())
    assertTrue(dao.observarUltimos50().first().isEmpty())
    assertNull(dao.buscarLotePorId("lote-antigo"))
    // O evento sobrevive à limpeza e só os campos de envio mudaram.
    assertEquals(
      listOf(evento.copy(statusEnvio = EventoDecisaoEntity.STATUS_ENVIADO, enviadoEmMs = agoraMs)),
      decisoesDao.observarEventos().first(),
    )
  }

  @Test
  fun `decisao nao alcanca outro valor da mesma chave`() = runTest {
    val compra = registro("r-1", chave = "chave-a", valorCentavos = 1000L)
    val outraCompra = registro("r-2", chave = "chave-a", valorCentavos = 2500L)

    val evento = repository.registrarClassificacao(compra, NaturezaMovimento.GASTO)
    val vigentes = repository.observarDecisoesVigentes().first()
    assertEquals("chave-a", evento.chaveNotificacao)
    assertEquals(evento, vigentes[GrupoAvisos.grupoId(compra)])
    assertNull(vigentes[GrupoAvisos.grupoId(outraCompra)])

    // O ajuste de relógio atrasado só considera eventos do próprio grupo.
    agoraMs -= 60_000L
    val outroEvento = repository.registrarIgnorado(outraCompra)
    assertEquals(agoraMs, outroEvento.criadoEmMs)
    assertEquals(
      mapOf(
        GrupoAvisos.grupoId(compra) to evento,
        GrupoAvisos.grupoId(outraCompra) to outroEvento,
      ),
      repository.observarDecisoesVigentes().first(),
    )
  }

  @Test
  fun `registro sem valor e agrupado so pela chave`() = runTest {
    val semValor = registro("r-1", chave = "chave-a", valorCentavos = null)
    val comValor = registro("r-2", chave = "chave-a")

    val evento = repository.registrarIgnorado(semValor)

    assertEquals("chave-a", evento.grupoId)
    val vigentes = repository.observarDecisoesVigentes().first()
    assertEquals(evento, vigentes["chave-a"])
    assertNull(vigentes[GrupoAvisos.grupoId(comValor)])
  }

  @Test
  fun `limpeza protege so o grupo com decisao pendente e nao outro da mesma chave`() = runTest {
    val captura = CaptureRepository(dao = dao, prefs = prefs, nowProvider = { agoraMs })
    inserirLoteAntigo()
    val decidido = registro("r-decidido", "chave-a", loteId = "lote-antigo")
    val semValorDecidido =
      registro("r-sem-valor-decidido", "chave-b", loteId = "lote-antigo", valorCentavos = null)
    listOf(
      decidido,
      registro("r-mesmo-grupo", "chave-a", loteId = "lote-antigo"),
      registro("r-outro-valor", "chave-a", loteId = "lote-antigo", valorCentavos = 2500L),
      registro("r-outro-sinal", "chave-a", loteId = "lote-antigo", sinal = 1),
      registro("r-sem-valor", "chave-a", loteId = "lote-antigo", valorCentavos = null),
      semValorDecidido,
      registro("r-com-valor", "chave-b", loteId = "lote-antigo"),
    ).forEach { dao.inserirRegistro(it) }
    repository.registrarClassificacao(decidido, NaturezaMovimento.GASTO)
    repository.registrarIgnorado(semValorDecidido)

    assertEquals(4, captura.countOldSentForCleanup())
    assertEquals(4, captura.cleanupOldSent())
    assertEquals(
      setOf("r-decidido", "r-mesmo-grupo", "r-sem-valor-decidido"),
      dao.observarUltimos50().first().map { it.id }.toSet(),
    )
  }

  private suspend fun inserirLoteAntigo() {
    val enviadoEmMs = agoraMs - 100L * 24L * 60L * 60L * 1000L
    dao.inserirLote(
      SyncBatchEntity(
        loteId = "lote-antigo",
        driveFileId = "arquivo-ficticio",
        nomeArquivo = "exemplo.json",
        geradoEm = "2030-01-01T00:00:00Z",
        geradoEmMs = enviadoEmMs,
        status = SyncBatchEntity.STATUS_ENVIADO,
        tentativas = 1,
        ultimoErro = null,
        enviadoEmMs = enviadoEmMs,
        payloadJson = "{}",
      )
    )
  }

  private fun registro(
    id: String,
    chave: String,
    loteId: String? = null,
    valorCentavos: Long? = 1000L,
    sinal: Int? = -1,
  ) = NotificationRecordEntity(
    id = id,
    conteudoHash = "h-$id",
    chaveNotificacao = chave,
    banco = "inter",
    pacote = "br.com.intermedium",
    quandoMs = 1_894_701_800_000L,
    dataHora = "2030-01-15T10:00:00.000-03:00",
    valorCentavos = valorCentavos,
    moeda = "BRL",
    sinal = sinal,
    tipo = "compra",
    situacao = "efetivada",
    estabelecimento = "LOJA FICTICIA",
    titulo = "Compra",
    texto = "Compra R$ 10,00",
    revisar = false,
    motivosRevisaoJson = "[]",
    criadoEmMs = 1_894_701_800_000L,
    loteId = loteId,
  )
}
