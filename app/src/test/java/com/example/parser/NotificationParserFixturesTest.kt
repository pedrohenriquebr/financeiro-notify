package com.example.parser

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testes parametrizados baseados em fixtures FICTICIAS em recursos.
 * Nenhum exemplo reproduz formato real dos bancos.
 */
class NotificationParserFixturesTest {

  @Serializable
  private data class FixtureNotificacao(
    val nome: String,
    val banco: String,
    val titulo: String,
    val texto: String,
    val descartada: Boolean,
    val motivoDescarte: String? = null,
    val valorCentavos: Long? = null,
    val moeda: String? = null,
    val sinal: Int? = null,
    val tipo: String? = null,
    val situacao: String? = null,
    val estabelecimento: String? = null,
    val revisar: Boolean? = null,
    val motivosRevisao: List<String> = emptyList(),
  )

  private val json = Json { ignoreUnknownKeys = false }

  private fun carregarFixtures(): List<FixtureNotificacao> {
    val stream = requireNotNull(
      javaClass.classLoader?.getResourceAsStream("fixtures_notificacoes_ficticias.json")
    ) { "Fixture fixtures_notificacoes_ficticias.json não encontrada nos recursos de teste." }
    val conteudo = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    return json.decodeFromString(conteudo)
  }

  @Test
  fun `executa todas as fixtures ficticias`() {
    val fixtures = carregarFixtures()
    assertTrue("Lista de fixtures não deve estar vazia", fixtures.isNotEmpty())

    for (fixture in fixtures) {
      val resultado = NotificationParser.processar(
        banco = fixture.banco,
        titulo = fixture.titulo,
        texto = fixture.texto,
      )

      if (fixture.descartada) {
        assertTrue(
          "[${fixture.nome}] deveria ser descartada, mas foi aceita: $resultado",
          resultado is ResultadoProcessamento.Descartada,
        )
        val motivoObtido = (resultado as ResultadoProcessamento.Descartada).motivo.codigo
        assertEquals("[${fixture.nome}] motivoDescarte", fixture.motivoDescarte, motivoObtido)
      } else {
        assertTrue(
          "[${fixture.nome}] deveria ser aceita, mas foi descartada: $resultado",
          resultado is ResultadoProcessamento.Aceita,
        )
        val tx = (resultado as ResultadoProcessamento.Aceita).transacao
        assertEquals("[${fixture.nome}] valorCentavos", fixture.valorCentavos, tx.valorCentavos)
        assertEquals("[${fixture.nome}] moeda", fixture.moeda, tx.moeda)
        assertEquals("[${fixture.nome}] sinal", fixture.sinal, tx.sinal)
        assertEquals("[${fixture.nome}] tipo", fixture.tipo, tx.tipo.codigo)
        assertEquals("[${fixture.nome}] situacao", fixture.situacao, tx.situacao.codigo)
        assertEquals("[${fixture.nome}] estabelecimento", fixture.estabelecimento, tx.estabelecimento)
        assertEquals("[${fixture.nome}] revisar", fixture.revisar, tx.revisar)
        assertEquals("[${fixture.nome}] motivosRevisao", fixture.motivosRevisao, tx.motivosRevisao)
      }
    }
  }

  @Test
  fun `mascara cpf pontuado e nao pontuado antes de gravar`() {
    // FICTICIO: CPF sintetico apenas para validar mascaramento
    val resultadoPontuado = NotificationParser.processar(
      banco = "inter",
      titulo = "Pix recebido",
      texto = "Você recebeu um Pix de R$ 50,00 de CLIENTE FICTICIO (CPF 123.456.789-00).",
    )
    assertTrue(resultadoPontuado is ResultadoProcessamento.Aceita)
    val tx1 = (resultadoPontuado as ResultadoProcessamento.Aceita).transacao
    assertFalse(tx1.textoMascarado.contains("123.456.789-00"))
    assertTrue(tx1.textoMascarado.contains(TextNormalizer.CPF_MASCARA))

    val resultadoRotulado = NotificationParser.processar(
      banco = "itau",
      titulo = "Pix enviado",
      texto = "Pix enviado de R$ 70,00 para DESTINO FICTICIO CPF: 12345678900.",
    )
    assertTrue(resultadoRotulado is ResultadoProcessamento.Aceita)
    val tx2 = (resultadoRotulado as ResultadoProcessamento.Aceita).transacao
    assertFalse(tx2.textoMascarado.contains("12345678900"))
    assertTrue(tx2.textoMascarado.contains(TextNormalizer.CPF_MASCARA))
  }

  @Test
  fun `token e senha descartam mesmo com valor monetario e variacao de caixa ou acento`() {
    val casos = listOf(
      "Seu TOKEN para compra de R\$ 200,00 é 999888",
      "Use a SENHA temporaria na compra de R\$ 50,00",
      "OTP: 445566 - autorize R\$ 100,00",
      "CódIgO dE VeRiFiCaÇãO: 112233 para Pix de R\$ 20,00",
      "NÃO COMPARTILHE ESTE CÓDIGO 778899 (R\$ 10,00)",
    )
    for (texto in casos) {
      val res = SecurityFilter.avaliar("Segurança", texto)
      assertEquals(
        "Deveria descartar por autenticacao: $texto",
        ResultadoFiltro.Descartada(MotivoDescarte.AUTENTICACAO),
        res,
      )
    }
  }

  @Test
  fun `combinarTituloETexto nao duplica conteudo identico`() {
    assertEquals(
      "Compra aprovada de R$ 10,00",
      TextNormalizer.combinarTituloETexto(
        "Compra aprovada de R$ 10,00",
        "compra  aprovada de R$\u00A010,00",
      ),
    )
  }

  @Test
  fun `parseNumeroBrlParaCentavos usa aritmetica Long exata`() {
    assertEquals(123456L, MoneyParser.parseNumeroBrlParaCentavos("1.234,56"))
    assertEquals(123456L, MoneyParser.parseNumeroBrlParaCentavos("1234,56"))
    assertEquals(5000L, MoneyParser.parseNumeroBrlParaCentavos("50"))
    assertEquals(5050L, MoneyParser.parseNumeroBrlParaCentavos("50,5"))
    assertEquals(100000L, MoneyParser.parseNumeroBrlParaCentavos("1.000"))
    assertEquals(1L, MoneyParser.parseNumeroBrlParaCentavos("0,01"))
    assertEquals(null, MoneyParser.parseNumeroBrlParaCentavos("99999999999999999999,99"))
  }
}
