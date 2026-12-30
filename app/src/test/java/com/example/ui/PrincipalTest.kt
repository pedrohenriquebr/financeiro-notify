package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.data.CanalAutomaticoPrefs
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Principal sem retrato, configuração nem permissão; e com Drive a reconectar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2000dp")
class PrincipalTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun mostrar(state: AppUiState) {
    composeRule.setContent {
      MyApplicationTheme {
        MainScreen(
          state = state,
          onOpenNotificationSettings = {},
          onReconnectService = {},
          onSyncNow = {},
          onReconnectDrive = {},
          onToggleSensitive = {},
          painel = PainelUiState(carregando = false),
        )
      }
    }
  }

  @Test
  fun `sem retrato nao mostra zero`() {
    mostrar(AppUiState())

    composeRule.onNodeWithText("Sem retrato").assertIsDisplayed()
    composeRule.onNodeWithTag("service_status_card").assertIsDisplayed()
    val zeros = composeRule.onAllNodesWithText("0,00", substring = true).fetchSemanticsNodes()
    assertTrue(zeros.isEmpty())
  }

  @Test
  fun `reconexao necessaria aparece fixa`() {
    mostrar(AppUiState(driveReconnectRequired = true))

    composeRule.onNodeWithTag("drive_reconnect_banner").assertIsDisplayed()
  }

  @Test
  fun `precisa de voce so lista o que existe`() {
    val canal = CanalAutomaticoPrefs()

    assertTrue(PrecisaDeVoce.itens(0, 0, 0, 7L, canal, null).isEmpty())
    assertEquals(
      listOf(DestinoPainel.REVISAR, DestinoPainel.DADOS),
      PrecisaDeVoce.itens(2, 0, 0, 8L, canal, null).map { it.destino },
    )
  }
}
