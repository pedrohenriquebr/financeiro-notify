package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PeriodosLimiteDao {

  /** Do período mais antigo para o mais novo. */
  @Query("SELECT * FROM periodos_limite ORDER BY inicio, limiteId, periodo")
  suspend fun listar(): List<PeriodoLimiteEntity>

  @Query("SELECT * FROM periodos_limite ORDER BY inicio, limiteId, periodo")
  fun observar(): Flow<List<PeriodoLimiteEntity>>

  @Transaction
  suspend fun aplicar(gravar: List<PeriodoLimiteEntity>, remover: List<PeriodoLimiteEntity>) {
    apagar(remover)
    salvar(gravar)
  }

  @Upsert
  suspend fun salvar(linhas: List<PeriodoLimiteEntity>)

  @Delete
  suspend fun apagar(linhas: List<PeriodoLimiteEntity>)

  @Query("DELETE FROM periodos_limite WHERE limiteId = :limiteId")
  suspend fun excluirDoLimite(limiteId: String)
}
