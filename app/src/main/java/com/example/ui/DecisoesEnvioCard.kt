package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Situação do envio das decisões. Não usar "Sincronizado": o envio ao Drive não confirma que a
 * decisão foi aplicada no banco oficial.
 */
@Composable
internal fun DecisoesEnvioCard(envio: DecisoesEnvioUiState) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("decisoes_envio_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Envio das decisões",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "\"Enviado\" significa que a decisão chegou ao Google Drive, não que já foi aplicada no banco principal.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "Salvo no celular: ${envio.pendentes}",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.testTag("decisoes_pendentes"),
      )
      Text(
        text = "Enviado: ${envio.enviadas}",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.testTag("decisoes_enviadas"),
      )
      InfoRow("Último envio", UiFormatters.formatarDataHora(envio.ultimoEnvioMs))
      if (!envio.ultimoErro.isNullOrBlank()) {
        Text(
          text = envio.ultimoErro,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag("decisoes_envio_erro"),
        )
      }
    }
  }
}
