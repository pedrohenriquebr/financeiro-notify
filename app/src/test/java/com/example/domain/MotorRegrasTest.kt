package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigRegraEntity
import com.example.data.EstadoContaEntity
import com.example.data.NotificationRecordEntity
import com.example.domain.DadosFicticios.registro
import com.example.domain.DadosFicticios.regra
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Motor de regras do desktop aplicado às capturas (dados FICTICIOS). */
class MotorRegrasTest {

  private val categorias = listOf(
    categoria("alim", "Alimentação"),
    categoria("transporte", "Transporte"),
    categoria("entre-contas", "Entre contas", tipo = "transferencia"),
    categoria("antiga", "Antiga", arquivada = true),
  )

  /** As três regras da fixture compartilhada com o desktop. */
  private val regrasDaFixture = listOf(
    regra("regra-1", "*UBER*", "transporte", prioridade = 10, ordem = 0).copy(sinal = -1),
    regra("regra-2", "shark|tubarao", "alim", tipoPadrao = "regex", prioridade = 20, ordem = 1)
      .copy(sinal = -1),
    regra("regra-3", "*99 FOOD*", "alim", prioridade = 30, ordem = 2).copy(sinal = -1),
  )

  @Test
  fun `textos de push casam com as regras da fixture`() {
    val esperados = mapOf(
      "Compra aprovada de R$ 12,00 em UBER* TRIP no dia 28/12" to "transporte",
      "Pix enviado para Restaurante Shark Do Kilo Ltda" to "alim",
      "Compra aprovada em 99 Food Ltda" to "alim",
    )
    for ((texto, categoriaId) in esperados) {
      val sugestao = MotorRegras.sugerir(push(texto), regrasDaFixture, categorias, emptyList())
      assertEquals(texto, categoriaId, sugestao?.categoria?.id)
      assertEquals(texto, NaturezaMovimento.GASTO, sugestao?.natureza)
    }
    assertNull(
      MotorRegras.sugerir(push("Compra em Loja Exemplo"), regrasDaFixture, categorias, emptyList())
    )
  }

  @Test
  fun `casa com o estabelecimento ou com titulo e texto`() {
    val regra = regra("r", "exemplo", "alim")
    assertTrue(casa(regra, push("nada").copy(estabelecimento = " Loja Exemplo ")))
    assertTrue(casa(regra, push("nada").copy(titulo = "Exemplo")))
    assertTrue(casa(regra, push("no exemplo").copy(estabelecimento = "Outra")))
    assertFalse(casa(regra, push("nada").copy(estabelecimento = "Outra")))

    // Âncoras valem sobre cada texto já sem espaços nas pontas.
    val ancorada = regra("r", "^loja exemplo$", "alim", tipoPadrao = "regex")
    assertTrue(casa(ancorada, push("nada").copy(estabelecimento = " Loja Exemplo ")))
  }

  @Test
  fun `asterisco so e livre nas extremidades`() {
    assertTrue(casa("*mercado", "Supermercado Central"))
    assertTrue(casa("padaria*", "Padaria do João"))
    assertTrue(casa("compra", "Minha compra online"))
    assertTrue(casa("*", "qualquer texto"))
    assertTrue(casa("a*b", "xa*by"))
    assertFalse(casa("a*b", "axb"))
    assertTrue(casa("**x", "*x"))
    assertFalse(casa("**x", "x"))
  }

  @Test
  fun `wildcard escapa o resto e regex usa o padrao cru`() {
    assertTrue(casa("*loja.com (sp)*", "em LOJA.COM (SP) hoje"))
    assertFalse(casa("*loja.com*", "lojaXcom"))
    assertTrue(casa("loja.com", "lojaXcom", tipo = "regex"))
    assertTrue(casa("^mercado$", "MERCADO", tipo = "regex"))
    assertFalse(casa("^mercado$", "supermercado", tipo = "regex"))
  }

  @Test
  fun `ignora caixa, inclusive em letra acentuada, mas nao remove acento`() {
    for (tipo in listOf("wildcard", "regex")) {
      assertTrue(casa("farmácia", "FARMÁCIA", tipo))
      assertFalse(casa("farmacia", "FARMÁCIA", tipo))
      assertFalse(casa("farmácia", "FARMACIA", tipo))
    }
  }

  @Test
  fun `sinal exige valor no mesmo sentido`() {
    val saida = regra("r", "*", "alim").copy(sinal = -1)
    val entrada = saida.copy(sinal = 1)
    assertTrue(casa(saida, registro("a", sinal = -1)))
    assertFalse(casa(saida, registro("a", sinal = 1)))
    assertTrue(casa(entrada, registro("a", sinal = 1)))
    assertFalse(casa(entrada, registro("a", sinal = -1)))

    for (regra in listOf(saida, entrada)) {
      assertFalse(casa(regra, registro("a", sinal = regra.sinal, valor = 0L)))
      assertFalse(casa(regra, registro("a", sinal = regra.sinal, valor = null)))
      assertFalse(casa(regra, registro("a", sinal = null)))
    }
    assertTrue(casa(saida.copy(sinal = null), registro("a", sinal = null, valor = null)))
  }

  @Test
  fun `faixa usa o valor absoluto com extremos incluidos`() {
    val regra = regra("r", "*", "alim").copy(minCentavos = 100L, maxCentavos = 200L)
    for (sinal in listOf(-1, 1)) {
      assertTrue(casa(regra, registro("a", valor = 100L, sinal = sinal)))
      assertTrue(casa(regra, registro("a", valor = 200L, sinal = sinal)))
      assertFalse(casa(regra, registro("a", valor = 99L, sinal = sinal)))
      assertFalse(casa(regra, registro("a", valor = 201L, sinal = sinal)))
    }
    assertFalse(casa(regra, registro("a", valor = null)))
    assertTrue(casa(regra.copy(maxCentavos = null), registro("a", valor = 1_000_000L)))
    assertTrue(casa(regra.copy(minCentavos = null), registro("a", valor = 1L)))
    assertFalse(casa(regra.copy(maxCentavos = null), registro("a", valor = null)))
  }

  @Test
  fun `menor prioridade vence e o empate segue a ordem do arquivo`() {
    val tarde = regra("tarde", "*", "alim", prioridade = 5, ordem = 0)
    val segunda = regra("segunda", "*", "alim", prioridade = 1, ordem = 2)
    val primeira = regra("primeira", "*", "alim", prioridade = 1, ordem = 1)
    assertEquals("primeira", vencedora(listOf(tarde, segunda, primeira)))
    assertEquals("segunda", vencedora(listOf(tarde, segunda)))
    assertEquals("segunda", vencedora(listOf(tarde, segunda, primeira.copy(ativa = false))))
    assertNull(vencedora(listOf(tarde.copy(ativa = false))))
  }

  @Test
  fun `regra com conta so casa com o banco dela no retrato importado`() {
    val regra = regra("r", "*", "alim").copy(contaId = "conta-1")
    fun conta(id: String, banco: String?, apelido: String = "Dia a dia") =
      EstadoContaEntity(id, apelido, banco, 0L, null)
    // A captura fictícia é do banco "inter".
    val captura = registro("a")

    assertNull(MotorRegras.vencedora(captura, listOf(regra), emptyList()))
    assertNull(MotorRegras.vencedora(captura, listOf(regra), listOf(conta("conta-2", "Banco Inter"))))
    assertNull(MotorRegras.vencedora(captura, listOf(regra), listOf(conta("conta-1", "Itaú"))))
    assertNull(MotorRegras.vencedora(captura, listOf(regra), listOf(conta("conta-1", "Internacional"))))
    assertNotNull(MotorRegras.vencedora(captura, listOf(regra), listOf(conta("conta-1", "Banco Ínter"))))
    assertNotNull(
      MotorRegras.vencedora(captura, listOf(regra), listOf(conta("conta-1", null, "Inter fictícia")))
    )
  }

  @Test
  fun `natureza ausente so e transferencia se a categoria for`() {
    fun sugerir(regra: ConfigRegraEntity) =
      MotorRegras.sugerir(registro("a"), listOf(regra), categorias, emptyList())

    val semNatureza = sugerir(regra("r", "*", "alim", natureza = null))
    assertNull(semNatureza?.natureza)
    assertEquals(false, semNatureza?.transferencia)
    assertEquals(true, sugerir(regra("r", "*", "entre-contas", natureza = null))?.transferencia)
    assertEquals(NaturezaMovimento.RECEITA, sugerir(regra("r", "*", "alim", natureza = "receita"))?.natureza)
  }

  @Test
  fun `categoria arquivada ou ausente nao vira sugestao`() {
    for (categoriaId in listOf("antiga", "removida")) {
      assertNull(
        MotorRegras.sugerir(registro("a"), listOf(regra("r", "*", categoriaId)), categorias, emptyList())
      )
    }
  }

  @Test
  fun `regex que estoura o tempo nao casa e a proxima regra e tentada`() {
    // Retrocesso exponencial: a referência ao grupo impede a otimização da JVM.
    val lenta = "^(a+)+\\1b$"
    val texto = "a".repeat(60)
    val padrao = PadraoRegra.compilar(TipoPadraoRegra.REGEX, lenta)!!
    assertFalse(padrao.casa(texto, limiteMs = 50L))

    val regras = listOf(
      regra("lenta", lenta, "alim", tipoPadrao = "regex", prioridade = 1),
      regra("rapida", "*a*", "transporte", prioridade = 2),
    )
    val captura = push("nada").copy(estabelecimento = texto)
    assertEquals("rapida", MotorRegras.vencedora(captura, regras, emptyList())?.id)
  }

  @Test
  fun `regex invalida nao compila`() {
    assertNull(PadraoRegra.compilar(TipoPadraoRegra.REGEX, "[a-"))
    assertNull(PadraoRegra.compilar(TipoPadraoRegra.REGEX, " "))
    assertNotNull(PadraoRegra.compilar(TipoPadraoRegra.WILDCARD, "[a-"))
  }

  private fun casa(padrao: String, texto: String, tipo: String = "wildcard"): Boolean =
    casa(regra("r", padrao, "alim", tipoPadrao = tipo), registro("a", estabelecimento = texto))

  private fun casa(regra: ConfigRegraEntity, registro: NotificationRecordEntity): Boolean =
    MotorRegras.vencedora(registro, listOf(regra), emptyList()) != null

  private fun vencedora(regras: List<ConfigRegraEntity>): String? =
    MotorRegras.vencedora(registro("a"), regras, emptyList())?.id

  /** Saída sem estabelecimento reconhecido: o comerciante só aparece no texto. */
  private fun push(texto: String) =
    registro("push", valor = 1_200L, estabelecimento = null).copy(titulo = "Aviso", texto = texto)

  private fun categoria(
    id: String,
    nome: String,
    tipo: String = "despesa",
    arquivada: Boolean = false,
  ) = ConfigCategoriaEntity(id, nome, null, tipo, "variavel", arquivada)
}
