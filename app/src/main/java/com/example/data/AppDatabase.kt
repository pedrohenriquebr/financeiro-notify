package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    NotificationRecordEntity::class,
    SyncBatchEntity::class,
    EventoDecisaoEntity::class,
    ConfigCategoriaEntity::class,
    ConfigOrcamentoEntity::class,
    ConfigMetaEntity::class,
    ConfigEstadoEntity::class,
    EstadoContaEntity::class,
    EstadoTransacaoEntity::class,
    EstadoMetaEntity::class,
    LimiteEntity::class,
    LimiteCategoriaEntity::class,
    AlertaLimiteEntity::class,
    ConfigRegraEntity::class,
    LembreteAlmocoEntity::class,
    EstadoEventoEntity::class,
    PeriodoLimiteEntity::class,
  ],
  version = 12,
  exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun financeiroDao(): FinanceiroDao
  abstract fun decisoesDao(): DecisoesDao
  abstract fun configDao(): ConfigDao
  abstract fun estadoDao(): EstadoDao
  abstract fun limitesDao(): LimitesDao
  abstract fun alertasLimiteDao(): AlertasLimiteDao
  abstract fun periodosLimiteDao(): PeriodosLimiteDao
  abstract fun lembreteAlmocoDao(): LembreteAlmocoDao

  companion object {
    const val DB_NAME = "financeiro_notificacoes.db"

    /**
     * v1 -> v2: só adiciona eventos_decisao e seus índices; registros e lotes não são tocados.
     * O SQL precisa corresponder a [EventoDecisaoEntity], pois o Room valida o esquema ao abrir.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `eventos_decisao` (
            `eventoId` TEXT NOT NULL,
            `dispositivoId` TEXT NOT NULL,
            `sequencia` INTEGER NOT NULL,
            `criadoEmMs` INTEGER NOT NULL,
            `tipo` TEXT NOT NULL,
            `registroId` TEXT NOT NULL,
            `chaveNotificacao` TEXT NOT NULL,
            `grupoId` TEXT NOT NULL,
            `natureza` TEXT,
            `categoriaId` TEXT,
            `categoriaNome` TEXT,
            `configVersao` INTEGER,
            `nota` TEXT,
            `statusEnvio` TEXT NOT NULL,
            `enviadoEmMs` INTEGER,
            PRIMARY KEY(`eventoId`)
          )
          """.trimIndent()
        )
        db.execSQL(
          "CREATE UNIQUE INDEX IF NOT EXISTS `index_eventos_decisao_dispositivoId_sequencia` " +
            "ON `eventos_decisao` (`dispositivoId`, `sequencia`)"
        )
        db.execSQL(
          "CREATE INDEX IF NOT EXISTS `index_eventos_decisao_grupoId_criadoEmMs` " +
            "ON `eventos_decisao` (`grupoId`, `criadoEmMs`)"
        )
        db.execSQL(
          "CREATE INDEX IF NOT EXISTS `index_eventos_decisao_statusEnvio_sequencia` " +
            "ON `eventos_decisao` (`statusEnvio`, `sequencia`)"
        )
      }
    }

    /**
     * v2 -> v3: só adiciona as tabelas config_* da configuração do desktop, vazias.
     * O SQL precisa corresponder às entidades de ConfigEntities.kt.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `config_categorias` (
            `id` TEXT NOT NULL,
            `nome` TEXT NOT NULL,
            `paiId` TEXT,
            `tipo` TEXT NOT NULL,
            `natureza` TEXT NOT NULL,
            `arquivada` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `config_orcamento` (
            `categoriaId` TEXT NOT NULL,
            `itemNome` TEXT NOT NULL,
            `ano` INTEGER NOT NULL,
            `mes` INTEGER NOT NULL,
            `planejadoCentavos` INTEGER NOT NULL,
            PRIMARY KEY(`categoriaId`, `itemNome`, `ano`, `mes`)
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `config_metas` (
            `id` TEXT NOT NULL,
            `nome` TEXT NOT NULL,
            `alvoCentavos` INTEGER NOT NULL,
            `prazo` TEXT NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `config_estado` (
            `id` INTEGER NOT NULL,
            `configVersao` INTEGER NOT NULL,
            `geradoEm` TEXT NOT NULL,
            `importadoEmMs` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
      }
    }

    /**
     * v3 -> v4: só adiciona as tabelas estado_* do retrato oficial do desktop, vazias.
     * O SQL precisa corresponder às entidades de EstadoEntities.kt.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `estado_contas` (
            `id` TEXT NOT NULL,
            `apelido` TEXT NOT NULL,
            `banco` TEXT,
            `saldoCentavos` INTEGER NOT NULL,
            `conciliadoAte` TEXT,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `estado_transacoes` (
            `id` TEXT NOT NULL,
            `data` TEXT NOT NULL,
            `valorCentavos` INTEGER NOT NULL,
            `descricao` TEXT NOT NULL,
            `categoriaId` TEXT,
            `contaId` TEXT,
            `transferencia` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL(
          "CREATE INDEX IF NOT EXISTS `index_estado_transacoes_data` " +
            "ON `estado_transacoes` (`data`)"
        )
        db.execSQL(
          "CREATE INDEX IF NOT EXISTS `index_estado_transacoes_contaId` " +
            "ON `estado_transacoes` (`contaId`)"
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `estado_meta` (
            `id` INTEGER NOT NULL,
            `estadoVersao` INTEGER NOT NULL,
            `geradoEm` TEXT NOT NULL,
            `conciliadoAte` TEXT,
            `importadoEmMs` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
      }
    }

    /**
     * v4 -> v5: só adiciona as tabelas dos limites criados no celular, vazias.
     * O SQL precisa corresponder às entidades de LimiteEntities.kt.
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `limites` (
            `id` TEXT NOT NULL,
            `nome` TEXT NOT NULL,
            `periodo` TEXT NOT NULL,
            `valorCentavos` INTEGER NOT NULL,
            `alertas` INTEGER NOT NULL,
            `limiares` TEXT NOT NULL,
            `modoMeta` TEXT NOT NULL,
            `metaFixaCentavos` INTEGER,
            `tetoMetaCentesimos` INTEGER,
            `ativo` INTEGER NOT NULL,
            `metaDesktopId` TEXT,
            `prazoMeta` TEXT,
            `criadoEmMs` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `limite_categorias` (
            `limiteId` TEXT NOT NULL,
            `categoriaId` TEXT NOT NULL,
            `categoriaNome` TEXT NOT NULL,
            PRIMARY KEY(`limiteId`, `categoriaId`),
            FOREIGN KEY(`limiteId`) REFERENCES `limites`(`id`)
              ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent()
        )
      }
    }

    /**
     * v5 -> v6: só adiciona o registro dos alertas de limite, vazio.
     * O SQL precisa corresponder a [AlertaLimiteEntity].
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `alertas_limite` (
            `limiteId` TEXT NOT NULL,
            `serie` TEXT NOT NULL,
            `janelaInicio` TEXT NOT NULL,
            `limiar` INTEGER NOT NULL,
            `estado` TEXT NOT NULL,
            `enviadoEmMs` INTEGER NOT NULL,
            `audivel` INTEGER NOT NULL,
            PRIMARY KEY(`limiteId`, `serie`, `janelaInicio`, `limiar`)
          )
          """.trimIndent()
        )
      }
    }

    /**
     * v6 -> v7: só adiciona a origem do limite; os existentes viram manuais.
     * O padrão precisa corresponder ao de [LimiteEntity.origem].
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `limites` ADD COLUMN `origem` TEXT NOT NULL DEFAULT 'manual'")
      }
    }

    /**
     * v7 -> v8: só adiciona as regras de categorização do desktop, vazias.
     * O SQL precisa corresponder a [ConfigRegraEntity].
     */
    val MIGRATION_7_8 = object : Migration(7, 8) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `config_regras` (
            `id` TEXT NOT NULL,
            `padrao` TEXT NOT NULL,
            `tipoPadrao` TEXT NOT NULL,
            `categoriaId` TEXT NOT NULL,
            `natureza` TEXT,
            `sinal` INTEGER,
            `prioridade` INTEGER NOT NULL,
            `ativa` INTEGER NOT NULL,
            `minCentavos` INTEGER,
            `maxCentavos` INTEGER,
            `contaId` TEXT,
            `ordem` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
      }
    }

    /**
     * v8 -> v9: só adiciona o lembrete de almoço, vazio (vale o padrão).
     * O SQL precisa corresponder a [LembreteAlmocoEntity].
     */
    val MIGRATION_8_9 = object : Migration(8, 9) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `lembrete_almoco` (
            `id` INTEGER NOT NULL,
            `ligado` INTEGER NOT NULL,
            `horario` TEXT NOT NULL,
            `dias` TEXT NOT NULL,
            `categoriaId` TEXT,
            `limiteId` TEXT,
            `editadoNoCelular` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
      }
    }

    /**
     * v9 -> v10: marca de edição no celular nos limites (os existentes ficam sem ela) e a tabela
     * das decisões do retrato, vazia. O SQL precisa corresponder a [LimiteEntity.editadoNoCelular]
     * e a [EstadoEventoEntity].
     */
    val MIGRATION_9_10 = object : Migration(9, 10) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `limites` ADD COLUMN `editadoNoCelular` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `estado_eventos` (
            `eventoId` TEXT NOT NULL,
            `situacao` TEXT NOT NULL,
            `motivo` TEXT,
            PRIMARY KEY(`eventoId`)
          )
          """.trimIndent()
        )
      }
    }

    /**
     * v10 -> v11: só adiciona a origem da transação do retrato; as existentes ficam sem ela
     * (null), como num retrato anterior ao campo. O SQL precisa corresponder a
     * [EstadoTransacaoEntity.origem].
     */
    val MIGRATION_10_11 = object : Migration(10, 11) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `estado_transacoes` ADD COLUMN `origem` INTEGER")
      }
    }

    /**
     * v11 -> v12: só adiciona os períodos dos limites (dívida visível), vazios.
     * O SQL precisa corresponder a [PeriodoLimiteEntity].
     */
    val MIGRATION_11_12 = object : Migration(11, 12) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `periodos_limite` (
            `limiteId` TEXT NOT NULL,
            `periodo` TEXT NOT NULL,
            `inicio` TEXT NOT NULL,
            `valorCentavos` INTEGER NOT NULL,
            `categoriaIds` TEXT NOT NULL,
            `ativo` INTEGER NOT NULL,
            `fechado` INTEGER NOT NULL,
            `excessoCentavos` INTEGER NOT NULL,
            `abatidoCentavos` INTEGER NOT NULL,
            PRIMARY KEY(`limiteId`, `periodo`, `inicio`)
          )
          """.trimIndent()
        )
      }
    }

    fun criar(context: Context): AppDatabase {
      return Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        DB_NAME,
      )
        .addMigrations(
          MIGRATION_1_2,
          MIGRATION_2_3,
          MIGRATION_3_4,
          MIGRATION_4_5,
          MIGRATION_5_6,
          MIGRATION_6_7,
          MIGRATION_7_8,
          MIGRATION_8_9,
          MIGRATION_9_10,
          MIGRATION_10_11,
          MIGRATION_11_12,
        )
        .build()
    }
  }
}
