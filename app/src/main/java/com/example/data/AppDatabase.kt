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
  ],
  version = 3,
  exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun financeiroDao(): FinanceiroDao
  abstract fun decisoesDao(): DecisoesDao
  abstract fun configDao(): ConfigDao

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

    fun criar(context: Context): AppDatabase {
      return Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        DB_NAME,
      )
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
        .build()
    }
  }
}
