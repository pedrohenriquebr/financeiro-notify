package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Envio de um extrato OFX/CSV do celular para a pasta do app no Drive. */
@Composable
internal fun ExtratoCard(state: ExtratoUiState, onEscolher: () -> Unit) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("extrato_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Extrato pelo celular",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Envie um extrato OFX ou CSV (até 3 MB) para a pasta do app no seu Google Drive. O arquivo no celular não é alterado.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Button(
        onClick = onEscolher,
        enabled = state.driveConectado && !state.ocupado,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("escolher_extrato_button"),
      ) {
        Text(
          when {
            state.enviando -> "Enviando…"
            state.lendo -> "Lendo…"
            else -> "Escolher arquivo"
          }
        )
      }
      if (!state.driveConectado) {
        Text(
          text = "Conecte o Google Drive para enviar.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      state.aviso?.let {
        Text(
          text = it,
          style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.testTag("extrato_aviso"),
        )
      }
      // Enquanto há outra operação ou um aviso, o erro antigo não se aplica.
      val erro = state.erroLeitura
        ?: state.prefs.erro.takeIf { !state.ocupado && state.aviso == null }
      erro?.let {
        Text(
          text = it,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag("extrato_erro"),
        )
      }
      state.prefs.ultimoEnvioMs?.let {
        InfoRow("Último envio", UiFormatters.formatarDataHora(it))
        state.prefs.ultimoNome?.let { nome ->
          Text(text = nome, style = MaterialTheme.typography.bodySmall)
        }
      }
    }
  }
}

/** Fica fora da lista de Ajustes para não sumir com a rolagem. */
@Composable
internal fun ConfirmarExtratoDialog(
  state: ExtratoUiState,
  cifraLigada: Boolean,
  onConfirmar: () -> Unit,
  onCancelar: () -> Unit,
) {
  val extrato = state.aguardandoConfirmacao ?: return
  val destino = state.pasta?.let { "\"$it\"" } ?: "do app"
  val protecao = if (cifraLigada) "cifrado para o desktop pareado" else "sem cifra"
  AlertDialog(
    onDismissRequest = onCancelar,
    title = { Text("Enviar para o seu Drive?") },
    text = {
      Text(
        "${extrato.nomeOriginal ?: "O arquivo escolhido"} será copiado para a pasta $destino no " +
          "seu Google Drive, com o conteúdo completo e $protecao."
      )
    },
    confirmButton = {
      Button(onClick = onConfirmar, modifier = Modifier.testTag("confirmar_extrato_button")) {
        Text("Enviar")
      }
    },
    dismissButton = {
      TextButton(onClick = onCancelar) { Text("Cancelar") }
    },
  )
}
