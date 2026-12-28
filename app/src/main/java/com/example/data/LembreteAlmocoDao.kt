package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.domain.DiaSemana
import com.example.domain.LembreteAlmoco
import kotlinx.coroutines.flow.Flow

/** O lembrete do arquivo do desktop é gravado por [ConfigDao.trocarConfiguracao]. */
@Dao
interface LembreteAlmocoDao {

  @Query("SELECT * FROM lembrete_almoco LIMIT 1")
  fun observar(): Flow<LembreteAlmocoEntity?>

  @Query("SELECT * FROM lembrete_almoco LIMIT 1")
  suspend fun buscar(): LembreteAlmocoEntity?

  /**
   * Edição feita em Ajustes; null mantém o campo. [diaAlternado] (código de DiaSemana) entra ou
   * sai da lista, mas o último dia não sai: para isso existe o desligar.
   */
  @Transaction
  suspend fun editar(ligado: Boolean?, horario: String?, diaAlternado: String?) {
    val atual = buscar()?.paraDominio() ?: LembreteAlmoco()
    val dia = DiaSemana.deCodigo(diaAlternado)
    val dias = when {
      dia == null -> atual.dias
      dia in atual.dias -> (atual.dias - dia).ifEmpty { atual.dias }
      else -> atual.dias + dia
    }
    val novo = atual.copy(
      ligado = ligado ?: atual.ligado,
      horario = horario?.let { LembreteAlmoco.lerHorario(it) } ?: atual.horario,
      dias = dias,
    )
    if (novo != atual) gravar(novo.copy(editadoNoCelular = true).paraEntidade())
  }

  /** Mantém os valores atuais, mas deixa a próxima importação trocá-los. */
  @Query("UPDATE lembrete_almoco SET editadoNoCelular = 0")
  suspend fun liberarImportacao()

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun gravar(lembrete: LembreteAlmocoEntity)
}
