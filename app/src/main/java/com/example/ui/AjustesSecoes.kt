package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** As sete seções de Ajustes. */
enum class SecaoAjustes(val titulo: String, val descricao: String, val icone: ImageVector) {
  CONTAS(
    "Contas e sincronização",
    "Resumo do envio, Google Drive, decisões e canal automático",
    Icons.Rounded.CloudSync,
  ),
  DADOS("Dados", "Retrato, configuração e extrato", Icons.Rounded.FolderOpen),
  CAPTURA("Captura", "Apps monitorados, bateria, descartes e limpeza", Icons.Rounded.Sensors),
  AVISOS("Avisos e lembretes", "Categorizar e almoço", Icons.Rounded.Notifications),
  CATEGORIZACAO("Categorização", "Regras importadas do desktop", Icons.Rounded.Category),
  SEGURANCA("Segurança", "PIN e cifra do canal", Icons.Rounded.Lock),
  SOBRE("Sobre", "Versão e novidades", Icons.Rounded.Info),
}

@Composable
internal fun LinhaDeSecao(secao: SecaoAjustes, onAbrir: () -> Unit) {
  Card(
    onClick = onAbrir,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("ajustes_secao_${secao.name.lowercase()}"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 64.dp)
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Icon(secao.icone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = secao.titulo,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = secao.descricao,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Icon(
        Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
