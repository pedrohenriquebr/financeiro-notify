package com.example.domain

import com.example.data.ConfigMetaEntity
import com.example.data.ConfigOrcamentoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Validação e conversão do que é digitado (dados FICTICIOS). */
class FormularioLimiteTest {

  private val valido = FormularioLimite(nome = "Exemplo", valor = "1.800,00")

  @Test
  fun `valores em reais viram centavos`() {
    val casos = mapOf(
      "1800" to 180_000L,
      "1.800" to 180_000L,
      "1.800,00" to 180_000L,
      "R$ 1.234.567,89" to 123_456_789L,
      "12,5" to 1_250L,
      "12.50" to 1_250L,
      " 0,01 " to 1L,
      "999.999.999,99" to EntradaReais.MAXIMO_CENTAVOS,
    )
    casos.forEach { (texto, centavos) ->
      assertEquals(texto, centavos, EntradaReais.paraCentavos(texto))
    }
  }

  @Test
  fun `textos que nao sao valores sao recusados`() {
    listOf("", "abc", "-10", "1,234", "1.23,45", "1,2,3", "12.", "1000000000", "9".repeat(30))
      .forEach { assertNull(it, EntradaReais.paraCentavos(it)) }
  }

  @Test
  fun `limiares sao ordenados e validados`() {
    assertEquals(listOf(50, 80, 100), EntradaLimiares.interpretar("100, 50; 80%"))
    assertEquals(listOf(1, 200), EntradaLimiares.interpretar("1 200"))
    assertEquals(emptyList<Int>(), EntradaLimiares.interpretar("  "))
    listOf("0", "201", "80, 80", "80, x", "-5", "80.5")
      .forEach { assertNull(it, EntradaLimiares.interpretar(it)) }
  }

  @Test
  fun `nome e valor sao obrigatorios`() {
    val erros = FormularioLimite(nome = " ", valor = "0").erros()

    assertEquals(setOf(CampoLimite.NOME, CampoLimite.VALOR), erros.keys)
    assertNull(FormularioLimite(nome = " ", valor = "0").paraLimite("novo", 1L))
  }

  @Test
  fun `alertas ligados exigem ao menos um limiar`() {
    assertEquals(setOf(CampoLimite.LIMIARES), valido.copy(limiares = "").erros().keys)
    assertEquals(
      emptyList<Int>(),
      valido.copy(limiares = "", alertas = false).paraLimite("novo", 1L)?.limiares,
    )
  }

  @Test
  fun `limiares personalizados sao guardados`() {
    assertEquals(listOf(80, 100), valido.paraLimite("novo", 1L)?.limiares)
    assertEquals(listOf(100), valido.copy(limiares = "100").paraLimite("novo", 1L)?.limiares)
  }

  @Test
  fun `meta fixa exige valor proprio`() {
    val fixa = valido.copy(modoMeta = ModoMetaDiaria.FIXA)

    assertEquals(setOf(CampoLimite.META_FIXA), fixa.erros().keys)
    assertEquals(4_000L, fixa.copy(metaFixa = "40").paraLimite("novo", 1L)?.metaFixaCentavos)
  }

  @Test
  fun `teto pode ser mudado desligado e e validado`() {
    val recalculada = valido.copy(modoMeta = ModoMetaDiaria.RECALCULADA)

    assertEquals(150, recalculada.paraLimite("novo", 1L)?.tetoMetaCentesimos)
    assertEquals(200, recalculada.copy(teto = "2").paraLimite("novo", 1L)?.tetoMetaCentesimos)
    assertEquals(setOf(CampoLimite.TETO), recalculada.copy(teto = "0,5").erros().keys)
    assertEquals(setOf(CampoLimite.TETO), recalculada.copy(teto = "11").erros().keys)

    val semTeto = recalculada.copy(tetoLigado = false, teto = "").paraLimite("novo", 1L)!!
    assertNull(semTeto.tetoMetaCentesimos)
  }

  @Test
  fun `meta por dia so vale em limite mensal`() {
    val semanal = valido.copy(
      periodo = PeriodoLimite.SEMANAL,
      modoMeta = ModoMetaDiaria.FIXA,
      metaFixa = "",
    )

    assertEquals(ModoMetaDiaria.NENHUMA, semanal.paraLimite("novo", 1L)?.modoMeta)
  }

  @Test
  fun `editar sem mudar nada devolve o mesmo limite`() {
    val limite = Limite(
      id = "limite-1",
      nome = "Exemplo",
      periodo = PeriodoLimite.MENSAL,
      valorCentavos = 180_050L,
      categorias = listOf(CategoriaLimite("cafe", "Café")),
      alertas = false,
      limiares = listOf(50, 120),
      modoMeta = ModoMetaDiaria.RECALCULADA,
      tetoMetaCentesimos = null,
      ativo = false,
      metaDesktopId = "m-1",
      prazoMeta = "2030-12-31",
      criadoEmMs = 7L,
    )

    assertEquals(limite, FormularioLimite.de(limite).paraLimite("outro", 99L))
  }

  @Test
  fun `modelo dia a dia e um limite mensal com meta recalculada`() {
    val limite = ModeloLimite.DIA_A_DIA.formulario.copy(valor = "1800").paraLimite("novo", 5L)!!

    assertEquals("Dia a dia", limite.nome)
    assertEquals(PeriodoLimite.MENSAL, limite.periodo)
    assertEquals(ModoMetaDiaria.RECALCULADA, limite.modoMeta)
    assertEquals(5L, limite.criadoEmMs)
  }

  @Test
  fun `meta e orcamento do desktop preenchem o formulario`() {
    val daMeta = FormularioLimite.daMeta(ConfigMetaEntity("m-1", "Viagem", 500_000L, "2030-12-31"))
    assertEquals("Viagem", daMeta.nome)
    assertEquals("5000,00", daMeta.valor)
    assertEquals(PeriodoLimite.MENSAL, daMeta.periodo)
    assertEquals("m-1", daMeta.metaDesktopId)
    assertEquals("2030-12-31", daMeta.prazoMeta)

    val doOrcamento = FormularioLimite.doOrcamento(
      ConfigOrcamentoEntity("alim", "Mercado", 2030, 1, 0L),
      categoriaNome = "Alimentação",
    )
    assertEquals("Mercado", doOrcamento.nome)
    assertEquals("", doOrcamento.valor)
    assertEquals(listOf(CategoriaLimite("alim", "Alimentação")), doOrcamento.categorias)
  }
}
