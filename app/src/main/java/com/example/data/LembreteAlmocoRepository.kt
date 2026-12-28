package com.example.data

import com.example.domain.DiaSemana
import com.example.domain.LembreteAlmoco
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalTime

/**
 * Lembrete de almoço, editado em Ajustes ou importado do desktop (ver [ConfigRepository.importar]).
 * Não agenda nada: depois de mudar, chamar AvisoAlmoco.reprogramar.
 */
class LembreteAlmocoRepository(private val dao: LembreteAlmocoDao) {

  fun observar(): Flow<LembreteAlmoco> = dao.observar().map { it?.paraDominio() ?: LembreteAlmoco() }

  suspend fun ler(): LembreteAlmoco = dao.buscar()?.paraDominio() ?: LembreteAlmoco()

  suspend fun setLigado(ligado: Boolean) =
    dao.editar(ligado = ligado, horario = null, diaAlternado = null)

  suspend fun setHorario(horario: LocalTime) =
    dao.editar(ligado = null, horario = LembreteAlmoco.formatarHorario(horario), diaAlternado = null)

  /** O último dia não sai. */
  suspend fun alternarDia(dia: DiaSemana) =
    dao.editar(ligado = null, horario = null, diaAlternado = dia.codigo)

  /** A próxima importação volta a trocar o lembrete. */
  suspend fun liberarImportacao() = dao.liberarImportacao()
}
