package com.example.parser

/**
 * Filtro de segurança executado antes de qualquer gravação ou log.
 * Regras (seção 3):
 * 1) Descarta mensagens de autenticação (OTP/token/senha/código de verificação etc.), mesmo com valor.
 * 2) Não descarta apenas por conter 4 a 8 dígitos ou a palavra "código" (ex.: cartão final, código de barras).
 * 3) Sequência isolada de 4 a 8 dígitos só descarta se não houver valor monetário nem termo de transação.
 * 4) Sem valor monetário e sem termo de transação: descarta.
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

    val temValorMonetario = MoneyParser.possuiAlgumValorMonetario(combinado)
    val temTermoTransacao = REGEX_TERMO_TRANSACAO.containsMatchIn(busca)

    // 2. Sequência isolada de 4 a 8 dígitos só descarta se não houver valor nem termo de transação.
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
