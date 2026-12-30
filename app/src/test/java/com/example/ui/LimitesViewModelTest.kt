package com.example.ui

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.AppPreferencesStore
import com.example.data.CategoriaConfigV1
import com.example.data.ConfigMetaEntity
import com.example.data.ConfigMobileV1
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoRepository
import com.example.data.LimitesRepository
import com.example.data.MetaConfigV1
import com.example.domain.CategoriaLimite
import com.example.domain.DadosFicticios.AGORA_MS
import com.example.domain.DadosFicticios.registro
import com.example.domain.FormularioLimite
import com.example.domain.Limite
import com.example.domain.ModeloLimite
import com.example.domain.ModoMetaDiaria
import com.example.domain.NaturezaMovimento
import com.example.domain.PeriodoLimite
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import java.time.Instant
import java.time.ZoneOffset

/** Limites do DAO à tela, com Room em memória (dados FICTICIOS). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LimitesViewModelTest {

  private lateinit var db: AppDatabase
  private lateinit var prefsScope: CoroutineScope
  private lateinit var tempDir: File
  private lateinit var decisoes: DecisoesRepository
  private lateinit var configRepository: ConfigRepository
  private lateinit var limitesRepository: LimitesRepository
  private lateinit var viewModel: LimitesViewModel
  private var falharAoGravar = false

  @Before
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    tempDir = Files.createTempDirectory("financeiro_limites_test").toFile()
    prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(
        scope = prefsScope,
        produceFile = { File(tempDir, "limites_prefs.preferences_pb") },
      )
    )
    decisoes = DecisoesRepository(db.decisoesDao(), prefs)
    configRepository = ConfigRepository(db.configDao(), db.decisoesDao(), decisoes)
    limitesRepository = LimitesRepository(
      db.limitesDao(),
      nowProvider = { if (falharAoGravar) error("falha ficticia") else AGORA_MS },
    )
    viewModel = LimitesViewModel(
      dao = db.financeiroDao(),
      decisoesRepository = decisoes,
      configRepository = configRepository,
      estadoRepository = EstadoRepository(db.estadoDao()),
      limitesRepository = limitesRepository,
      relogio = { Instant.ofEpochMilli(AGORA_MS).atZone(ZoneOffset.ofHours(-3)) },
    )
  }

  @After
  fun tearDown() {
    // Cancela E ESPERA todos os escopos antes de fechar o banco, apagar a
    // pasta e resetar o Main. Cancelar sem esperar deixava corrotina de
    // fundo (Room/DataStore em IO) completar depois e retomar no
    // Dispatchers.Main concorrente com o resetMain: IllegalStateException
    // "Dispatchers.Main is used concurrently with setting it" (CI #99,
    // 2 falhas no RevisarViewModelTest) e escrita do DataStore no meio da exclusao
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
  fun `criar dia a dia grava e aparece no topo com o gasto do mes`() = runTest {
    val compra = registro("compra")
    db.financeiroDao().inserirRegistro(compra)
    decisoes.registrarClassificacao(compra, NaturezaMovimento.GASTO)
    observar()

    viewModel.criar(ModeloLimite.DIA_A_DIA)
    alterar { it.copy(valor = "1.800,00") }
    viewModel.salvar()
    assertEquals("Limite salvo no celular", viewModel.mensagens.first())
    assertNull(viewModel.edicao)

    val destaque = aguardar { it.painel.destaques.isNotEmpty() }.painel.destaques.single()
    assertEquals(180_000L, destaque.limite.valorCentavos)
    assertEquals(1_000L, destaque.confirmadoCentavos)
    assertEquals(1_000L, destaque.confirmadoHojeCentavos)
  }

  @Test
  fun `formulario com erro nao grava e continua aberto`() = runTest {
    viewModel.criar(ModeloLimite.EM_BRANCO)
    viewModel.salvar()

    assertTrue(viewModel.edicao!!.mostrarErros)
    assertEquals(emptyList<Limite>(), limites())
  }

  @Test
  fun `editar substitui categorias e excluir apaga tudo`() = runTest {
    limitesRepository.salvar(
      FormularioLimite(
        nome = "Exemplo",
        valor = "100",
        categorias = listOf(CategoriaLimite("a", "A"), CategoriaLimite("b", "B")),
      )
    )
    val criado = limites().single()
    assertEquals(AGORA_MS, criado.criadoEmMs)

    viewModel.editar(criado)
    alterar {
      it.copy(
        nome = "Outro",
        periodo = PeriodoLimite.SEMANAL,
        categorias = listOf(CategoriaLimite("b", "B")),
        limiares = "50, 100",
        ativo = false,
      )
    }
    viewModel.salvar()
    viewModel.mensagens.first()

    val editado = limites().single()
    assertEquals(
      criado.copy(
        nome = "Outro",
        periodo = PeriodoLimite.SEMANAL,
        categorias = listOf(CategoriaLimite("b", "B")),
        limiares = listOf(50, 100),
        ativo = false,
      ),
      editado,
    )

    viewModel.editar(editado)
    viewModel.excluir()
    assertEquals("Limite excluído", viewModel.mensagens.first())
    assertEquals(emptyList<Limite>(), limites())
    db.query("SELECT COUNT(*) FROM limite_categorias", null).use { cursor ->
      cursor.moveToFirst()
      assertEquals(0, cursor.getInt(0))
    }
  }

  @Test
  fun `copia local de meta nao altera o desktop e sobrevive a reimportacao`() = runTest {
    importar(versao = 1L, metas = listOf(MetaConfigV1("m-1", "Viagem", 500_000L, "2030-12-31")))
    val meta = ConfigMetaEntity("m-1", "Viagem", 500_000L, "2030-12-31")
    observar()
    assertNull(aguardar { it.painel.metas.isNotEmpty() }.painel.metas.single().limiteLocalId)

    viewModel.configurarMeta(meta)
    alterar {
      it.copy(
        nome = "Viagem no celular",
        valor = "300",
        modoMeta = ModoMetaDiaria.FIXA,
        metaFixa = "10",
        categorias = listOf(CategoriaLimite("cat-exemplo", "Categoria Exemplo")),
      )
    }
    viewModel.salvar()
    viewModel.mensagens.first()

    val copia = limites().single()
    assertEquals("m-1", copia.metaDesktopId)
    assertEquals("2030-12-31", copia.prazoMeta)
    assertEquals(listOf(meta), db.configDao().listarMetas())
    aguardar { it.painel.metas.singleOrNull()?.limiteLocalId == copia.id }

    // A meta muda e depois some no desktop; a cópia fica como estava.
    importar(versao = 2L, metas = listOf(MetaConfigV1("m-1", "Outra", 1L, "2031-01-01")))
    assertEquals(listOf(copia), limites())
    importar(versao = 3L, metas = emptyList())
    assertEquals(listOf(copia), limites())
    aguardar { it.painel.metas.isEmpty() && it.painel.limites.size == 1 }
  }

  @Test
  fun `sem alteracao fecha sem perguntar`() = runTest {
    viewModel.criar(ModeloLimite.DIA_A_DIA)
    viewModel.pedirFechar()

    assertNull(viewModel.edicao)
    assertFalse(viewModel.confirmarDescarte)
  }

  @Test
  fun `alterado pergunta antes de fechar`() = runTest {
    viewModel.criar(ModeloLimite.DIA_A_DIA)
    alterar { it.copy(valor = "10,00") }
    viewModel.pedirFechar()

    assertTrue(viewModel.confirmarDescarte)
    viewModel.continuarEditando()
    assertEquals("10,00", viewModel.edicao!!.formulario.valor)
    viewModel.pedirFechar()
    viewModel.fechar()
    assertNull(viewModel.edicao)
    assertFalse(viewModel.confirmarDescarte)
  }

  @Test
  fun `falha ao salvar mantem o que foi digitado`() = runTest {
    viewModel.criar(ModeloLimite.DIA_A_DIA)
    alterar { it.copy(valor = "10,00") }
    falharAoGravar = true
    viewModel.salvar()

    assertEquals("Não foi possível salvar. Tente de novo.", viewModel.mensagens.first())
    assertTrue(viewModel.edicao!!.alterado)
  }

  @Test
  fun `trocar de aba nao perde a edicao`() = runTest {
    val navegacao = Navegacao()
    navegacao.abrirLimites()
    viewModel.criar(ModeloLimite.DIA_A_DIA)
    alterar { it.copy(valor = "10,00") }

    navegacao.abrirAba(AppTab.HOME)
    navegacao.abrirLimites()

    assertEquals("10,00", viewModel.edicao!!.formulario.valor)
    assertTrue(viewModel.edicao!!.alterado)
  }

  /** Mantém o estado ativo durante o teste, como a tela faz. */
  private fun TestScope.observar() {
    backgroundScope.launch { viewModel.uiState.collect {} }
  }

  private suspend fun aguardar(condicao: (LimitesUiState) -> Boolean): LimitesUiState =
    viewModel.uiState.first(condicao)

  private fun alterar(mudanca: (FormularioLimite) -> FormularioLimite) =
    viewModel.alterar(mudanca(viewModel.edicao!!.formulario))

  private suspend fun limites() = limitesRepository.observarLimites().first()

  private suspend fun importar(versao: Long, metas: List<MetaConfigV1>) = configRepository.importar(
    ConfigMobileV1(
      schemaVersion = 1,
      configVersao = versao,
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
      metas = metas,
    )
  )
}
