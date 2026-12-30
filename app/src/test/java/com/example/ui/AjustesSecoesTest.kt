package com.example.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.domain.ResumoImportacaoEstado
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2000dp")
class AjustesSecoesTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `inicio tem sete linhas e cada uma abre a sua secao`() {
    var secao by mutableStateOf<SecaoAjustes?>(null)
    composeRule.setContent {
      MyApplicationTheme { AjustesDeTeste(secao = secao, onAbrirSecao = { secao = it }) }
    }
    val esperado = mapOf(
      SecaoAjustes.CONTAS to "drive_settings_card",
      SecaoAjustes.DADOS to "estado_desktop_card",
      SecaoAjustes.CAPTURA to "monitored_apps_card",
    )

    SecaoAjustes.entries.forEach {
      composeRule.onNodeWithTag("ajustes_secao_${it.name.lowercase()}").assertIsDisplayed()
    }
    esperado.forEach { (alvo, tag) ->
      composeRule.onNodeWithTag("ajustes_secao_${alvo.name.lowercase()}").performClick()
      composeRule.onNodeWithTag(tag).assertIsDisplayed()
      secao = null
    }
  }

  @Test
  fun `importacao pendente pede confirmacao em qualquer secao`() {
    val pendente = EstadoUiState(
      resumo = ResumoImportacaoEstado(null, 2L, 0, 1, 0, 3, null),
    )
    var secao by mutableStateOf<SecaoAjustes?>(null)
    composeRule.setContent {
      MyApplicationTheme { AjustesDeTeste(estadoState = pendente, secao = secao) }
    }

    composeRule.onNodeWithText("Importar retrato versão 2?").assertIsDisplayed()
    secao = SecaoAjustes.SOBRE
    composeRule.onNodeWithText("Importar retrato versão 2?").assertIsDisplayed()
  }
}
