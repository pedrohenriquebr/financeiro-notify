package com.example.itau.parse

import java.time.DateTimeException
import java.time.LocalDate

/** Datas dd/mm/aaaa. null = formato inválido ou data inexistente. */
object DateParser {

  private val formato = Regex("([0-9]{2})/([0-9]{2})/([0-9]{4})")

  fun data(texto: String): LocalDate? {
    val partes = formato.matchEntire(texto) ?: return null
    val (dia, mes, ano) = partes.destructured
    return try {
      LocalDate.of(ano.toInt(), mes.toInt(), dia.toInt())
    } catch (e: DateTimeException) {
      null
    }
  }
}
