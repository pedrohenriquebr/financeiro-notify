package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.domain.CalculoLimites
import com.example.domain.Limite
import com.example.domain.PeriodoLimite
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Dívida no card do limite e abatimento (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DividaLimiteScreenTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val limite = Limite(
    id = "l1",
    nome = "Mensal fictício",
    periodo = PeriodoLimite.MENSAL,
    valorCentavos = 100_000L,
  )

  private val abatimentos = mutableListOf<Pair<String, Long>>()
  private val zerados = mutableListOf<String>()

  @Test
  fun `mostra a divida rotulada e separada do gasto atual`() {
    mostrar(mapOf("l1" to 2_500L))
    rolar("limite_card_l1")

    composeRule.onNodeWithText("Dívida de períodos anteriores: R$ 25,00", useUnmergedTree = true)
      .assertIsDisplayed()
    composeRule.onNodeWithText("R$ 0,00 registrados de R$ 1.000,00", useUnmergedTree = true)
      .assertIsDisplayed()
    composeRule.onNodeWithContentDescription("Abater dívida de Mensal fictício").assertExists()
  }

  @Test
  fun `sem divida o card nao muda`() {
    mostrar(emptyMap())
    rolar("limite_card_l1")

    composeRule.onNodeWithTag("limite_abater_l1", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun `abate o valor informado e recusa acima da divida`() {
    mostrar(mapOf("l1" to 2_500L))
    rolar("limite_card_l1")
    composeRule.onNodeWithTag("limite_abater_l1", useUnmergedTree = true).performClick()

    composeRule.onNodeWithTag("divida_valor").performTextInput("30")
    composeRule.onNodeWithTag("divida_abater").performClick()
    assertEquals(emptyList<Pair<String, Long>>(), abatimentos)
    composeRule.onNodeWithTag("divida_dialog").assertExists()
  }

  @Test
  fun `abate parcial e zerar avisam quem chamou`() {
    mostrar(mapOf("l1" to 2_500L))
    rolar("limite_card_l1")
    composeRule.onNodeWithTag("limite_abater_l1", useUnmergedTree = true).performClick()
    composeRule.onNodeWithTag("divida_valor").performTextInput("10,50")
    composeRule.onNodeWithTag("divida_abater").performClick()
    assertEquals(listOf("l1" to 1_050L), abatimentos)
    composeRule.onNodeWithTag("divida_dialog").assertDoesNotExist()

    composeRule.onNodeWithTag("limite_abater_l1", useUnmergedTree = true).performClick()
    composeRule.onNodeWithTag("divida_zerar").performClick()
    assertEquals(listOf("l1"), zerados)
  }

  private fun rolar(tag: String) {
    composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(tag))
  }

  private fun mostrar(dividas: Map<String, Long>) {
    val state = LimitesUiState(
      carregando = false,
      painel = CalculoLimites.painel(
        limites = listOf(limite),
        lancamentos = emptyList(),
        categorias = emptyList(),
        orcamento = emptyList(),
        metas = emptyList(),
        hoje = LocalDate.of(2030, 2, 1),
      ),
      dividas = dividas,
    )
    composeRule.setContent {
      MyApplicationTheme {
        LimitesScreen(
          state = state,
          showSensitive = true,
          onToggleSensitive = {},
          onCriar = {},
          onEditar = {},
          onConfigurarMeta = {},
          onCriarDoOrcamento = {},
          somenteLimites = true,
          onAbaterDivida = { id, centavos -> abatimentos += id to centavos },
          onZerarDivida = { zerados += it },
        )
      }
    }
  }
}
