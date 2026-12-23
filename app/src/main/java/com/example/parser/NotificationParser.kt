package com.example.parser

/**
 * Parser determinístico em Kotlin puro (zero imports Android).
 * Aplica filtro de segurança antes de extrair campos e mascara CPF antes de retornar.
 */
object NotificationParser {

  private val REGEX_PROPAGANDA = Regex(
    """\b(?:aproveite|ganhe\s+ate|pre[\s-]?aprovad[oa]|simule\s+agora|indique\s+amigos|oferta\s+especial|oferta:|promocao|desconto\s+de|a\s+partir\s+de|exclusivo\s+para\s+voce|confira\s+as\s+condicoes|parcele\s+sua\s+fatura)\b"""
  )

  private val REGEX_PAGAMENTO_RECEBIDO = Regex("""\bpagamento\s+recebido\b""")

  private val REGEX_ESTORNO = Regex(
    """\b(?:estorno|estornada|estornado|reembolso|reembolsada|reembolsado|chargeback|devolucao|pix\s+devolvido|valor\s+devolvido)\b"""
  )

  private val REGEX_PIX = Regex("""\bpix\b""")

  // "creditado na conta de/do/da <terceiro>" é crédito na conta do destinatário,
  // não recebimento do usuário; "creditado na sua conta" continua valendo.
  private val REGEX_PIX_RECEBIDO = Regex(
    """\b(?:recebeu|recebido|recebida|entrada|caiu\s+um\s+pix|pix\s+recebido|voce\s+recebeu)\b|\bcreditad[oa]\b(?!\s+(?:na|em)\s+conta\s+d[eoa]\b)"""
  )
  private val REGEX_PIX_ENVIADO = Regex(
    """\b(?:enviou|enviado|enviada|transferiu|transferido|transferida|realizou|fez\s+um\s+pix|pix\s+enviado|pix\s+realizado|pix\s+agendado|pagamento\s+(?:via\s+)?pix|pagou\s+(?:via\s+)?pix|debito\s+pix|agendamento\s+(?:de\s+)?pix)\b"""
  )

  private val REGEX_PIX_RECEBIDO_EXPLICITO = Regex(
    """\bpix\s+recebido\b|\bcreditad[oa]\b(?!\s+(?:na|em)\s+conta\s+d[eoa]\b)"""
  )

  // Terceiro enviou PARA o usuário ("X te enviou um Pix..."): o verbo de envio é do
  // remetente, não do usuário. A versão ampla neutraliza esse trecho antes de testar
  // envio; a estreita (objeto Pix/valor) prova recebimento. "te enviou uma cobrança
  // Pix" só neutraliza, sem provar recebimento -> cai em revisão.
  private val REGEX_TERCEIRO_ENVIOU = Regex(
    """\bte\s+(?:enviou|transferiu|mandou|fez)\b|(?<!\bvoce\s)\benviou\s+(?:um\s+)?pix(?:\s+de\s+r\$\s*[\d.,]+)?\s+(?:para|pra)\s+voce\b"""
  )
  private val REGEX_TERCEIRO_ENVIOU_PIX = Regex(
    """\bte\s+(?:enviou|transferiu|mandou|fez)\s+(?:um\s+)?(?:pix\b|r\$)|(?<!\bvoce\s)\benviou\s+(?:um\s+)?pix(?:\s+de\s+r\$\s*[\d.,]+)?\s+(?:para|pra)\s+voce\b"""
  )
  private val REGEX_PIX_ENVIADO_EXPLICITO = Regex(
    """\b(?:enviou|enviado|enviada|transferiu|fez\s+um\s+pix|pix\s+enviado|pix\s+agendado|debito\s+pix|agendamento\s+(?:de\s+)?pix)\b"""
  )

  private val REGEX_COMPRA = Regex(
    """\b(?:compra|comprou|compras\s+aprovadas)\b"""
  )

  private val REGEX_PAGAMENTO = Regex(
    """\b(?:pagamento|pagou|pago|paga|boleto|darf|tributo|debito\s+automatico|fatura\s+paga|conta\s+paga)\b"""
  )

  // Reserva interna efetivada (ex.: Porquinho do Inter): exige particípio no passado,
  // para propaganda imperativa ("guarde no Porquinho") não virar aplicação.
  private val REGEX_APLICACAO_PORQUINHO = Regex(
    """\bporquinho\b"""
  )
  private val REGEX_APLICACAO_EFETIVADA = Regex(
    """\b(?:guardad[oa]|guardamos|aplicad[oa]|reservad[oa])\b|\baplicacao\b[^.]*\brealizad[oa]\b"""
  )

  private val REGEX_NEGADA = Regex(
    """\b(?:negada|negado|recusada|recusado|nao\s+autorizada|nao\s+autorizado|nao\s+aprovada|nao\s+aprovado|bloqueada|bloqueado|saldo\s+insuficiente|limite\s+insuficiente|falhou|cancelada\s+pela\s+operadora)\b"""
  )

  private val REGEX_AGENDADA = Regex(
    """\b(?:agendada|agendado|agendamento|programada|programado|sera\s+debitad[oa]|sera\s+pag[oa]|vencimento\s+em|para\s+o\s+dia)\b"""
  )

  private val REGEX_EFETIVADA = Regex(
    """\b(?:aprovada|aprovado|realizada|realizado|concluida|concluido|efetuada|efetuado|confirmada|confirmado|enviado|enviada|recebido|recebida|recebeu|enviou|pagou|pago|paga|creditado|creditada|debitado|debitada|estornado|estornada|reembolsado|reembolsada|devolvido|devolvida|guardad[oa]|guardamos|aplicad[oa]|reservad[oa]|compra\s+de|voce\s+comprou|voce\s+recebeu|voce\s+enviou|voce\s+pagou)\b"""
  )

  private val REGEX_ESTAB_ROTULADO = listOf(
    Regex("""(?i)\bestabelecimento\s*[:\-]\s*([^\n.;,|]+)"""),
    Regex("""(?i)\bfavorecid[oa]\s*[:\-]\s*([^\n.;,|]+)"""),
    Regex("""(?i)\bdestinat[aá]ri[oa]\s*[:\-]\s*([^\n.;,|]+)"""),
    Regex("""(?i)\bremetente\s*[:\-]\s*([^\n.;,|]+)"""),
  )

  private val REGEX_ESTAB_PARA = Regex("""(?i)\bpara\s+([^\n.;,|]{2,64})""")
  private val REGEX_ESTAB_DE = Regex("""(?i)\bde\s+([^\n.;,|]{2,64})""")
  private val REGEX_ESTAB_EM_PURO = Regex("""(?i)\bem\s+([^\n.;,|]{2,64})""")
  private val REGEX_ESTAB_NO_NA = Regex("""(?i)\b(?:no|na)\s+([^\n.;,|]{2,64})""")

  private val REGEX_CORTE_ESTAB = Regex(
    """(?i)\s+(?:no\s+cart[aã]o|cart[aã]o\s+final|final\s+\d{4}|com\s+cart[aã]o|com\s+cashback|no\s+dia|em\s+\d{1,2}/\d{1,2}|[àa]s\s+\d{1,2}[:h]|pelo\s+app|via\s+pix|via\s+cart[aã]o|via\s+d[eé]bito|via\s+cr[eé]dito|no\s+d[eé]bito|no\s+cr[eé]dito|em\s+\d{1,2}\s*x|parcelad[oa]|cpf\b|saldo\b|limite\b|fatura\b|cashback\b|no\s+valor\b|valor\s+total\b|de\s+r\$|de\s+us\$|de\s+eur\b|por\s+saldo|por\s+limite|foi\b|aprovad[oa]|negad[oa]|recusad[oa]|estornad[oa]|agendad[oa]|realizad[oa]|efetuad[oa]|confirmad[oa]|-\s*(?:saldo|limite|cart[aã]o|cashback|cpf)|\(\s*cpf|\(\s*final).*$"""
  )

  private val PALAVRAS_ESTAB_INVALIDAS = setOf(
    "r$", "us$", "eur", "hoje", "ontem", "agora", "dia", "conta", "sua conta", "seu cartao",
    "cartao", "debito", "credito", "pix", "fatura", "app", "aplicativo", "parcelas", "vezes",
    "valor", "loja", "pagamento", "transferencia", "compra", "estorno", "cashback", "saldo",
    "limite", "autorizar", "confirmar", "voce", "sua", "seu", "uma", "um", "o", "a", "os", "as",
    "barra", "barras", "codigo de barras", "codigo", "transacao", "identificacao",
    "sua fatura", "seu limite", "seu saldo", "suas compras", "o app", "a loja",
  )

  /**
   * Processa uma notificação completa: filtro de segurança -> mascaramento CPF -> extração.
   */
  fun processar(banco: String, titulo: String?, texto: String?): ResultadoProcessamento {
    val filtro = SecurityFilter.avaliar(titulo, texto)
    if (filtro is ResultadoFiltro.Descartada) {
      return ResultadoProcessamento.Descartada(filtro.motivo)
    }

    val transacao = extrairSemFiltro(banco = banco, titulo = titulo, texto = texto)
    return ResultadoProcessamento.Aceita(transacao)
  }

  private fun extrairSemFiltro(banco: String, titulo: String?, texto: String?): TransacaoExtraida {
    val tituloLimpo = TextNormalizer.limparParaExibicao(titulo)
    val textoLimpo = TextNormalizer.limparParaExibicao(texto)
    val tituloMascarado = TextNormalizer.mascararCpf(tituloLimpo)
    val textoMascarado = TextNormalizer.mascararCpf(textoLimpo)

    val combinadoMascarado = TextNormalizer.combinarTituloETexto(tituloMascarado, textoMascarado)
    val busca = TextNormalizer.paraBuscaSemAcento(combinadoMascarado)

    val resultadoValor = MoneyParser.extrair(combinadoMascarado)
    val motivos = linkedSetOf<String>()
    motivos.addAll(resultadoValor.motivosRevisao)

    val (tipo, sinal, motivoTipo) = classificarTipoESinal(banco = banco, busca = busca)
    if (motivoTipo != null) {
      motivos.add(motivoTipo)
    }

    val situacao = classificarSituacao(tipo = tipo, busca = busca)
    if (situacao == SituacaoTransacao.DESCONHECIDA && tipo != TipoTransacao.OUTRO) {
      motivos.add(MotivosRevisao.SITUACAO_DESCONHECIDA)
    }

    val estabelecimento = extrairEstabelecimento(
      banco = banco,
      tipo = tipo,
      textoMascarado = textoMascarado,
      tituloMascarado = tituloMascarado,
    )

    val motivosLista = motivos.toList()
    return TransacaoExtraida(
      valorCentavos = resultadoValor.valorCentavos,
      moeda = resultadoValor.moeda,
      sinal = sinal,
      tipo = tipo,
      situacao = situacao,
      estabelecimento = estabelecimento,
      tituloMascarado = tituloMascarado,
      textoMascarado = textoMascarado,
      revisar = motivosLista.isNotEmpty(),
      motivosRevisao = motivosLista,
    )
  }

  private data class ClassificacaoTipo(
    val tipo: TipoTransacao,
    val sinal: Int?,
    val motivoRevisao: String?,
  )

  private fun classificarTipoESinal(banco: String, busca: String): ClassificacaoTipo {
    // Regra explícita da seção 4: "Pagamento recebido" ou direção ambígua -> outro, sinal null e revisão.
    if (
      REGEX_PAGAMENTO_RECEBIDO.containsMatchIn(busca) &&
      !REGEX_ESTORNO.containsMatchIn(busca) &&
      !(
        REGEX_PIX.containsMatchIn(busca) &&
        (
          REGEX_PIX_RECEBIDO_EXPLICITO.containsMatchIn(busca) ||
          REGEX_PIX_ENVIADO_EXPLICITO.containsMatchIn(busca)
        )
      )
    ) {
      return ClassificacaoTipo(
        tipo = TipoTransacao.OUTRO,
        sinal = null,
        motivoRevisao = MotivosRevisao.DIRECAO_AMBIGUA,
      )
    }

    // Gancho por banco para eventuais variações específicas futuras (sem overfitting).
    classificarPorBanco(banco, busca)?.let { return it }

    // Aplicação/reserva interna (Porquinho): sai da conta para a reserva, sinal -1,
    // não é despesa. Precede propaganda/pagamento/compra genéricos.
    if (
      REGEX_APLICACAO_PORQUINHO.containsMatchIn(busca) &&
      REGEX_APLICACAO_EFETIVADA.containsMatchIn(busca)
    ) {
      return ClassificacaoTipo(TipoTransacao.APLICACAO, TipoTransacao.APLICACAO.sinalPadrao, null)
    }

    // Propaganda com valor sem verbo claro de efetivação/negativa/agendamento -> outro + revisão.
    if (
      REGEX_PROPAGANDA.containsMatchIn(busca) &&
      !REGEX_NEGADA.containsMatchIn(busca) &&
      !REGEX_AGENDADA.containsMatchIn(busca) &&
      !REGEX_ESTORNO.containsMatchIn(busca) &&
      !REGEX_PIX_RECEBIDO.containsMatchIn(busca) &&
      !REGEX_PIX_ENVIADO.containsMatchIn(busca) &&
      !REGEX_EFETIVADA.containsMatchIn(busca)
    ) {
      return ClassificacaoTipo(
        tipo = TipoTransacao.OUTRO,
        sinal = null,
        motivoRevisao = MotivosRevisao.TIPO_DESCONHECIDO,
      )
    }

    // Estorno/reembolso tem prioridade sobre compra (ex.: "Estorno de compra").
    if (REGEX_ESTORNO.containsMatchIn(busca)) {
      return ClassificacaoTipo(TipoTransacao.ESTORNO, TipoTransacao.ESTORNO.sinalPadrao, null)
    }

    // Pix: requer direção inequívoca. "X te enviou um Pix" é recebimento: neutraliza
    // o verbo do remetente antes de testar envio e conta como prova de recebimento.
    if (REGEX_PIX.containsMatchIn(busca)) {
      val buscaEnvio = busca.replace(REGEX_TERCEIRO_ENVIOU, " | ")
      val recebeuExplicito = REGEX_PIX_RECEBIDO_EXPLICITO.containsMatchIn(busca) ||
        REGEX_TERCEIRO_ENVIOU_PIX.containsMatchIn(busca)
      val recebeu = recebeuExplicito || REGEX_PIX_RECEBIDO.containsMatchIn(busca)
      val enviou = REGEX_PIX_ENVIADO.containsMatchIn(buscaEnvio)
      val enviouExplicito = REGEX_PIX_ENVIADO_EXPLICITO.containsMatchIn(buscaEnvio)
      return when {
        recebeuExplicito && !enviouExplicito -> ClassificacaoTipo(
          TipoTransacao.PIX_RECEBIDO,
          TipoTransacao.PIX_RECEBIDO.sinalPadrao,
          null,
        )
        enviouExplicito && !recebeuExplicito -> ClassificacaoTipo(
          TipoTransacao.PIX_ENVIADO,
          TipoTransacao.PIX_ENVIADO.sinalPadrao,
          null,
        )
        recebeu && !enviou -> ClassificacaoTipo(
          TipoTransacao.PIX_RECEBIDO,
          TipoTransacao.PIX_RECEBIDO.sinalPadrao,
          null,
        )
        enviou && !recebeu -> ClassificacaoTipo(
          TipoTransacao.PIX_ENVIADO,
          TipoTransacao.PIX_ENVIADO.sinalPadrao,
          null,
        )
        else -> ClassificacaoTipo(
          TipoTransacao.OUTRO,
          null,
          MotivosRevisao.DIRECAO_AMBIGUA,
        )
      }
    }

    // Compra (inclui compra negada/não autorizada, que mantém tipo "compra").
    if (REGEX_COMPRA.containsMatchIn(busca)) {
      return ClassificacaoTipo(TipoTransacao.COMPRA, TipoTransacao.COMPRA.sinalPadrao, null)
    }

    // Pagamento (boleto, fatura, tributos etc.).
    if (REGEX_PAGAMENTO.containsMatchIn(busca)) {
      return ClassificacaoTipo(TipoTransacao.PAGAMENTO, TipoTransacao.PAGAMENTO.sinalPadrao, null)
    }

    // Transferência sem direção explícita.
    if (busca.contains("transferencia") || busca.contains("ted") || busca.contains("doc")) {
      return ClassificacaoTipo(TipoTransacao.OUTRO, null, MotivosRevisao.DIRECAO_AMBIGUA)
    }

    return ClassificacaoTipo(TipoTransacao.OUTRO, null, MotivosRevisao.TIPO_DESCONHECIDO)
  }

  private fun classificarPorBanco(banco: String, busca: String): ClassificacaoTipo? {
    // Regras comuns atendem aos três bancos com segurança; ganchos explícitos mantêm extensibilidade.
    return when (banco) {
      "inter", "itau", "contabilizei" -> null
      else -> null
    }
  }

  private fun classificarSituacao(tipo: TipoTransacao, busca: String): SituacaoTransacao {
    if (REGEX_NEGADA.containsMatchIn(busca)) return SituacaoTransacao.NEGADA
    if (REGEX_AGENDADA.containsMatchIn(busca)) return SituacaoTransacao.AGENDADA
    if (tipo == TipoTransacao.OUTRO && REGEX_PROPAGANDA.containsMatchIn(busca)) {
      return SituacaoTransacao.DESCONHECIDA
    }
    if (REGEX_EFETIVADA.containsMatchIn(busca)) return SituacaoTransacao.EFETIVADA
    return SituacaoTransacao.DESCONHECIDA
  }

  private fun extrairEstabelecimento(
    banco: String,
    tipo: TipoTransacao,
    textoMascarado: String,
    tituloMascarado: String,
  ): String? {
    val fontes = listOf(textoMascarado, tituloMascarado).filter { it.isNotBlank() }

    // 1. Campos explicitamente rotulados.
    for (fonte in fontes) {
      for (regex in REGEX_ESTAB_ROTULADO) {
        val match = regex.find(fonte) ?: continue
        limparCandidatoEstabelecimento(match.groupValues[1])?.let { return it }
      }
    }

    // 2. Padrões específicos por tipo de transação.
    val padroesPorTipo: List<Regex> = when (tipo) {
      TipoTransacao.PIX_ENVIADO, TipoTransacao.PAGAMENTO ->
        listOf(REGEX_ESTAB_PARA, REGEX_ESTAB_EM_PURO, REGEX_ESTAB_NO_NA)
      TipoTransacao.PIX_RECEBIDO ->
        listOf(REGEX_ESTAB_DE)
      TipoTransacao.COMPRA, TipoTransacao.ESTORNO ->
        listOf(REGEX_ESTAB_EM_PURO, REGEX_ESTAB_NO_NA, REGEX_ESTAB_PARA)
      TipoTransacao.APLICACAO, TipoTransacao.OUTRO -> emptyList()
    }

    for (fonte in fontes) {
      for (regex in padroesPorTipo) {
        var inicio = 0
        while (inicio < fonte.length) {
          val match = regex.find(fonte, inicio) ?: break
          val bruto = match.groupValues[1]
          limparCandidatoEstabelecimento(bruto)?.let { return it }
          inicio = match.range.first + 1
        }
      }
    }

    // Gancho por banco para extensões futuras documentadas.
    return when (banco) {
      "inter", "itau", "contabilizei" -> null
      else -> null
    }
  }

  private fun limparCandidatoEstabelecimento(bruto: String): String? {
    var candidato = bruto
      .replace(REGEX_CORTE_ESTAB, "")
      .trim()
      .trimEnd('.', ',', ';', ':', '-', '!', '?', ')')
      .trimStart('(', '-', ':')
      .trim()

    // Remove eventual artigo residual no final ou início se sobrar isolado.
    if (candidato.length < 2 || candidato.length > 60) return null

    // Não aceita trechos que contenham valor monetário ou somente dígitos/pontuação.
    if (candidato.contains("R$", ignoreCase = true) || candidato.contains("US$", ignoreCase = true)) {
      return null
    }
    if (candidato.contains(TextNormalizer.CPF_MASCARA)) return null
    if (candidato.none { it.isLetter() }) return null
    if (Regex("""^\d{1,2}\s*x\b""", RegexOption.IGNORE_CASE).containsMatchIn(candidato)) return null
    if (Regex("""^\d{1,2}/\d{1,2}""").containsMatchIn(candidato)) return null

    val semAcento = TextNormalizer.paraBuscaSemAcento(candidato)
    if (semAcento in PALAVRAS_ESTAB_INVALIDAS) return null

    // Evita capturar frases genéricas começando com preposições/pronomes comuns.
    if (
      semAcento.startsWith("seu ") ||
      semAcento.startsWith("sua ") ||
      semAcento.startsWith("o dia ") ||
      semAcento.startsWith("valor ") ||
      semAcento.startsWith("credito ") ||
      semAcento.startsWith("debito ") ||
      semAcento.startsWith("boleto ") ||
      semAcento.startsWith("parcela ") ||
      semAcento.startsWith("autorizar ") ||
      semAcento.startsWith("confirmar ") ||
      semAcento.startsWith("mais ") ||
      semAcento.startsWith("voce ") ||
      semAcento.startsWith("conta ")
    ) {
      return null
    }

    // Se começou com "a " / "o " seguido de apenas 1 palavra genérica, descarta.
    val palavras = semAcento.split(' ').filter { it.isNotBlank() }
    if (palavras.size == 2 && palavras[0] in setOf("o", "a", "os", "as", "um", "uma") && palavras[1] in PALAVRAS_ESTAB_INVALIDAS) {
      return null
    }

    // Colapsa espaços extras preservando a grafia original.
    candidato = TextNormalizer.limparParaExibicao(candidato)
    return candidato.ifBlank { null }
  }
}
