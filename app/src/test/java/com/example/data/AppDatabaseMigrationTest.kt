package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy

/**
 * Migrações da v1 à v12 (dados FICTICIOS).
 *
 * O banco v1 é montado em arquivo com o SQL do esquema exportado (schemas/.../1.json), lido do
 * disco porque testes unitários rodam com o módulo app como diretório de trabalho. Assim não é
 * preciso room-testing nem copiar o esquema para assets. A abertura usa AppDatabase.criar, o
 * mesmo caminho do app: o Room executa a migração e valida todas as tabelas contra as entidades.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppDatabaseMigrationTest {

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    context.deleteDatabase(AppDatabase.DB_NAME)
  }

  @After
  fun tearDown() {
    context.deleteDatabase(AppDatabase.DB_NAME)
  }

  @Test
  fun `migracao preserva registros e lotes e cria a tabela de eventos`() = runTest {
    criarBancoV1()

    val db = AppDatabase.criar(context)
    try {
      val dao = db.financeiroDao()
      assertEquals(
        listOf(REGISTRO_SEM_LOTE, REGISTRO_COM_LOTE),
        dao.observarUltimos50().first(),
      )
      assertEquals(LOTE, dao.buscarLotePorId(LOTE.loteId))

      val decisoesDao = db.decisoesDao()
      assertEquals(emptyList<EventoDecisaoEntity>(), decisoesDao.observarEventos().first())
      val gravado = decisoesDao.inserirComProximaSequencia(EVENTO)
      assertEquals(1L, gravado.sequencia)
      assertEquals(listOf(gravado), decisoesDao.observarEventos().first())
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v2 preserva registros e eventos e cria a configuracao vazia`() = runTest {
    criarBancoV2()

    val db = AppDatabase.criar(context)
    try {
      val dao = db.financeiroDao()
      assertEquals(listOf(REGISTRO_SEM_LOTE, REGISTRO_COM_LOTE), dao.observarUltimos50().first())
      assertEquals(LOTE, dao.buscarLotePorId(LOTE.loteId))
      assertEquals(listOf(EVENTO), db.decisoesDao().observarEventos().first())

      val configDao = db.configDao()
      assertEquals(
        ConfigLocal(null, emptyList(), emptyList(), emptyList()),
        configDao.lerConfiguracao(),
      )

      val estado = ConfigEstadoEntity(
        configVersao = 1L,
        geradoEm = "2030-01-15T13:00:00Z",
        importadoEmMs = 1_894_702_100_000L,
      )
      val categorias = listOf(
        ConfigCategoriaEntity("c-1", "Exemplo", null, "despesa", "variavel", false),
      )
      val orcamento = listOf(ConfigOrcamentoEntity("c-1", "Exemplo", 2030, 1, 1_000L))
      val metas = listOf(ConfigMetaEntity("m-1", "Meta exemplo", 2_000L, "2030-12-31"))
      configDao.trocarConfiguracao(estado, categorias, orcamento, metas)
      assertEquals(
        ConfigLocal(estado, categorias, orcamento, metas),
        configDao.lerConfiguracao(),
      )
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v3 preserva a configuracao e cria o retrato vazio`() = runTest {
    criarBancoV3()

    val db = AppDatabase.criar(context)
    try {
      val dao = db.financeiroDao()
      assertEquals(listOf(REGISTRO_SEM_LOTE, REGISTRO_COM_LOTE), dao.observarUltimos50().first())
      assertEquals(LOTE, dao.buscarLotePorId(LOTE.loteId))
      assertEquals(listOf(EVENTO), db.decisoesDao().observarEventos().first())
      assertEquals(
        listOf(ConfigCategoriaEntity("c-1", "Exemplo", null, "despesa", "variavel", false)),
        db.configDao().listarCategorias(),
      )

      val estadoDao = db.estadoDao()
      assertEquals(EstadoLocal(null, emptyList(), emptyList()), estadoDao.lerRetrato())

      val meta = EstadoMetaEntity(
        estadoVersao = 1L,
        geradoEm = "2030-01-15T13:00:00Z",
        conciliadoAte = null,
        importadoEmMs = 1_894_702_100_000L,
      )
      val contas = listOf(EstadoContaEntity("conta-1", "Conta exemplo", null, 1_000L, "2030-01-14"))
      val transacoes = listOf(
        EstadoTransacaoEntity("tx-1", "2030-01-14", -100L, "Exemplo", "c-1", "conta-1", false),
      )
      estadoDao.trocarRetrato(meta, contas, transacoes)
      assertEquals(EstadoLocal(meta, contas, transacoes), estadoDao.lerRetrato())
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v4 preserva o retrato e cria os limites vazios`() = runTest {
    criarBancoV4()

    val db = AppDatabase.criar(context)
    try {
      val dao = db.financeiroDao()
      assertEquals(listOf(REGISTRO_SEM_LOTE, REGISTRO_COM_LOTE), dao.observarUltimos50().first())
      assertEquals(LOTE, dao.buscarLotePorId(LOTE.loteId))
      assertEquals(listOf(EVENTO), db.decisoesDao().observarEventos().first())
      assertEquals(listOf("c-1"), db.configDao().listarCategorias().map { it.id })
      assertEquals(
        listOf(EstadoContaEntity("conta-1", "Conta exemplo", null, 1_000L, null)),
        db.estadoDao().lerRetrato().contas,
      )

      val limitesDao = db.limitesDao()
      assertEquals(emptyList<LimiteComCategorias>(), limitesDao.observarLimites().first())

      val limite = LimiteEntity(
        id = "limite-1",
        nome = "Exemplo",
        periodo = "mensal",
        valorCentavos = 1_000L,
        alertas = true,
        limiares = "80,100",
        modoMeta = "nenhuma",
        metaFixaCentavos = null,
        tetoMetaCentesimos = null,
        ativo = true,
        metaDesktopId = null,
        prazoMeta = null,
        criadoEmMs = 1L,
      )
      val categorias = listOf(LimiteCategoriaEntity("limite-1", "c-1", "Exemplo"))
      limitesDao.salvar(limite, categorias)
      assertEquals(
        listOf(LimiteComCategorias(limite, categorias)),
        limitesDao.observarLimites().first(),
      )
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v5 preserva os limites e cria os alertas vazios`() = runTest {
    criarBancoV5()

    val db = AppDatabase.criar(context)
    try {
      val dao = db.financeiroDao()
      assertEquals(listOf(REGISTRO_SEM_LOTE, REGISTRO_COM_LOTE), dao.observarUltimos50().first())
      assertEquals(LOTE, dao.buscarLotePorId(LOTE.loteId))
      assertEquals(listOf(EVENTO), db.decisoesDao().observarEventos().first())
      assertEquals(listOf("c-1"), db.configDao().listarCategorias().map { it.id })
      assertEquals(listOf("conta-1"), db.estadoDao().lerRetrato().contas.map { it.id })
      val limite = db.limitesDao().observarLimites().first().single()
      assertEquals("limite-1", limite.limite.id)
      assertEquals(1_000L, limite.limite.valorCentavos)
      assertEquals(listOf(LimiteCategoriaEntity("limite-1", "c-1", "Exemplo")), limite.categorias)

      val alertasDao = db.alertasLimiteDao()
      assertEquals(emptyList<AlertaLimiteEntity>(), alertasDao.listar())

      val adiado = AlertaLimiteEntity(
        limiteId = "limite-1",
        serie = "periodo",
        janelaInicio = "2030-01-01",
        limiar = 80,
        estado = "adiado",
        enviadoEmMs = 1_000L,
        audivel = false,
      )
      val antigo = adiado.copy(janelaInicio = "2029-01-01", enviadoEmMs = 1L)
      alertasDao.aplicar(listOf(adiado, antigo), emptyList(), limparAntesDeMs = 0L)
      assertEquals(listOf(antigo, adiado), alertasDao.listar())

      // Mesma chave: o adiado vira enviado; o antigo sai na limpeza.
      val enviado = adiado.copy(estado = "enviado", enviadoEmMs = 2_000L, audivel = true)
      alertasDao.aplicar(listOf(enviado), emptyList(), limparAntesDeMs = 500L)
      assertEquals(listOf(enviado), alertasDao.listar())

      alertasDao.aplicar(emptyList(), listOf(enviado), limparAntesDeMs = 0L)
      assertEquals(emptyList<AlertaLimiteEntity>(), alertasDao.listar())
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v6 preserva limites e alertas e marca os limites como manuais`() = runTest {
    criarBancoV6()

    val db = AppDatabase.criar(context)
    try {
      assertEquals(listOf(EVENTO), db.decisoesDao().observarEventos().first())
      assertEquals(listOf("c-1"), db.configDao().listarCategorias().map { it.id })

      val limite = LimiteEntity(
        id = "limite-1",
        nome = "Exemplo",
        periodo = "mensal",
        valorCentavos = 1_000L,
        alertas = true,
        limiares = "80,100",
        modoMeta = "nenhuma",
        metaFixaCentavos = null,
        tetoMetaCentesimos = null,
        ativo = true,
        metaDesktopId = null,
        prazoMeta = null,
        criadoEmMs = 1L,
        origem = "manual",
      )
      val categorias = listOf(LimiteCategoriaEntity("limite-1", "c-1", "Exemplo"))
      assertEquals(
        listOf(LimiteComCategorias(limite, categorias)),
        db.limitesDao().observarLimites().first(),
      )

      val alerta = AlertaLimiteEntity(
        limiteId = "limite-1",
        serie = "periodo",
        janelaInicio = "2030-01-01",
        limiar = 80,
        estado = "enviado",
        enviadoEmMs = 1_000L,
        audivel = true,
      )
      assertEquals(listOf(alerta), db.alertasLimiteDao().listar())
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v7 preserva a configuracao e os limites e cria as regras vazias`() = runTest {
    criarBancoV7()

    val db = AppDatabase.criar(context)
    try {
      assertEquals(listOf(EVENTO), db.decisoesDao().observarEventos().first())
      assertEquals(listOf("conta-1"), db.estadoDao().lerRetrato().contas.map { it.id })
      assertEquals(1, db.alertasLimiteDao().listar().size)

      val configDao = db.configDao()
      val antes = configDao.lerConfiguracao()
      assertEquals(listOf("c-1"), antes.categorias.map { it.id })
      assertEquals("importado", antes.limites.single().limite.origem)
      assertEquals(emptyList<ConfigRegraEntity>(), antes.regras)

      // Cobre as colunas preenchidas e as nulas.
      val cheia = ConfigRegraEntity(
        id = "regra-1",
        padrao = "*exemplo*",
        tipoPadrao = "wildcard",
        categoriaId = "c-1",
        natureza = "gasto",
        sinal = -1,
        prioridade = 10,
        ativa = true,
        minCentavos = 1L,
        maxCentavos = 2L,
        contaId = "conta-1",
        ordem = 0,
      )
      val nula = cheia.copy(
        id = "regra-2",
        natureza = null,
        sinal = null,
        ativa = false,
        minCentavos = null,
        maxCentavos = null,
        contaId = null,
        ordem = 1,
      )
      configDao.inserirRegras(listOf(nula, cheia))
      assertEquals(listOf(cheia, nula), configDao.listarRegras())
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v8 preserva as regras e cria o lembrete vazio`() = runTest {
    criarBancoV8()

    val db = AppDatabase.criar(context)
    try {
      val configDao = db.configDao()
      val antes = configDao.lerConfiguracao()
      assertEquals(listOf("regra-1"), antes.regras.map { it.id })
      assertEquals(listOf("limite-1"), antes.limites.map { it.limite.id })
      assertEquals(null, antes.lembreteAlmoco)

      // Cobre as colunas preenchidas e as nulas.
      val cheio = LembreteAlmocoEntity(
        ligado = true,
        horario = "12:00",
        dias = "seg,ter",
        categoriaId = "c-1",
        limiteId = "limite-1",
        editadoNoCelular = true,
      )
      val lembreteDao = db.lembreteAlmocoDao()
      lembreteDao.gravar(cheio)
      assertEquals(cheio, lembreteDao.buscar())
      val nulo = cheio.copy(categoriaId = null, limiteId = null, editadoNoCelular = false)
      lembreteDao.gravar(nulo)
      assertEquals(nulo, lembreteDao.buscar())
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v9 preserva os limites sem marca de edicao e cria as decisoes vazias`() = runTest {
    criarBancoV9()

    val db = AppDatabase.criar(context)
    try {
      val limite = db.configDao().listarLimites().single().limite
      assertEquals("limite-1", limite.id)
      assertEquals("importado", limite.origem)
      assertEquals(false, limite.editadoNoCelular)
      assertEquals(listOf("conta-1"), db.estadoDao().lerRetrato().contas.map { it.id })

      val estadoDao = db.estadoDao()
      assertEquals(emptyList<EstadoEventoEntity>(), estadoDao.observarEventos().first())
      val eventos = listOf(
        EstadoEventoEntity("evento-1", EstadoEventoEntity.APLICADO, null),
        EstadoEventoEntity("evento-2", EstadoEventoEntity.PENDENTE, "Motivo fictício"),
      )
      estadoDao.inserirEventos(eventos)
      assertEquals(eventos, estadoDao.observarEventos().first())
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v10 preserva o retrato e a origem nasce nula`() = runTest {
    criarBancoV10()

    val db = AppDatabase.criar(context)
    try {
      val estadoDao = db.estadoDao()
      assertEquals(listOf("conta-1"), estadoDao.lerRetrato().contas.map { it.id })
      assertEquals(listOf(null), estadoDao.lerRetrato().transacoes.map { it.origem })

      // E a coluna nova grava e lê a origem, inclusive a de quarentena.
      val meta = EstadoMetaEntity(
        estadoVersao = 1L,
        geradoEm = "2030-01-15T13:00:00Z",
        conciliadoAte = null,
        importadoEmMs = 1_894_702_100_000L,
      )
      val transacoes = listOf(
        EstadoTransacaoEntity(
          "tx-quarentena", "2030-01-14", -100L, "Exemplo", "c-1", "conta-1", false, origem = 4,
        ),
      )
      estadoDao.trocarRetrato(meta, estadoDao.lerRetrato().contas, transacoes)
      assertEquals(transacoes, estadoDao.lerRetrato().transacoes)
    } finally {
      db.close()
    }
  }

  @Test
  fun `migracao da v11 preserva o retrato e cria os periodos vazios`() = runTest {
    criarBancoV10()
    SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null).use {
      AppDatabase.MIGRATION_10_11.migrate(comoSupport(it))
      it.version = 11
    }

    val db = AppDatabase.criar(context)
    try {
      assertEquals(listOf("tx-1"), db.estadoDao().lerRetrato().transacoes.map { it.id })
      assertEquals(emptyList<PeriodoLimiteEntity>(), db.periodosLimiteDao().listar())
    } finally {
      db.close()
    }
  }

  /** Banco v9 com a migração 9 -> 10 do app aplicada e uma transação do retrato gravada. */
  private fun criarBancoV10() {
    criarBancoV9()
    val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null)
    try {
      AppDatabase.MIGRATION_9_10.migrate(comoSupport(db))
      db.execSQL(
        """
        INSERT INTO estado_transacoes (id, data, valorCentavos, descricao, categoriaId, contaId,
          transferencia)
        VALUES ('tx-1', '2030-01-14', -100, 'Exemplo', 'c-1', 'conta-1', 0)
        """.trimIndent()
      )
      db.version = 10
    } finally {
      db.close()
    }
  }

  /** Banco v8 com a migração 8 -> 9 do app aplicada. */
  private fun criarBancoV9() {
    criarBancoV8()
    val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null)
    try {
      AppDatabase.MIGRATION_8_9.migrate(comoSupport(db))
      db.version = 9
    } finally {
      db.close()
    }
  }

  /** Banco v7 com a migração 7 -> 8 do app aplicada e uma regra gravada. */
  private fun criarBancoV8() {
    criarBancoV7()
    val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null)
    try {
      AppDatabase.MIGRATION_7_8.migrate(comoSupport(db))
      db.execSQL(
        """
        INSERT INTO config_regras (id, padrao, tipoPadrao, categoriaId, prioridade, ativa, ordem)
        VALUES ('regra-1', '*exemplo*', 'wildcard', 'c-1', 10, 1, 0)
        """.trimIndent()
      )
      db.version = 8
    } finally {
      db.close()
    }
  }

  /** Banco v6 com a migração 6 -> 7 do app aplicada e o limite marcado como importado. */
  private fun criarBancoV7() {
    criarBancoV6()
    val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null)
    try {
      AppDatabase.MIGRATION_6_7.migrate(comoSupport(db))
      db.execSQL("UPDATE limites SET origem = 'importado'")
      db.version = 7
    } finally {
      db.close()
    }
  }

  /** Banco v5 com a migração 5 -> 6 do app aplicada e um alerta gravado. */
  private fun criarBancoV6() {
    criarBancoV5()
    val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null)
    try {
      AppDatabase.MIGRATION_5_6.migrate(comoSupport(db))
      db.execSQL(
        """
        INSERT INTO alertas_limite (limiteId, serie, janelaInicio, limiar, estado, enviadoEmMs,
          audivel)
        VALUES ('limite-1', 'periodo', '2030-01-01', 80, 'enviado', 1000, 1)
        """.trimIndent()
      )
      db.version = 6
    } finally {
      db.close()
    }
  }

  /** Banco v4 com a migração 4 -> 5 do app aplicada e um limite gravado. */
  private fun criarBancoV5() {
    criarBancoV4()
    val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null)
    try {
      AppDatabase.MIGRATION_4_5.migrate(comoSupport(db))
      db.execSQL(
        """
        INSERT INTO limites (id, nome, periodo, valorCentavos, alertas, limiares, modoMeta, ativo,
          criadoEmMs)
        VALUES ('limite-1', 'Exemplo', 'mensal', 1000, 1, '80,100', 'nenhuma', 1, 1)
        """.trimIndent()
      )
      db.execSQL(
        """
        INSERT INTO limite_categorias (limiteId, categoriaId, categoriaNome)
        VALUES ('limite-1', 'c-1', 'Exemplo')
        """.trimIndent()
      )
      db.version = 5
    } finally {
      db.close()
    }
  }

  /** Banco v3 com a migração 3 -> 4 do app aplicada e uma conta gravada. */
  private fun criarBancoV4() {
    criarBancoV3()
    val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null)
    try {
      AppDatabase.MIGRATION_3_4.migrate(comoSupport(db))
      db.execSQL(
        """
        INSERT INTO estado_contas (id, apelido, banco, saldoCentavos, conciliadoAte)
        VALUES ('conta-1', 'Conta exemplo', NULL, 1000, NULL)
        """.trimIndent()
      )
      db.version = 4
    } finally {
      db.close()
    }
  }

  /** Banco v2 com a migração 2 -> 3 do app aplicada e uma categoria gravada. */
  private fun criarBancoV3() {
    criarBancoV2()
    val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null)
    try {
      AppDatabase.MIGRATION_2_3.migrate(comoSupport(db))
      db.execSQL(
        """
        INSERT INTO config_categorias (id, nome, paiId, tipo, natureza, arquivada)
        VALUES ('c-1', 'Exemplo', NULL, 'despesa', 'variavel', 0)
        """.trimIndent()
      )
      db.version = 3
    } finally {
      db.close()
    }
  }

  /** Banco v1 com a migração 1 -> 2 do app aplicada e um evento gravado. */
  private fun criarBancoV2() {
    criarBancoV1()
    val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(AppDatabase.DB_NAME), null)
    try {
      AppDatabase.MIGRATION_1_2.migrate(comoSupport(db))
      db.execSQL(
        """
        INSERT INTO eventos_decisao (eventoId, dispositivoId, sequencia, criadoEmMs, tipo,
          registroId, chaveNotificacao, grupoId, natureza, statusEnvio)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """.trimIndent(),
        arrayOf<Any?>(
          EVENTO.eventoId, EVENTO.dispositivoId, EVENTO.sequencia, EVENTO.criadoEmMs, EVENTO.tipo,
          EVENTO.registroId, EVENTO.chaveNotificacao, EVENTO.grupoId, EVENTO.natureza,
          EVENTO.statusEnvio,
        ),
      )
      db.version = 2
    } finally {
      db.close()
    }
  }

  /** A migração só usa execSQL(String); qualquer outra chamada falha o teste. */
  private fun comoSupport(db: SQLiteDatabase): SupportSQLiteDatabase =
    Proxy.newProxyInstance(
      SupportSQLiteDatabase::class.java.classLoader,
      arrayOf<Class<*>>(SupportSQLiteDatabase::class.java),
    ) { _, metodo, argumentos ->
      check(metodo.name == "execSQL" && argumentos.size == 1) { "Chamada inesperada: ${metodo.name}" }
      db.execSQL(argumentos[0] as String)
      null
    } as SupportSQLiteDatabase

  private fun criarBancoV1() {
    val esquema = Json.parseToJsonElement(File(ESQUEMA_V1).readText())
      .jsonObject.getValue("database").jsonObject
    val arquivo = context.getDatabasePath(AppDatabase.DB_NAME)
    arquivo.parentFile?.mkdirs()

    val db = SQLiteDatabase.openOrCreateDatabase(arquivo, null)
    try {
      for (entidade in esquema.getValue("entities").jsonArray.map { it.jsonObject }) {
        val tabela = entidade.getValue("tableName").jsonPrimitive.content
        val indices = entidade.getValue("indices").jsonArray.map { it.jsonObject }
        (listOf(entidade) + indices).forEach { item ->
          val sql = item.getValue("createSql").jsonPrimitive.content
          db.execSQL(sql.replace("\${TABLE_NAME}", tabela))
        }
      }
      esquema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }

      inserirLoteV1(db, LOTE)
      inserirRegistroV1(db, REGISTRO_COM_LOTE)
      inserirRegistroV1(db, REGISTRO_SEM_LOTE)
      db.version = 1
    } finally {
      db.close()
    }
  }

  private fun inserirLoteV1(db: SQLiteDatabase, lote: SyncBatchEntity) {
    db.execSQL(
      """
      INSERT INTO lotes (loteId, driveFileId, nomeArquivo, geradoEm, geradoEmMs, status,
        tentativas, ultimoErro, enviadoEmMs, payloadJson)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """.trimIndent(),
      arrayOf<Any?>(
        lote.loteId, lote.driveFileId, lote.nomeArquivo, lote.geradoEm, lote.geradoEmMs,
        lote.status, lote.tentativas, lote.ultimoErro, lote.enviadoEmMs, lote.payloadJson,
      ),
    )
  }

  private fun inserirRegistroV1(db: SQLiteDatabase, r: NotificationRecordEntity) {
    db.execSQL(
      """
      INSERT INTO registros (id, conteudoHash, chaveNotificacao, banco, pacote, quandoMs,
        dataHora, valorCentavos, moeda, sinal, tipo, situacao, estabelecimento, titulo, texto,
        revisar, motivosRevisaoJson, criadoEmMs, loteId)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """.trimIndent(),
      arrayOf<Any?>(
        r.id, r.conteudoHash, r.chaveNotificacao, r.banco, r.pacote, r.quandoMs,
        r.dataHora, r.valorCentavos, r.moeda, r.sinal, r.tipo, r.situacao, r.estabelecimento,
        r.titulo, r.texto, if (r.revisar) 1 else 0, r.motivosRevisaoJson, r.criadoEmMs, r.loteId,
      ),
    )
  }

  private companion object {
    const val ESQUEMA_V1 = "schemas/com.example.data.AppDatabase/1.json"

    val LOTE = SyncBatchEntity(
      loteId = "lote-ficticio",
      driveFileId = "arquivo-ficticio",
      nomeArquivo = "exemplo.json",
      geradoEm = "2030-01-15T13:00:00Z",
      geradoEmMs = 1_894_701_900_000L,
      status = SyncBatchEntity.STATUS_ENVIADO,
      tentativas = 1,
      ultimoErro = null,
      enviadoEmMs = 1_894_701_950_000L,
      payloadJson = """{"exemplo":true}""",
    )

    val REGISTRO_COM_LOTE = NotificationRecordEntity(
      id = "r-com-lote",
      conteudoHash = "h-1",
      chaveNotificacao = "grupo-a",
      banco = "inter",
      pacote = "br.com.intermedium",
      quandoMs = 1_894_701_800_000L,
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
      criadoEmMs = 1_894_701_800_000L,
      loteId = "lote-ficticio",
    )

    /** Cobre as colunas nulas e o booleano verdadeiro. */
    val REGISTRO_SEM_LOTE = REGISTRO_COM_LOTE.copy(
      id = "r-sem-lote",
      conteudoHash = "h-2",
      chaveNotificacao = "grupo-b",
      quandoMs = 1_894_701_860_000L,
      valorCentavos = null,
      moeda = null,
      sinal = null,
      estabelecimento = null,
      revisar = true,
      motivosRevisaoJson = """["motivo_ficticio"]""",
      loteId = null,
    )

    val EVENTO = EventoDecisaoEntity(
      eventoId = "evento-ficticio",
      dispositivoId = "dispositivo-ficticio",
      sequencia = 0L,
      criadoEmMs = 1_894_702_000_000L,
      tipo = "classificacao_definida",
      registroId = "r-com-lote",
      chaveNotificacao = "grupo-a",
      grupoId = "grupo-a|v1000|s-1",
      natureza = "gasto",
      categoriaId = null,
      categoriaNome = null,
      configVersao = null,
      nota = null,
    )
  }
}
