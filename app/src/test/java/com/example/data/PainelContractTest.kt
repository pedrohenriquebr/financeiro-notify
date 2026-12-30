package com.example.data

import com.example.sync.BatchJsonSerializer
import com.example.sync.LoteNotificacoesV1
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contrato painel v1 e compatibilidade (dados FICTICIOS). */
class PainelContractTest {

  private val referencia = PainelFixture.painel()

  @Test
  fun `le a referencia do contrato`() {
    val painel = PainelContract.interpretar(referencia)!!

    assertEquals("2030-01-07T09:00:00-03:00", painel.geradoEm)
    assertEquals(listOf("alerta"), painel.decisoesAceitas)
    assertEquals(listOf(CoberturaPainelV1("c1", "2030-01-06")), painel.cobertura)
    assertEquals(4990L, painel.alertas!!.single().referenciaCentavos)
    assertEquals(ParcelaPainelV1(4, 10), painel.futuros!!.single().parcela)
    assertEquals(85_000L, painel.resumoSemanal!!.blocos.single().valorCentavos)
    assertEquals(250_000L, painel.objetivos!!.single().atualCentavos)
    val config = PainelContract.interpretarConfig(PainelFixture.raiz()["painelConfig"])
    assertEquals(PainelConfigV1(1), config)
  }

  @Test
  fun `lista ausente difere de vazia e valor null nao vira zero`() {
    val painel = PainelContract.interpretar(
      bloco(
        """"alertas":[],"futuros":[{"id":"f","origem":"pix","descricao":"x","direcao":"saida",
        "data":"2030-02-10","valorCentavos":null,"precisao":"confirmado"}]"""
      )
    )!!

    assertEquals(emptyList<AlertaPainelV1>(), painel.alertas)
    assertNull(painel.objetivos)
    assertNull(painel.resumoSemanal)
    assertNull(painel.futuros!!.single().valorCentavos)
    assertTrue(painel.decisoesAceitas.isEmpty())
  }

  @Test
  fun `item desconhecido ou invalido sai e os demais ficam`() {
    val painel = PainelContract.interpretar(
      bloco(
        """"alertas":[{"id":"a","tipo":"novo_tipo"},{"id":"b","tipo":"aumento","extra":1},
        {"tipo":"aumento"},7,{"id":"c","tipo":"duplicada","valorCentavos":0}],
        "resumoSemanal":{"id":"s","inicio":"2029-12-31","fimExclusivo":"2030-01-07",
        "blocos":[{"tipo":"novo"},{"tipo":"total_gasto","valorCentavos":1}]},"objetivos":{}"""
      )
    )!!

    assertEquals(listOf("b"), painel.alertas!!.map { it.id })
    assertEquals(listOf("total_gasto"), painel.resumoSemanal!!.blocos.map { it.tipo })
    assertNull(painel.objetivos)
  }

  @Test
  fun `versao maior ou bloco invalido sao ignorados sem afetar o retrato`() {
    val blocos = listOf(
      "7", "[]", "\"x\"", "{}", """{"versao":2,"geradoEm":"2030-01-07T09:00:00Z"}""",
      """{"versao":1,"geradoEm":"ontem"}""", """{"versao":1,"geradoEm":{}}""",
    )
    blocos.forEach { bloco ->
      val texto = EstadoFixture.texto().trim().removeSuffix("}") + ""","painel":$bloco}"""

      val estado = EstadoContract.interpretar(texto)

      assertEquals(bloco, 2, estado.contas.size)
      assertEquals(bloco, 2, estado.transacoes.size)
      assertNull(bloco, PainelContract.interpretar(estado.painel))
    }
  }

  @Test
  fun `retrato de desktop antigo nao tem painel`() {
    assertNull(EstadoContract.interpretar(EstadoFixture.texto()).painel)
  }

  @Test
  fun `lote enviado declara a capacidade`() {
    val texto = BatchJsonSerializer.serialize(
      LoteNotificacoesV1(loteId = "l", geradoEm = "2030-01-07T09:00:00Z", registros = emptyList())
    )

    assertTrue(texto, texto.contains(""""capacidades":["painel.v1"]"""))
  }

  private fun bloco(campos: String): JsonElement =
    Json.parseToJsonElement("""{"versao":1,"geradoEm":"2030-01-07T09:00:00Z",$campos}""").jsonObject
}

/** O mesmo arquivo usado pelos testes do desktop. */
internal object PainelFixture {
  fun raiz() = Json.parseToJsonElement(
    checkNotNull(javaClass.classLoader?.getResource("painel_v1_referencia.json")).readText()
  ).jsonObject

  fun painel(): JsonElement = raiz().getValue("painel")
}
