package com.example.parser

/**
 * Parser monetário determinístico em centavos (Long).
 * Nunca utiliza Float ou Double, nem em cálculos intermediários.
 */
object MoneyParser {

  private val REGEX_BRL = Regex(
    """R\$\s*(\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?|\d+(?:,\d{1,2})?)"""
  )

  private val REGEX_MOEDA_ESTRANGEIRA = listOf(
    "USD" to Regex("""(?:US\$|U\$|\bUSD\b)\s*\d"""),
    "EUR" to Regex("""(?:€|\bEUR\b)\s*\d"""),
    "GBP" to Regex("""(?:£|\bGBP\b)\s*\d"""),
    "ARS" to Regex("""\bARS\s*\d"""),
    "CAD" to Regex("""\bCAD\s*\d"""),
    "JPY" to Regex("""\bJPY\s*\d"""),
  )

  private val REGEX_PREFIXO_IGNORAVEL = Regex(
    """\b(?:saldo(?:\s+(?:atual|disponivel|em\s+conta|anterior|final|restante))?|limite(?:\s+(?:disponivel|atual|total|restante|do\s+cartao|no\s+cartao))?|fatura\s+total|total\s+da\s+fatura|valor\s+da\s+fatura|cashback(?:\s+(?:acumulado|ganho|previsto|estimado|de\s+ate|de))?|desconto(?:\s+(?:de\s+ate|de))?|ganhe(?:\s+ate)?)\s*(?:e|agora\s+e|foi|ficou|para|em|de|:|=|-)?\s*$"""
  )

  private val REGEX_SUFIXO_IGNORAVEL = Regex(
    """^\s*(?:de\s+|em\s+)?(?:cashback|de\s+saldo|de\s+limite|em\s+cashback|de\s+desconto)\b"""
  )

  private val REGEX_PREFIXO_PARCELA = Regex(
    """(?:\b\d{1,2}\s*x\s*(?:de\s*)?|\bparcelas?\s+(?:de\s+)?)$"""
  )

  private val REGEX_MENCAO_PARCELAMENTO = Regex(
    """\b(?:parcelad[oa]|parcelamento|\d{1,2}\s*x\s*de|em\s+\d{1,2}\s*x)\b"""
  )

  private val REGEX_TOTAL_EXPLICITO = Regex(
    """\b(?:valor\s+total|total)\s*(?:de|:|=)?\s*$"""
  )

  data class ResultadoValor(
    val valorCentavos: Long?,
    val moeda: String?,
    val motivosRevisao: List<String>,
  )

  private data class CandidatoBrl(
    val centavos: Long,
    val ignoravelPorContexto: Boolean,
    val ehValorParcela: Boolean,
    val ehTotalExplicito: Boolean,
  )

  fun possuiAlgumValorMonetario(texto: String): Boolean {
    val limpo = TextNormalizer.limparParaExibicao(texto)
    if (REGEX_BRL.containsMatchIn(limpo)) return true
    val upper = limpo.uppercase()
    return REGEX_MOEDA_ESTRANGEIRA.any { (_, regex) -> regex.containsMatchIn(upper) }
  }

  fun extrair(textoCompleto: String): ResultadoValor {
    val limpo = TextNormalizer.limparParaExibicao(textoCompleto)
    val candidatos = extrairCandidatosBrl(limpo)
    val moedaEstrangeira = detectarMoedaEstrangeira(limpo)
    val buscaSemAcento = TextNormalizer.paraBuscaSemAcento(limpo)
    val temMencaoParcelamento = REGEX_MENCAO_PARCELAMENTO.containsMatchIn(buscaSemAcento)

    if (candidatos.isEmpty()) {
      return if (moedaEstrangeira != null) {
        ResultadoValor(
          valorCentavos = null,
          moeda = moedaEstrangeira,
          motivosRevisao = listOf(MotivosRevisao.MOEDA_ESTRANGEIRA),
        )
      } else {
        ResultadoValor(
          valorCentavos = null,
          moeda = null,
          motivosRevisao = listOf(MotivosRevisao.VALOR_AUSENTE),
        )
      }
    }

    val plausiveis = candidatos.filter { !it.ignoravelPorContexto && it.centavos > 0L }
    if (plausiveis.isEmpty()) {
      // Todos os valores estavam ligados a saldo, limite, fatura total ou cashback (ou eram R$ 0,00).
      return ResultadoValor(
        valorCentavos = null,
        moeda = "BRL",
        motivosRevisao = listOf(MotivosRevisao.VALOR_AUSENTE),
      )
    }

    if (temMencaoParcelamento) {
      val totaisExplicitos = plausiveis.filter { it.ehTotalExplicito }.map { it.centavos }.distinct()
      if (totaisExplicitos.size == 1) {
        return ResultadoValor(
          valorCentavos = totaisExplicitos.first(),
          moeda = "BRL",
          motivosRevisao = emptyList(),
        )
      }
      if (totaisExplicitos.size > 1) {
        return ResultadoValor(
          valorCentavos = null,
          moeda = "BRL",
          motivosRevisao = listOf(MotivosRevisao.VALOR_AMBIGUO),
        )
      }

      val naoParcelas = plausiveis.filter { !it.ehValorParcela }.map { it.centavos }.distinct()
      return when (naoParcelas.size) {
        0 -> ResultadoValor(
          valorCentavos = null,
          moeda = "BRL",
          motivosRevisao = listOf(MotivosRevisao.PARCELAMENTO_SEM_TOTAL),
        )
        1 -> ResultadoValor(
          valorCentavos = naoParcelas.first(),
          moeda = "BRL",
          motivosRevisao = emptyList(),
        )
        else -> ResultadoValor(
          valorCentavos = null,
          moeda = "BRL",
          motivosRevisao = listOf(MotivosRevisao.VALOR_AMBIGUO),
        )
      }
    }

    val distintos = plausiveis.map { it.centavos }.distinct()
    return when (distintos.size) {
      1 -> ResultadoValor(
        valorCentavos = distintos.first(),
        moeda = "BRL",
        motivosRevisao = emptyList(),
      )
      else -> ResultadoValor(
        valorCentavos = null,
        moeda = "BRL",
        motivosRevisao = listOf(MotivosRevisao.VALOR_AMBIGUO),
      )
    }
  }

  /**
   * Converte string numérica BRL (ex.: "1.234,56", "1234,56", "50", "50,5") em centavos Long.
   * Retorna null se inválida ou em caso de overflow.
   */
  internal fun parseNumeroBrlParaCentavos(numeroBruto: String): Long? {
    val partes = numeroBruto.split(',')
    if (partes.size > 2) return null

    val inteiraLimpa = partes[0].replace(".", "")
    if (inteiraLimpa.isEmpty() || !inteiraLimpa.all { it.isDigit() }) return null
    val reais = inteiraLimpa.toLongOrNull() ?: return null

    val centavos: Long = when (partes.size) {
      1 -> 0L
      2 -> {
        val frac = partes[1]
        if (frac.isEmpty() || frac.length > 2 || !frac.all { it.isDigit() }) return null
        val ajustada = if (frac.length == 1) "${frac}0" else frac
        ajustada.toLongOrNull() ?: return null
      }
      else -> return null
    }

    if (reais > (Long.MAX_VALUE - centavos) / 100L) return null
    return reais * 100L + centavos
  }

  private fun extrairCandidatosBrl(texto: String): List<CandidatoBrl> {
    val lista = mutableListOf<CandidatoBrl>()
    for (match in REGEX_BRL.findAll(texto)) {
      val numero = match.groupValues[1]
      val centavos = parseNumeroBrlParaCentavos(numero) ?: continue

      val prefixoBruto = recorteAntesDaSentenca(texto, match.range.first, 45)
      val prefixoBusca = TextNormalizer.paraBuscaSemAcento(prefixoBruto)
      val sufixoBruto = recorteDepoisDaSentenca(texto, match.range.last + 1, 28)
      val sufixoBusca = TextNormalizer.paraBuscaSemAcento(sufixoBruto)

      val ignoravel =
        REGEX_PREFIXO_IGNORAVEL.containsMatchIn(prefixoBusca) ||
          REGEX_SUFIXO_IGNORAVEL.containsMatchIn(sufixoBusca)
      val ehParcela = REGEX_PREFIXO_PARCELA.containsMatchIn(prefixoBusca)
      val ehTotalExplicito = REGEX_TOTAL_EXPLICITO.containsMatchIn(prefixoBusca)

      lista += CandidatoBrl(
        centavos = centavos,
        ignoravelPorContexto = ignoravel,
        ehValorParcela = ehParcela,
        ehTotalExplicito = ehTotalExplicito,
      )
    }
    return lista
  }

  private fun detectarMoedaEstrangeira(texto: String): String? {
    val upper = texto.uppercase()
    return REGEX_MOEDA_ESTRANGEIRA.firstOrNull { (_, regex) ->
      regex.containsMatchIn(upper)
    }?.first
  }

  private fun recorteAntesDaSentenca(texto: String, fimExclusivo: Int, maxChars: Int): String {
    val inicioMin = (fimExclusivo - maxChars).coerceAtLeast(0)
    var inicio = inicioMin
    for (i in fimExclusivo - 1 downTo inicioMin) {
      val c = texto[i]
      if (c == '.' || c == ';' || c == '\n' || c == '!' || c == '?' || c == '|' || c == '(') {
        inicio = i + 1
        break
      }
    }
    return texto.substring(inicio, fimExclusivo)
  }

  private fun recorteDepoisDaSentenca(texto: String, inicioInclusivo: Int, maxChars: Int): String {
    val fimMax = (inicioInclusivo + maxChars).coerceAtMost(texto.length)
    var fim = fimMax
    for (i in inicioInclusivo until fimMax) {
      val c = texto[i]
      if (c == '.' || c == ';' || c == '\n' || c == '!' || c == '?' || c == '|' || c == ')') {
        fim = i
        break
      }
    }
    return texto.substring(inicioInclusivo, fim)
  }
}
