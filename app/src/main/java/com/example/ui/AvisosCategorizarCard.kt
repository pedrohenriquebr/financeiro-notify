package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AvisosPrefs

/** Seção de Ajustes do aviso de categorizar, com o estado da permissão do Android. */
@Composable
fun AvisosCategorizarCard(
  prefs: AvisosPrefs,
  permitidos: Boolean,
  onToggleAvisos: (Boolean) -> Unit,
  onToggleOcultarValores: (Boolean) -> Unit,
  onPermitir: () -> Unit,
  onAbrirAjustes: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("avisos_categorizar_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      LinhaComChave(
        titulo = "Avisos para categorizar",
        descricao = "Um aviso a cada gasto capturado, para escolher a categoria na hora. Sem som das 22h às 8h.",
        ligado = prefs.ligado,
        onMudar = onToggleAvisos,
        tag = "switch_avisos_categorizar",
      )
      if (prefs.ligado) {
        LinhaComChave(
          titulo = "Ocultar valores nos avisos",
          descricao = "Não mostra valor nem nome, mesmo com o celular desbloqueado. Para categorizar, é preciso abrir o app.",
          ligado = prefs.ocultarValores,
          onMudar = onToggleOcultarValores,
          tag = "switch_ocultar_valores_avisos",
        )
        Text(
          text = if (permitidos) {
            "Permissão do Android: concedida"
          } else {
            "Permissão do Android: bloqueada. Os avisos não aparecem, mas a captura e a aba Revisar continuam funcionando."
          },
          style = MaterialTheme.typography.bodySmall,
          color = if (permitidos) {
            MaterialTheme.colorScheme.onSurfaceVariant
          } else {
            MaterialTheme.colorScheme.error
          },
          modifier = Modifier.testTag("avisos_permissao_estado"),
        )
        if (!permitidos) {
          Button(
            onClick = onPermitir,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("permitir_avisos_button"),
          ) {
            Text("Permitir avisos")
          }
          TextButton(
            onClick = onAbrirAjustes,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("abrir_ajustes_avisos_button"),
          ) {
            Text("Abrir ajustes de avisos do Android")
          }
        }
      }
    }
  }
}

@Composable
internal fun LinhaComChave(
  titulo: String,
  descricao: String,
  ligado: Boolean,
  onMudar: (Boolean) -> Unit,
  tag: String,
  habilitado: Boolean = true,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .toggleable(
        value = ligado,
        enabled = habilitado,
        role = Role.Switch,
        onValueChange = onMudar,
      )
      .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = titulo,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = descricao,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(checked = ligado, onCheckedChange = null, enabled = habilitado)
  }
}
