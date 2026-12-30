package com.example.ui.importitau

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.UiFormatters

/** Importação do extrato PDF de conta corrente do Itaú. */
@Composable
internal fun ImportarItauCard(
  state: ImportarItauUiState,
  onContaRef: (String) -> Unit,
  onEscolher: () -> Unit,
  onCancelar: () -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("itau_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Extrato PDF do Itaú",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Lê no celular o PDF de conta corrente (até 10 MB), confere os saldos e envia só os lançamentos, cifrados. O PDF não é copiado nem enviado.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedTextField(
        value = state.contaRef,
        onValueChange = onContaRef,
        label = { Text("Apelido da conta") },
        supportingText = { Text("Letras minúsculas e hífen. Não use o número da conta.") },
        isError = !state.contaValida,
        enabled = !state.ocupado,
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("itau_conta_field"),
      )
      val liberado = state.ajustes.driveConectado && state.ajustes.cifraLigada
      Button(
        onClick = onEscolher,
        enabled = liberado && state.contaValida && !state.ocupado,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("escolher_itau_button"),
      ) {
        Text(
          when {
            state.enviando -> "Enviando…"
            state.lendo -> "Lendo…"
            else -> "Escolher PDF"
          }
        )
      }
      if (state.lendo) {
        TextButton(onClick = onCancelar) { Text("Cancelar leitura") }
      }
      if (!liberado) {
        Text(
          text = "Conecte o Google Drive e ligue a cifra do canal para enviar.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      state.aviso?.let {
        Text(
          text = it,
          style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.testTag("itau_aviso"),
        )
      }
      val erro = state.erro
        ?: state.ajustes.prefs.erro.takeIf { !state.ocupado && state.aviso == null }
      erro?.let {
        Text(
          text = it,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag("itau_erro"),
        )
      }
      state.ajustes.prefs.ultimoEnvioMs?.let {
        Text(
          text = "Último envio: ${UiFormatters.formatarDataHora(it)}",
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
  }
}

/** Fica fora da lista de Ajustes para não sumir com a rolagem. */
@Composable
internal fun PreviaItauDialog(
  state: ImportarItauUiState,
  onConfirmar: () -> Unit,
  onCancelar: () -> Unit,
) {
  val previa = state.previa ?: return
  AlertDialog(
    onDismissRequest = onCancelar,
    title = { Text("Conferir extrato do Itaú") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          "Período: ${UiFormatters.formatarData(previa.inicio.toString())} a " +
            UiFormatters.formatarData(previa.fim.toString())
        )
        Text("Conta: ${previa.contaRef}")
        Text("Lançamentos: ${previa.quantidade}")
        Text("Entradas: ${UiFormatters.formatarSaldo(previa.entradasCentavos)}")
        Text("Saídas: ${UiFormatters.formatarSaldo(previa.saidasCentavos)}")
        Text("Saldo inicial: ${UiFormatters.formatarSaldo(previa.saldoInicialCentavos)}")
        Text("Saldo final: ${UiFormatters.formatarSaldo(previa.saldoFinalCentavos)}")
        previa.avisos.forEach {
          Text(text = "• $it", style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(onClick = onConfirmar, modifier = Modifier.testTag("confirmar_itau_button")) {
        Text("Enviar")
      }
    },
    dismissButton = {
      TextButton(onClick = onCancelar) { Text("Cancelar") }
    },
  )
}
