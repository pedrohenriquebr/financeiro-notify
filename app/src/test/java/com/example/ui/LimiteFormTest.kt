package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.domain.ModeloLimite
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Seção avançada e ações fixas do formulário de limite (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2000dp")
class LimiteFormTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun mostrar(edicao: EdicaoLimite) {
    composeRule.setContent {
      MyApplicationTheme {
        LimiteFormScreen(
          edicao = edicao,
          configImportada = false,
          categorias = emptyList(),
          showSensitive = true,
          onToggleSensitive = {},
          onAlterar = {},
          onSalvar = {},
          onExcluir = {},
          onCancelar = {},
        )
      }
    }
  }

  private val comErroOculto = ModeloLimite.DIA_A_DIA.formulario.copy(valor = "10,00", limiares = "abc")

  @Test
  fun `avancado comeca fechado`() {
    mostrar(EdicaoLimite(comErroOculto))

    composeRule.onNodeWithTag("limite_limiares_input").assertDoesNotExist()
    composeRule.onNodeWithTag("salvar_limite_button").assertIsDisplayed()
  }

  @Test
  fun `erro oculto abre o avancado`() {
    mostrar(EdicaoLimite(comErroOculto, mostrarErros = true))

    composeRule.onNodeWithTag("limite_limiares_input").assertExists()
    composeRule.onNodeWithTag("limite_erros").assertIsDisplayed()
  }
}
