package com.example.ui

import com.example.data.EventoDecisaoEntity
import com.example.domain.ModoMetaDiaria
import com.example.domain.MotivoForaDaSoma
import com.example.domain.NaturezaMovimento
import com.example.domain.PeriodoLimite
import com.example.domain.ProgressoLimite
import com.example.domain.TipoEventoDecisao
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Formatações de UI em Kotlin puro (valores sempre em Long centavos, nunca Float/Double).
 */
object UiFormatters {

  private val dateTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale("pt", "BR"))

  private val dataFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale("pt", "BR"))

  private val mesFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMMM 'de' yyyy", Locale("pt", "BR"))

  const val VALOR_OCULTO = "R$ •••••"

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

  /** Movimento com sinal no próprio valor: negativo = saída, positivo = entrada. */
  fun formatarComSinal(centavos: Long): String =
    formatarCentavos(abs(centavos), "BRL", centavos.compareTo(0L))

  /** Saldo: só o negativo leva sinal. */
  fun formatarSaldo(centavos: Long): String =
    formatarCentavos(abs(centavos), "BRL", if (centavos < 0L) -1 else null)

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

  /** [dataIso] no formato aaaa-mm-dd, já validado na importação. */
  fun formatarData(dataIso: String): String = LocalDate.parse(dataIso).format(dataFormatter)

  /** [instanteIso] com fuso, já validado na importação; exibido no fuso do aparelho. */
  fun formatarInstante(instanteIso: String): String =
    formatarDataHora(OffsetDateTime.parse(instanteIso).toInstant().toEpochMilli())

  /** A data é do último saldo informado no desktop; não prova que a conta fechou. */
  fun rotuloConciliacao(dataIso: String?): String = if (dataIso == null) {
    "Sem saldo informado registrado"
  } else {
    "Último saldo informado em ${formatarData(dataIso)}"
  }

  /** Ex.: "Dezembro de 2026". */
  fun formatarMes(mes: YearMonth): String =
    mes.format(mesFormatter).replaceFirstChar { it.uppercase(Locale.ROOT) }

  fun rotuloPeriodoLimite(periodo: PeriodoLimite): String = when (periodo) {
    PeriodoLimite.DIARIO -> "Diário"
    PeriodoLimite.SEMANAL -> "Semanal"
    PeriodoLimite.MENSAL -> "Mensal"
  }

  fun rotuloModoMeta(modo: ModoMetaDiaria): String = when (modo) {
    ModoMetaDiaria.NENHUMA -> "Nenhuma"
    ModoMetaDiaria.RECALCULADA -> "Recalculada"
    ModoMetaDiaria.FIXA -> "Fixa"
  }

  fun rotuloDiasRestantes(progresso: ProgressoLimite): String = when {
    progresso.limite.periodo == PeriodoLimite.DIARIO -> "Hoje"
    progresso.diasRestantes == 1 -> "Último dia"
    else -> "${progresso.diasRestantes} dias restantes, contando hoje"
  }

  fun rotuloMotivoForaDaSoma(motivo: MotivoForaDaSoma): String {
    return when (motivo) {
      MotivoForaDaSoma.NAO_EFETIVADA -> "não efetivada"
      MotivoForaDaSoma.SEM_VALOR -> "sem valor"
      MotivoForaDaSoma.SEM_SINAL -> "sem direção (entrada ou saída)"
      MotivoForaDaSoma.MOEDA_NAO_BRL -> "moeda estrangeira ou não identificada"
      MotivoForaDaSoma.MARCADA_PARA_REVISAO -> "marcada para revisão"
      MotivoForaDaSoma.AVISO_REPETIDO -> "aviso repetido, já contado"
      MotivoForaDaSoma.IGNORADA -> "ignorado por você"
      MotivoForaDaSoma.NATUREZA_NAO_SOMA -> "não é gasto nem receita"
      MotivoForaDaSoma.NATUREZA_INCOMPATIVEL ->
        "a classificação não combina com a direção do aviso; corrija"
      MotivoForaDaSoma.JA_NO_EXTRATO -> "já no extrato"
    }
  }

  fun rotuloNatureza(natureza: NaturezaMovimento): String {
    return when (natureza) {
      NaturezaMovimento.GASTO -> "Gasto"
      NaturezaMovimento.RECEITA -> "Receita"
      NaturezaMovimento.TRANSFERENCIA_PROPRIA -> "Entre minhas contas"
      NaturezaMovimento.PAGAMENTO_FATURA -> "Pagamento de fatura"
      NaturezaMovimento.RESERVA -> "Guardado na reserva"
      NaturezaMovimento.CONTAS_A_PAGAR -> "Guardado para contas a pagar"
    }
  }

  /** Ex.: "Gasto · Café" ou "Ignorado". O nome da categoria é o do momento da decisão. */
  fun rotuloDecisao(decisao: EventoDecisaoEntity): String {
    if (decisao.tipo == TipoEventoDecisao.IGNORADO.codigo) return "Ignorado"
    val natureza = NaturezaMovimento.deCodigo(decisao.natureza)?.let(::rotuloNatureza)
    return listOfNotNull(natureza ?: "Classificado", decisao.categoriaNome).joinToString(" · ")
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
