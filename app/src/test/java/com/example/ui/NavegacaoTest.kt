package com.example.ui

import com.example.avisos.DestinoAviso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavegacaoTest {

  @Test
  fun `empilhar e voltar percorrem pilha, aba e Principal`() {
    val nav = Navegacao()
    nav.abrirAba(AppTab.MOVIMENTOS)
    nav.empilhar(Rota.Detalhe("ficticio-1"))

    assertEquals(Rota.Detalhe("ficticio-1"), nav.topo)
    assertTrue(nav.voltar())
    assertNull(nav.topo)
    assertEquals(AppTab.MOVIMENTOS, nav.aba)
    assertTrue(nav.voltar())
    assertEquals(AppTab.HOME, nav.aba)
    assertFalse(nav.voltar())
  }

  @Test
  fun `trocar de aba limpa a pilha`() {
    val nav = Navegacao()
    nav.empilhar(Rota.Ajustes)
    nav.empilhar(Rota.Regras)

    nav.abrirAba(AppTab.REVISAR)

    assertTrue(nav.pilha.isEmpty())
    assertEquals(AppTab.REVISAR, nav.aba)
  }

  /** O estado salvo é o que sobrevive à recriação e ao tempo atrás da tela de PIN. */
  @Test
  fun `salvar e restaurar mantem aba e pilha`() {
    val nav = Navegacao()
    nav.abrirAba(AppTab.LIMITES)
    nav.empilhar(Rota.Ajustes)
    nav.empilhar(Rota.Detalhe("a:b"))

    val restaurada = Navegacao.restaurar(nav.salvar())

    assertEquals(AppTab.LIMITES, restaurada.aba)
    assertEquals(nav.pilha, restaurada.pilha)
  }

  @Test
  fun `aviso de limite abre Limites e de registro abre Detalhe sobre Revisar`() {
    val nav = Navegacao()
    nav.empilhar(Rota.Ajustes)

    nav.abrirAviso(DestinoAviso.LIMITES)
    assertEquals(AppTab.LIMITES, nav.aba)
    assertEquals(PartePlano.LIMITES, nav.partePlano)
    assertNull(nav.topo)

    nav.abrirAviso(DestinoAviso(registroId = "ficticio-2"))
    assertEquals(Rota.Detalhe("ficticio-2"), nav.topo)
    nav.voltar()
    assertEquals(AppTab.REVISAR, nav.aba)
  }
}
