package com.example.itau.pdf

import com.example.itau.model.Token

/** Única porta entre o importador e a biblioteca de PDF. */
fun interface PdfTextExtractor {
  /**
   * Palavras posicionadas de todas as páginas. Lança
   * [com.example.itau.model.ImportacaoException]; cancelável entre páginas.
   */
  suspend fun extrair(pdf: ByteArray): List<Token>

  companion object {
    const val LIMITE_BYTES = 10 * 1024 * 1024
    const val LIMITE_PAGINAS = 100
  }
}
