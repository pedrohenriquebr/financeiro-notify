package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
private fun Bloco(titulo: String, tag: String, conteudo: @Composable () -> Unit) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag(tag),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = titulo,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      conteudo()
    }
  }
}

/** Situação atual, sem prometer o que o app não sabe: enviado não é aplicado. */
@Composable
internal fun SaudeCard(state: AppUiState, estadoVersao: Long?) {
  Bloco("Saúde", "ajustes_saude") {
    InfoRow(
      "Captura",
      when (state.serviceStatus) {
        ServiceStatusKind.PERMISSION_MISSING -> "Permissão ausente"
        ServiceStatusKind.PERMISSION_GRANTED_DISCONNECTED -> "Serviço desconectado"
        ServiceStatusKind.CONNECTED -> "Serviço conectado"
      },
    )
    InfoRow(
      "Google Drive",
      when {
        state.driveReconnectRequired -> "Reconexão necessária"
        state.driveFolderId.isNullOrBlank() -> "Não conectado"
        else -> "Conectado"
      },
    )
    InfoRow("Último envio", UiFormatters.formatarDataHora(state.lastSyncSuccessAtMs))
    InfoRow("Retrato", estadoVersao?.let { "Versão $it" } ?: "Nenhum importado")
  }
}

@Composable
internal fun PrecisaDeAtencaoCard(
  pendencias: List<PendenciaAjuste>,
  onAbrirSecao: (SecaoAjustes) -> Unit,
) {
  if (pendencias.isEmpty()) return
  Bloco("Precisa de atenção", "ajustes_atencao") {
    pendencias.forEach { pendencia ->
      Card(
        onClick = { onAbrirSecao(pendencia.secao) },
        modifier = Modifier
          .fillMaxWidth()
          .testTag("atencao_${pendencia.tipo.name.lowercase()}"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(12.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(pendencia.titulo, style = MaterialTheme.typography.titleSmall)
            Text(pendencia.texto, style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
  }
}

/** Os três envios e importações mais usados; cada um mantém a sua confirmação. */
@Composable
internal fun AtalhosCard(
  extrato: ExtratoUiState,
  configState: ConfigUiState,
  estadoState: EstadoUiState,
  onImportExtrato: () -> Unit,
  onImportEstado: () -> Unit,
  onImportConfig: () -> Unit,
) {
  Bloco("Atalhos", "ajustes_atalhos") {
    Atalho(
      texto = if (extrato.enviando) "Enviando…" else "Enviar extrato",
      tag = "atalho_extrato",
      habilitado = extrato.driveConectado && !extrato.ocupado,
      onClick = onImportExtrato,
      resultado = extrato.aviso
        ?: extrato.erroLeitura
        ?: extrato.prefs.erro?.takeIf { !extrato.ocupado }
        ?: extrato.prefs.ultimoEnvioMs?.let { "Último envio: ${UiFormatters.formatarDataHora(it)}" }
        ?: "Conecte o Google Drive para enviar.".takeIf { !extrato.driveConectado },
    )
    Atalho(
      texto = if (estadoState.ocupado) "Importando…" else "Importar retrato",
      tag = "atalho_estado",
      habilitado = !estadoState.ocupado,
      onClick = onImportEstado,
      resultado = estadoState.erro
        ?: estadoState.atual?.let { "Retrato em uso: versão ${it.estadoVersao}" },
    )
    Atalho(
      texto = if (configState.ocupado) "Importando…" else "Importar configuração",
      tag = "atalho_config",
      habilitado = !configState.ocupado,
      onClick = onImportConfig,
      resultado = configState.erro
        ?: configState.atual?.let { "Configuração em uso: versão ${it.configVersao}" },
    )
  }
}

@Composable
private fun Atalho(
  texto: String,
  tag: String,
  habilitado: Boolean,
  onClick: () -> Unit,
  resultado: String?,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    OutlinedButton(
      onClick = onClick,
      enabled = habilitado,
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .testTag(tag),
    ) {
      Text(texto)
    }
    if (resultado != null) {
      Text(
        text = resultado,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("${tag}_resultado"),
      )
    }
  }
}
