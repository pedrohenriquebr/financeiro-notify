package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.domain.DadosFicticios.registro
import com.example.domain.DadosFicticios.regra
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lista, busca e contagem da tela de regras (dados FICTICIOS). */
class RegrasImportadasTest {

  private val categorias = listOf(
    categoria("alim", "Alimentação"),
    categoria("transporte", "Transporte"),
  )

  private val itens = RegrasImportadas.listar(
    listOf(
      regra("c", "*cinema*", "sumiu", natureza = null, prioridade = 20, ordem = 0),
      regra("b", "*Padaria São João*", "alim", prioridade = 10, ordem = 2),
      regra("a", "uber|99", "transporte", tipoPadrao = "regex", prioridade = 10, ordem = 1),
      regra("d", "salario", "alim", natureza = "receita", prioridade = 5, ordem = 3),
    ),
    categorias,
  )

  private fun buscar(termo: String) = RegrasImportadas.filtrar(itens, termo).map { it.regra.id }

  @Test
  fun `ordena por prioridade e desempata pela ordem original`() {
    assertEquals(listOf("d", "a", "b", "c"), itens.map { it.regra.id })
  }

  @Test
  fun `categoria fora da configuracao aparece como ausente`() {
    val orfa = itens.first { it.regra.id == "c" }
    assertNull(orfa.categoriaNome)
    assertEquals("categoria ausente", orfa.categoria)
    assertEquals("Sem natureza", orfa.natureza)
  }

  @Test
  fun `busca vazia mostra tudo`() {
    assertEquals(listOf("d", "a", "b", "c"), buscar(""))
    assertEquals(listOf("d", "a", "b", "c"), buscar("   "))
  }

  @Test
  fun `busca ignora acento e caixa em padrao categoria e natureza`() {
    assertEquals(listOf("b"), buscar("SAO JOAO"))
    assertEquals(listOf("d", "b"), buscar("alimentacao"))
    assertEquals(listOf("d"), buscar("Receita"))
    assertEquals(listOf("a", "b"), buscar("gásto"))
    assertEquals(listOf("c"), buscar("ausente"))
    assertEquals(listOf("b"), buscar("padaria gasto"))
    assertEquals(emptyList<String>(), buscar("inexistente"))
  }

  @Test
  fun `conta cada regra sozinha, mesmo quando outra venceria`() {
    val capturas = listOf(
      registro("1", estabelecimento = "UBER TRIP"),
      registro("2", estabelecimento = "UBER EATS"),
      registro("3", estabelecimento = "Loja Exemplo"),
    )
    val ampla = regra("ampla", "uber", "transporte", prioridade = 1)
    val especifica = regra("especifica", "uber eats", "alim", prioridade = 2)

    assertEquals(2, RegrasImportadas.contarAcertos(ampla, capturas, emptyList()))
    assertEquals(1, RegrasImportadas.contarAcertos(especifica, capturas, emptyList()))
  }

  @Test
  fun `contagem respeita sinal e ignora inativa, padrao invalido e sem capturas`() {
    val capturas = listOf(
      registro("saida", estabelecimento = "UBER", sinal = -1),
      registro("entrada", estabelecimento = "UBER", sinal = 1),
    )
    val base = regra("r", "uber", "transporte")
    fun contar(r: com.example.data.ConfigRegraEntity) =
      RegrasImportadas.contarAcertos(r, capturas, emptyList())

    assertEquals(1, contar(base.copy(sinal = -1)))
    assertEquals(0, contar(base.copy(ativa = false)))
    assertEquals(0, contar(base.copy(tipoPadrao = "regex", padrao = "(")))
    assertEquals(0, contar(base.copy(contaId = "conta-ausente")))
    assertEquals(0, RegrasImportadas.contarAcertos(base, emptyList(), emptyList()))
  }

  private fun categoria(id: String, nome: String) = ConfigCategoriaEntity(
    id = id,
    nome = nome,
    paiId = null,
    tipo = "despesa",
    natureza = "variavel",
    arquivada = false,
  )
}
