package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun estilo(tamanho: Int, linha: Int, peso: FontWeight = FontWeight.Normal) = TextStyle(
  fontFamily = FontFamily.Default,
  fontWeight = peso,
  fontSize = tamanho.sp,
  lineHeight = linha.sp,
)

val Typography = Typography(
  bodyLarge = estilo(16, 24).copy(letterSpacing = 0.5.sp),
  bodySmall = estilo(13, 18),
  labelSmall = estilo(12, 16, FontWeight.Medium),
  titleMedium = estilo(16, 24, FontWeight.SemiBold),
)
