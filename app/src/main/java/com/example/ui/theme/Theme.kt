package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalCoresFinanceiro = staticCompositionLocalOf { CoresClaras }

val MaterialTheme.financeiro: CoresFinanceiro
  @Composable
  @ReadOnlyComposable
  get() = LocalCoresFinanceiro.current

/** Paleta própria; as cores dinâmicas do sistema ficam desligadas. */
@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  CompositionLocalProvider(LocalCoresFinanceiro provides if (darkTheme) CoresEscuras else CoresClaras) {
    MaterialTheme(
      colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
      typography = Typography,
      content = content,
    )
  }
}
