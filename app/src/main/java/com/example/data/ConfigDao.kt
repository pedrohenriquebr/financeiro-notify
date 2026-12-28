package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Conteúdo completo das tabelas config_*, limites e lembrete do celular, lidos de uma vez. */
data class ConfigLocal(
  val estado: ConfigEstadoEntity?,
  val categorias: List<ConfigCategoriaEntity>,
  val orcamento: List<ConfigOrcamentoEntity>,
  val metas: List<ConfigMetaEntity>,
  /** Manuais e importados. */
  val limites: List<LimiteComCategorias> = emptyList(),
  val regras: List<ConfigRegraEntity> = emptyList(),
  /** null = vale o padrão: nunca editado nem importado. */
  val lembreteAlmoco: LembreteAlmocoEntity? = null,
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

  @Query("SELECT * FROM config_regras ORDER BY prioridade, ordem")
  fun observarRegras(): Flow<List<ConfigRegraEntity>>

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

  @Query("SELECT * FROM config_regras ORDER BY prioridade, ordem")
  suspend fun listarRegras(): List<ConfigRegraEntity>

  @Transaction
  @Query("SELECT * FROM limites ORDER BY criadoEmMs, id")
  suspend fun listarLimites(): List<LimiteComCategorias>

  @Query("SELECT * FROM lembrete_almoco LIMIT 1")
  suspend fun buscarLembreteAlmoco(): LembreteAlmocoEntity?

  @Transaction
  suspend fun lerConfiguracao(): ConfigLocal {
    return ConfigLocal(
      estado = buscarEstado(),
      categorias = listarCategorias(),
      orcamento = listarOrcamento(),
      metas = listarMetas(),
      limites = listarLimites(),
      regras = listarRegras(),
      lembreteAlmoco = buscarLembreteAlmoco(),
    )
  }

  /**
   * Troca tudo numa única transação: qualquer exceção mantém a configuração anterior.
   * A versão é conferida de novo aqui porque pode ter mudado desde a prévia.
   *
   * Os [limites] do arquivo são criados ou atualizados pelo ID, nunca trocados em bloco: limites
   * que não estão no arquivo, manuais ou importados antes, ficam como estão. Os que estão no
   * arquivo mas são manuais ou foram editados no celular também ficam, com as categorias deles
   * ([protegidoDaImportacao]).
   *
   * As [regras] são só do desktop: o conjunto é trocado em bloco. null mantém as atuais.
   *
   * O [lembreteAlmoco] não troca o que foi editado no celular; ver [paraLinha]. null mantém o atual.
   */
  @Transaction
  suspend fun trocarConfiguracao(
    estado: ConfigEstadoEntity,
    categorias: List<ConfigCategoriaEntity>,
    orcamento: List<ConfigOrcamentoEntity>,
    metas: List<ConfigMetaEntity>,
    limites: List<LimiteConfigV1> = emptyList(),
    regras: List<ConfigRegraEntity>? = null,
    lembreteAlmoco: LembreteAlmocoConfigV1? = null,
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

    if (regras != null) {
      apagarRegras()
      inserirRegras(regras)
    }

    if (lembreteAlmoco != null) {
      gravarLembreteAlmoco(lembreteAlmoco.paraLinha(buscarLembreteAlmoco()))
    }

    val limitesAtuais = listarLimites().associateBy { it.limite.id }
    val nomesCategorias = categorias.associate { it.id to it.nome }
    limites.forEach {
      if (limitesAtuais[it.id]?.limite?.protegidoDaImportacao == true) return@forEach
      val linhas = it.paraLinhas(
        atual = limitesAtuais[it.id]?.limite,
        nomesCategorias = nomesCategorias,
        agoraMs = estado.importadoEmMs,
      )
      if (atualizarLimite(linhas.limite) == 0) inserirLimite(linhas.limite)
      apagarCategoriasDoLimite(it.id)
      inserirCategoriasDoLimite(linhas.categorias)
    }
  }

  @Query("DELETE FROM config_categorias")
  suspend fun apagarCategorias()

  @Query("DELETE FROM config_orcamento")
  suspend fun apagarOrcamento()

  @Query("DELETE FROM config_metas")
  suspend fun apagarMetas()

  @Query("DELETE FROM config_estado")
  suspend fun apagarEstado()

  @Query("DELETE FROM config_regras")
  suspend fun apagarRegras()

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirRegras(regras: List<ConfigRegraEntity>)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirCategorias(categorias: List<ConfigCategoriaEntity>)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirOrcamento(orcamento: List<ConfigOrcamentoEntity>)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirMetas(metas: List<ConfigMetaEntity>)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirEstado(estado: ConfigEstadoEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun gravarLembreteAlmoco(lembrete: LembreteAlmocoEntity)

  @Update
  suspend fun atualizarLimite(limite: LimiteEntity): Int

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirLimite(limite: LimiteEntity)

  @Query("DELETE FROM limite_categorias WHERE limiteId = :limiteId")
  suspend fun apagarCategoriasDoLimite(limiteId: String)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirCategoriasDoLimite(categorias: List<LimiteCategoriaEntity>)
}
