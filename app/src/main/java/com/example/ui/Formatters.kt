package com.example.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formatações de UI em Kotlin puro (valores sempre em Long centavos, nunca Float/Double).
 */
object UiFormatters {

  private val dateTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale("pt", "BR"))

  fun formatarCentavos(centavos: Long?, moeda: String?, sinal: Int?): String {
    if (centavos == null) return "Valor indisponível"
    val prefixoSinal = when (sinal) {
      -1 -> "- "
      1 -> "+ "
      else -> ""
    }
    val reais = centavos / 100L
    val frac = centavos % 100L
    val reaisStr = agruparMilhares(reais)
    val fracStr = frac.toString().padStart(2, '0')
    val simbolo = if (moeda == null || moeda == "BRL") "R$" else moeda
    return "$prefixoSinal$simbolo $reaisStr,$fracStr"
  }

  private fun agruparMilhares(valor: Long): String {
    val texto = valor.toString()
    if (texto.length <= 3) return texto
    val sb = StringBuilder()
    var contador = 0
    for (i in texto.length - 1 downTo 0) {
      if (contador > 0 && contador % 3 == 0) {
        sb.append('.')
      }
      sb.append(texto[i])
      contador++
    }
    return sb.reverse().toString()
  }

  fun formatarDataHora(timestampMs: Long?): String {
    if (timestampMs == null || timestampMs <= 0L) return "Ainda não registrado"
    return Instant.ofEpochMilli(timestampMs)
      .atZone(ZoneId.systemDefault())
      .format(dateTimeFormatter)
  }

  fun rotuloBanco(slug: String): String {
    return when (slug.lowercase(Locale.ROOT)) {
      "inter" -> "Inter"
      "itau" -> "Itaú"
      "contabilizei" -> "Contabilizei Bank"
      else -> slug.replaceFirstChar { it.uppercase(Locale.ROOT) }
    }
  }

  fun rotuloTipo(codigo: String): String {
    return when (codigo) {
      "compra" -> "Compra"
      "pix_enviado" -> "Pix enviado"
      "pix_recebido" -> "Pix recebido"
      "pagamento" -> "Pagamento"
      "aplicacao" -> "Aplicação"
      "estorno" -> "Estorno"
      else -> "Outro"
    }
  }

  fun rotuloSituacao(codigo: String): String {
    return when (codigo) {
      "efetivada" -> "Efetivada"
      "negada" -> "Negada"
      "agendada" -> "Agendada"
      else -> "Desconhecida"
    }
  }

  fun rotuloMotivoDescarte(codigo: String): String {
    return when (codigo) {
      "autenticacao" -> "Autenticação (OTP/token/senha)"
      "promocional" -> "Promocional (marketing)"
      "codigo_isolado" -> "Código numérico isolado"
      "sem_valor_nem_termo" -> "Sem valor nem termo de transação"
      else -> codigo
    }
  }
}
