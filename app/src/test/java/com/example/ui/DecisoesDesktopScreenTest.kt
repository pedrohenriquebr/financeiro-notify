package com.example.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Evento sem registro local, motivo desconhecido e listas vazias (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2000dp")
class DecisoesDesktopScreenTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun mostrar(state: DecisoesDesktopUiState) {
    composeRule.setContent {
      MyApplicationTheme {
        DecisoesDesktopScreen(state = state, showSensitive = false, onAbrirDetalhe = {})
      }
    }
  }

  @Test
  fun `sem registro local nao abre detalhe e o motivo aparece como veio`() {
    mostrar(
      DecisoesDesktopUiState(
        carregando = false,
        rejeitadas = listOf(ItemDecisaoDesktop("e1", motivo = "codigo_ficticio_x")),
      )
    )

    composeRule.onNodeWithText("Motivo: codigo_ficticio_x").assertExists()
    composeRule.onNodeWithTag("decisao_desktop_e1").assertExists()
    composeRule.onNodeWithTag("abrir_decisao_e1").assertDoesNotExist()
    composeRule.onNodeWithText("Pendentes (0)").assertExists()
    composeRule.onNodeWithText("Aplicadas (0)").assertExists()
  }

  @Test
  fun `listas vazias`() {
    mostrar(DecisoesDesktopUiState(carregando = false))

    composeRule.onNodeWithText("O retrato não traz situação de decisões").assertExists()
  }
}
