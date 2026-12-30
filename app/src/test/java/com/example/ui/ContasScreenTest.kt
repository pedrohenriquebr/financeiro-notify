package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.data.EstadoContaEntity
import com.example.data.EstadoTransacaoEntity
import com.example.domain.SaldosOficiais
import com.example.domain.TransacaoOficial
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Dados FICTICIOS. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2000dp")
class ContasScreenTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val contas = listOf(EstadoContaEntity("c1", "Conta fictícia", null, -5_000L, null))
  private val semConta = TransacaoOficial(
    EstadoTransacaoEntity("t1", "2030-01-10", -100L, "Fictícia", null, null, false),
    conta = null,
    categoria = null,
  )
  private val state = ContasUiState(
    carregando = false,
    saldos = SaldosOficiais(null, contas),
    transacoes = listOf(semConta),
  )

  private fun mostrar(state: ContasUiState, contaId: String?) {
    composeRule.setContent {
      MyApplicationTheme {
        ContasScreen(state = state, contaId = contaId, showSensitive = true, onAbrirConta = {})
      }
    }
  }

  @Test
  fun `lista mostra total negativo e o grupo sem conta`() {
    mostrar(state, null)

    composeRule.onNodeWithTag("contas_total").assertIsDisplayed()
    composeRule.onNodeWithTag("conta_sem").assertIsDisplayed()
    assertEquals(listOf(semConta), state.daConta(""))
  }

  @Test
  fun `conta sem transacoes avisa`() {
    mostrar(state, "c1")

    composeRule.onNodeWithText("Nenhuma transação nesta conta").assertIsDisplayed()
  }

  @Test
  fun `sem retrato pede a importacao`() {
    mostrar(ContasUiState(carregando = false), null)

    composeRule.onNodeWithTag("contas_sem_retrato").assertIsDisplayed()
  }
}
