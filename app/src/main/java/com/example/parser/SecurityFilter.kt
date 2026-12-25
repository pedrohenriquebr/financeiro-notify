package com.example.parser

/**
 * Filtro de segurança executado antes de qualquer gravação ou log.
 * Regras (seção 3):
 * 1) Descarta mensagens de autenticação (OTP/token/senha/código de verificação etc.), mesmo com valor.
 * 2) Descarta mensagens promocionais somente quando houver marcador promocional forte e não houver
 *    marcador de transação efetivada/real. Em dúvida, preserva para revisão.
 * 3) Não descarta apenas por conter 4 a 8 dígitos ou a palavra "código" (ex.: cartão final, código de barras).
 * 4) Sequência isolada de 4 a 8 dígitos só descarta se não houver valor monetário nem termo de transação.
 * 5) Sem valor monetário e sem termo de transação: descarta.
 */
object SecurityFilter {

  private val REGEX_TERMOS_AUTENTICACAO = listOf(
    Regex("""\bcodigo\s+(?:de\s+|para\s+)?(?:verificacao|seguranca|acesso|confirmacao|autorizacao|autenticacao|ativacao|validacao|uso\s+unico|temporario)\b"""),
    Regex("""\buse\s+o\s+codigo\b"""),
    Regex("""\binforme\s+o\s+codigo\b"""),
    Regex("""\bdigite\s+o\s+codigo\b"""),
    Regex("""\bseu\s+codigo\s*(?:e|:|-|\d{4,8})"""),
    Regex("""\bcodigo\s+\d{4,8}\b"""),
    Regex("""\bnao\s+compartilhe\s+(?:este|esse|o|seu)\s+codigo\b"""),
    Regex("""\bnao\s+compartilhe\s+(?:este|esse|o|seu)\s+token\b"""),
    Regex("""\bnao\s+compartilhe\s+sua\s+senha\b"""),
    Regex("""\bcodigo\s+para\s+autorizar\b"""),
    Regex("""\bautorizar\s+o\s+acesso\b"""),
    Regex("""\btoken\b"""),
    Regex("""\botp\b"""),
    Regex("""\bsenha\b"""),
    Regex("""\b2fa\b"""),
    Regex("""\bverificacao\s+em\s+duas\s+etapas\b"""),
    Regex("""\bchave\s+de\s+seguranca\b"""),
  )

  private val REGEX_MARCADORES_PROMOCIONAIS = listOf(
    Regex("""\baproveite\b"""),
    Regex("""\b(?:oferta|ofertas)\b"""),
    Regex("""\bgaranta\b"""),
    Regex("""\bachadinho\b"""),
    Regex("""\bdesconto\s+de\s+\d+(?:[.,]\d+)?\s*%"""),
    Regex("""\bcupom\s+(?:de\s+desconto|promocional)\b"""),
    Regex("""\bpromo(?:cao|coes|cional)?\b"""),
    Regex("""\bgift\s+card\b"""),
    Regex("""\binter\s+shop\b"""),
    Regex("""\bduo\s+gourmet\b"""),
    Regex("""\binter\s+prime\b"""),
    Regex("""\bassine\b"""),
    Regex("""\bplano\s+anual\b"""),
    Regex("""\bpor\s+apenas\b"""),
    Regex("""\bantes\s+que\s+(?:a\s+oferta\s+)?acabe\b"""),
    Regex("""\bconfira\s+(?:no|na)\s+(?:app|aplicativo|shop|inter\s+shop)\b"""),
    Regex("""\bsimule\b"""),
    Regex("""\bpre[-\s]?aprovad[ao]\b"""),
    Regex("""\bganhe\s+(?:um\s+)?bonus\b"""),
    Regex("""\bfrete\s+gratis\b"""),
    Regex("""\bso\s+hoje\b"""),
    Regex("""\bganhe\s+ate\b"""),
    Regex("""\b\d+(?:[.,]\d+)?\s*%\s*(?:de\s+)?cashback\b"""),
    Regex("""\bcashback\b.{0,30}\b\d+(?:[.,]\d+)?\s*%"""),
  )

  private val REGEX_PROTECAO_TRANSACAO = listOf(
    Regex("""\bcompra\b.{0,80}\b(?:aprovad[ao]|realizad[ao]|negad[ao])\b"""),
    Regex("""\bcompra\s+nao\s+autorizad[ao]\b"""),
    Regex("""\bpix\s+(?:recebido|recebida|enviado|enviada|creditado|creditada|debitado|debitada|realizado|realizada)\b"""),
    Regex("""\bpix\b.{0,60}\b(?:recebido|recebida|enviado|enviada|creditado|creditada|debitado|debitada|realizado|realizada)\b"""),
    Regex("""\b(?:recebeu|enviou|recebido|enviado)\b.{0,40}\bpix\b"""),
    Regex("""\bpagamento\b.{0,80}\b(?:efetuado|efetuada|realizado|realizada|recebido|recebida|confirmado|confirmada|aprovado|aprovada)\b"""),
    Regex("""\b(?:estorno|estornada|estornado|reembolso|reembolsada|reembolsado)\b"""),
    Regex("""\btransferencia\b.{0,40}\b(?:recebid[ao]|enviad[ao]|realizad[ao]|efetuad[ao]|efetivad[ao])\b"""),
    Regex("""\bdebito\b.{0,40}\b(?:realizad[ao]|efetuad[ao]|efetivad[ao])\b"""),
    Regex("""\bsaque\b.{0,40}\b(?:realizad[ao]|efetuad[ao]|efetivad[ao])\b"""),
    Regex("""\bfatura\b.{0,30}\b(?:paga|pago|quitada|quitado)\b"""),
    Regex("""\bdinheiro\s+guardado\b.{0,30}\bporquinho\b"""),
    Regex("""\bfoi\s+guardado\s+automaticamente\b"""),
    Regex("""\b(?:aplicacao|aplicado|aplicada|resgate|resgatado|resgatada)\b.{0,40}\b(?:efetivad[ao]|realizad[ao]|confirmad[ao])\b"""),
    Regex("""\bcobranca\s+(?:via\s+)?pix\b"""),
    Regex("""\b(?:aprovad[ao]|realizad[ao]|negad[ao])\b.{0,40}\bcompra\b"""),
    Regex("""\bboleto\b.{0,40}\b(?:pago|paga|efetuad[ao]|realizad[ao])\b"""),
    Regex("""\bguardado\b.{0,30}\bporquinho\b"""),
    Regex("""\b(?:creditad[ao]|debitad[ao])\b"""),
    Regex("""\bagendamento\b.{0,30}\bconfirmad[ao]\b"""),
  )

  private val REGEX_TERMO_TRANSACAO = Regex(
    """\b(?:compra|compras|comprou|pix|pagamento|pagamentos|pagou|pago|paga|pagar|transferencia|transferiu|transferido|transferida|ted|doc|estorno|estornada|estornado|reembolso|reembolsada|reembolsado|fatura|debito|debitado|debitada|credito|creditado|creditada|saque|boleto|transacao|negada|negado|recusada|recusado|nao\s+autorizada|nao\s+autorizado|agendada|agendado|agendamento|programada|programado|cobranca|recebeu|recebido|recebida|enviou|enviado|enviada|aprovada|aprovado|cartao\s+final|codigo\s+de\s+barras|codigo\s+da\s+transacao|codigo\s+do\s+pix|codigo\s+pix|cashback|saldo|limite|parcela|parcelada|parcelado|parcelas)\b"""
  )

  private val REGEX_SEQUENCIA_4_A_8_DIGITOS = Regex("""(?<!\d)\d{4,8}(?!\d)""")

  private val REGEX_CODIGOS_LEGITIMOS = Regex(
    """\b(?:codigo\s+de\s+barras|codigo\s+da\s+transacao|codigo\s+de\s+identificacao|codigo\s+identificador|codigo\s+do\s+pix|codigo\s+pix)\b"""
  )

  fun avaliar(titulo: String?, texto: String?): ResultadoFiltro {
    val combinado = TextNormalizer.combinarTituloETexto(titulo, texto)
    if (combinado.isBlank()) {
      return ResultadoFiltro.Descartada(MotivoDescarte.SEM_VALOR_NEM_TERMO)
    }

    val busca = TextNormalizer.paraBuscaSemAcento(combinado)

    // Remove expressões legítimas contendo "código" antes da checagem de código de autenticação
    // (sem interferir em mensagens que também tragam OTP/token/senha/use o código).
    val buscaSemCodigosLegitimos = REGEX_CODIGOS_LEGITIMOS.replace(busca, " ")

    // 1. Mensagem de autenticação sempre é descartada, mesmo contendo valor monetário.
    if (REGEX_TERMOS_AUTENTICACAO.any { it.containsMatchIn(buscaSemCodigosLegitimos) }) {
      return ResultadoFiltro.Descartada(MotivoDescarte.AUTENTICACAO)
    }

    // 2. Promoção só é descartada com marcador forte e sem marcador de transação real.
    val temMarcadorPromocional = REGEX_MARCADORES_PROMOCIONAIS.any { it.containsMatchIn(busca) }
    val temProtecaoTransacao = REGEX_PROTECAO_TRANSACAO.any { it.containsMatchIn(busca) }
    if (temMarcadorPromocional && !temProtecaoTransacao) {
      return ResultadoFiltro.Descartada(MotivoDescarte.PROMOCIONAL)
    }

    val temValorMonetario = MoneyParser.possuiAlgumValorMonetario(combinado)
    val temTermoTransacao = REGEX_TERMO_TRANSACAO.containsMatchIn(busca)

    // 3. Sequência isolada de 4 a 8 dígitos só descarta se não houver valor nem termo de transação.
    if (!temValorMonetario && !temTermoTransacao) {
      return if (REGEX_SEQUENCIA_4_A_8_DIGITOS.containsMatchIn(busca)) {
        ResultadoFiltro.Descartada(MotivoDescarte.CODIGO_ISOLADO)
      } else {
        ResultadoFiltro.Descartada(MotivoDescarte.SEM_VALOR_NEM_TERMO)
      }
    }

    return ResultadoFiltro.Aceita
  }
}
