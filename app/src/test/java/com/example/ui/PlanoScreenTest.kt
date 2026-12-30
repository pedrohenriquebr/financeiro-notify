package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.data.ConfigOrcamentoEntity
import com.example.domain.LinhaOrcamento
import com.example.domain.OrcamentoOficial
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/** Estados vazios e vários itens por categoria (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2000dp")
class PlanoScreenTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val mes = YearMonth.of(2030, 1)

  private fun mostrar(state: PlanoUiState) {
    composeRule.setContent {
      MyApplicationTheme {
        PlanoMes(
          state = state,
          showSensitive = true,
          onMesAnterior = {},
          onProximoMes = {},
          onCriarLimite = {},
        )
      }
    }
  }

  @Test
  fun `sem retrato`() {
    mostrar(PlanoUiState(mes, carregando = false))

    composeRule.onNodeWithTag("plano_sem_retrato").assertIsDisplayed()
  }

  @Test
  fun `sem configuracao`() {
    mostrar(PlanoUiState(mes, carregando = false, temRetrato = true))

    composeRule.onNodeWithTag("plano_sem_config").assertIsDisplayed()
  }

  @Test
  fun `varios itens por categoria mostram a ressalva`() {
    val linhas = listOf("A", "B").map {
      LinhaOrcamento(ConfigOrcamentoEntity("c", it, 2030, 1, 1_000L), "Fictícia", false, null)
    }
    mostrar(
      PlanoUiState(
        mes,
        carregando = false,
        temRetrato = true,
        configImportada = true,
        orcamento = OrcamentoOficial(linhas = linhas, semItemPessoalCentavos = 500L),
      )
    )

    composeRule.onNodeWithText(RESSALVA_ORCAMENTO).assertIsDisplayed()
    composeRule.onNodeWithTag("plano_item_c_A").assertIsDisplayed()
    composeRule.onNodeWithTag("plano_grupo").assertIsDisplayed()
  }
}
