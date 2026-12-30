package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.EntradaReais

private const val ROTULO_DIVIDA = "Dívida de períodos anteriores"

/** Rótulo, ícone e contorno separam a dívida do gasto do período atual, sem depender de cor. */
@Composable
internal fun DividaAnterior(
  centavos: Long,
  showSensitive: Boolean,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    color = MaterialTheme.colorScheme.surface,
  ) {
    Row(
      modifier = Modifier
        .semantics(mergeDescendants = true) {}
        .padding(8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(Icons.Rounded.History, contentDescription = null)
      Text(
        text = "$ROTULO_DIVIDA: ${valor(centavos, showSensitive)}",
        style = MaterialTheme.typography.bodyMedium,
      )
    }
  }
}

@Composable
internal fun BotaoAbaterDivida(limiteId: String, nome: String, onClick: () -> Unit) {
  TextButton(
    onClick = onClick,
    modifier = Modifier
      .heightIn(min = 48.dp)
      .testTag("limite_abater_$limiteId")
      .semantics { contentDescription = "Abater dívida de $nome" },
  ) {
    Text("Abater dívida")
  }
}

/** Abater em parte ou zerar; é só registro. */
@Composable
internal fun AbaterDividaDialog(
  nome: String,
  dividaCentavos: Long,
  showSensitive: Boolean,
  onAbater: (centavos: Long) -> Unit,
  onZerar: () -> Unit,
  onFechar: () -> Unit,
) {
  var texto by rememberSaveable { mutableStateOf("") }
  var erro by rememberSaveable { mutableStateOf(false) }
  AlertDialog(
    onDismissRequest = onFechar,
    modifier = Modifier.testTag("divida_dialog"),
    title = { Text("Abater dívida de $nome") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$ROTULO_DIVIDA: ${valor(dividaCentavos, showSensitive)}")
        Text("É só um registro: não movimenta dinheiro nem muda o limite do período atual.")
        OutlinedTextField(
          value = texto,
          onValueChange = {
            texto = it
            erro = false
          },
          label = { Text("Valor a abater (R$)") },
          isError = erro,
          supportingText = if (erro) {
            { Text("Informe um valor maior que zero e até o total da dívida.") }
          } else {
            null
          },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("divida_valor"),
        )
        TextButton(onClick = onZerar, modifier = Modifier.testTag("divida_zerar")) {
          Text("Zerar toda a dívida")
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          val centavos = EntradaReais.paraCentavos(texto)
          if (centavos == null || centavos <= 0L || centavos > dividaCentavos) {
            erro = true
          } else {
            onAbater(centavos)
          }
        },
        modifier = Modifier.testTag("divida_abater"),
      ) {
        Text("Abater")
      }
    },
    dismissButton = { TextButton(onClick = onFechar) { Text("Cancelar") } },
  )
}
