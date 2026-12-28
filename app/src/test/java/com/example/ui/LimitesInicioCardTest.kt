package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.domain.CalculoLimites
import com.example.domain.LancamentoGasto
import com.example.domain.Limite
import com.example.domain.ModoMetaDiaria
import com.example.domain.PeriodoLimite
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Textos e toque do card de limites do Início (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LimitesInicioCardTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val hoje = LocalDate.of(2030, 1, 15)

  private val mensal = Limite(
    id = "mensal",
    nome = "Mensal fictício",
    periodo = PeriodoLimite.MENSAL,
    valorCentavos = 100_000L,
  )

  private val comMeta = mensal.copy(modoMeta = ModoMetaDiaria.FIXA, metaFixaCentavos = 4_000L)

  private var aberturas = 0
  private var alternancias = 0

  @Test
  fun `mostra o registrado da meta de hoje e o a revisar`() {
    mostrar(
      listOf(comMeta),
      listOf(
        LancamentoGasto(hoje, 1_500L, null, confirmado = true),
        LancamentoGasto(hoje, 700L, null, confirmado = false),
      ),
    )

    texto("inicio_meta_do_dia", "Hoje: R$ 15,00 registrados de R$ 40,00")
    texto("inicio_a_revisar", "+ R$ 7,00 a revisar")
  }

  @Test
  fun `olho fechado esconde valores e mantem o percentual`() {
    mostrar(
      listOf(comMeta),
      listOf(LancamentoGasto(hoje, 50_000L, null, confirmado = true)),
      showSensitive = false,
    )

    texto("inicio_meta_do_dia", "Hoje: R$ ••••• registrados de R$ •••••")
    composeRule.onNodeWithText("50%", useUnmergedTree = true).assertIsDisplayed()
    ausente("500,00")
    ausente("1.000,00")
  }

  @Test
  fun `envelope esgotado nao mostra valor de meta`() {
    mostrar(
      listOf(comMeta),
      listOf(LancamentoGasto(hoje.minusDays(1), 100_000L, null, confirmado = true)),
    )

    texto("inicio_envelope_esgotado", "Envelope esgotado")
    texto("inicio_meta_do_dia", "Hoje: R$ 0,00 registrados")
  }

  @Test
  fun `sem meta por dia mostra so os limites`() {
    mostrar(listOf(mensal), emptyList())

    composeRule.onNodeWithTag("inicio_limite_mensal", useUnmergedTree = true).assertIsDisplayed()
    ausente("Hoje:")
  }

  @Test
  fun `sem limites convida a criar e o toque abre a aba`() {
    mostrar(emptyList(), emptyList())

    composeRule
      .onNodeWithText("Crie seu primeiro limite ou meta", useUnmergedTree = true)
      .assertIsDisplayed()
    composeRule.onNodeWithTag("limites_inicio_card").performClick()
    assertEquals(1, aberturas)
  }

  @Test
  fun `todos pausados nao aparecem como nenhum limite`() {
    mostrar(listOf(comMeta.copy(ativo = false)), emptyList())

    ausente("Crie seu primeiro")
    composeRule
      .onNodeWithText("Todos os limites estão pausados", substring = true, useUnmergedTree = true)
      .assertIsDisplayed()
  }

  @Test
  fun `olho do card alterna os valores sem abrir a aba`() {
    mostrar(listOf(comMeta), emptyList())

    composeRule.onNodeWithTag("toggle_sensitive_limites_inicio_button").performClick()

    assertEquals(1, alternancias)
    assertEquals(0, aberturas)
  }

  private fun mostrar(
    limites: List<Limite>,
    lancamentos: List<LancamentoGasto>,
    showSensitive: Boolean = true,
  ) {
    val state = LimitesUiState(
      carregando = false,
      painel = CalculoLimites.painel(
        limites = limites,
        lancamentos = lancamentos,
        categorias = emptyList(),
        orcamento = emptyList(),
        metas = emptyList(),
        hoje = hoje,
      ),
    )
    composeRule.setContent {
      MyApplicationTheme {
        LimitesInicioCard(
          state = state,
          showSensitive = showSensitive,
          onToggleSensitive = { alternancias++ },
          onAbrirLimites = { aberturas++ },
        )
      }
    }
  }

  private fun texto(tag: String, esperado: String) {
    composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertTextEquals(esperado)
  }

  private fun ausente(trecho: String) {
    val nos = composeRule
      .onAllNodesWithText(trecho, substring = true, useUnmergedTree = true)
      .fetchSemanticsNodes()
    assertTrue(nos.isEmpty())
  }
}
