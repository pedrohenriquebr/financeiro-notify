package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Gravação somente por [salvar] e [excluir]; os demais métodos de escrita existem só para eles.
 * Os limites do arquivo do desktop são gravados por [ConfigDao.trocarConfiguracao].
 */
@Dao
interface LimitesDao {

  @Transaction
  @Query("SELECT * FROM limites ORDER BY criadoEmMs, id")
  fun observarLimites(): Flow<List<LimiteComCategorias>>

  /** Cria ou substitui o limite e suas categorias numa única transação. */
  @Transaction
  suspend fun salvar(limite: LimiteEntity, categorias: List<LimiteCategoriaEntity>) {
    if (atualizar(limite) == 0) inserir(limite)
    apagarCategorias(limite.id)
    inserirCategorias(categorias)
  }

  /** As categorias saem junto, pela chave estrangeira. */
  @Query("DELETE FROM limites WHERE id = :id")
  suspend fun excluir(id: String)

  @Update
  suspend fun atualizar(limite: LimiteEntity): Int

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserir(limite: LimiteEntity)

  @Query("DELETE FROM limite_categorias WHERE limiteId = :limiteId")
  suspend fun apagarCategorias(limiteId: String)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirCategorias(categorias: List<LimiteCategoriaEntity>)
}
