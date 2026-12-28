package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/*
 * Espelho somente leitura da configuração do desktop. As tabelas config_* são trocadas por inteiro
 * a cada importação (ConfigDao.trocarConfiguracao); o celular nunca edita linhas isoladas.
 *
 * Qualquer mudança de coluna exige nova migração em AppDatabase.
 */

@Entity(tableName = "config_categorias")
data class ConfigCategoriaEntity(
  /** ID estável do desktop, o mesmo gravado em eventos_decisao.categoriaId. */
  @PrimaryKey
  val id: String,
  val nome: String,
  /** null = raiz (grupo). */
  val paiId: String?,
  val tipo: String,
  val natureza: String,
  val arquivada: Boolean,
)

/**
 * Chave composta em vez de id gerado: um item só pode ter um valor planejado por mês, e o banco
 * recusa duplicatas mesmo que a validação falhe.
 */
@Entity(
  tableName = "config_orcamento",
  primaryKeys = ["categoriaId", "itemNome", "ano", "mes"],
)
data class ConfigOrcamentoEntity(
  val categoriaId: String,
  val itemNome: String,
  val ano: Int,
  val mes: Int,
  val planejadoCentavos: Long,
)

@Entity(tableName = "config_metas")
data class ConfigMetaEntity(
  @PrimaryKey
  val id: String,
  val nome: String,
  val alvoCentavos: Long,
  /** Data ISO (aaaa-mm-dd). */
  val prazo: String,
)

/**
 * Regra de categorização do desktop. Exceção à troca por inteiro: um arquivo antigo, sem o campo
 * `regras`, mantém as que já estão aqui, e a categoria delas pode ter saído de config_categorias.
 */
@Entity(tableName = "config_regras")
data class ConfigRegraEntity(
  @PrimaryKey
  val id: String,
  val padrao: String,
  /** Código de TipoPadraoRegra. */
  val tipoPadrao: String,
  val categoriaId: String,
  /** "gasto", "receita" ou null = sem natureza sugerida. */
  val natureza: String?,
  /** -1 = só saída, 1 = só entrada, null = qualquer. */
  val sinal: Int?,
  /** A menor vence. */
  val prioridade: Int,
  val ativa: Boolean,
  /** Faixa sobre o valor absoluto, com os extremos incluídos. */
  val minCentavos: Long?,
  val maxCentavos: Long?,
  /** ID em estado_contas; null = qualquer conta. */
  val contaId: String?,
  /** Posição no arquivo, para desempatar a prioridade. */
  val ordem: Int,
)

/** Linha única com a versão importada; ausente antes da primeira importação. */
@Entity(tableName = "config_estado")
data class ConfigEstadoEntity(
  @PrimaryKey
  val id: Int = LINHA_UNICA,
  val configVersao: Long,
  val geradoEm: String,
  val importadoEmMs: Long,
) {
  companion object {
    const val LINHA_UNICA = 1
  }
}
