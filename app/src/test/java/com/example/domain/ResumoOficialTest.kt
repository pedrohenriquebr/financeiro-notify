package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.EstadoContaEntity
import com.example.data.EstadoTransacaoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Totais e nomes das transações oficiais (dados FICTICIOS). */
class ResumoOficialTest {

  private val contas = listOf(
    EstadoContaEntity("conta-1", "Conta fictícia", null, 100_000L, null),
    EstadoContaEntity("conta-2", "Outra fictícia", null, -5_000L, null),
  )
  private val categorias = listOf(
    ConfigCategoriaEntity("cafe", "Café", null, "despesa", "variavel", false),
    ConfigCategoriaEntity("antiga", "Antiga", null, "despesa", "variavel", true),
  )

  @Test
  fun `totais excluem transferencias nos dois sentidos`() {
    val resumo = calcular(
      transacao("a", 300_000L),
      transacao("b", -2_590L),
      transacao("c", -1_000L),
      transacao("d", 50_000L, transferencia = true),
      transacao("e", -50_000L, transferencia = true),
    )

    assertEquals(300_000L, resumo.entradasCentavos)
    assertEquals(3_590L, resumo.saidasCentavos)
    assertEquals(2, resumo.quantidadeTransferencias)
    assertEquals(5, resumo.transacoes.size)
  }

  @Test
  fun `resolve conta e categoria e deixa null o que nao conhece`() {
    val resumo = calcular(
      transacao("a", -1L, categoriaId = "cafe", contaId = "conta-1"),
      transacao("b", -1L, categoriaId = "antiga", contaId = "conta-2"),
      transacao("c", -1L, categoriaId = "desconhecida", contaId = null),
      transacao("d", -1L),
    )

    assertEquals(listOf("Café", "Antiga", null, null), resumo.transacoes.map { it.categoria })
    assertEquals(
      listOf("Conta fictícia", "Outra fictícia", null, null),
      resumo.transacoes.map { it.conta },
    )
  }

  @Test
  fun `rotulo de fonte marca so a previa em quarentena`() {
    val resumo = calcular(
      transacao("quarentena", -1L, origem = 4),
      transacao("sem-origem", -1L),
      transacao("outra-origem", -1L, origem = 1),
      transacao("origem-zero", -1L, origem = 0),
    )

    assertEquals(
      listOf("Prévia em quarentena", "Oficial", "Oficial", "Oficial"),
      resumo.transacoes.map { it.rotuloFonte },
    )
    assertEquals(listOf(true, false, false, false), resumo.transacoes.map { it.emQuarentena })
  }

  @Test
  fun `mes vazio soma zero`() {
    val resumo = calcular()

    assertEquals(0L, resumo.entradasCentavos)
    assertEquals(0L, resumo.saidasCentavos)
  }

  @Test
  fun `total dos saldos soma contas negativas`() {
    val saldos = SaldosOficiais(conciliadoAte = null, contas = contas)

    assertEquals(95_000L, saldos.totalCentavos)
    assertNull(saldos.conciliadoAte)
  }

  private fun calcular(vararg transacoes: EstadoTransacaoEntity) =
    ResumoOficial.calcular(transacoes.toList(), contas, categorias)

  private fun transacao(
    id: String,
    valorCentavos: Long,
    categoriaId: String? = null,
    contaId: String? = null,
    transferencia: Boolean = false,
    origem: Int? = null,
  ) = EstadoTransacaoEntity(
    id = id,
    data = "2026-12-20",
    valorCentavos = valorCentavos,
    descricao = "Exemplo",
    categoriaId = categoriaId,
    contaId = contaId,
    transferencia = transferencia,
    origem = origem,
  )
}
