package com.example.itau.parse

import com.example.itau.model.ErroImportacao
import com.example.itau.model.ImportacaoException
import com.example.itau.model.Token
import java.time.LocalDate
import kotlin.math.abs

/** Uma linha reconhecida dentro da tabela. */
sealed interface Registro {
  data class Saldo(val data: LocalDate, val centavos: Long) : Registro
  data class Movimento(val data: LocalDate, val texto: String, val centavos: Long) : Registro
  data class Continuacao(val texto: String) : Registro
  data class Rodape(val centavos: Long) : Registro
  data object Ignorada : Registro
}

/** Toda linha da tabela precisa cair em um [Registro]; o que sobrar recusa o extrato. */
object RowClassifier {

  private const val SALDO_DO_DIA = "SALDO DO DIA"

  private val rodape = Regex(
    "SALDO FINAL(?: (?:EM|DO PERIODO))?(?: [0-9]{2}/[0-9]{2}/[0-9]{4})?:?(?: R\\$)? (-? ?[0-9.]+,[0-9]{2})"
  )
  private val numeroDePagina = Regex("(?:PAGINA|PAG\\.?) ?[0-9]+ ?(?:DE|/) ?[0-9]+")

  fun ehNumeroDePagina(linha: Linha): Boolean = numeroDePagina.matches(linha.normalizado)

  fun classificar(linha: Linha, colunas: Colunas): Registro {
    fun recusar(): Nothing =
      throw ImportacaoException(ErroImportacao.LINHA_NAO_CLASSIFICADA, linha.pagina)

    if (ehNumeroDePagina(linha)) return Registro.Ignorada
    rodape.matchEntire(linha.normalizado)?.let {
      return Registro.Rodape(MoneyParser.centavos(it.groupValues[1]) ?: recusar())
    }

    val tolerancia = colunas.tolerancia
    val limiteData = colunas.lancamentoX0 - tolerancia
    val tokens = juntarSinal(linha.tokens, colunas)
    val naData = tokens.filter { it.x0 < limiteData }
    val data: LocalDate? = when {
      naData.isEmpty() -> null
      naData.size > 1 || abs(naData[0].x0 - colunas.dataX0) > tolerancia -> recusar()
      else -> DateParser.data(naData[0].texto) ?: recusar()
    }

    var valor: Long? = null
    var saldo: Long? = null
    val descricao = mutableListOf<Token>()
    for (token in tokens.drop(naData.size)) {
      val centavos = MoneyParser.centavos(token.texto)
      when {
        centavos != null && abs(token.x1 - colunas.saldoX1) <= tolerancia -> {
          if (saldo != null) recusar()
          saldo = centavos
        }
        centavos != null && abs(token.x1 - colunas.valorX1) <= tolerancia -> {
          if (valor != null) recusar()
          valor = centavos
        }
        // Texto depois de um número, ou invadindo as colunas numéricas, é desconhecido.
        valor != null || saldo != null || token.x1 > colunas.valorX1 - tolerancia -> recusar()
        else -> descricao += token
      }
    }

    val texto = descricao.joinToString(" ") { it.texto }
    val normalizado = Normalizer.normalizar(texto)
    if (data == null) {
      val inicio = descricao.firstOrNull() ?: recusar()
      if (valor != null || saldo != null || abs(inicio.x0 - colunas.lancamentoX0) > tolerancia) {
        recusar()
      }
      if (normalizado.startsWith("SALDO") || normalizado.startsWith("TOTAL")) recusar()
      return Registro.Continuacao(texto)
    }
    if (normalizado == SALDO_DO_DIA) {
      if (valor != null) recusar()
      return Registro.Saldo(data, saldo ?: recusar())
    }
    if (saldo != null || texto.isEmpty() || normalizado.startsWith("SALDO")) recusar()
    return Registro.Movimento(data, texto, valor ?: recusar())
  }

  /** O sinal pode vir como palavra separada, logo antes do número. */
  private fun juntarSinal(tokens: List<Token>, colunas: Colunas): List<Token> {
    val saida = mutableListOf<Token>()
    for (token in tokens) {
      val anterior = saida.lastOrNull()
      val sinal = anterior != null && (anterior.texto == "-" || anterior.texto == "\u2212")
      if (
        sinal && token.x0 - anterior.x1 <= colunas.caractere * 1.5f &&
        MoneyParser.centavos(token.texto)?.let { it >= 0 } == true
      ) {
        saida[saida.lastIndex] =
          token.copy(x0 = anterior.x0, texto = "-" + token.texto)
      } else {
        saida += token
      }
    }
    return saida
  }
}
