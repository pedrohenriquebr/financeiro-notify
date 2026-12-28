package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ResumoImportacaoEstado

/** Retrato oficial importado do desktop e entrada para importar outro. */
@Composable
internal fun EstadoDesktopCard(
  state: EstadoUiState,
  onImport: () -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("estado_desktop_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Estado do desktop",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Saldos e transações oficiais. Cada importação substitui o retrato anterior por inteiro.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      val atual = state.atual
      Text(
        text = if (atual == null) {
          "Nenhum retrato importado"
        } else {
          "Versão importada: ${atual.estadoVersao}"
        },
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.testTag("estado_versao_atual"),
      )
      if (atual != null) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          InfoRow("Gerado em", UiFormatters.formatarInstante(atual.geradoEm))
          InfoRow("Conciliação", UiFormatters.rotuloConciliacao(atual.conciliadoAte))
        }
      }
      state.decisoes.textoContagem?.let { contagem ->
        Column(
          modifier = Modifier.testTag("estado_decisoes"),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          (listOf(contagem) + state.decisoes.textosMotivos).forEach {
            Text(
              text = it,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      if (state.erro != null) {
        Text(
          text = state.erro,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag("estado_erro"),
        )
      }
      OutlinedButton(
        onClick = onImport,
        enabled = !state.ocupado,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("import_estado_button"),
      ) {
        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.size(8.dp))
        Text(if (state.ocupado) "Importando…" else "Importar retrato")
      }
    }
  }
}

@Composable
internal fun ConfirmarEstadoDialog(
  resumo: ResumoImportacaoEstado,
  onConfirm: () -> Unit,
  onCancel: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onCancel,
    title = { Text("Importar retrato versão ${resumo.versaoNova}?") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Versão atual: ${resumo.versaoAtual ?: "nenhuma"}")
        Text("Contas: ${resumo.contasAntes} → ${resumo.contasDepois}")
        Text("Transações: ${resumo.transacoesAntes} → ${resumo.transacoesDepois}")
        Text(UiFormatters.rotuloConciliacao(resumo.conciliadoAte))
        if (resumo.quedaBrusca) {
          Text(
            text = "O retrato novo tem bem menos transações: " +
              "${resumo.transacoesAntes} → ${resumo.transacoesDepois}. Importar mesmo assim?",
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("estado_queda_brusca"),
          )
        }
      }
    },
    confirmButton = {
      Button(onClick = onConfirm, modifier = Modifier.testTag("confirm_import_estado_button")) {
        Text("Confirmar")
      }
    },
    dismissButton = {
      TextButton(onClick = onCancel) { Text("Cancelar") }
    },
  )
}
