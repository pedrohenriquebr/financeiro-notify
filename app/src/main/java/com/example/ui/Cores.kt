package com.example.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ui.theme.financeiro

/** true quando o olho único está na barra superior: os botões dentro das telas somem. */
val LocalOlhoNaBarra = staticCompositionLocalOf { false }

/** Chip marcado leva ícone além da cor. */
internal fun iconeDeMarcado(marcado: Boolean): (@Composable () -> Unit)? =
  if (marcado) {
    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
  } else {
    null
  }

/** Entrada tem cor; saída é neutra (gasto comum não é erro); oculto nunca revela a direção. */
@Composable
internal fun corDoValor(sinal: Int?, showSensitive: Boolean): Color = when {
  !showSensitive -> MaterialTheme.colorScheme.onSurfaceVariant
  sinal != null && sinal > 0 -> MaterialTheme.financeiro.entrada
  else -> MaterialTheme.colorScheme.onSurface
}
