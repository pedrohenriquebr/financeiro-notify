package com.example.ui.painel

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.data.AlertaPainelV1
import com.example.ui.theme.financeiro

/** Sem botões: as ações sobre um alerta ainda não foram definidas. */
@Composable
internal fun CardAlerta(
  alerta: AlertaPainelV1,
  showSensitive: Boolean,
  modifier: Modifier = Modifier,
  desatualizado: Boolean = false,
) {
  CardPainel("painel_alerta_${alerta.id}", modifier) {
    Marca(Icons.Rounded.Warning, "Para conferir", MaterialTheme.financeiro.alerta)
    Text(
      text = when (alerta.tipo) {
        "duplicada" -> "Cobranças parecidas"
        "aumento" -> "Cobrança maior que a anterior"
        else -> "Gasto diferente do habitual"
      },
      style = MaterialTheme.typography.titleMedium,
    )
    Text("Cobrança: ${textoValor(alerta.valorCentavos, showSensitive)}")
    Text("Referência: ${textoValor(alerta.referenciaCentavos, showSensitive)}")
    MarcaDesatualizado(desatualizado)
  }
}
