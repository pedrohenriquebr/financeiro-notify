package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/** Gravação somente por [aplicar]; os demais métodos de escrita existem só para ele. */
@Dao
interface AlertasLimiteDao {

  @Query("SELECT * FROM alertas_limite ORDER BY enviadoEmMs, limiteId, serie, limiar")
  suspend fun listar(): List<AlertaLimiteEntity>

  /** Grava o resultado de uma avaliação e limpa os registros anteriores a [limparAntesDeMs]. */
  @Transaction
  suspend fun aplicar(
    gravar: List<AlertaLimiteEntity>,
    remover: List<AlertaLimiteEntity>,
    limparAntesDeMs: Long,
  ) {
    apagar(remover)
    inserirOuSubstituir(gravar)
    apagarAnteriores(limparAntesDeMs)
  }

  /** Substitui porque um alerta adiado vira enviado com a mesma chave. */
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun inserirOuSubstituir(alertas: List<AlertaLimiteEntity>)

  @Delete
  suspend fun apagar(alertas: List<AlertaLimiteEntity>)

  @Query("DELETE FROM alertas_limite WHERE enviadoEmMs < :antesDeMs")
  suspend fun apagarAnteriores(antesDeMs: Long)
}
