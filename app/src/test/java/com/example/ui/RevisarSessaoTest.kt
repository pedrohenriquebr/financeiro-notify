package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.domain.DadosFicticios.registro
import com.example.domain.Pendencias
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ações fixas e progresso da sessão (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RevisarSessaoTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `acoes ficam visiveis e o progresso aparece`() {
    val fila = Pendencias.derivar(listOf(registro("unico")), decisoes = emptyMap())
    composeRule.setContent {
      MyApplicationTheme {
        RevisarScreen(
          state = RevisarUiState(
            carregando = false,
            fila = fila,
            atual = fila.first(),
            decididas = 2,
          ),
          showSensitive = false,
          onToggleSensitive = {},
          onConfirmar = { _, _, _ -> },
          onIgnorar = {},
          onDecidirDepois = {},
          onAbrirDetalhe = {},
        )
      }
    }

    composeRule.onNodeWithTag("confirmar_decisao_button").assertIsDisplayed()
    composeRule.onNodeWithTag("ignorar_button").assertIsDisplayed()
    composeRule.onNodeWithTag("decidir_depois_button").assertIsNotEnabled()
    composeRule.onNodeWithText("2 de 3 decididas nesta sessão").assertIsDisplayed()
  }
}
