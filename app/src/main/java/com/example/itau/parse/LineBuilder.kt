package com.example.itau.parse

import com.example.itau.model.Token
import kotlin.math.abs

/** Palavras de mesma altura, da esquerda para a direita. */
data class Linha(val pagina: Int, val tokens: List<Token>) {
  val texto: String = tokens.joinToString(" ") { it.texto }
  val normalizado: String = Normalizer.normalizar(texto)
}

object LineBuilder {

  private const val TOLERANCIA_Y = 2.5f

  fun linhas(tokens: List<Token>): List<Linha> {
    val saida = mutableListOf<Linha>()
    val atual = mutableListOf<Token>()

    fun fechar() {
      if (atual.isNotEmpty()) saida += Linha(atual.first().pagina, atual.sortedBy { it.x0 })
      atual.clear()
    }

    tokens.filter { it.texto.isNotBlank() }
      .sortedWith(compareBy({ it.pagina }, { it.y }, { it.x0 }))
      .forEach { token ->
        val base = atual.firstOrNull()
        if (base != null && (base.pagina != token.pagina || abs(base.y - token.y) > TOLERANCIA_Y)) {
          fechar()
        }
        atual += token
      }
    fechar()
    return saida
  }
}
