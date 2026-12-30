package com.example.ui

import com.example.data.ConfigRegraEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/** Regra com e sem condições (dados FICTICIOS). */
class RegrasCondicoesTest {

  private val semCondicoes = ConfigRegraEntity(
    id = "r",
    padrao = "LOJA FICTICIA",
    tipoPadrao = "wildcard",
    categoriaId = "c",
    natureza = null,
    sinal = null,
    prioridade = 1,
    ativa = true,
    minCentavos = null,
    maxCentavos = null,
    contaId = null,
    ordem = 0,
  )

  @Test
  fun `sem condicoes`() {
    assertEquals(
      "Entradas e saídas · qualquer valor · qualquer conta",
      condicoesDaRegra(semCondicoes, emptyMap(), showSensitive = true),
    )
  }

  @Test
  fun `com condicoes os valores respeitam o olho`() {
    val regra = semCondicoes.copy(sinal = -1, minCentavos = 100L, maxCentavos = 200L, contaId = "k")
    val contas = mapOf("k" to "Conta Exemplo")

    assertEquals(
      "Só saídas · de R$ ••••• a R$ ••••• · Conta Exemplo",
      condicoesDaRegra(regra, contas, showSensitive = false),
    )
    assertEquals(
      "Só saídas · de ${UiFormatters.formatarSaldo(100L)} a " +
        "${UiFormatters.formatarSaldo(200L)} · Conta Exemplo",
      condicoesDaRegra(regra, contas, showSensitive = true),
    )
  }
}
