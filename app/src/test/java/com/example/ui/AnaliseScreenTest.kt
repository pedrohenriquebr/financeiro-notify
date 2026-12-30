package com.example.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.domain.FiltroMovimentos
import com.example.domain.GastoPorCategoria
import com.example.domain.MesOficial
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/** Um mês, seis meses, sem categoria e estorno maior que o gasto (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2000dp")
class AnaliseScreenTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val mes = YearMonth.of(2030, 6)
  private var aberta: String? = null

  private fun mostrar(
    categorias: List<GastoPorCategoria> = emptyList(),
    meses: List<MesOficial> = emptyList(),
  ) {
    composeRule.setContent {
      MyApplicationTheme {
        AnaliseScreen(
          state = AnaliseUiState(
            mes = mes,
            carregando = false,
            temRetrato = true,
            configImportada = true,
            categorias = categorias,
            meses = meses,
          ),
          showSensitive = false,
          onMesAnterior = {},
          onProximoMes = {},
          onAbrirCategoria = { aberta = it },
        )
      }
    }
  }

  private fun abrirMeses() = composeRule.onNodeWithTag("analise_parte_meses").performClick()

  @Test
  fun `sem categoria abre o filtro certo e mantem percentual com valor oculto`() {
    mostrar(categorias = listOf(GastoPorCategoria(null, "Sem categoria", 500L)))

    composeRule.onNodeWithText("R$ ••••• · 100% dos gastos").assertExists()
    composeRule.onNodeWithTag("analise_categoria_").performClick()
    assertEquals(FiltroMovimentos.SEM_CATEGORIA, aberta)
  }

  @Test
  fun `estorno maior que gasto e dito em texto`() {
    mostrar(categorias = listOf(GastoPorCategoria("c", "Fictícia", -100L)))

    composeRule.onNodeWithText("R$ ••••• · estornos cobrem os gastos").assertExists()
  }

  @Test
  fun `um mes`() {
    mostrar(meses = listOf(MesOficial(mes, 1_000L, 500L)))
    abrirMeses()

    composeRule.onNodeWithTag("analise_mes_2030-06").assertExists()
    composeRule.onNodeWithText("Saiu: R$ ••••• · 50% do maior valor").assertExists()
  }

  @Test
  fun `seis meses`() {
    mostrar(meses = (1..6).map { MesOficial(YearMonth.of(2030, it), 100L, 100L) })
    abrirMeses()

    (1..6).forEach { composeRule.onNodeWithTag("analise_mes_2030-0$it").assertExists() }
  }
}
