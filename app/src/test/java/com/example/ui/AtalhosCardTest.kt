package com.example.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ocupado, erro e sucesso dos atalhos de Ajustes (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AtalhosCardTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `mostra ocupado, erro e sucesso`() {
    composeRule.setContent {
      MyApplicationTheme {
        AtalhosCard(
          extrato = ExtratoUiState(driveConectado = true, aviso = "Extrato enviado."),
          configState = ConfigUiState(erro = "Erro fictício"),
          estadoState = EstadoUiState(ocupado = true),
          onImportExtrato = {},
          onImportEstado = {},
          onImportConfig = {},
        )
      }
    }

    composeRule.onNodeWithTag("atalho_extrato").assertIsEnabled()
    composeRule.onNodeWithTag("atalho_extrato_resultado").assertTextEquals("Extrato enviado.")
    composeRule.onNodeWithTag("atalho_estado").assertIsNotEnabled()
    composeRule.onNodeWithTag("atalho_config_resultado").assertTextEquals("Erro fictício")
  }
}
