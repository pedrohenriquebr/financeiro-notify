package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Leitura e validação do retrato do desktop (dados FICTICIOS). */
class EstadoContractTest {

  private val fixture = EstadoFixture.texto()

  @Test
  fun `le a fixture do contrato`() {
    val esperado = EstadoMobileV1(
      schemaVersion = 1,
      estadoVersao = 7L,
      geradoEm = "2026-12-28T12:00:00Z",
      conciliadoAte = null,
      contas = listOf(
        ContaEstadoV1("conta-1", "Conta fictícia", "Banco Fictício", 100_000L, "2026-12-21"),
        ContaEstadoV1("conta-2", "Outra fictícia", "Banco Fictício", -5_000L, null),
      ),
      transacoes = listOf(
        TransacaoEstadoV1("tx-10", "2026-12-20", -2_590L, "Café fictício", CAFE, "conta-1", false),
        TransacaoEstadoV1("tx-11", "2026-12-20", 50_000L, "Transferência fictícia", null, "conta-2", true),
      ),
    )
    assertEquals(esperado, EstadoContract.interpretar(fixture))
  }

  @Test
  fun `aceita campos desconhecidos e campos opcionais nulos`() {
    val texto = trocar("\"schemaVersion\":1", "\"schemaVersion\":1,\"campoNovo\":{\"a\":1}")
      .replace("\"banco\":\"Banco Fictício\"", "\"banco\":null")
      .replace("\"contaId\":\"conta-2\"", "\"contaId\":null")

    val estado = EstadoContract.interpretar(texto)

    assertEquals(listOf(null, null), estado.contas.map { it.banco })
    assertEquals(listOf("conta-1", null), estado.transacoes.map { it.contaId })
  }

  @Test
  fun `origem da transacao e lida e ausente vira null`() {
    // Fixture antiga, sem o campo: compatível, origem null em todas.
    assertEquals(listOf(null, null), EstadoContract.interpretar(fixture).transacoes.map { it.origem })

    val comOrigem = trocar(
      "\"id\":\"tx-10\"",
      "\"id\":\"tx-10\",\"origem\":4",
    ).replace("\"id\":\"tx-11\"", "\"id\":\"tx-11\",\"origem\":null")
    assertEquals(listOf(4, null), EstadoContract.interpretar(comOrigem).transacoes.map { it.origem })
  }

  @Test
  fun `recusa schemaVersion desconhecido mesmo com o restante em outro formato`() {
    assertRecusa("Formato 2", trocar("\"schemaVersion\":1", "\"schemaVersion\":2"))
    assertRecusa("Formato 2", """{"schemaVersion":2,"outraEstrutura":[]}""")
  }

  @Test
  fun `recusa conteudo que nao e um retrato`() {
    listOf(
      "",
      "texto qualquer",
      "[]",
      "{}",
      fixture.take(200),
      """{"schemaVersion":1}""",
      ConfigFixture.texto(),
    ).forEach { assertRecusa("não é um retrato", it) }
  }

  @Test
  fun `exige versao maior que a atual`() {
    EstadoContract.exigirVersaoMaisNova(nova = 1L, atual = null)
    EstadoContract.exigirVersaoMaisNova(nova = 8L, atual = 7L)
    val igual = assertThrows(EstadoRecusadoException::class.java) {
      EstadoContract.exigirVersaoMaisNova(nova = 7L, atual = 7L)
    }
    assertTrue(igual.message!!.contains("já está importada"))
    val antiga = assertThrows(EstadoRecusadoException::class.java) {
      EstadoContract.exigirVersaoMaisNova(nova = 6L, atual = 7L)
    }
    assertTrue(antiga.message!!.contains("mais antiga"))
  }

  @Test
  fun `recusa IDs repetidos`() {
    // A transação da conta-2 continuaria apontando para uma conta inexistente; a repetição vem antes.
    assertRecusa("contas com ID repetido", trocar("\"id\":\"conta-2\"", "\"id\":\"conta-1\""))
    assertRecusa("transações com ID repetido", trocar("\"id\":\"tx-11\"", "\"id\":\"tx-10\""))
  }

  @Test
  fun `recusa conta inexistente`() {
    assertRecusa("conta que não existe", trocar("\"contaId\":\"conta-2\"", "\"contaId\":\"conta-x\""))
  }

  @Test
  fun `recusa datas invalidas`() {
    listOf("2026-02-29", "2026-13-01", "20/12/2026", "2026-1-2", "").forEach { data ->
      assertRecusa(
        "tem data inválida",
        trocar("\"id\":\"tx-10\",\"data\":\"2026-12-20\"", "\"id\":\"tx-10\",\"data\":\"$data\""),
      )
    }
    assertRecusa("conciliação inválida", trocar("2026-12-21", "2026-12-32"))
    assertRecusa(
      "conciliação do retrato",
      trocar("Z\",\"conciliadoAte\":null", "Z\",\"conciliadoAte\":\"ontem\""),
    )
    assertRecusa("data de geração", trocar("2026-12-28T12:00:00Z", "2026-12-28"))
    assertRecusa("data de geração", trocar("2026-12-28T12:00:00Z", "2026-12-28T99:00:00Z"))
  }

  @Test
  fun `decisoes ausentes viram listas vazias e presentes sao lidas`() {
    val semCampos = EstadoContract.interpretar(fixture)
    assertEquals(emptyList<String>(), semCampos.eventosAplicados)
    assertEquals(emptyList<EventoNaoAplicadoV1>(), semCampos.eventosRejeitados)
    assertEquals(emptyList<EventoNaoAplicadoV1>(), semCampos.eventosPendentes)

    val comCampos = EstadoContract.interpretar(
      comDecisoes(
        aplicados = """"e-1"""",
        rejeitados = """{"eventoId":"e-2","motivo":"Motivo A"}""",
        pendentes = """{"eventoId":"e-3","motivo":"Motivo B"}""",
      )
    )
    assertEquals(listOf("e-1"), comCampos.eventosAplicados)
    assertEquals(listOf(EventoNaoAplicadoV1("e-2", "Motivo A")), comCampos.eventosRejeitados)
    assertEquals(listOf(EventoNaoAplicadoV1("e-3", "Motivo B")), comCampos.eventosPendentes)
  }

  @Test
  fun `recusa decisao repetida, sem ID ou sem motivo`() {
    val item = """{"eventoId":"e-1","motivo":"Motivo A"}"""
    assertRecusa("ID repetido", comDecisoes(aplicados = """"e-1","e-1""""))
    assertRecusa("ID repetido", comDecisoes(aplicados = """"e-1"""", rejeitados = item))
    assertRecusa("ID repetido", comDecisoes(aplicados = """"e-1"""", pendentes = item))
    assertRecusa("ID repetido", comDecisoes(rejeitados = item, pendentes = item))
    assertRecusa("sem ID", comDecisoes(aplicados = """" """"))
    assertRecusa("sem motivo", comDecisoes(pendentes = """{"eventoId":"e-1","motivo":" "}"""))
    assertRecusa("não é um retrato", comDecisoes(rejeitados = """{"eventoId":"e-1"}"""))
  }

  /** A fixture com as três listas preenchidas com o JSON dado. */
  private fun comDecisoes(
    aplicados: String = "",
    rejeitados: String = "",
    pendentes: String = "",
  ): String = trocar(
    "\"schemaVersion\":1",
    "\"schemaVersion\":1,\"eventosAplicados\":[$aplicados]," +
      "\"eventosRejeitados\":[$rejeitados],\"eventosPendentes\":[$pendentes]",
  )

  /** Garante que o trecho existe uma única vez, para o teste não passar por engano. */
  private fun trocar(de: String, para: String): String {
    assertEquals("Trecho deve ser único na fixture: $de", 2, fixture.split(de).size)
    return fixture.replace(de, para)
  }

  private fun assertRecusa(trecho: String, texto: String) {
    val erro = assertThrows(EstadoRecusadoException::class.java) { EstadoContract.interpretar(texto) }
    assertTrue("Mensagem inesperada: ${erro.message}", erro.message!!.contains(trecho))
  }

  private companion object {
    const val CAFE = "22222222-2222-4222-8222-222222222222"
  }
}

/** Fixture idêntica ao exemplo do contrato fechado com o desktop. */
internal object EstadoFixture {
  fun texto(): String =
    checkNotNull(javaClass.classLoader?.getResource("estado_mobile_v1_ficticio.json")).readText()
}
