package com.example.parser

import java.text.Normalizer
import java.util.Locale

/**
 * Normalização determinística de texto e mascaramento de CPF (Kotlin puro).
 */
object TextNormalizer {

  private val REGEX_ESPACOS = Regex("""[\s\u00A0\u2007\u202F]+""")
  private val REGEX_COMBINING_MARKS = Regex("""\p{M}+""")
  private val REGEX_CPF_PONTUADO = Regex("""(?<!\d)\d{3}\.\d{3}\.\d{3}-\d{2}(?!\d)""")
  private val REGEX_CPF_ROTULADO = Regex(
    """(?i)(\bcpf\s*(?:[:=\-]|n[oº°.]*)?\s*)(\d{3}\.?\d{3}\.?\d{3}-?\d{2})(?!\d)"""
  )
  private val REGEX_ONZE_DIGITOS = Regex("""(?<!\d)(\d{11})(?!\d)""")

  const val CPF_MASCARA = "***.***.***-**"

  /**
   * Normaliza para comparação e hash: Unicode NFKC, minúsculas, espaços colapsados e trim.
   */
  fun normalizar(texto: String?): String {
    if (texto.isNullOrEmpty()) return ""
    val nfkc = Normalizer.normalize(texto, Normalizer.Form.NFKC)
    return nfkc
      .lowercase(Locale.ROOT)
      .replace(REGEX_ESPACOS, " ")
      .trim()
  }

  /**
   * Normaliza mantendo a caixa original para exibição/gravação, trocando NBSP por espaço simples.
   */
  fun limparParaExibicao(texto: String?): String {
    if (texto.isNullOrEmpty()) return ""
    return Normalizer.normalize(texto, Normalizer.Form.NFKC)
      .replace(REGEX_ESPACOS, " ")
      .trim()
  }

  /**
   * Remove acentos e marcas diacríticas sobre texto já em NFKC/minúsculas.
   */
  fun paraBuscaSemAcento(texto: String?): String {
    val normalizado = normalizar(texto)
    if (normalizado.isEmpty()) return ""
    val nfd = Normalizer.normalize(normalizado, Normalizer.Form.NFD)
    return nfd.replace(REGEX_COMBINING_MARKS, "")
  }

  /**
   * Junta título e texto sem repetir conteúdo idêntico.
   */
  fun combinarTituloETexto(titulo: String?, texto: String?): String {
    val t = limparParaExibicao(titulo)
    val x = limparParaExibicao(texto)
    return when {
      t.isEmpty() -> x
      x.isEmpty() -> t
      normalizar(t) == normalizar(x) -> t
      normalizar(x).startsWith(normalizar(t)) -> x
      normalizar(t).startsWith(normalizar(x)) -> t
      else -> "$t - $x"
    }
  }

  /**
   * Mascara CPFs antes da persistência ou envio ao Drive.
   * Mascara sempre CPF pontuado, CPF explicitamente rotulado e sequências de 11 dígitos válidas.
   */
  fun mascararCpf(texto: String): String {
    if (texto.isEmpty()) return texto
    var resultado = REGEX_CPF_PONTUADO.replace(texto, CPF_MASCARA)
    resultado = REGEX_CPF_ROTULADO.replace(resultado) { match ->
      "${match.groupValues[1]}$CPF_MASCARA"
    }
    resultado = REGEX_ONZE_DIGITOS.replace(resultado) { match ->
      val digitos = match.groupValues[1]
      if (pareceCpfValido(digitos)) CPF_MASCARA else digitos
    }
    return resultado
  }

  private fun pareceCpfValido(digitos: String): Boolean {
    if (digitos.length != 11) return false
    if (digitos.all { it == digitos[0] }) return false

    val numeros = IntArray(11) { digitos[it] - '0' }
    var soma1 = 0
    for (i in 0 until 9) soma1 += numeros[i] * (10 - i)
    val resto1 = (soma1 * 10) % 11
    val dv1 = if (resto1 == 10) 0 else resto1
    if (dv1 != numeros[9]) return false

    var soma2 = 0
    for (i in 0 until 10) soma2 += numeros[i] * (11 - i)
    val resto2 = (soma2 * 10) % 11
    val dv2 = if (resto2 == 10) 0 else resto2
    return dv2 == numeros[10]
  }
}
