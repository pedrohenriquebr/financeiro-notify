package com.example.domain

import com.example.data.PeriodoLimiteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Fechamento de períodos e excesso registrado (dados FICTICIOS). */
class FechamentoPeriodosTest {

  private val mensal = Limite(
    id = "l1",
    nome = "Exemplo",
    periodo = PeriodoLimite.MENSAL,
    valorCentavos = 10_000L,
  )

  private var tabela = emptyList<PeriodoLimiteEntity>()

  @Test
  fun `periodo com estouro e registrado uma unica vez`() {
    val gastos = listOf(gasto("2030-01-10", 12_500L))
    avaliar("2030-01-15", gastos)
    assertEquals(0L, divida())

    avaliar("2030-02-01", gastos)
    assertEquals(2_500L, divida())

    val repetida = avaliar("2030-02-01", gastos)
    assertTrue(repetida.gravar.isEmpty() && repetida.remover.isEmpty())
    avaliar("2030-02-20", gastos)
    assertEquals(2_500L, divida())
  }

  @Test
  fun `periodo sem estouro nao gera divida`() {
    val gastos = listOf(gasto("2030-01-10", 10_000L))
    avaliar("2030-01-15", gastos)
    avaliar("2030-02-01", gastos)
    assertEquals(0L, divida())
  }

  @Test
  fun `varios periodos vencidos sao fechados de uma vez`() {
    avaliar("2030-01-15", emptyList())
    val gastos = listOf(
      gasto("2030-01-20", 11_000L),
      gasto("2030-02-05", 9_000L),
      gasto("2030-03-31", 13_000L),
      gasto("2030-04-01", 50_000L),
    )
    avaliar("2030-04-10", gastos)

    assertEquals(
      listOf("2030-01-01" to 1_000L, "2030-02-01" to 0L, "2030-03-01" to 3_000L),
      tabela.filter { it.fechado }.map { it.inicio to it.excessoCentavos }.sortedBy { it.first },
    )
    assertEquals(4_000L, divida())
    assertEquals(listOf("2030-04-01"), tabela.filter { !it.fechado }.map { it.inicio })
  }

  @Test
  fun `semana e dia usam a propria janela`() {
    for ((periodo, depois) in listOf(
      PeriodoLimite.SEMANAL to "2030-01-21",
      PeriodoLimite.DIARIO to "2030-01-16",
    )) {
      tabela = emptyList()
      val limite = mensal.copy(periodo = periodo)
      val gastos = listOf(gasto("2030-01-15", 10_100L))
      avaliar("2030-01-15", gastos, limite)
      avaliar(depois, gastos, limite)
      assertEquals(periodo.codigo, 100L, divida())
    }
  }

  @Test
  fun `nada anterior a primeira avaliacao e cobrado`() {
    avaliar("2030-03-10", listOf(gasto("2030-01-10", 90_000L), gasto("2030-02-10", 90_000L)))
    assertEquals(0L, divida())
    assertEquals(listOf("2030-03-01"), tabela.map { it.inicio })
  }

  @Test
  fun `lancamento atrasado aumenta e nada diminui sozinho`() {
    avaliar("2030-01-15", emptyList())
    avaliar("2030-02-01", listOf(gasto("2030-01-10", 11_000L)))
    assertEquals(1_000L, divida())

    avaliar("2030-02-02", listOf(gasto("2030-01-10", 11_000L), gasto("2030-01-30", 500L)))
    assertEquals(1_500L, divida())

    avaliar("2030-02-03", emptyList())
    assertEquals(1_500L, divida())
  }

  @Test
  fun `editar o limite nao muda periodos passados`() {
    val gastos = listOf(gasto("2030-01-10", 12_000L))
    avaliar("2030-01-15", gastos)
    // Vencido e ainda não fechado: vale a definição de quando estava aberto.
    avaliar("2030-02-01", gastos, mensal.copy(valorCentavos = 1_000L))
    assertEquals(2_000L, divida())
    avaliar("2030-02-02", gastos, mensal.copy(valorCentavos = 500L))
    assertEquals(2_000L, divida())
  }

  @Test
  fun `limite pausado nao gera divida`() {
    val pausado = mensal.copy(ativo = false)
    val gastos = listOf(gasto("2030-01-10", 50_000L))
    avaliar("2030-01-15", gastos, pausado)
    avaliar("2030-02-01", gastos, pausado)
    assertEquals(0L, divida())
  }

  @Test
  fun `divida nao altera o envelope do periodo novo`() {
    val gastos = listOf(gasto("2030-01-10", 30_000L), gasto("2030-02-02", 1_000L))
    avaliar("2030-01-15", gastos)
    avaliar("2030-02-02", gastos)
    assertEquals(20_000L, divida())

    val progresso = CalculoLimites.progresso(mensal, gastos, emptyList(), dia("2030-02-02"))
    assertEquals(1_000L, progresso.confirmadoCentavos)
    assertEquals(10_000L, progresso.limite.valorCentavos)
    assertEquals(10, progresso.percentual)
  }

  private fun avaliar(
    hoje: String,
    lancamentos: List<LancamentoGasto>,
    limite: Limite = mensal,
  ): DecisaoPeriodos {
    val decisao =
      FechamentoPeriodos.avaliar(listOf(limite), tabela, lancamentos, emptyList(), dia(hoje))
    val porChave = tabela.associateBy { Triple(it.limiteId, it.periodo, it.inicio) }.toMutableMap()
    decisao.remover.forEach { porChave.remove(Triple(it.limiteId, it.periodo, it.inicio)) }
    decisao.gravar.forEach { porChave[Triple(it.limiteId, it.periodo, it.inicio)] = it }
    tabela = porChave.values.toList()
    return decisao
  }

  private fun divida() = tabela.sumOf { it.dividaCentavos }

  private fun dia(texto: String) = LocalDate.parse(texto)

  private fun gasto(data: String, centavos: Long) =
    LancamentoGasto(dia(data), centavos, null, confirmado = true)
}
