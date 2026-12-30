package com.example.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.ui.theme.CoresClaras
import com.example.ui.theme.CoresEscuras
import com.example.ui.theme.CoresFinanceiro
import com.example.ui.theme.DarkColorScheme
import com.example.ui.theme.LightColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG: texto a 4,5 ou mais; contorno a 3 ou mais. */
class ContrasteTest {

  @Test
  fun `tema claro`() = conferir(LightColorScheme, CoresClaras)

  @Test
  fun `tema escuro`() = conferir(DarkColorScheme, CoresEscuras)

  private fun conferir(c: ColorScheme, f: CoresFinanceiro) {
    listOf(
      c.onBackground to c.background,
      c.onSurface to c.surface,
      c.onSurfaceVariant to c.background,
      c.onSurfaceVariant to c.surface,
      c.onSurfaceVariant to c.surfaceVariant,
      c.primary to c.surface,
      c.onPrimary to c.primary,
      c.onPrimaryContainer to c.primaryContainer,
      c.onSecondary to c.secondary,
      c.onSecondaryContainer to c.secondaryContainer,
      c.error to c.surface,
      c.onError to c.error,
      c.onErrorContainer to c.errorContainer,
      f.entrada to c.surface,
      f.pendencia to c.surface,
      f.pendencia to f.pendenciaContainer,
      f.alerta to f.alertaContainer,
      c.onSurface to f.alertaContainer,
      f.onAlerta to f.alerta,
    ).forEach { (texto, fundo) -> minimo(4.5f, texto, fundo) }
    minimo(3f, c.outline, c.surface)
  }

  private fun minimo(razao: Float, a: Color, b: Color) {
    val claro = maxOf(a.luminance(), b.luminance())
    val escuro = minOf(a.luminance(), b.luminance())
    val obtido = (claro + 0.05f) / (escuro + 0.05f)
    assertTrue("$a sobre $b: $obtido", obtido >= razao)
  }
}
