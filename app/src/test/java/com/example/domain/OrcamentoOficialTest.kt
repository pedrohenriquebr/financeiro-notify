package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigOrcamentoEntity
import com.example.data.EstadoTransacaoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth

/** Dados FICTICIOS. */
class OrcamentoOficialTest {

  private val mes = YearMonth.of(2030, 1)

  private fun categoria(id: String, pai: String? = null, tipo: String = "despesa") =
    ConfigCategoriaEntity(id, "Categoria $id", pai, tipo, "variavel", false)

  private val categorias = listOf(
    categoria("casa"),
    categoria("luz", pai = "casa"),
    categoria("agua", pai = "casa"),
    categoria("dupla"),
    categoria("empresa", tipo = "despesa_pj"),
    categoria("salario", tipo = "receita"),
  )

  private fun item(categoria: String, nome: String = categoria, centavos: Long = 10_000L) =
    ConfigOrcamentoEntity(categoria, nome, 2030, 1, centavos)

  private fun tx(
    id: String,
    valor: Long,
    categoria: String?,
    transferencia: Boolean = false,
    data: String = "2030-01-10",
  ) = EstadoTransacaoEntity(id, data, valor, "Fictícia", categoria, null, transferencia)

  private fun calcular(
    transacoes: List<EstadoTransacaoEntity>,
    orcamento: List<ConfigOrcamentoEntity>,
  ) = OrcamentoOficial.calcular(transacoes, categorias, orcamento, mes)

  @Test
  fun `folha sem item usa o ancestral e estorno reduz`() {
    val resultado = calcular(
      listOf(tx("1", -3_000L, "luz"), tx("2", -2_000L, "casa"), tx("3", 500L, "agua")),
      listOf(item("casa")),
    )

    assertEquals(4_500L, resultado.linhas.single().realizadoCentavos)
  }

  @Test
  fun `categoria com varios itens fica sem item definido`() {
    val resultado = calcular(
      listOf(tx("1", -3_000L, "dupla")),
      listOf(item("dupla", "A"), item("dupla", "B")),
    )

    resultado.linhas.forEach { assertNull(it.realizadoCentavos) }
    assertEquals(3_000L, resultado.semItemPessoalCentavos)
    assertEquals(20_000L, resultado.planejadoCentavos)
  }

  @Test
  fun `PJ separado, receita e transferencia fora, sem categoria em grupo proprio`() {
    val resultado = calcular(
      listOf(
        tx("1", -1_000L, "empresa"),
        tx("2", 9_000L, "salario"),
        tx("3", -5_000L, "casa", transferencia = true),
        tx("4", -700L, null),
        tx("5", -300L, "removida"),
        tx("6", 800L, null),
      ),
      listOf(item("empresa")),
    )

    assertEquals(1_000L, resultado.realizadoPjCentavos)
    assertEquals(0L, resultado.realizadoPessoalCentavos)
    assertEquals(700L, resultado.semCategoriaCentavos)
    assertEquals(300L, resultado.foraDaConfiguracaoCentavos)
    assertEquals(2_000L, resultado.realizadoCentavos)
  }

  @Test
  fun `mes sem itens nem transacoes`() {
    val resultado = calcular(emptyList(), listOf(item("casa").copy(mes = 2)))

    assertEquals(false, resultado.temPlanejado)
    assertEquals(0L, resultado.realizadoCentavos)
  }

  @Test
  fun `analise agrupa pela raiz e deixa estorno maior que o gasto negativo`() {
    val gastos = AnaliseOficial.porCategoria(
      listOf(tx("1", -1_000L, "luz"), tx("2", -500L, "agua"), tx("3", 200L, "dupla")),
      categorias,
    )

    assertEquals(listOf("casa" to 1_500L, "dupla" to -200L), gastos.map { it.categoriaId to it.centavos })
  }

  @Test
  fun `analise por mes traz no maximo seis meses com dado`() {
    val transacoes = (1..8).map {
      tx("$it", -100L, null, data = "2029-0$it-05")
    } + tx("s", -100L, null, data = "2029-01-06")

    val meses = AnaliseOficial.porMes(transacoes, categorias)

    assertEquals(6, meses.size)
    assertEquals(YearMonth.of(2029, 3), meses.first().mes)
    assertEquals(1, AnaliseOficial.porMes(transacoes.take(1), categorias).size)
  }
}
