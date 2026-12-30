package com.example.ui

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.CategoriaConfigV1
import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigMobileV1
import com.example.data.ConfigRegraEntity
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoContaEntity
import com.example.data.EstadoMetaEntity
import com.example.data.EstadoRepository
import com.example.data.EstadoTransacaoEntity
import com.example.data.EventoDecisaoEntity
import com.example.domain.DadosFicticios.AGORA_MS
import com.example.domain.DadosFicticios.registro
import com.example.domain.DadosFicticios.regra
import com.example.domain.EscolhaCategoria
import com.example.domain.MotivoForaDaSoma
import com.example.domain.NaturezaMovimento
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Confirmar, ignorar, adiar e desfazer com Room em memória (dados FICTICIOS). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RevisarViewModelTest {

  private lateinit var db: AppDatabase
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var configRepository: ConfigRepository
  private lateinit var viewModel: RevisarViewModel

  /** Eventos recebidos pelo hook que liga os alertas de limite. */
  private val decididos = Channel<EventoDecisaoEntity?>(Channel.UNLIMITED)

  private val antigo = registro("antigo")
  private val novo = registro("novo", quandoMs = AGORA_MS + 1_000L)

  @Before
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    tempDir = Files.createTempDirectory("financeiro_revisar_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(
        scope = prefsScope,
        produceFile = { File(tempDir, "revisar_prefs.preferences_pb") },
      )
    )
    val decisoes = DecisoesRepository(db.decisoesDao(), prefs)
    configRepository = ConfigRepository(db.configDao(), db.decisoesDao(), decisoes)
    viewModel = RevisarViewModel(
      dao = db.financeiroDao(),
      decisoesRepository = decisoes,
      configRepository = configRepository,
      estadoRepository = EstadoRepository(db.estadoDao()),
      aoDecidir = { decididos.send(it) },
    )
  }

  @After
  fun tearDown() {
    // Cancela E ESPERA todos os escopos antes de fechar o banco, apagar a
    // pasta e resetar o Main. Cancelar sem esperar deixava corrotina de
    // fundo (Room/DataStore em IO) completar depois e retomar no
    // Dispatchers.Main concorrente com o resetMain: IllegalStateException
    // "Dispatchers.Main is used concurrently with setting it" (CI #99,
    // 2 falhas neste arquivo) e escrita do DataStore no meio da exclusao
    // da pasta (flake da release 1.11.0). Guardas de lateinit evitam que
    // um setUp incompleto mascare a falha original no tearDown.
    if (::viewModel.isInitialized) viewModel.viewModelScope.cancel()
    if (::prefsScope.isInitialized) prefsScope.cancel()
    runBlocking {
      if (::viewModel.isInitialized) viewModel.viewModelScope.coroutineContext[Job]?.join()
      if (::prefsScope.isInitialized) prefsScope.coroutineContext[Job]?.join()
    }
    if (::db.isInitialized) db.close()
    if (::tempDir.isInitialized) tempDir.deleteRecursively()
    Dispatchers.resetMain()
  }

  @Test
  fun `sem pendencias mostra fila vazia`() = runTest {
    observar()

    val estado = aguardar { !it.carregando }

    assertEquals(0, estado.total)
    assertNull(estado.atual)
  }

  @Test
  fun `confirmar grava categoria e versao e avanca a fila`() = runTest {
    importarConfig()
    inserirDois()
    observar()
    val estado = aguardar { it.atual?.registro == novo && it.escolha.configImportada }

    val categoria = EscolhaCategoria.opcoes(estado.escolha.categorias).single()
    viewModel.confirmar(novo, NaturezaMovimento.GASTO, categoria)

    val aviso = viewModel.avisos.first()
    assertEquals("Salvo no celular", aviso.mensagem)
    assertEquals(novo, aviso.desfazer)

    val depois = aguardar { it.total == 1 }
    assertEquals(antigo, depois.atual?.registro)
    // Mesmo estabelecimento: a categoria usada vira sugestão e recente.
    assertEquals("cat-exemplo", depois.escolha.sugestao?.id)
    assertEquals(listOf("cat-exemplo"), depois.escolha.recentes.map { it.id })

    val evento = eventos().single()
    assertEquals("classificacao_definida", evento.tipo)
    assertEquals("gasto", evento.natureza)
    assertEquals("cat-exemplo", evento.categoriaId)
    assertEquals("Categoria Exemplo", evento.categoriaNome)
    assertEquals(3L, evento.configVersao)
    assertEquals(evento, decididos.receive())
  }

  @Test
  fun `regra vence a ultima decisao, marca a natureza e nao grava sozinha`() = runTest {
    importarConfig(regra("regra-1", "*loja*", "cat-regra", natureza = "receita"))
    inserirDois()
    observar()

    val estado = aguardar { it.atual?.registro == novo && it.escolha.sugestaoDeRegra }
    assertEquals("cat-regra", estado.escolha.sugestao?.id)
    assertEquals(NaturezaMovimento.RECEITA, estado.escolha.naturezaSugerida)
    assertEquals(0, eventos().size)

    // A decisão do usuário contraria a regra; a pendência seguinte continua com a regra.
    val exemplo = EscolhaCategoria.opcoes(estado.escolha.categorias).first { it.id == "cat-exemplo" }
    viewModel.confirmar(novo, NaturezaMovimento.GASTO, exemplo)
    val depois = aguardar { it.total == 1 }
    assertEquals(antigo, depois.atual?.registro)
    assertEquals("cat-regra", depois.escolha.sugestao?.id)
    assertEquals(1, eventos().size)
  }

  @Test
  fun `grupo decidido nao recebe sugestao de regra no detalhe`() = runTest {
    importarConfig(regra("regra-1", "*loja*", "cat-regra"))
    db.financeiroDao().inserirRegistro(novo)
    backgroundScope.launch { viewModel.detalheState.collect {} }
    viewModel.abrirDetalhe("novo")
    val antes = viewModel.detalheState.first { it.escolha.sugestaoDeRegra }
    assertEquals("cat-regra", antes.escolha.sugestao?.id)

    val exemplo = EscolhaCategoria.opcoes(antes.escolha.categorias).first { it.id == "cat-exemplo" }
    viewModel.confirmar(novo, NaturezaMovimento.GASTO, exemplo)

    val depois = viewModel.detalheState.first { it.movimento?.decisao != null }
    assertEquals("cat-exemplo", depois.movimento?.decisao?.categoriaId)
    assertEquals(false, depois.escolha.sugestaoDeRegra)
    assertNull(depois.escolha.naturezaSugerida)
    assertEquals("cat-exemplo", depois.escolha.sugestao?.id)
  }

  @Test
  fun `regra de transferencia nao oferece atalho`() = runTest {
    importarConfig(regra("regra-1", "*loja*", "cat-entre-contas", natureza = null))
    db.financeiroDao().inserirRegistro(novo)
    observar()

    val estado = aguardar { it.escolha.sugestaoDeRegra }
    assertNull(estado.escolha.sugestao)
    assertNull(estado.escolha.naturezaSugerida)
  }

  @Test
  fun `sem configuracao salva so a natureza`() = runTest {
    db.financeiroDao().inserirRegistro(novo)
    observar()
    assertEquals(false, aguardar { it.total == 1 }.escolha.configImportada)

    viewModel.confirmar(novo, NaturezaMovimento.PAGAMENTO_FATURA, null)
    aguardar { !it.carregando && it.total == 0 }

    val evento = eventos().single()
    assertEquals("pagamento_fatura", evento.natureza)
    assertNull(evento.categoriaId)
    assertNull(evento.configVersao)
  }

  @Test
  fun `ignorar e desfazer devolvem o aviso para a tela`() = runTest {
    inserirDois()
    observar()
    aguardar { it.atual?.registro == novo }

    viewModel.ignorar(novo)
    aguardar { it.atual?.registro == antigo && it.total == 1 }

    viewModel.desfazer(novo)
    aguardar { it.atual?.registro == novo && it.total == 2 }

    assertEquals(listOf("ignorado", "desfeito"), eventos().map { it.tipo })
  }

  @Test
  fun `decidir depois vai para a proxima sem gravar evento`() = runTest {
    inserirDois()
    observar()
    val primeira = aguardar { it.total == 2 }.atual!!
    assertEquals(novo, primeira.registro)

    viewModel.decidirDepois(primeira)
    val segunda = aguardar { it.atual?.registro == antigo }
    assertEquals(2, segunda.total)

    viewModel.decidirDepois(segunda.atual!!)
    aguardar { it.atual?.registro == novo }
    assertEquals(0, eventos().size)
  }

  @Test
  fun `captura nova entra na fila sem trocar o aviso na tela`() = runTest {
    db.financeiroDao().inserirRegistro(antigo)
    observar()
    aguardar { it.atual?.registro == antigo }

    db.financeiroDao().inserirRegistro(novo)

    val estado = aguardar { it.total == 2 }
    assertEquals(antigo, estado.atual?.registro)
    assertEquals(novo, estado.fila.first().registro)
  }

  @Test
  fun `retrato importado tira da fila o que ja esta no extrato`() = runTest {
    val outro = registro("outro", valor = 2_500L)
    db.financeiroDao().inserirRegistro(novo)
    db.financeiroDao().inserirRegistro(outro)
    observar()
    aguardar { it.total == 2 }

    db.estadoDao().trocarRetrato(
      meta = EstadoMetaEntity(
        estadoVersao = 1L,
        geradoEm = "2030-01-16T12:00:00Z",
        conciliadoAte = null,
        importadoEmMs = AGORA_MS,
      ),
      contas = listOf(EstadoContaEntity("conta-1", "Conta fictícia", "Banco Inter", 0L, null)),
      transacoes = listOf(
        EstadoTransacaoEntity("tx-1", "2030-01-15", -1_000L, "Fictícia", null, "conta-1", false),
      ),
    )

    assertEquals(outro, aguardar { it.total == 1 }.atual?.registro)
    assertEquals(0, eventos().size)
  }

  @Test
  fun `detalhe mostra decisao e motivo e informa aviso removido`() = runTest {
    db.financeiroDao().inserirRegistro(novo)
    backgroundScope.launch { viewModel.detalheState.collect {} }

    viewModel.abrirDetalhe("novo")
    viewModel.detalheState.first { it.movimento?.somado == true }

    viewModel.confirmar(novo, NaturezaMovimento.TRANSFERENCIA_PROPRIA, null)
    val movimento = viewModel.detalheState.first { it.movimento?.decisao != null }.movimento
    assertEquals(NaturezaMovimento.TRANSFERENCIA_PROPRIA, movimento?.natureza)
    assertEquals(listOf(MotivoForaDaSoma.NATUREZA_NAO_SOMA), movimento?.motivosForaDaSoma)

    viewModel.abrirDetalhe("removido")
    assertNull(viewModel.detalheState.first { !it.carregando && it.movimento == null }.movimento)
  }

  @Test
  fun `progresso conta a decisao gravada e recua ao desfazer`() = runTest {
    inserirDois()
    observar()
    aguardar { it.atual?.registro == novo }

    viewModel.ignorar(novo)
    aguardar { it.total == 1 && it.decididas == 1 }

    viewModel.desfazer(novo)
    aguardar { it.total == 2 && it.decididas == 0 }
  }

  /** Mantém o estado ativo durante o teste, como a tela faz. */
  private fun TestScope.observar() {
    backgroundScope.launch { viewModel.uiState.collect {} }
  }

  private suspend fun aguardar(condicao: (RevisarUiState) -> Boolean): RevisarUiState =
    viewModel.uiState.first(condicao)

  private suspend fun inserirDois() {
    db.financeiroDao().inserirRegistro(antigo)
    db.financeiroDao().inserirRegistro(novo)
  }

  private suspend fun eventos() = db.decisoesDao().observarEventos().first()

  /** Acrescenta as categorias usadas pelos testes de regra e grava [regra]. */
  private suspend fun importarConfig(regra: ConfigRegraEntity) {
    fun categoria(id: String, tipo: String) =
      ConfigCategoriaEntity(id, "Categoria $id", null, tipo, "variavel", false)
    importarConfig()
    db.configDao().inserirCategorias(
      listOf(categoria("cat-regra", "despesa"), categoria("cat-entre-contas", "transferencia"))
    )
    db.configDao().inserirRegras(listOf(regra))
  }

  private suspend fun importarConfig() = configRepository.importar(
    ConfigMobileV1(
      schemaVersion = 1,
      configVersao = 3L,
      geradoEm = "2030-01-01T12:00:00Z",
      categorias = listOf(
        CategoriaConfigV1(
          id = "cat-exemplo",
          nome = "Categoria Exemplo",
          tipo = "despesa",
          natureza = "variavel",
          arquivada = false,
        )
      ),
      orcamento = emptyList(),
      metas = emptyList(),
    )
  )
}
