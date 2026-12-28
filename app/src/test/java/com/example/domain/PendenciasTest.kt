package com.example.domain

import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity
import com.example.domain.DadosFicticios.AGORA_MS
import com.example.domain.DadosFicticios.MINUTO_MS
import com.example.domain.DadosFicticios.classificado
import com.example.domain.DadosFicticios.desfeito
import com.example.domain.DadosFicticios.ignorado
import com.example.domain.DadosFicticios.registro
import org.junit.Assert.assertEquals
import org.junit.Test

/** Critério e ordem da fila de Revisar (dados FICTICIOS). */
class PendenciasTest {

  @Test
  fun `grupo repetido aparece uma vez pelo primeiro aviso`() {
    val pendencias = derivar(
      registro("repetido", chave = "k", quandoMs = AGORA_MS + 5 * MINUTO_MS),
      registro("primeiro", chave = "k"),
      registro("tardio", chave = "k", quandoMs = AGORA_MS + 60 * MINUTO_MS),
    )

    assertEquals(listOf("primeiro"), pendencias.map { it.registro.id })
    assertEquals(TipoPendencia.CLASSIFICAR, pendencias.single().tipo)
  }

  @Test
  fun `mais recentes primeiro`() {
    val pendencias = derivar(
      registro("antigo"),
      registro("novo", quandoMs = AGORA_MS + 2 * MINUTO_MS),
      registro("meio", quandoMs = AGORA_MS + MINUTO_MS, revisar = true),
    )

    assertEquals(listOf("novo", "meio", "antigo"), pendencias.map { it.registro.id })
  }

  @Test
  fun `decidido e ignorado somem com os avisos repetidos e desfeito volta`() {
    val original = registro("a", chave = "k")
    val repetido = registro("b", chave = "k", quandoMs = AGORA_MS + MINUTO_MS)
    val registros = arrayOf(original, repetido)

    val decisao = classificado(original, NaturezaMovimento.GASTO)
    assertEquals(emptyList<Pendencia>(), derivar(*registros, eventos = listOf(decisao)))
    assertEquals(emptyList<Pendencia>(), derivar(*registros, eventos = listOf(ignorado(original))))

    val aposDesfazer = derivar(*registros, eventos = listOf(decisao, desfeito(original, sequencia = 2)))
    assertEquals(listOf("a"), aposDesfazer.map { it.registro.id })
  }

  @Test
  fun `em revisao ou com dado faltando aparece para conferir`() {
    val casos = mapOf(
      registro("r", revisar = true) to MotivoForaDaSoma.MARCADA_PARA_REVISAO,
      registro("r", valor = null) to MotivoForaDaSoma.SEM_VALOR,
      registro("r", sinal = null) to MotivoForaDaSoma.SEM_SINAL,
      registro("r", moeda = "USD") to MotivoForaDaSoma.MOEDA_NAO_BRL,
      registro("r", situacao = "desconhecida") to MotivoForaDaSoma.NAO_EFETIVADA,
    )

    casos.forEach { (registro, motivo) ->
      val pendencia = derivar(registro).single()
      assertEquals(TipoPendencia.CONFERIR, pendencia.tipo)
      assertEquals(listOf(motivo), pendencia.motivos)
    }
  }

  @Test
  fun `negada ou agendada so e pendencia se estiver em revisao`() {
    listOf("negada", "agendada").forEach { situacao ->
      assertEquals(emptyList<Pendencia>(), derivar(registro("r", situacao = situacao)))
      assertEquals(
        TipoPendencia.CONFERIR,
        derivar(registro("r", situacao = situacao, revisar = true)).single().tipo,
      )
    }
  }

  @Test
  fun `versao em revisao nao esconde a atualizacao efetivada do mesmo grupo`() {
    val pendencia = derivar(
      registro("inicial", chave = "k", situacao = "desconhecida", revisar = true),
      registro("efetivada", chave = "k", quandoMs = AGORA_MS + MINUTO_MS),
    ).single()

    assertEquals("efetivada", pendencia.registro.id)
    assertEquals(TipoPendencia.CLASSIFICAR, pendencia.tipo)
  }

  @Test
  fun `adiados vao para o fim na ordem em que foram adiados`() {
    val fila = derivar(
      registro("a", quandoMs = AGORA_MS + 3),
      registro("b", quandoMs = AGORA_MS + 2),
      registro("c", quandoMs = AGORA_MS + 1),
    )
    val grupo = fila.associate { it.registro.id to it.grupoId }

    val ordenada = Pendencias.ordenarFila(
      fila,
      adiados = listOf(grupo.getValue("b"), grupo.getValue("a")),
    )

    assertEquals(listOf("c", "b", "a"), ordenada.map { it.registro.id })
  }

  private fun derivar(
    vararg registros: NotificationRecordEntity,
    eventos: List<EventoDecisaoEntity> = emptyList(),
  ): List<Pendencia> = Pendencias.derivar(registros.toList(), DecisoesVigentes.derivar(eventos))
}
