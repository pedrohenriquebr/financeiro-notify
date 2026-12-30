package com.example.ui

import com.example.data.CanalAutomaticoPrefs
import com.example.data.CifraPrefs
import com.example.data.QuedaBruscaPendente
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Dados FICTICIOS. */
class PendenciasAjustesTest {

  private val emOrdem = AppUiState(
    permissionGranted = true,
    avisosPermitidos = true,
    driveFolderId = "pasta-ficticia",
  )

  private fun tipos(
    state: AppUiState,
    cifra: CifraPrefs = CifraPrefs(),
    erroExtrato: String? = null,
  ) = PendenciasAjustes.calcular(state, null, cifra, erroExtrato).map { it.tipo }

  @Test
  fun `tudo em ordem nao gera pendencia`() {
    assertEquals(emptyList<TipoPendenciaAjuste>(), tipos(emOrdem))
  }

  @Test
  fun `combinacao segue a ordem fixa`() {
    val state = AppUiState(
      lastSyncError = "Erro fictício",
      canal = CanalAutomaticoPrefs(quedaBrusca = QuedaBruscaPendente(3L, 40, 2)),
    )
    val cifra = CifraPrefs(ligada = true, publicaDesktopPendente = "chave-ficticia")

    assertEquals(TipoPendenciaAjuste.entries, tipos(state, cifra))
  }

  @Test
  fun `sem Drive e erro de extrato`() {
    assertEquals(
      listOf(TipoPendenciaAjuste.DRIVE, TipoPendenciaAjuste.ERRO_ENVIO),
      tipos(emOrdem.copy(driveFolderId = null), erroExtrato = "Falha fictícia"),
    )
  }

  @Test
  fun `queda brusca ja resolvida por retrato mais novo some`() {
    val canal = CanalAutomaticoPrefs(quedaBrusca = QuedaBruscaPendente(3L, 40, 2))

    assertNull(PendenciasAjustes.quedaBrusca(canal, estadoVersaoAtual = 3L))
    assertEquals(3L, PendenciasAjustes.quedaBrusca(canal, estadoVersaoAtual = 2L)?.estadoVersao)
  }
}
