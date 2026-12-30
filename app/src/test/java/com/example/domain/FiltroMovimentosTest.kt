package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.EstadoTransacaoEntity
import com.example.domain.DadosFicticios.AGORA_MS
import com.example.domain.DadosFicticios.registro
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

/** Dados FICTICIOS. */
class FiltroMovimentosTest {

  private val categorias = listOf(
    ConfigCategoriaEntity("alim", "Alimentação", null, "despesa", "variavel", false),
    ConfigCategoriaEntity("cafe", "Café", "alim", "despesa", "variavel", false),
  )

  private fun item(id: String, categoria: String?, conta: String?, descricao: String) =
    TransacaoOficial(
      EstadoTransacaoEntity(id, "2030-01-10", -1_000L, descricao, categoria, conta, false),
      conta = conta,
      categoria = categorias.firstOrNull { it.id == categoria }?.nome,
    )

  private val itens = listOf(
    item("1", "cafe", "c1", "Padaria fictícia"),
    item("2", null, "c2", "Outra"),
  )

  private fun ids(filtro: FiltroMovimentos, sensiveis: Boolean = true) =
    FiltragemMovimentos.oficiais(itens, filtro, categorias, sensiveis).map { it.transacao.id }

  @Test
  fun `busca ignora acento e respeita o olho`() {
    assertEquals(listOf("1"), ids(FiltroMovimentos(busca = "ficticia")))
    assertEquals(emptyList<String>(), ids(FiltroMovimentos(busca = "padaria"), sensiveis = false))
    assertEquals(listOf("1"), ids(FiltroMovimentos(busca = "cafe"), sensiveis = false))
  }

  @Test
  fun `categoria inclui filhas, combina com conta e limpar devolve tudo`() {
    assertEquals(listOf("1"), ids(FiltroMovimentos(categoriaId = "alim")))
    assertEquals(emptyList<String>(), ids(FiltroMovimentos(categoriaId = "alim", conta = "c2")))
    assertEquals(listOf("2"), ids(FiltroMovimentos(categoriaId = FiltroMovimentos.SEM_CATEGORIA)))
    assertEquals(listOf("1", "2"), ids(FiltroMovimentos()))
  }

  @Test
  fun `subtotal abate estorno e ignora o que nao soma`() {
    val compra = Movimento(registro("a", valor = 1_000L), emptyList())
    val estorno = Movimento(registro("b", valor = 300L).copy(tipo = "estorno", sinal = 1), emptyList())
    val fora = Movimento(registro("c", valor = 900L), listOf(MotivoForaDaSoma.IGNORADA))

    assertEquals(Subtotal(0L, 700L), FiltragemMovimentos.subtotalPrevias(listOf(compra, estorno, fora)))
  }

  @Test
  fun `virada do dia segue o fuso`() {
    val movimento = Movimento(registro("a", quandoMs = AGORA_MS), emptyList())
    val antes: ZoneId = ZoneOffset.ofHours(-12)
    val depois: ZoneId = ZoneOffset.ofHours(12)

    assertEquals(
      FiltragemMovimentos.dia(movimento, antes).plusDays(1),
      FiltragemMovimentos.dia(movimento, depois),
    )
  }
}
