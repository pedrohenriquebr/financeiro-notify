package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.domain.OrigemLimite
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

  /**
   * Cria ou substitui o limite e suas categorias numa única transação. É a gravação feita no
   * aparelho: salvar um limite importado que já existe o marca como editado no celular. A origem
   * de um limite existente não muda; limite novo ou manual fica sem a marca.
   */
  @Transaction
  suspend fun salvar(limite: LimiteEntity, categorias: List<LimiteCategoriaEntity>) {
    val atual = buscar(limite.id)
    val linha = limite.copy(
      origem = atual?.origem ?: limite.origem,
      editadoNoCelular = atual?.origem == OrigemLimite.IMPORTADO.codigo,
    )
    if (atualizar(linha) == 0) inserir(linha)
    apagarCategorias(limite.id)
    inserirCategorias(categorias)
  }

  @Query("SELECT * FROM limites WHERE id = :id")
  suspend fun buscar(id: String): LimiteEntity?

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
