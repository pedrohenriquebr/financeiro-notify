package com.example.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.example.domain.OrigemLimite

/*
 * Limites criados no celular ou importados do desktop. Não têm chave estrangeira para config_*:
 * importar a configuração apaga e regrava aquelas tabelas, e os limites precisam sobreviver a isso.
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
  /** Código de OrigemLimite. O padrão da coluna é o mesmo da migração 6 -> 7. */
  @ColumnInfo(defaultValue = "manual")
  val origem: String = OrigemLimite.MANUAL.codigo,
  /**
   * true = limite importado que foi salvo de novo no aparelho: a importação não o sobrescreve.
   * O padrão da coluna é o mesmo da migração 9 -> 10.
   */
  @ColumnInfo(defaultValue = "0")
  val editadoNoCelular: Boolean = false,
)

/** true = a importação não toca neste limite nem nas categorias dele. */
internal val LimiteEntity.protegidoDaImportacao: Boolean
  get() = editadoNoCelular || origem != OrigemLimite.IMPORTADO.codigo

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

/**
 * Linhas a gravar para um limite do arquivo. Tudo o que está no contrato sobrescreve [atual]; o que
 * não está (data de criação e vínculo com a meta) fica. Quem chama não deve gravá-las quando
 * [atual] for [protegidoDaImportacao].
 */
internal fun LimiteConfigV1.paraLinhas(
  atual: LimiteEntity?,
  /** Nome de cada categoria do arquivo, por ID. */
  nomesCategorias: Map<String, String>,
  agoraMs: Long,
) = LimiteComCategorias(
  limite = LimiteEntity(
    id = id,
    nome = nome,
    periodo = periodo,
    valorCentavos = valorCentavos,
    alertas = alertas,
    limiares = limiares.joinToString(","),
    modoMeta = modoMeta,
    metaFixaCentavos = metaFixaCentavos,
    tetoMetaCentesimos = tetoMetaCentesimos,
    ativo = !pausado,
    metaDesktopId = atual?.metaDesktopId,
    prazoMeta = atual?.prazoMeta,
    criadoEmMs = atual?.criadoEmMs ?: agoraMs,
    origem = OrigemLimite.IMPORTADO.codigo,
  ),
  categorias = categoriaIds.map { LimiteCategoriaEntity(id, it, nomesCategorias.getValue(it)) },
)
