package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import com.example.domain.ResumoImportacao

/** Versão importada do desktop e entrada para importar outra. */
@Composable
internal fun ConfigDesktopCard(
  state: ConfigUiState,
  onImport: () -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("config_desktop_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Configuração do desktop",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Categorias, orçamento planejado e metas. Importe de novo quando algo mudar no desktop.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "Versão importada: ${state.atual?.configVersao ?: "nenhuma"}",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.testTag("config_versao_atual"),
      )
      if (state.erro != null) {
        Text(
          text = state.erro,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag("config_erro"),
        )
      }
      OutlinedButton(
        onClick = onImport,
        enabled = !state.ocupado,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("import_config_button"),
      ) {
        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.size(8.dp))
        Text(if (state.ocupado) "Importando…" else "Importar configuração")
      }
    }
  }
}

@Composable
internal fun ConfirmarConfigDialog(
  resumo: ResumoImportacao,
  onConfirm: () -> Unit,
  onCancel: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onCancel,
    title = { Text("Importar versão ${resumo.versaoNova}?") },
    text = {
      Column(
        modifier = Modifier
          .heightIn(max = 360.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        linhasDoResumo(resumo).forEach { Text(it) }
      }
    },
    confirmButton = {
      Button(onClick = onConfirm, modifier = Modifier.testTag("confirm_import_config_button")) {
        Text("Confirmar")
      }
    },
    dismissButton = {
      TextButton(onClick = onCancel) { Text("Cancelar") }
    },
  )
}

private const val MAX_NOMES = 5

private fun linhasDoResumo(resumo: ResumoImportacao): List<String> {
  val mudancas = listOfNotNull(
    linhaDeNomes("Novas", resumo.novas),
    linhaDeNomes("Renomeadas", resumo.renomeadas.map { "${it.de} → ${it.para}" }),
    linhaDeNomes("Arquivadas (saem das opções)", resumo.arquivadas),
    linhaDeNomes("Removidas", resumo.removidas),
    linhaDeNomes("Com grupo, tipo ou situação alterados", resumo.outrasMudancas),
  ).ifEmpty { listOf("Nenhuma mudança nas categorias.") }

  return listOf(
    "Versão atual: ${resumo.versaoAtual ?: "nenhuma"}",
    "Categorias no arquivo: ${resumo.totalAtivas} ativas e ${resumo.totalArquivadas} arquivadas",
  ) + mudancas + listOf(
    "Itens de orçamento: ${resumo.orcamentoAntes} → ${resumo.orcamentoDepois}",
    "Metas: ${resumo.metasAntes} → ${resumo.metasDepois}",
  ) + listOfNotNull(resumo.textoLimites, resumo.textoRegras, resumo.textoLembrete)
}

private fun linhaDeNomes(rotulo: String, nomes: List<String>): String? {
  if (nomes.isEmpty()) return null
  val restantes = nomes.size - MAX_NOMES
  val sufixo = if (restantes > 0) " e mais $restantes" else ""
  return "$rotulo (${nomes.size}): ${nomes.take(MAX_NOMES).joinToString()}$sufixo"
}
