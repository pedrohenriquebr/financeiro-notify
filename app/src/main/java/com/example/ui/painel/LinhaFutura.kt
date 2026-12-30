package com.example.ui.painel

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.data.FuturoPainelV1
import com.example.ui.UiFormatters

@Composable
internal fun LinhaFutura(
  futuro: FuturoPainelV1,
  showSensitive: Boolean,
  modifier: Modifier = Modifier,
  desatualizado: Boolean = false,
) {
  CardPainel("painel_futuro_${futuro.id}", modifier) {
    Text(
      text = if (showSensitive) futuro.descricao else "Descrição oculta",
      style = MaterialTheme.typography.titleMedium,
    )
    Text(
      listOfNotNull(
        UiFormatters.formatarData(futuro.data),
        if (futuro.direcao == "entrada") "a receber" else "a pagar",
        futuro.parcela?.let { "parcela ${it.numero} de ${it.total}" },
      ).joinToString(" · ")
    )
    Text(textoValor(futuro.valorCentavos, showSensitive))
    if (futuro.precisao == "estimado") {
      Marca(Icons.Rounded.Help, "Estimado")
    } else {
      Marca(Icons.Rounded.Check, "Confirmado")
    }
    MarcaDesatualizado(desatualizado)
  }
}
