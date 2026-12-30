package com.example.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.domain.DiaSemana
import com.example.domain.FormularioLimite
import com.example.domain.LembreteAlmoco
import com.example.domain.Limite
import com.example.domain.NaturezaMovimento
import com.example.domain.OrigemLimite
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
import org.junit.Assert.assertNotNull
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
import java.time.LocalTime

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
  private lateinit var limitesRepository: LimitesRepository
  private lateinit var lembretes: LembreteAlmocoRepository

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
    limitesRepository = LimitesRepository(db.limitesDao(), nowProvider = { AGORA })
    lembretes = LembreteAlmocoRepository(db.lembreteAlmocoDao())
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
  fun `previa nao grava e a confirmacao grava tudo`() = runTest {
    val previa = importador.preparar(arquivo(ConfigFixture.texto()))
    assertEquals(4, previa.resumo.novas.size)
    assertNull(repository.observarEstado().first())
    assertEquals(emptyList<ConfigCategoriaEntity>(), repository.observarCategorias().first())

    repository.importar(previa.config)

    assertEquals(
      ConfigEstadoEntity(configVersao = 12L, geradoEm = "2026-12-28T12:00:00Z", importadoEmMs = AGORA),
      repository.observarEstado().first(),
    )
    assertEquals(5, repository.observarCategorias().first().size)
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
  fun `importacao cria o limite pronto com alertas`() = runTest {
    val previa = importador.preparar(arquivo(ConfigFixture.texto()))
    assertEquals("1 limite criado", previa.resumo.textoLimites)
    assertEquals(emptyList<Limite>(), limites())

    repository.importar(previa.config)

    val esperado = LimiteEntity(
      id = "limite-comida-fora",
      nome = "Comida fora",
      periodo = "semanal",
      valorCentavos = 10_000L,
      alertas = true,
      limiares = "80,100",
      modoMeta = "nenhuma",
      metaFixaCentavos = null,
      tetoMetaCentesimos = 150,
      ativo = true,
      metaDesktopId = null,
      prazoMeta = null,
      criadoEmMs = AGORA,
      origem = "importado",
    )
    val categoria = LimiteCategoriaEntity(
      limiteId = "limite-comida-fora",
      categoriaId = "11111111-1111-4111-8111-111111111111",
      categoriaNome = "Alimentação",
    )
    assertEquals(
      listOf(LimiteComCategorias(esperado, listOf(categoria))),
      db.configDao().listarLimites(),
    )
  }

  @Test
  fun `reimportar atualiza pelo ID sem duplicar`() = runTest {
    val fixture = importarFixture()
    val original = db.configDao().listarLimites().single()
    val cafe = fixture.categorias.first { it.nome == "Café" }
    val igual = fixture.copy(configVersao = 13L)
    assertEquals("Nenhuma mudança nos limites.", repository.resumir(igual).textoLimites)

    val nova = igual.copy(
      limites = listOf(
        LimiteConfigV1(
          id = "limite-comida-fora",
          nome = "Nome novo",
          periodo = "mensal",
          valorCentavos = 20_000L,
          categoriaIds = listOf(cafe.id),
          alertas = false,
          limiares = listOf(50),
          modoMeta = "fixa",
          metaFixaCentavos = 700L,
          tetoMetaCentesimos = null,
          pausado = true,
        ),
      ),
    )
    assertEquals("1 limite atualizado", repository.resumir(nova).textoLimites)
    repository.importar(nova)

    val esperado = original.limite.copy(
      nome = "Nome novo",
      periodo = "mensal",
      valorCentavos = 20_000L,
      alertas = false,
      limiares = "50",
      modoMeta = "fixa",
      metaFixaCentavos = 700L,
      tetoMetaCentesimos = null,
      ativo = false,
    )
    val categoria = LimiteCategoriaEntity("limite-comida-fora", cafe.id, "Café")
    assertEquals(
      listOf(LimiteComCategorias(esperado, listOf(categoria))),
      db.configDao().listarLimites(),
    )
  }

  @Test
  fun `importacao preserva os limites manuais`() = runTest {
    // Mesmo nome do limite do arquivo: só o ID identifica.
    limitesRepository.salvar(FormularioLimite(nome = "Comida fora", valor = "50,00"))
    val manual = limites().single()
    assertEquals(OrigemLimite.MANUAL, manual.origem)

    importarFixture()

    val depois = limites()
    assertEquals(2, depois.size)
    assertEquals(manual, depois.single { it.id == manual.id })
  }

  @Test
  fun `limite importado que sumiu do arquivo e mantido`() = runTest {
    val fixture = importarFixture()
    val antes = limites()
    assertEquals(1, antes.size)

    val semLimites = fixture.copy(configVersao = 13L, limites = emptyList())
    assertNull(repository.resumir(semLimites).textoLimites)
    repository.importar(semLimites)

    assertEquals(antes, limites())
  }

  @Test
  fun `limite editado no celular nao e sobrescrito e o resumo avisa`() = runTest {
    val fixture = importarFixture()

    limitesRepository.salvar(FormularioLimite.de(limites().single()).copy(valor = "300,00"))
    val editado = db.configDao().listarLimites().single()
    assertEquals(30_000L, editado.limite.valorCentavos)
    assertEquals("importado", editado.limite.origem)
    assertTrue(editado.limite.editadoNoCelular)

    val cafe = fixture.categorias.first { it.nome == "Café" }
    val nova = fixture.copy(
      configVersao = 13L,
      limites = listOf(
        fixture.limites.single().copy(valorCentavos = 20_000L, categoriaIds = listOf(cafe.id)),
      ),
    )
    assertEquals(
      "Limites mantidos como estão no celular (1): Comida fora",
      repository.resumir(nova).textoLimites,
    )
    repository.importar(nova)

    // Nem os campos nem as categorias do limite mudam.
    assertEquals(listOf(editado), db.configDao().listarLimites())

    // A proteção continua nas importações e edições seguintes.
    limitesRepository.salvar(FormularioLimite.de(limites().single()).copy(valor = "310,00"))
    repository.importar(nova.copy(configVersao = 14L))
    assertEquals(31_000L, limites().single().valorCentavos)
  }

  @Test
  fun `limite manual com o mesmo ID do arquivo e preservado`() = runTest {
    limitesRepository.salvar(
      FormularioLimite(
        id = "limite-comida-fora",
        criadoEmMs = AGORA,
        nome = "Meu limite",
        valor = "50,00",
      )
    )
    val manual = db.configDao().listarLimites().single()
    assertFalse(manual.limite.editadoNoCelular)

    val previa = importador.preparar(arquivo(ConfigFixture.texto()))
    assertEquals(
      "Limites mantidos como estão no celular (1): Meu limite",
      previa.resumo.textoLimites,
    )
    repository.importar(previa.config)

    assertEquals(listOf(manual), db.configDao().listarLimites())
  }

  @Test
  fun `importacao automatica ignora versao igual ou antiga sem gravar`() = runTest {
    val fixture = importarFixture()
    val anterior = db.configDao().lerConfiguracao()

    assertEquals(
      ResultadoImportacaoConfig.IGNORADO_VERSAO_IGUAL,
      repository.importarAutomatico(fixture.copy(metas = emptyList())),
    )
    assertEquals(
      ResultadoImportacaoConfig.IGNORADO_VERSAO_ANTIGA,
      repository.importarAutomatico(fixture.copy(configVersao = 11L, metas = emptyList())),
    )
    assertEquals(anterior, db.configDao().lerConfiguracao())
  }

  @Test
  fun `importacao automatica grava versao nova preservando o limite editado`() = runTest {
    val fixture = importarFixture()
    limitesRepository.salvar(FormularioLimite.de(limites().single()).copy(valor = "300,00"))

    val nova = fixture.copy(configVersao = 13L, metas = emptyList())
    assertEquals(ResultadoImportacaoConfig.IMPORTADO, repository.importarAutomatico(nova))

    assertEquals(13L, repository.observarEstado().first()?.configVersao)
    assertEquals(emptyList<ConfigMetaEntity>(), repository.observarMetas().first())
    assertEquals(30_000L, limites().single().valorCentavos)
  }

  @Test
  fun `falha ao gravar limite desfaz a importacao inteira`() = runTest {
    val fixture = importarFixture()
    val anterior = db.configDao().lerConfiguracao()

    // Categoria inexistente, sem passar pela validação: falha depois de gravar o primeiro limite.
    val limite = fixture.limites.single()
    val comFalha = fixture.copy(
      configVersao = 13L,
      limites = listOf(
        limite.copy(valorCentavos = 1L),
        limite.copy(id = "limite-com-falha", categoriaIds = listOf("x")),
      ),
    )
    val erro = runCatching { repository.importar(comFalha) }.exceptionOrNull()

    assertNotNull(erro)
    assertEquals(anterior, db.configDao().lerConfiguracao())
  }

  @Test
  fun `importacao grava as regras e a seguinte troca o conjunto inteiro`() = runTest {
    val previa = importador.preparar(arquivo(ConfigFixture.texto()))
    assertEquals("3 regras importadas", previa.resumo.textoRegras)
    repository.importar(previa.config)

    val regras = regras()
    assertEquals(listOf("regra-1", "regra-2", "regra-3"), regras.map { it.id })
    assertEquals(
      ConfigRegraEntity(
        id = "regra-1",
        padrao = "*UBER*",
        tipoPadrao = "wildcard",
        categoriaId = "55555555-5555-4555-8555-555555555555",
        natureza = "gasto",
        sinal = -1,
        prioridade = 10,
        ativa = true,
        minCentavos = null,
        maxCentavos = null,
        contaId = null,
        ordem = 0,
      ),
      regras.first(),
    )

    val segunda = previa.config.regras!![1].copy(padrao = "outro", ativa = false)
    val nova = previa.config.copy(configVersao = 13L, regras = listOf(segunda))
    assertEquals("1 regra importada", repository.resumir(nova).textoRegras)
    repository.importar(nova)

    val unica = regras().single()
    assertEquals("regra-2", unica.id)
    assertEquals("outro", unica.padrao)
    assertEquals(false, unica.ativa)
    assertEquals(0, unica.ordem)
  }

  @Test
  fun `arquivo sem o campo mantem as regras e lista vazia apaga todas`() = runTest {
    val fixture = importarFixture()
    val antes = regras()
    assertEquals(3, antes.size)

    val semCampo = fixture.copy(configVersao = 13L, regras = null)
    assertNull(repository.resumir(semCampo).textoRegras)
    repository.importar(semCampo)
    assertEquals(antes, regras())

    val vazia = fixture.copy(configVersao = 14L, regras = emptyList())
    assertEquals("0 regras importadas", repository.resumir(vazia).textoRegras)
    repository.importar(vazia)
    assertEquals(emptyList<ConfigRegraEntity>(), regras())
  }

  @Test
  fun `falha ao gravar regra desfaz a importacao inteira`() = runTest {
    val fixture = importarFixture()
    val anterior = db.configDao().lerConfiguracao()

    // ID repetido, sem passar pela validação: falha depois de apagar as regras atuais.
    val regra = fixture.regras!!.first()
    val comFalha = fixture.copy(configVersao = 13L, metas = emptyList(), regras = listOf(regra, regra))
    val erro = runCatching { repository.importar(comFalha) }.exceptionOrNull()

    assertNotNull(erro)
    assertEquals(anterior, db.configDao().lerConfiguracao())
  }

  @Test
  fun `importacao aplica o lembrete de almoco e o arquivo sem o campo o mantem`() = runTest {
    assertEquals(LembreteAlmoco(), lembretes.ler())

    val doArquivo = arquivoComLembrete(versao = 12L, horario = "11:30", dias = listOf("sex", "seg"))
    assertEquals("Lembrete de almoço: seg/sex 11:30", repository.resumir(doArquivo).textoLembrete)
    repository.importar(doArquivo)

    val importado = LembreteAlmoco(
      ligado = true,
      horario = LocalTime.of(11, 30),
      dias = setOf(DiaSemana.SEGUNDA, DiaSemana.SEXTA),
      categoriaId = ALIMENTACAO,
      limiteId = "limite-comida-fora",
      editadoNoCelular = false,
    )
    assertEquals(importado, lembretes.ler())

    val semCampo = doArquivo.copy(configVersao = 13L, lembreteAlmoco = null)
    assertNull(repository.resumir(semCampo).textoLembrete)
    repository.importar(semCampo)
    assertEquals(importado, lembretes.ler())

    // Sem edição no celular, o próximo arquivo com o campo troca o lembrete.
    repository.importar(arquivoComLembrete(versao = 14L, horario = "13:00"))
    assertEquals(LocalTime.of(13, 0), lembretes.ler().horario)
  }

  @Test
  fun `lembrete editado no celular nao e trocado e o resumo avisa`() = runTest {
    importarFixture()
    lembretes.setHorario(LocalTime.of(13, 15))
    lembretes.alternarDia(DiaSemana.QUINTA)
    val editado = lembretes.ler()
    assertTrue(editado.editadoNoCelular)

    val nova = arquivoComLembrete(versao = 13L, horario = "11:30", limiteId = null)
    assertEquals(
      "Lembrete de almoço: mantido o alterado no celular (seg/ter/qua/qui/sex 13:15). " +
        "O do arquivo (seg/ter/qua/sex 11:30) não será aplicado.",
      repository.resumir(nova).textoLembrete,
    )
    repository.importar(nova)
    // Só as referências, que não se editam no celular, seguem o arquivo.
    assertEquals(editado.copy(limiteId = null), lembretes.ler())

    // A proteção continua nas importações seguintes, até ser desligada em Ajustes.
    repository.importar(nova.copy(configVersao = 14L))
    assertEquals(LocalTime.of(13, 15), lembretes.ler().horario)

    lembretes.liberarImportacao()
    assertEquals(LocalTime.of(13, 15), lembretes.ler().horario)
    val seguinte = nova.copy(configVersao = 15L)
    assertEquals(
      "Lembrete de almoço: seg/ter/qua/sex 11:30",
      repository.resumir(seguinte).textoLembrete,
    )
    repository.importar(seguinte)
    assertEquals(LocalTime.of(11, 30), lembretes.ler().horario)
  }

  @Test
  fun `lembrete desligado no celular antes da primeira importacao continua desligado`() = runTest {
    lembretes.setLigado(false)

    importarFixture()

    assertFalse(lembretes.ler().ligado)
  }

  @Test
  fun `arquivo igual a edicao do celular encerra a protecao`() = runTest {
    importarFixture()
    lembretes.setHorario(LocalTime.of(13, 0))

    val igual = arquivoComLembrete(versao = 13L, horario = "13:00")
    assertEquals("Lembrete de almoço: seg/ter/qua/sex 13:00", repository.resumir(igual).textoLembrete)
    repository.importar(igual)

    assertFalse(lembretes.ler().editadoNoCelular)
  }

  @Test
  fun `edicao sem mudanca nao protege e o ultimo dia nao sai`() = runTest {
    importarFixture()
    lembretes.setLigado(true)
    lembretes.setHorario(LocalTime.NOON)
    assertFalse(lembretes.ler().editadoNoCelular)

    listOf(DiaSemana.SEGUNDA, DiaSemana.TERCA, DiaSemana.QUARTA, DiaSemana.SEXTA)
      .forEach { lembretes.alternarDia(it) }
    assertEquals(setOf(DiaSemana.SEXTA), lembretes.ler().dias)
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

  private suspend fun limites(): List<Limite> = limitesRepository.observarLimites().first()

  private suspend fun regras(): List<ConfigRegraEntity> = repository.observarRegras().first()

  private fun arquivoComLembrete(
    versao: Long,
    horario: String,
    dias: List<String> = listOf("seg", "ter", "qua", "sex"),
    limiteId: String? = "limite-comida-fora",
  ): ConfigMobileV1 = ConfigContract.interpretar(ConfigFixture.texto()).copy(
    configVersao = versao,
    lembreteAlmoco = LembreteAlmocoConfigV1(
      ligado = true,
      horario = horario,
      dias = dias,
      categoriaId = ALIMENTACAO,
      limiteId = limiteId,
    ),
  )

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
    const val ALIMENTACAO = "11111111-1111-4111-8111-111111111111"
  }
}
