package com.example.domain

import com.example.data.EventoDecisaoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Derivação de decisões vigentes sem Room (dados FICTICIOS). */
class DecisoesVigentesTest {

  @Test
  fun `sem eventos nao ha decisoes`() {
    assertTrue(DecisoesVigentes.derivar(emptyList()).isEmpty())
  }

  @Test
  fun `cada grupo tem sua propria decisao mesmo com a mesma chave`() {
    val vigentes = DecisoesVigentes.derivar(
      listOf(evento(1, grupo = "grupo-a"), evento(2, grupo = "grupo-b"))
    )

    assertEquals(setOf("grupo-a", "grupo-b"), vigentes.keys)
    assertEquals("evento-1", vigentes["grupo-a"]?.eventoId)
    assertEquals("evento-2", vigentes["grupo-b"]?.eventoId)
  }

  @Test
  fun `correcao mais recente prevalece qualquer que seja a ordem da lista`() {
    val original = evento(1, natureza = NaturezaMovimento.GASTO)
    val correcao = evento(2, natureza = NaturezaMovimento.RESERVA)

    listOf(listOf(original, correcao), listOf(correcao, original)).forEach { eventos ->
      assertEquals("reserva", DecisoesVigentes.derivar(eventos)["grupo-a"]?.natureza)
    }
  }

  @Test
  fun `mesmo instante desempata pela sequencia`() {
    val vigentes = DecisoesVigentes.derivar(
      listOf(evento(2, criadoEmMs = 1000L), evento(1, criadoEmMs = 1000L))
    )

    assertEquals("evento-2", vigentes["grupo-a"]?.eventoId)
  }

  @Test
  fun `desfeito remove a vigente e nova classificacao a restabelece`() {
    val eventos = listOf(evento(1), evento(2, tipo = TipoEventoDecisao.DESFEITO))
    assertNull(DecisoesVigentes.derivar(eventos)["grupo-a"])

    val reclassificado = eventos + evento(3)
    assertEquals("evento-3", DecisoesVigentes.derivar(reclassificado)["grupo-a"]?.eventoId)
  }

  @Test
  fun `ignorado substitui a classificacao e pode ser desfeito`() {
    val eventos = listOf(evento(1), evento(2, tipo = TipoEventoDecisao.IGNORADO))
    assertEquals("ignorado", DecisoesVigentes.derivar(eventos)["grupo-a"]?.tipo)

    val desfeito = eventos + evento(3, tipo = TipoEventoDecisao.DESFEITO)
    assertNull(DecisoesVigentes.derivar(desfeito)["grupo-a"])
  }

  private fun evento(
    sequencia: Long,
    grupo: String = "grupo-a",
    tipo: TipoEventoDecisao = TipoEventoDecisao.CLASSIFICACAO_DEFINIDA,
    natureza: NaturezaMovimento = NaturezaMovimento.GASTO,
    criadoEmMs: Long = sequencia * 1000L,
  ) = EventoDecisaoEntity(
    eventoId = "evento-$sequencia",
    dispositivoId = "dispositivo-ficticio",
    sequencia = sequencia,
    criadoEmMs = criadoEmMs,
    tipo = tipo.codigo,
    registroId = "registro-ficticio",
    chaveNotificacao = "chave-ficticia",
    grupoId = grupo,
    natureza = natureza.codigo.takeIf { tipo == TipoEventoDecisao.CLASSIFICACAO_DEFINIDA },
    categoriaId = null,
    categoriaNome = null,
    configVersao = null,
    nota = null,
  )
}
