package com.example.domain

import com.example.data.NotificationRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset

/** Regras do total prévio do mês (dados FICTICIOS). */
class ResumoMovimentosTest {

  private val fuso = ZoneOffset.ofHours(-3)
  private val periodo = PeriodoMes.de(YearMonth.of(2030, 1), fuso)
  private val meioDoMes = Instant.parse("2030-01-15T13:00:00Z").toEpochMilli()
  private val minuto = 60_000L

  @Test
  fun `mes vazio tem totais zerados`() {
    val resumo = calcular()

    assertTrue(resumo.movimentos.isEmpty())
    assertEquals(0L, resumo.entradasCentavos)
    assertEquals(0L, resumo.saidasCentavos)
    assertEquals(0L, resumo.estornosCentavos)
    assertEquals(0L, resumo.aplicacoesCentavos)
    assertEquals(0, resumo.quantidadeForaDaSoma)
  }

  @Test
  fun `soma entradas e saidas efetivadas separadamente`() {
    val resumo = calcular(
      registro("pix", valor = 500_000L, sinal = 1, tipo = "pix_recebido"),
      registro("compra", valor = 12_345L),
      registro("boleto", valor = 10_000L, tipo = "pagamento"),
    )

    assertEquals(500_000L, resumo.entradasCentavos)
    assertEquals(22_345L, resumo.saidasCentavos)
    assertEquals(0, resumo.quantidadeForaDaSoma)
  }

  @Test
  fun `negada agendada e desconhecida ficam fora por nao serem efetivadas`() {
    listOf("negada", "agendada", "desconhecida").forEach { situacao ->
      verificarForaDaSoma(
        registro("r", situacao = situacao),
        MotivoForaDaSoma.NAO_EFETIVADA,
      )
    }
  }

  @Test
  fun `sem valor fica fora`() {
    verificarForaDaSoma(registro("r", valor = null), MotivoForaDaSoma.SEM_VALOR)
  }

  @Test
  fun `sem sinal fica fora`() {
    verificarForaDaSoma(registro("r", sinal = null), MotivoForaDaSoma.SEM_SINAL)
  }

  @Test
  fun `moeda estrangeira ou nula fica fora`() {
    listOf("USD", null).forEach { moeda ->
      verificarForaDaSoma(registro("r", moeda = moeda), MotivoForaDaSoma.MOEDA_NAO_BRL)
    }
  }

  @Test
  fun `marcada para revisao fica fora`() {
    verificarForaDaSoma(registro("r", revisar = true), MotivoForaDaSoma.MARCADA_PARA_REVISAO)
  }

  @Test
  fun `item fora da soma lista todos os motivos`() {
    verificarForaDaSoma(
      registro("r", situacao = "negada", valor = null, revisar = true),
      MotivoForaDaSoma.NAO_EFETIVADA,
      MotivoForaDaSoma.SEM_VALOR,
      MotivoForaDaSoma.MARCADA_PARA_REVISAO,
    )
  }

  @Test
  fun `aplicacao aparece a parte e nao entra nas saidas`() {
    val resumo = calcular(
      registro("compra", valor = 1_000L),
      registro("porquinho", valor = 7_000L, tipo = "aplicacao"),
    )

    assertEquals(1_000L, resumo.saidasCentavos)
    assertEquals(7_000L, resumo.aplicacoesCentavos)
    assertEquals(0, resumo.quantidadeForaDaSoma)
  }

  @Test
  fun `estorno abate saidas e nao vira entrada`() {
    val resumo = calcular(
      registro("compra", valor = 10_000L),
      registro("estorno", valor = 4_000L, sinal = 1, tipo = "estorno"),
    )

    assertEquals(0L, resumo.entradasCentavos)
    assertEquals(6_000L, resumo.saidasCentavos)
    assertEquals(4_000L, resumo.estornosCentavos)
  }

  @Test
  fun `estorno maior que as saidas deixa o liquido negativo`() {
    val resumo = calcular(registro("estorno", valor = 4_000L, sinal = 1, tipo = "estorno"))

    assertEquals(-4_000L, resumo.saidasCentavos)
  }

  @Test
  fun `mesma chave valor e sinal em ate 10 minutos conta uma vez e segue visivel`() {
    val resumo = calcular(
      registro("a", chave = "k", quandoMs = meioDoMes),
      registro("b", chave = "k", quandoMs = meioDoMes + 10 * minuto),
    )

    assertEquals(1_000L, resumo.saidasCentavos)
    assertEquals(2, resumo.movimentos.size)
    assertTrue(resumo.movimento("a").somado)
    assertEquals(listOf(MotivoForaDaSoma.AVISO_REPETIDO), resumo.movimento("b").motivosForaDaSoma)
  }

  @Test
  fun `mesma chave depois de 10 minutos conta de novo`() {
    val resumo = calcular(
      registro("a", chave = "k", quandoMs = meioDoMes),
      registro("b", chave = "k", quandoMs = meioDoMes + 10 * minuto + 1),
    )

    assertEquals(2_000L, resumo.saidasCentavos)
  }

  @Test
  fun `janela parte do ultimo aviso contado e nao do repetido`() {
    val resumo = calcular(
      registro("a", chave = "k", quandoMs = meioDoMes),
      registro("b", chave = "k", quandoMs = meioDoMes + 9 * minuto),
      registro("c", chave = "k", quandoMs = meioDoMes + 18 * minuto),
    )

    assertEquals(2_000L, resumo.saidasCentavos)
    assertFalse(resumo.movimento("b").somado)
    assertTrue(resumo.movimento("c").somado)
  }

  @Test
  fun `mesma chave com valor ou sinal diferente nao e repeticao`() {
    val resumo = calcular(
      registro("a", chave = "k", valor = 1_000L),
      registro("b", chave = "k", valor = 2_000L),
      registro("c", chave = "k", valor = 1_000L, sinal = 1, tipo = "pix_recebido"),
    )

    assertEquals(3_000L, resumo.saidasCentavos)
    assertEquals(1_000L, resumo.entradasCentavos)
  }

  @Test
  fun `mesmo conteudoHash com chaves diferentes conta duas vezes`() {
    val resumo = calcular(
      registro("a", hash = "hash-igual"),
      registro("b", hash = "hash-igual"),
    )

    assertEquals(2_000L, resumo.saidasCentavos)
  }

  @Test
  fun `aviso inelegivel nao tira da soma a atualizacao efetivada`() {
    val resumo = calcular(
      registro("a", chave = "k", quandoMs = meioDoMes, situacao = "desconhecida", revisar = true),
      registro("b", chave = "k", quandoMs = meioDoMes + minuto),
    )

    assertEquals(1_000L, resumo.saidasCentavos)
    assertTrue(resumo.movimento("b").somado)
  }

  @Test
  fun `repeticao na virada do mes conta so no mes do primeiro aviso`() {
    val resumo = calcular(
      registro("dezembro", chave = "k", quandoMs = periodo.inicioMs - 2 * minuto),
      registro("janeiro", chave = "k", quandoMs = periodo.inicioMs + 2 * minuto),
    )

    assertEquals(0L, resumo.saidasCentavos)
    assertEquals(listOf("janeiro"), resumo.movimentos.map { it.registro.id })
    assertEquals(
      listOf(MotivoForaDaSoma.AVISO_REPETIDO),
      resumo.movimento("janeiro").motivosForaDaSoma,
    )
  }

  @Test
  fun `periodo segue o fuso e exclui o inicio do mes seguinte`() {
    assertEquals(Instant.parse("2030-01-01T03:00:00Z").toEpochMilli(), periodo.inicioMs)
    assertEquals(Instant.parse("2030-02-01T03:00:00Z").toEpochMilli(), periodo.fimMs)

    val resumo = calcular(
      registro("antes", quandoMs = periodo.inicioMs - 1),
      registro("primeiro", quandoMs = periodo.inicioMs),
      registro("ultimo", quandoMs = periodo.fimMs - 1),
      registro("depois", quandoMs = periodo.fimMs),
    )

    assertEquals(listOf("ultimo", "primeiro"), resumo.movimentos.map { it.registro.id })
  }

  private fun verificarForaDaSoma(
    registro: NotificationRecordEntity,
    vararg motivos: MotivoForaDaSoma,
  ) {
    val resumo = calcular(registro)
    assertEquals(motivos.toList(), resumo.movimentos.single().motivosForaDaSoma)
    assertEquals(1, resumo.quantidadeForaDaSoma)
    assertEquals(0L, resumo.entradasCentavos)
    assertEquals(0L, resumo.saidasCentavos)
  }

  private fun calcular(vararg registros: NotificationRecordEntity): ResumoMovimentos =
    ResumoMovimentos.calcular(registros.toList(), periodo)

  private fun ResumoMovimentos.movimento(id: String): Movimento =
    movimentos.single { it.registro.id == id }

  private fun registro(
    id: String,
    chave: String = "chave-$id",
    hash: String = "hash-$id",
    quandoMs: Long = meioDoMes,
    valor: Long? = 1_000L,
    moeda: String? = "BRL",
    sinal: Int? = -1,
    tipo: String = "compra",
    situacao: String = "efetivada",
    revisar: Boolean = false,
  ) = NotificationRecordEntity(
    id = id,
    conteudoHash = hash,
    chaveNotificacao = chave,
    banco = "inter",
    pacote = "br.com.intermedium",
    quandoMs = quandoMs,
    dataHora = "2030-01-15T10:00:00.000-03:00",
    valorCentavos = valor,
    moeda = moeda,
    sinal = sinal,
    tipo = tipo,
    situacao = situacao,
    estabelecimento = "LOJA FICTICIA",
    titulo = "Aviso ficticio",
    texto = "Texto ficticio",
    revisar = revisar,
    motivosRevisaoJson = "[]",
    criadoEmMs = quandoMs,
  )
}
