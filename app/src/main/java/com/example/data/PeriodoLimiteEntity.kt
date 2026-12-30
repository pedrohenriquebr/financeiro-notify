package com.example.data

import androidx.room.Entity

/**
 * Um período de um limite, para a dívida visível. A chave (limite, tipo, primeiro dia) torna o
 * fechamento idempotente. Valor, categorias e pausa são a foto da definição enquanto o período
 * estava aberto: editar o limite depois não muda o passado.
 *
 * A dívida é só registro: nada aqui é lido pelo cálculo do envelope nem altera transações.
 * Sem chave estrangeira para limites, que a importação pode apagar e regravar.
 *
 * Qualquer mudança de coluna exige nova migração em AppDatabase.
 */
@Entity(tableName = "periodos_limite", primaryKeys = ["limiteId", "periodo", "inicio"])
data class PeriodoLimiteEntity(
  val limiteId: String,
  /** Código de PeriodoLimite. */
  val periodo: String,
  /** Primeiro dia do período (aaaa-mm-dd). */
  val inicio: String,
  val valorCentavos: Long,
  /** IDs separados por quebra de linha; vazio = todas as categorias. */
  val categoriaIds: String,
  val ativo: Boolean,
  val fechado: Boolean,
  /** Gasto do período menos o limite, só se positivo; 0 enquanto aberto. */
  val excessoCentavos: Long,
  /** Quanto o usuário já abateu deste excesso. */
  val abatidoCentavos: Long,
) {
  val dividaCentavos: Long get() = (excessoCentavos - abatidoCentavos).coerceAtLeast(0L)
}
