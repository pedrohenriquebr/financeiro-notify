package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Conteúdo completo das tabelas config_*, lido de uma vez. */
data class ConfigLocal(
  val estado: ConfigEstadoEntity?,
  val categorias: List<ConfigCategoriaEntity>,
  val orcamento: List<ConfigOrcamentoEntity>,
  val metas: List<ConfigMetaEntity>,
)

/** Escrita somente por [trocarConfiguracao]; os métodos de apagar e inserir existem só para ela. */
@Dao
interface ConfigDao {

  @Query("SELECT * FROM config_categorias")
  fun observarCategorias(): Flow<List<ConfigCategoriaEntity>>

  @Query("SELECT * FROM config_orcamento ORDER BY ano, mes, itemNome")
  fun observarOrcamento(): Flow<List<ConfigOrcamentoEntity>>

  @Query("SELECT * FROM config_metas ORDER BY prazo, nome")
  fun observarMetas(): Flow<List<ConfigMetaEntity>>

  @Query("SELECT * FROM config_estado LIMIT 1")
  fun observarEstado(): Flow<ConfigEstadoEntity?>

  @Query("SELECT * FROM config_estado LIMIT 1")
  suspend fun buscarEstado(): ConfigEstadoEntity?

  @Query("SELECT * FROM config_categorias")
  suspend fun listarCategorias(): List<ConfigCategoriaEntity>

  @Query("SELECT * FROM config_orcamento")
  suspend fun listarOrcamento(): List<ConfigOrcamentoEntity>

  @Query("SELECT * FROM config_metas")
  suspend fun listarMetas(): List<ConfigMetaEntity>

  @Transaction
  suspend fun lerConfiguracao(): ConfigLocal {
    return ConfigLocal(
      estado = buscarEstado(),
      categorias = listarCategorias(),
      orcamento = listarOrcamento(),
      metas = listarMetas(),
    )
  }

  /**
   * Troca tudo numa única transação: qualquer exceção mantém a configuração anterior.
   * A versão é conferida de novo aqui porque pode ter mudado desde a prévia.
   */
  @Transaction
  suspend fun trocarConfiguracao(
    estado: ConfigEstadoEntity,
    categorias: List<ConfigCategoriaEntity>,
    orcamento: List<ConfigOrcamentoEntity>,
    metas: List<ConfigMetaEntity>,
  ) {
    ConfigContract.exigirVersaoMaisNova(
      nova = estado.configVersao,
      atual = buscarEstado()?.configVersao,
    )
    apagarOrcamento()
    apagarMetas()
    apagarCategorias()
    apagarEstado()
    inserirCategorias(categorias)
    inserirOrcamento(orcamento)
    inserirMetas(metas)
    inserirEstado(estado)
  }

  @Query("DELETE FROM config_categorias")
  suspend fun apagarCategorias()

  @Query("DELETE FROM config_orcamento")
  suspend fun apagarOrcamento()

  @Query("DELETE FROM config_metas")
  suspend fun apagarMetas()

  @Query("DELETE FROM config_estado")
  suspend fun apagarEstado()

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirCategorias(categorias: List<ConfigCategoriaEntity>)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirOrcamento(orcamento: List<ConfigOrcamentoEntity>)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirMetas(metas: List<ConfigMetaEntity>)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirEstado(estado: ConfigEstadoEntity)
}
