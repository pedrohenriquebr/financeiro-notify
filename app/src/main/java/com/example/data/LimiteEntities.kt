package com.example.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Relation

/*
 * Limites criados no celular. Não têm chave estrangeira para config_*: importar a configuração
 * apaga e regrava aquelas tabelas, e os limites precisam sobreviver a isso.
 *
 * Qualquer mudança de coluna exige nova migração em AppDatabase.
 */

@Entity(tableName = "limites")
data class LimiteEntity(
  @PrimaryKey
  val id: String,
  val nome: String,
  /** Código de PeriodoLimite. */
  val periodo: String,
  val valorCentavos: Long,
  val alertas: Boolean,
  /** Percentuais separados por vírgula, em ordem crescente. */
  val limiares: String,
  /** Código de ModoMetaDiaria. */
  val modoMeta: String,
  val metaFixaCentavos: Long?,
  /** 150 = 1,5x a base diária; null = sem teto. */
  val tetoMetaCentesimos: Int?,
  val ativo: Boolean,
  /** ID em config_metas na hora da cópia; pode não existir mais. */
  val metaDesktopId: String?,
  /** Data ISO (aaaa-mm-dd) copiada da meta do desktop. */
  val prazoMeta: String?,
  val criadoEmMs: Long,
)

/** Categorias de um limite; nenhuma linha = todas as categorias. */
@Entity(
  tableName = "limite_categorias",
  primaryKeys = ["limiteId", "categoriaId"],
  foreignKeys = [
    ForeignKey(
      entity = LimiteEntity::class,
      parentColumns = ["id"],
      childColumns = ["limiteId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
)
data class LimiteCategoriaEntity(
  val limiteId: String,
  val categoriaId: String,
  /** Nome na hora da escolha, para quando a categoria sair da configuração. */
  val categoriaNome: String,
)

data class LimiteComCategorias(
  @Embedded
  val limite: LimiteEntity,
  @Relation(parentColumn = "id", entityColumn = "limiteId")
  val categorias: List<LimiteCategoriaEntity>,
)
