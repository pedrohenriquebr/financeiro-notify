package com.example.domain

import com.example.data.NotificationRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Critério de agrupamento das decisões (dados FICTICIOS). */
class GrupoAvisosTest {

  @Test
  fun `mesma chave valor e sinal formam o mesmo grupo mesmo com horas de diferenca`() {
    val original = registro("r-1")
    val atualizado = registro("r-2").copy(quandoMs = original.quandoMs + 5L * 60L * 60L * 1000L)

    assertEquals("chave-a|v1000|s-1", GrupoAvisos.grupoId(original))
    assertEquals(GrupoAvisos.grupoId(original), GrupoAvisos.grupoId(atualizado))
  }

  @Test
  fun `chave valor ou sinal diferente separa os grupos`() {
    val base = registro("r-1")

    listOf(
      base.copy(chaveNotificacao = "chave-b"),
      base.copy(valorCentavos = 2000L),
      base.copy(sinal = 1),
    ).forEach { assertNotEquals(GrupoAvisos.grupoId(base), GrupoAvisos.grupoId(it)) }
  }

  @Test
  fun `sem valor ou sem sinal usa so a chave`() {
    val base = registro("r-1")

    listOf(
      base.copy(valorCentavos = null),
      base.copy(sinal = null),
      base.copy(valorCentavos = null, sinal = null),
    ).forEach { assertEquals("chave-a", GrupoAvisos.grupoId(it)) }
  }

  private fun registro(id: String) = NotificationRecordEntity(
    id = id,
    conteudoHash = "h-$id",
    chaveNotificacao = "chave-a",
    banco = "inter",
    pacote = "br.com.intermedium",
    quandoMs = 1_894_701_800_000L,
    dataHora = "2030-01-15T10:00:00.000-03:00",
    valorCentavos = 1000L,
    moeda = "BRL",
    sinal = -1,
    tipo = "compra",
    situacao = "efetivada",
    estabelecimento = "LOJA FICTICIA",
    titulo = "Compra",
    texto = "Compra R$ 10,00",
    revisar = false,
    motivosRevisaoJson = "[]",
    criadoEmMs = 1_894_701_800_000L,
  )
}
