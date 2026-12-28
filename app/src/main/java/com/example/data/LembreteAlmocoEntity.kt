package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.DiaSemana
import com.example.domain.LembreteAlmoco

/**
 * Linha única; ausente enquanto vale o padrão de [LembreteAlmoco]. Fica no banco, e não nas
 * preferências, para ser gravada na mesma transação da importação.
 *
 * Qualquer mudança de coluna exige nova migração em AppDatabase.
 */
@Entity(tableName = "lembrete_almoco")
data class LembreteAlmocoEntity(
  @PrimaryKey
  val id: Int = LINHA_UNICA,
  val ligado: Boolean,
  /** "HH:mm". */
  val horario: String,
  /** Códigos de DiaSemana separados por vírgula, de segunda a domingo. */
  val dias: String,
  val categoriaId: String?,
  val limiteId: String?,
  /** Editado em Ajustes; ver [paraLinha]. */
  val editadoNoCelular: Boolean,
) {
  companion object {
    const val LINHA_UNICA = 1
  }
}

internal fun LembreteAlmoco.paraEntidade() = LembreteAlmocoEntity(
  ligado = ligado,
  horario = LembreteAlmoco.formatarHorario(horario),
  dias = dias.sorted().joinToString(",") { it.codigo },
  categoriaId = categoriaId,
  limiteId = limiteId,
  editadoNoCelular = editadoNoCelular,
)

internal fun LembreteAlmocoEntity.paraDominio(): LembreteAlmoco {
  val padrao = LembreteAlmoco()
  return LembreteAlmoco(
    ligado = ligado,
    horario = LembreteAlmoco.lerHorario(horario) ?: padrao.horario,
    dias = lerDias(dias.split(',')),
    categoriaId = categoriaId,
    limiteId = limiteId,
    editadoNoCelular = editadoNoCelular,
  )
}

/** Só para arquivo já validado por [ConfigContract]. */
internal fun LembreteAlmocoConfigV1.paraDominio() = LembreteAlmoco(
  ligado = ligado,
  horario = LembreteAlmoco.lerHorario(horario) ?: LembreteAlmoco().horario,
  dias = lerDias(dias),
  categoriaId = categoriaId,
  limiteId = limiteId,
)

/**
 * Linha a gravar para o lembrete do arquivo. Se [atual] foi editado no celular, ligado, horário e
 * dias ficam como estão e continuam protegidos; categoria e limite de referência, que só o desktop
 * define, sempre seguem o arquivo. Se o arquivo já coincide com a edição, não há mais o que
 * proteger.
 */
internal fun LembreteAlmocoConfigV1.paraLinha(atual: LembreteAlmocoEntity?): LembreteAlmocoEntity {
  val doArquivo = paraDominio().paraEntidade()
  val manterEdicao = atual != null &&
    atual.editadoNoCelular &&
    (
      atual.ligado != doArquivo.ligado ||
        atual.horario != doArquivo.horario ||
        atual.dias != doArquivo.dias
      )
  return if (atual != null && manterEdicao) {
    atual.copy(categoriaId = categoriaId, limiteId = limiteId)
  } else {
    doArquivo
  }
}

private fun lerDias(codigos: List<String>): Set<DiaSemana> =
  codigos.mapNotNull { DiaSemana.deCodigo(it) }.toSet()
