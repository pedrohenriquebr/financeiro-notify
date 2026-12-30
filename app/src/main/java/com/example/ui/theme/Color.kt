package com.example.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Papéis que o Material não tem. Alerta e pendência sempre vêm com ícone além da cor. */
@Immutable
data class CoresFinanceiro(
  val entrada: Color,
  val pendencia: Color,
  val pendenciaContainer: Color,
  val alerta: Color,
  val onAlerta: Color,
  val alertaContainer: Color,
)

internal val CoresEscuras = CoresFinanceiro(
  entrada = Color(0xFF8BE0A4),
  pendencia = Color(0xFF9CC7F5),
  pendenciaContainer = Color(0xFF17324D),
  alerta = Color(0xFFF6C453),
  onAlerta = Color(0xFF2A1E00),
  alertaContainer = Color(0xFF3D2E0A),
)

internal val CoresClaras = CoresFinanceiro(
  entrada = Color(0xFF1B6E3C),
  pendencia = Color(0xFF1F5A92),
  pendenciaContainer = Color(0xFFDCEBFA),
  alerta = Color(0xFF8A4B00),
  onAlerta = Color(0xFFFFFFFF),
  alertaContainer = Color(0xFFFEF3C7),
)

internal val DarkColorScheme = darkColorScheme(
  background = Color(0xFF0A1819),
  onBackground = Color(0xFFE6EFEC),
  surface = Color(0xFF132A2B),
  onSurface = Color(0xFFE6EFEC),
  surfaceVariant = Color(0xFF1E3A3B),
  onSurfaceVariant = Color(0xFFB4CCC6),
  surfaceContainerLowest = Color(0xFF071213),
  surfaceContainerLow = Color(0xFF0F1E1F),
  surfaceContainer = Color(0xFF102021),
  surfaceContainerHigh = Color(0xFF1A3435),
  surfaceContainerHighest = Color(0xFF1E3A3B),
  primary = Color(0xFF63CF9C),
  onPrimary = Color(0xFF06282A),
  primaryContainer = Color(0xFF1B4E4F),
  onPrimaryContainer = Color(0xFFD8F3DC),
  secondary = Color(0xFF95C5B5),
  onSecondary = Color(0xFF0D1F20),
  secondaryContainer = Color(0xFF24494A),
  onSecondaryContainer = Color(0xFFD8F3DC),
  error = Color(0xFFFFB4AB),
  onError = Color(0xFF690005),
  errorContainer = Color(0xFF5C1F1F),
  onErrorContainer = Color(0xFFFFDAD6),
  outline = Color(0xFF7A9994),
  outlineVariant = Color(0xFF2F4C4D),
)

internal val LightColorScheme = lightColorScheme(
  background = Color(0xFFE9F1ED),
  onBackground = Color(0xFF132222),
  surface = Color(0xFFFFFFFF),
  onSurface = Color(0xFF132222),
  surfaceVariant = Color(0xFFDDE9E4),
  onSurfaceVariant = Color(0xFF465A5A),
  surfaceContainerLowest = Color(0xFFFFFFFF),
  surfaceContainerLow = Color(0xFFF3F8F5),
  surfaceContainer = Color(0xFFE3EDE8),
  surfaceContainerHigh = Color(0xFFF3F8F5),
  surfaceContainerHighest = Color(0xFFDDE9E4),
  primary = Color(0xFF0B6650),
  onPrimary = Color(0xFFFFFFFF),
  primaryContainer = Color(0xFFD8F3DC),
  onPrimaryContainer = Color(0xFF0F3D3E),
  secondary = Color(0xFF3D6659),
  onSecondary = Color(0xFFFFFFFF),
  secondaryContainer = Color(0xFFCBE8DA),
  onSecondaryContainer = Color(0xFF0F3D3E),
  error = Color(0xFFB3261E),
  onError = Color(0xFFFFFFFF),
  errorContainer = Color(0xFFF9DEDC),
  onErrorContainer = Color(0xFF410E0B),
  outline = Color(0xFF6B807C),
  outlineVariant = Color(0xFFC3D3CD),
)
