package com.example.sync

import com.example.data.EventoDecisaoEntity
import com.example.parser.NotificationIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Contrato Eventos v1 (dados FICTICIOS). */
class EventosContractTest {

  private val classificacao = EventoDecisaoEntity(
    eventoId = "00000000-0000-4000-8000-000000000001",
    dispositivoId = "dispositivo-ficticio",
    sequencia = 1L,
    criadoEmMs = 1_894_712_700_123L,
    tipo = "classificacao_definida",
    registroId = "registro-ficticio-1",
    chaveNotificacao = "chave-ficticia-1",
    grupoId = "grupo-ficticio-1",
    natureza = "gasto",
    categoriaId = "cat-ficticia",
    categoriaNome = "Alimentação",
    configVersao = 7L,
    nota = "nota fictícia",
  )

  private val ignorado = EventoDecisaoEntity(
    eventoId = "00000000-0000-4000-8000-000000000002",
    dispositivoId = "dispositivo-ficticio",
    sequencia = 2L,
    criadoEmMs = 1_894_712_760_000L,
    tipo = "ignorado",
    registroId = "registro-ficticio-2",
    chaveNotificacao = "chave-ficticia-2",
    grupoId = "grupo-ficticio-2",
    natureza = null,
    categoriaId = null,
    categoriaNome = null,
    configVersao = null,
    nota = null,
  )

  @Test
  fun `serializacao segue a fixture com nulos explicitos`() {
    val esperado = checkNotNull(
      javaClass.classLoader?.getResource("eventos_decisao_v1_ficticio.json")
    ).readText().trim()

    assertEquals(esperado, serializar(classificacao, ignorado))
  }

  @Test
  fun `mesmo conjunto gera o mesmo arquivo em qualquer ordem e apos marcado como enviado`() {
    val original = serializar(classificacao, ignorado)
    val marcado = ignorado.copy(statusEnvio = EventoDecisaoEntity.STATUS_ENVIADO, enviadoEmMs = 1L)

    assertEquals(original, serializar(ignorado, classificacao))
    assertEquals(original, serializar(classificacao, marcado))
  }

  @Test
  fun `conjuntos diferentes geram arquivoId diferente`() {
    val ids = listOf(
      listOf(classificacao),
      listOf(ignorado),
      listOf(classificacao, ignorado),
    ).map { EventosContract.montar(it).arquivoId }

    assertEquals(3, ids.toSet().size)
  }

  @Test
  fun `prefixo distinto do lote de capturas`() {
    val eventos = EventosContract.nomeArquivo("arquivo-ficticio")
    val lote = NotificationIdentity.nomeArquivoLote(
      Instant.ofEpochMilli(1_894_712_700_000L),
      "lote-ficticio",
    )

    assertEquals("eventos-decisao-v1-arquivo-ficticio.json", eventos)
    assertTrue(lote.startsWith("notificacoes-v1-"))
    assertFalse(eventos.contains("notificacoes-v1-"))
    assertFalse(lote.contains(EventosContract.PREFIXO_ARQUIVO))
    assertNotEquals(eventos.substringBefore("-v1-"), lote.substringBefore("-v1-"))
  }

  @Test
  fun `recusa arquivo vazio ou com mais de um dispositivo`() {
    assertThrows(IllegalArgumentException::class.java) { EventosContract.montar(emptyList()) }
    assertThrows(IllegalArgumentException::class.java) {
      EventosContract.montar(listOf(classificacao, ignorado.copy(dispositivoId = "outro")))
    }
  }

  private fun serializar(vararg eventos: EventoDecisaoEntity): String =
    EventosContract.serializar(EventosContract.montar(eventos.toList()))
}
