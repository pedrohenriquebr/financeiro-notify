package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Texto do status de envio das decisões (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DecisoesEnvioCardTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `mostra salvo e enviado, o erro e nunca sincronizado`() {
    composeRule.setContent {
      MyApplicationTheme {
        DecisoesEnvioCard(
          DecisoesEnvioUiState(pendentes = 2, enviadas = 5, ultimoErro = "Erro fictício")
        )
      }
    }

    composeRule.onNodeWithTag("decisoes_pendentes").assertTextEquals("Salvo no celular: 2")
    composeRule.onNodeWithTag("decisoes_enviadas").assertTextEquals("Enviado: 5")
    composeRule.onNodeWithTag("decisoes_envio_erro").assertIsDisplayed()
    val sincronizado = composeRule
      .onAllNodesWithText("sincronizad", substring = true, ignoreCase = true)
      .fetchSemanticsNodes()
    assertTrue(sincronizado.isEmpty())
  }
}
