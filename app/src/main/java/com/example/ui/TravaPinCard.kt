package com.example.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.trava.EstadoTrava
import com.example.trava.RegrasPin
import com.example.trava.ResultadoPin
import com.example.trava.TravaPin
import kotlinx.coroutines.launch

private enum class AcaoPin(val titulo: String) {
  DEFINIR("Definir PIN"),
  ALTERAR("Alterar PIN"),
  REMOVER("Remover PIN"),
}

@Composable
internal fun TravaPinCard(estado: EstadoTrava, trava: TravaPin) {
  val escopo = rememberCoroutineScope()
  var acao by remember { mutableStateOf<AcaoPin?>(null) }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("trava_pin_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Trava por PIN",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Pede um PIN para abrir o app. Protege a tela, mas não cifra os dados. Os avisos " +
          "continuam na barra, e dá para agir por eles; para esconder valores e nomes, ligue " +
          "\"Ocultar valores nos avisos\".",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = TEXTO_ESQUECI_PIN,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      val prefs = estado.prefs
      if (prefs == null) {
        Button(
          onClick = { acao = AcaoPin.DEFINIR },
          modifier = Modifier.testTag("definir_pin_button"),
        ) {
          Text("Definir PIN")
        }
      } else {
        Text("Bloquear ao sair do app", style = MaterialTheme.typography.bodyMedium)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          RegrasPin.TEMPOS_MIN.forEach { minutos ->
            FilterChip(
              selected = prefs.tempoMin == minutos,
              onClick = { escopo.launch { trava.mudarTempo(minutos) } },
              label = { Text(if (minutos == 0) "Imediato" else "$minutos min") },
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(onClick = { acao = AcaoPin.ALTERAR }) { Text("Alterar PIN") }
          TextButton(onClick = { acao = AcaoPin.REMOVER }) { Text("Remover PIN") }
        }
      }
    }
  }

  acao?.let { DialogoPin(it, trava) { acao = null } }
}

@Composable
private fun DialogoPin(acao: AcaoPin, trava: TravaPin, onFechar: () -> Unit) {
  val escopo = rememberCoroutineScope()
  var atual by remember { mutableStateOf("") }
  var novo by remember { mutableStateOf("") }
  var repetido by remember { mutableStateOf("") }
  var erro by remember { mutableStateOf<String?>(null) }
  var ocupado by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = { if (!ocupado) onFechar() },
    title = { Text(acao.titulo) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (acao != AcaoPin.DEFINIR) CampoPin("PIN atual", atual, "pin_atual") { atual = it }
        if (acao != AcaoPin.REMOVER) {
          CampoPin("Novo PIN (4 a 8 dígitos)", novo, "pin_novo") { novo = it }
          CampoPin("Repita o novo PIN", repetido, "pin_repetido") { repetido = it }
        }
        erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
      }
    },
    confirmButton = {
      Button(
        enabled = !ocupado,
        onClick = {
          if (acao != AcaoPin.REMOVER && !RegrasPin.formatoValido(novo)) {
            erro = "O PIN precisa ter de 4 a 8 dígitos."
          } else if (acao != AcaoPin.REMOVER && novo != repetido) {
            erro = "Os PINs não são iguais."
          } else {
            ocupado = true
            erro = null
            escopo.launch {
              val resultado = when (acao) {
                AcaoPin.DEFINIR -> trava.definir(novo)
                AcaoPin.ALTERAR -> trava.alterar(atual, novo)
                AcaoPin.REMOVER -> trava.remover(atual)
              }
              ocupado = false
              erro = when (resultado) {
                ResultadoPin.Ok -> null
                ResultadoPin.Errado -> "PIN atual incorreto."
                is ResultadoPin.Aguarde ->
                  "Muitas tentativas. Aguarde ${formatarEspera(resultado.restanteMs)}."
                ResultadoPin.Falha -> "Não foi possível salvar. Tente de novo."
              }
              if (resultado == ResultadoPin.Ok) onFechar()
            }
          }
        },
        modifier = Modifier.testTag("confirmar_pin_button"),
      ) {
        Text(if (ocupado) "Aguarde…" else "Confirmar")
      }
    },
    dismissButton = {
      TextButton(onClick = onFechar, enabled = !ocupado) { Text("Cancelar") }
    },
  )
}

@Composable
private fun CampoPin(rotulo: String, valor: String, tag: String, onMudar: (String) -> Unit) {
  OutlinedTextField(
    value = valor,
    onValueChange = { texto -> onMudar(texto.filter { it in '0'..'9' }.take(8)) },
    label = { Text(rotulo) },
    singleLine = true,
    visualTransformation = PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    modifier = Modifier
      .fillMaxWidth()
      .testTag(tag),
  )
}
