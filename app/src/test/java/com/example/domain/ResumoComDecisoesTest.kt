package com.example.domain

import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity
import com.example.domain.DadosFicticios.AGORA_MS
import com.example.domain.DadosFicticios.MINUTO_MS
import com.example.domain.DadosFicticios.classificado
import com.example.domain.DadosFicticios.ignorado
import com.example.domain.DadosFicticios.registro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Efeito das decisões nos totais (dados FICTICIOS). Sem decisões, ver ResumoMovimentosTest. */
class ResumoComDecisoesTest {

  private val periodo = PeriodoMes(AGORA_MS - 60 * MINUTO_MS, AGORA_MS + 60 * MINUTO_MS)

  @Test
  fun `decisao de outro grupo nao muda nada`() {
    val registros = listOf(
      registro("compra"),
      registro("pix", valor = 5_000L, sinal = 1, tipo = "pix_recebido"),
      registro("estorno", valor = 300L, sinal = 1, tipo = "estorno"),
      registro("porquinho", valor = 700L, tipo = "aplicacao"),
    )
    val semDecisao = ResumoMovimentos.calcular(registros, periodo)
    val outro = ignorado(registro("outro"))

    assertEquals(semDecisao, calcular(registros, outro))
    assertEquals(5_000L, semDecisao.entradasCentavos)
    assertEquals(700L, semDecisao.saidasCentavos)
    assertEquals(700L, semDecisao.aplicacoesCentavos)
  }

  @Test
  fun `pagamento da fatura nao soma de novo as compras`() {
    val compra = registro("compra")
    val fatura = registro("fatura", valor = 9_000L, tipo = "pagamento")

    val resumo = calcular(
      listOf(compra, fatura),
      classificado(compra, NaturezaMovimento.GASTO),
      classificado(fatura, NaturezaMovimento.PAGAMENTO_FATURA),
    )

    assertEquals(1_000L, resumo.saidasCentavos)
    assertEquals(listOf(MotivoForaDaSoma.NATUREZA_NAO_SOMA), resumo.motivos("fatura"))
    assertTrue(resumo.motivos("compra").isEmpty())
  }

  @Test
  fun `transferencia propria fica fora nos dois sentidos`() {
    val saida = registro("saida", tipo = "pix_enviado")
    val entrada = registro("entrada", sinal = 1, tipo = "pix_recebido")

    val resumo = calcular(
      listOf(saida, entrada),
      classificado(saida, NaturezaMovimento.TRANSFERENCIA_PROPRIA),
      classificado(entrada, NaturezaMovimento.TRANSFERENCIA_PROPRIA),
    )

    assertEquals(0L, resumo.saidasCentavos)
    assertEquals(0L, resumo.entradasCentavos)
    assertEquals(2, resumo.quantidadeForaDaSoma)
  }

  @Test
  fun `reserva contas a pagar e ignorado ficam fora com motivo`() {
    val pix = registro("pix", tipo = "pix_enviado")
    val casos = listOf(
      classificado(pix, NaturezaMovimento.RESERVA) to MotivoForaDaSoma.NATUREZA_NAO_SOMA,
      classificado(pix, NaturezaMovimento.CONTAS_A_PAGAR) to MotivoForaDaSoma.NATUREZA_NAO_SOMA,
      ignorado(pix) to MotivoForaDaSoma.IGNORADA,
    )

    casos.forEach { (decisao, motivo) ->
      val resumo = calcular(listOf(pix), decisao)
      assertEquals(0L, resumo.saidasCentavos)
      assertEquals(listOf(motivo), resumo.motivos("pix"))
    }
  }

  @Test
  fun `receita classificada soma nas entradas`() {
    val pix = registro("pix", sinal = 1, tipo = "pix_recebido")

    val resumo = calcular(listOf(pix), classificado(pix, NaturezaMovimento.RECEITA))

    assertEquals(1_000L, resumo.entradasCentavos)
  }

  @Test
  fun `natureza que contraria o sinal fica fora com motivo proprio`() {
    val entrada = registro("entrada", sinal = 1, tipo = "pix_recebido")
    val saida = registro("saida")

    val resumo = calcular(
      listOf(entrada, saida),
      classificado(entrada, NaturezaMovimento.GASTO),
      classificado(saida, NaturezaMovimento.RECEITA),
    )

    assertEquals(0L, resumo.entradasCentavos)
    assertEquals(0L, resumo.saidasCentavos)
    assertEquals(listOf(MotivoForaDaSoma.NATUREZA_INCOMPATIVEL), resumo.motivos("entrada"))
    assertEquals(listOf(MotivoForaDaSoma.NATUREZA_INCOMPATIVEL), resumo.motivos("saida"))
  }

  @Test
  fun `estorno classificado como gasto continua abatendo as saidas`() {
    val compra = registro("compra", valor = 5_000L)
    val estorno = registro("estorno", sinal = 1, tipo = "estorno")

    val comoGasto = calcular(listOf(compra, estorno), classificado(estorno, NaturezaMovimento.GASTO))
    assertEquals(4_000L, comoGasto.saidasCentavos)
    assertEquals(1_000L, comoGasto.estornosCentavos)

    val comoReceita = calcular(listOf(compra, estorno), classificado(estorno, NaturezaMovimento.RECEITA))
    assertEquals(5_000L, comoReceita.saidasCentavos)
    assertEquals(1_000L, comoReceita.entradasCentavos)
  }

  @Test
  fun `aplicacao confirmada como reserva continua a parte e como gasto vira saida`() {
    val porquinho = registro("porquinho", tipo = "aplicacao")

    val reserva = calcular(listOf(porquinho), classificado(porquinho, NaturezaMovimento.RESERVA))
    assertEquals(1_000L, reserva.aplicacoesCentavos)
    assertEquals(0L, reserva.saidasCentavos)
    assertEquals(0, reserva.quantidadeForaDaSoma)

    val gasto = calcular(listOf(porquinho), classificado(porquinho, NaturezaMovimento.GASTO))
    assertEquals(0L, gasto.aplicacoesCentavos)
    assertEquals(1_000L, gasto.saidasCentavos)
  }

  @Test
  fun `classificar nao poe na soma um aviso em revisao`() {
    val duvidoso = registro("duvidoso", revisar = true)

    val resumo = calcular(listOf(duvidoso), classificado(duvidoso, NaturezaMovimento.GASTO))

    assertEquals(0L, resumo.saidasCentavos)
    assertEquals(listOf(MotivoForaDaSoma.MARCADA_PARA_REVISAO), resumo.motivos("duvidoso"))
  }

  @Test
  fun `aviso repetido recebe a decisao do grupo e segue contado uma vez`() {
    val original = registro("a", chave = "k")
    val repetido = registro("b", chave = "k", quandoMs = AGORA_MS + MINUTO_MS)
    val decisao = classificado(original, NaturezaMovimento.GASTO)

    val resumo = calcular(listOf(original, repetido), decisao)

    assertEquals(1_000L, resumo.saidasCentavos)
    assertEquals(listOf(MotivoForaDaSoma.AVISO_REPETIDO), resumo.motivos("b"))
    assertEquals(listOf(decisao, decisao), resumo.movimentos.map { it.decisao })
  }

  private fun calcular(
    registros: List<NotificationRecordEntity>,
    vararg eventos: EventoDecisaoEntity,
  ): ResumoMovimentos =
    ResumoMovimentos.calcular(registros, periodo, DecisoesVigentes.derivar(eventos.toList()))

  private fun ResumoMovimentos.motivos(id: String): List<MotivoForaDaSoma> =
    movimentos.single { it.registro.id == id }.motivosForaDaSoma
}
