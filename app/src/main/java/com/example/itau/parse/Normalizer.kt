package com.example.itau.parse

import java.text.Normalizer as Unicode

/** Normalização v1 do contrato (ver CANONICAL.md) e mascaramento de identificadores. */
object Normalizer {

  const val VERSAO = 1

  private val marcas = Regex("\\p{Mn}+")

  fun normalizar(texto: String): String {
    val semAcentos = marcas.replace(Unicode.normalize(texto, Unicode.Form.NFKD), "")
    val maiusculas = Unicode.normalize(semAcentos.uppercase(), Unicode.Form.NFKC)
    return colapsar(maiusculas)
  }

  fun colapsar(texto: String): String = buildString {
    var espaco = false
    for (c in texto) {
      if (c.isWhitespace() || c == '\u0085') {
        espaco = true
      } else {
        if (espaco && isNotEmpty()) append(' ')
        espaco = false
        append(c)
      }
    }
  }

  private val identificadores = listOf(
    // CNPJ e CPF formatados.
    Regex("[0-9]{2}\\.[0-9]{3}\\.[0-9]{3}/[0-9]{4}-[0-9]{2}"),
    Regex("[0-9]{3}\\.[0-9]{3}\\.[0-9]{3}-[0-9]{2}"),
    // Agência e conta juntas, rotuladas ou no formato 12345-6.
    Regex("\\b[0-9]{4} ?/ ?[0-9]{4,6}-[0-9xX]\\b"),
    Regex("(?i)\\b(?:ag[eê]ncia|ag|c/c|cc|conta)\\b\\.?:? ?[0-9][0-9.]{2,}(?:-[0-9xX])?"),
    Regex("\\b[0-9]{4,6}-[0-9xX]\\b"),
  )

  private val onzeDigitos = Regex("\\b[0-9]{11}\\b")

  fun mascarar(texto: String): String =
    identificadores.fold(texto) { atual, padrao -> padrao.replace(atual, "***") }

  /** 11 dígitos sem formatação podem ser CPF ou código de saque: só dá para avisar. */
  fun temOnzeDigitos(texto: String): Boolean = onzeDigitos.containsMatchIn(texto)
}
