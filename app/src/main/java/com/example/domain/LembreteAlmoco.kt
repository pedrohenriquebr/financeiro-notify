package com.example.domain

import java.time.LocalDate
import java.time.LocalTime

/** De segunda a domingo; [codigo] é o valor do arquivo do desktop e do banco. */
enum class DiaSemana(val codigo: String) {
  SEGUNDA("seg"),
  TERCA("ter"),
  QUARTA("qua"),
  QUINTA("qui"),
  SEXTA("sex"),
  SABADO("sab"),
  DOMINGO("dom");

  companion object {
    fun deCodigo(codigo: String?): DiaSemana? = entries.firstOrNull { it.codigo == codigo }

    fun de(data: LocalDate): DiaSemana = entries[data.dayOfWeek.value - 1]
  }
}

/** Lembrete de almoço em uso. Os valores padrão valem até a primeira edição ou importação. */
data class LembreteAlmoco(
  val ligado: Boolean = true,
  val horario: LocalTime = LocalTime.NOON,
  /** Dias presenciais; quinta é home office. */
  val dias: Set<DiaSemana> =
    setOf(DiaSemana.SEGUNDA, DiaSemana.TERCA, DiaSemana.QUARTA, DiaSemana.SEXTA),
  /** Categoria cujo gasto conta como almoço; null = a que se chama "Alimentação". */
  val categoriaId: String? = null,
  /** Limite cujo progresso é mostrado; null = o semanal que usa a categoria de referência. */
  val limiteId: String? = null,
  /** Mudado em Ajustes: a importação não troca ligado, horário nem dias. */
  val editadoNoCelular: Boolean = false,
) {
  /** Ex.: "seg/ter/qua/sex 12:00" ou "desligado". */
  val resumo: String
    get() = if (ligado) {
      "${dias.sorted().joinToString("/") { it.codigo }} ${formatarHorario(horario)}"
    } else {
      "desligado"
    }

  companion object {
    private val REGEX_HORARIO = Regex("([01][0-9]|2[0-3]):([0-5][0-9])")

    /** Só "HH:mm", de 00:00 a 23:59; null se for outra coisa. */
    fun lerHorario(texto: String): LocalTime? {
      val (hora, minuto) = REGEX_HORARIO.matchEntire(texto)?.destructured ?: return null
      return LocalTime.of(hora.toInt(), minuto.toInt())
    }

    fun formatarHorario(horario: LocalTime): String =
      "${doisDigitos(horario.hour)}:${doisDigitos(horario.minute)}"

    private fun doisDigitos(valor: Int): String = valor.toString().padStart(2, '0')
  }
}
