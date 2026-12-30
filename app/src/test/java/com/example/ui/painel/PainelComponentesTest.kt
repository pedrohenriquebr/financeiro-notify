package com.example.ui.painel

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import com.example.data.PainelContract
import com.example.data.PainelFixture
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Componentes do painel, ainda sem tela (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2000dp")
class PainelComponentesTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val painel = PainelContract.interpretar(PainelFixture.painel())!!

  private fun mostrar(fonte: Float = 1f, conteudo: @Composable () -> Unit) {
    composeRule.setContent {
      val densidade = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(densidade.density, fonte)) {
        MyApplicationTheme { conteudo() }
      }
    }
  }

  @Test
  fun `carregando, vazio e erro`() {
    var estado by mutableStateOf<EstadoPainel<String>>(EstadoPainel.Carregando)
    mostrar { ConteudoPainel(estado) {} }

    composeRule.onNodeWithTag("painel_carregando").assertIsDisplayed()
    estado = EstadoPainel.Vazio
    composeRule.onNodeWithTag("painel_vazio").assertIsDisplayed()
    estado = EstadoPainel.Erro("falha fictícia")
    composeRule.onNodeWithText("Erro: falha fictícia").assertIsDisplayed()
  }

  @Test
  fun `fonte ampliada e leitura unica pelo TalkBack com marcas em texto`() {
    mostrar(fonte = 2f) {
      Column {
        CardAlerta(painel.alertas!!.single(), showSensitive = true, desatualizado = true)
        LinhaFutura(painel.futuros!!.single(), showSensitive = true)
        CardSemanal(painel.resumoSemanal!!, showSensitive = true)
        BarraProgresso(painel.objetivos!!.single(), showSensitive = true)
      }
    }

    fun no(tag: String, vararg textos: String) = textos.forEach {
      composeRule.onNodeWithTag(tag).assertIsDisplayed().assert(hasText(it, substring = true))
    }
    no("painel_alerta_a1", "Para conferir", "R$ 49,90", "Desatualizado")
    no("painel_futuro_f1", "Loja Exemplo", "parcela 4 de 10", "Estimado")
    no("painel_semana_2029-12-31", "31/12/2029 a 06/01/2030", "R$ 850,00")
    no("painel_objetivo_o1", "25% do alvo", "Saldo de 06/01/2030")
  }

  @Test
  fun `desconhecido e oculto nao revelam nem inventam valor`() {
    mostrar {
      Column {
        LinhaFutura(painel.futuros!!.single().copy(valorCentavos = null), showSensitive = false)
        BarraProgresso(painel.objetivos!!.single().copy(atualCentavos = null), showSensitive = false)
      }
    }

    val semDescricao = SemanticsMatcher.expectValue(
      androidx.compose.ui.semantics.SemanticsProperties.TestTag, "painel_futuro_f1"
    )
    composeRule.onNodeWithTag("painel_futuro_f1")
      .assert(semDescricao)
      .assert(hasText("Valor desconhecido"))
      .assert(hasText("Descrição oculta"))
    composeRule.onNodeWithTag("painel_objetivo_o1").assert(hasText("Progresso indisponível"))
  }

  @Test
  fun `percentual passa de cem e sem saldo e null`() {
    val objetivo = painel.objetivos!!.single()

    assertEquals(150L, percentual(objetivo.copy(atualCentavos = 1_500_000L)))
    assertEquals(null, percentual(objetivo.copy(atualCentavos = null)))
  }
}
