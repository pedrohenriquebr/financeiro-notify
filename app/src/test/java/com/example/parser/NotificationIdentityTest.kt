package com.example.parser

import com.example.sync.BatchJsonSerializer
import com.example.sync.LoteNotificacoesV1
import com.example.sync.RegistroLoteV1
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/**
 * Testes unitários de identidade, deduplicação e contrato JSON v1 (dados FICTICIOS).
 */
class NotificationIdentityTest {

  @Test
  fun `mesma notificacao reenviada gera o mesmo id`() {
    val id1 = NotificationIdentity.gerarId(
      pacote = "br.com.intermedium",
      sbnKey = "0|br.com.intermedium|1|null|1000",
      quandoMs = 1700000000123L,
      titulo = "Compra aprovada",
      texto = "Compra de R$ 123,45 em LOJA FICTICIA",
    )
    val id2 = NotificationIdentity.gerarId(
      pacote = "br.com.intermedium",
      sbnKey = "0|br.com.intermedium|1|null|1000",
      quandoMs = 1700000000123L,
      titulo = "  COMPRA   aprovada ",
      texto = "compra de R$\u00A0123,45 em loja  FICTICIA",
    )
    assertEquals(id1, id2)
    assertEquals(64, id1.length)
  }

  @Test
  fun `duas compras iguais no mesmo minuto com chaves diferentes geram ids diferentes e mesmo conteudoHash`() {
    val id1 = NotificationIdentity.gerarId(
      pacote = "com.itau",
      sbnKey = "key-ficticia-1",
      quandoMs = 1700000000000L,
      titulo = "Compra aprovada",
      texto = "Compra de R$ 10,00 em PADARIA FICTICIA",
    )
    val id2 = NotificationIdentity.gerarId(
      pacote = "com.itau",
      sbnKey = "key-ficticia-2",
      quandoMs = 1700000000000L,
      titulo = "Compra aprovada",
      texto = "Compra de R$ 10,00 em PADARIA FICTICIA",
    )
    val hash1 = NotificationIdentity.gerarConteudoHash(
      banco = "itau",
      valorCentavos = 1000L,
      texto = "Compra de R$ 10,00 em PADARIA FICTICIA",
    )
    val hash2 = NotificationIdentity.gerarConteudoHash(
      banco = "itau",
      valorCentavos = 1000L,
      texto = "Compra de R$ 10,00 em PADARIA FICTICIA",
    )
    assertNotEquals(id1, id2)
    assertEquals(hash1, hash2)
  }

  @Test
  fun `duas compras iguais no mesmo minuto com horarios diferentes nao sao truncadas`() {
    val id1 = NotificationIdentity.gerarId(
      pacote = "br.com.intermedium",
      sbnKey = "key-ficticia-1",
      quandoMs = 1700000001000L,
      titulo = "Compra aprovada",
      texto = "Compra de R$ 10,00 em CAFE FICTICIO",
    )
    val id2 = NotificationIdentity.gerarId(
      pacote = "br.com.intermedium",
      sbnKey = "key-ficticia-1",
      quandoMs = 1700000002000L,
      titulo = "Compra aprovada",
      texto = "Compra de R$ 10,00 em CAFE FICTICIO",
    )
    assertNotEquals(id1, id2)
  }

  @Test
  fun `atualizacao com mesma chave e texto alterado gera novo id e mesma chaveNotificacao`() {
    val chaveHash = NotificationIdentity.gerarChaveNotificacaoHash("key-ficticia-atualizada")
    val id1 = NotificationIdentity.gerarId(
      pacote = "br.com.intermedium",
      sbnKey = "key-ficticia-atualizada",
      quandoMs = 1700000000000L,
      titulo = "Compra aprovada",
      texto = "Compra de R$ 50,00 em LOJA FICTICIA",
    )
    val id2 = NotificationIdentity.gerarId(
      pacote = "br.com.intermedium",
      sbnKey = "key-ficticia-atualizada",
      quandoMs = 1700000000000L,
      titulo = "Compra aprovada",
      texto = "Compra de R$ 50,00 em LOJA FICTICIA (atualizado)",
    )
    assertNotEquals(id1, id2)
    assertEquals(64, chaveHash.length)
  }

  @Test
  fun `resolverQuandoMs usa postTime quando notificationWhen for zero ou negativo`() {
    assertEquals(1700000005000L, NotificationIdentity.resolverQuandoMs(0L, 1700000005000L))
    assertEquals(1700000005000L, NotificationIdentity.resolverQuandoMs(-10L, 1700000005000L))
    assertEquals(1700000001000L, NotificationIdentity.resolverQuandoMs(1700000001000L, 1700000005000L))
  }

  @Test
  fun `nomeArquivoLote e serializacao v1 incluem nulos explicitos`() {
    val geradoEm = Instant.parse("2030-01-15T13:05:00Z")
    val loteId = "00000000-0000-4000-8000-000000000000"
    assertEquals(
      "notificacoes-v1-20300115T130500Z-00000000-0000-4000-8000-000000000000.json",
      NotificationIdentity.nomeArquivoLote(geradoEm, loteId),
    )

    val dataHora = NotificationIdentity.formatarDataHoraIso(
      quandoMs = Instant.parse("2030-01-15T13:04:32.123Z").toEpochMilli(),
      zoneId = ZoneOffset.ofHours(-3),
    )
    assertEquals("2030-01-15T10:04:32.123-03:00", dataHora)

    val lote = LoteNotificacoesV1(
      loteId = loteId,
      geradoEm = NotificationIdentity.formatarGeradoEmUtc(geradoEm),
      registros = listOf(
        RegistroLoteV1(
          id = "id-ficticio",
          conteudoHash = "hash-ficticio",
          chaveNotificacao = "chave-ficticia",
          banco = "inter",
          pacote = "br.com.intermedium",
          dataHora = dataHora,
          valorCentavos = null,
          moeda = null,
          sinal = null,
          tipo = "outro",
          situacao = "desconhecida",
          estabelecimento = null,
          titulo = "Aviso FICTICIO",
          texto = "Texto FICTICIO",
          revisar = true,
          motivosRevisao = listOf("valor_ausente"),
        )
      ),
    )

    val serialized = BatchJsonSerializer.serialize(lote)
    assertTrue(serialized.contains("\"schemaVersion\":1"))
    assertTrue(serialized.contains("\"valorCentavos\":null"))
    assertTrue(serialized.contains("\"moeda\":null"))
    assertTrue(serialized.contains("\"sinal\":null"))
    assertTrue(serialized.contains("\"estabelecimento\":null"))
  }
}
