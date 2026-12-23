package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [
    NotificationRecordEntity::class,
    SyncBatchEntity::class,
  ],
  version = 1,
  exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun financeiroDao(): FinanceiroDao

  companion object {
    const val DB_NAME = "financeiro_notificacoes.db"

    fun criar(context: Context): AppDatabase {
      return Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        DB_NAME,
      ).build()
    }
  }
}
