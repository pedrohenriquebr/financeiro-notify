package com.example.itau.parse

/** Valor no formato brasileiro para centavos, sem ponto flutuante. null = formato inválido. */
object MoneyParser {

  // Até 13 dígitos inteiros: somas de milhares de lançamentos continuam longe do limite do Long.
  private val formato = Regex("(-)? ?([0-9]{1,3}(?:\\.[0-9]{3}){0,4}),([0-9]{2})")

  fun centavos(texto: String): Long? {
    val partes = formato.matchEntire(texto.replace('\u2212', '-')) ?: return null
    val inteiros = partes.groupValues[2].replace(".", "")
    if (inteiros.length > 13) return null
    val valor = inteiros.toLong() * 100 + partes.groupValues[3].toLong()
    return if (partes.groupValues[1].isEmpty()) valor else -valor
  }
}
