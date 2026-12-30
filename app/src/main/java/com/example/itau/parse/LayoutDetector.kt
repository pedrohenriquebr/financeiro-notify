package com.example.itau.parse

/** Posições das colunas, tiradas do cabeçalho de cada página. */
data class Colunas(
  val dataX0: Float,
  val lancamentoX0: Float,
  val valorX0: Float,
  /** Valor e saldo são alinhados pela direita. */
  val valorX1: Float,
  val saldoX1: Float,
  /** Largura média de um caractere do cabeçalho; base das tolerâncias. */
  val caractere: Float,
) {
  val tolerancia: Float get() = caractere * 2
}

object LayoutDetector {

  const val LAYOUT_ID = "itau-cc-v1"

  // [VERIFICAR no M0] Cabeçalho e alinhamento presumidos; qualquer outro formato é recusado.
  private val cabecalho = Regex("DATA LANCAMENTOS VALOR( ?\\(R\\$\\))? SALDO( ?\\(R\\$\\))?")

  /** null se a linha não for o cabeçalho da tabela. */
  fun colunas(linha: Linha): Colunas? {
    if (!cabecalho.matches(linha.normalizado)) return null
    val tokens = linha.tokens
    val data = tokens[0]
    val lancamentos = tokens[1]
    val valor = tokens[2]
    val saldo = tokens.indexOfFirst { Normalizer.normalizar(it.texto).startsWith("SALDO") }
    if (saldo < 3) return null
    return Colunas(
      dataX0 = data.x0,
      lancamentoX0 = lancamentos.x0,
      valorX0 = valor.x0,
      valorX1 = tokens[saldo - 1].x1,
      saldoX1 = tokens.last().x1,
      caractere = (lancamentos.x1 - lancamentos.x0) / lancamentos.texto.length,
    )
  }
}
