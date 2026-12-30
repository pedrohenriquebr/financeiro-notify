package com.example.itau

import com.example.itau.model.ErroImportacao
import com.example.itau.model.ExtratoItau
import com.example.itau.model.ImportacaoException
import com.example.itau.model.Token
import com.example.itau.parse.ItauParser
import org.junit.Assert.assertEquals
import org.junit.Assert.fail

/** Fixtures 100% SINTÉTICAS: texto monoespaçado convertido em palavras posicionadas. */
object Fixtures {

  private const val LARGURA = 6f
  private const val ALTURA = 12f
  private const val QUEBRA = "=== pagina ==="
  private val palavra = Regex("\\S+")

  fun texto(id: String): String =
    checkNotNull(javaClass.getResource("/itau/$id.txt")) { "Fixture $id ausente" }.readText()

  fun tokens(texto: String): List<Token> =
    texto.split(QUEBRA).flatMapIndexed { pagina, conteudo ->
      conteudo.trim('\n').lines().flatMapIndexed { numero, linha ->
        palavra.findAll(linha).map {
          Token(
            pagina = pagina + 1,
            x0 = it.range.first * LARGURA,
            x1 = (it.range.last + 1) * LARGURA,
            y = numero * ALTURA,
            texto = it.value,
          )
        }.toList()
      }
    }

  fun interpretar(texto: String): ExtratoItau =
    ItauParser.interpretar(tokens(texto), "itau-cc-principal")

  fun ler(id: String): ExtratoItau = interpretar(texto(id))

  fun assertRecusa(esperado: ErroImportacao, texto: String) {
    try {
      interpretar(texto)
      fail("Deveria recusar com $esperado")
    } catch (e: ImportacaoException) {
      assertEquals(esperado, e.erro)
    }
  }
}
