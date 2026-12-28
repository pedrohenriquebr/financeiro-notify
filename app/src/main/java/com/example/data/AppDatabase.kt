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
  ],
  version = 2,
  exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun financeiroDao(): FinanceiroDao
  abstract fun decisoesDao(): DecisoesDao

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

    fun criar(context: Context): AppDatabase {
      return Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        DB_NAME,
      )
        .addMigrations(MIGRATION_1_2)
        .build()
    }
  }
}
