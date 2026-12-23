package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
  primary = MintAccent,
  onPrimary = DeepEmerald,
  primaryContainer = Color(0xFF1B4E4F),
  onPrimaryContainer = SoftMint,
  secondary = Color(0xFF95C5B5),
  onSecondary = DarkSurface,
  background = DarkSurface,
  onBackground = NeutralTextLight,
  surface = DarkSurface,
  onSurface = NeutralTextLight,
  surfaceVariant = DarkSurfaceVariant,
  onSurfaceVariant = Color(0xFFB4CCC6),
  error = Color(0xFFFCA5A5),
)

private val LightColorScheme = lightColorScheme(
  primary = DeepEmerald,
  onPrimary = Color.White,
  primaryContainer = SoftMint,
  onPrimaryContainer = DeepEmerald,
  secondary = MintAccent,
  onSecondary = Color.White,
  background = SlateSurface,
  onBackground = NeutralTextDark,
  surface = Color.White,
  onSurface = NeutralTextDark,
  surfaceVariant = Color(0xFFE6EEEB),
  onSurfaceVariant = MutedSlate,
  error = ErrorRed,
)

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
