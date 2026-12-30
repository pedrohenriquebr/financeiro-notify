package com.example.ui.painel

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.example.data.ObjetivoPainelV1
import com.example.ui.UiFormatters

/** Percentual inteiro, para baixo; null sem saldo. A barra para em 100%, o texto não. */
internal fun percentual(objetivo: ObjetivoPainelV1): Long? = objetivo.atualCentavos?.let {
  Math.floorDiv(Math.multiplyExact(it, 100L), objetivo.alvoCentavos)
}

@Composable
internal fun BarraProgresso(
  objetivo: ObjetivoPainelV1,
  showSensitive: Boolean,
  modifier: Modifier = Modifier,
  desatualizado: Boolean = false,
) {
  CardPainel("painel_objetivo_${objetivo.id}", modifier) {
    Text(
      text = if (showSensitive) objetivo.nome else "Objetivo oculto",
      style = MaterialTheme.typography.titleMedium,
    )
    val pct = percentual(objetivo)
    if (pct == null) {
      Text("Progresso indisponível")
    } else {
      Text(
        "${textoValor(objetivo.atualCentavos, showSensitive)} de " +
          textoValor(objetivo.alvoCentavos, showSensitive)
      )
      if (showSensitive) {
        // O texto já diz o percentual; a barra não é lida de novo.
        LinearProgressIndicator(
          progress = { (pct / 100f).coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
        Text("$pct% do alvo")
      }
    }
    Text(
      objetivo.saldoEm?.let { "Saldo de ${UiFormatters.formatarData(it)}" } ?: "Data do saldo desconhecida",
      style = MaterialTheme.typography.bodySmall,
    )
    MarcaDesatualizado(desatualizado)
  }
}
