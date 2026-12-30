package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.SaldosOficiais

/** Saldos por conta do retrato do desktop. Só aparece depois da primeira importação. */
@Composable
internal fun SaldosOficiaisCard(
  saldos: SaldosOficiais,
  showSensitive: Boolean,
  onToggleSensitive: () -> Unit,
  onAbrirContas: (() -> Unit)? = null,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("saldos_oficiais_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Saldos",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "Oficial — retrato do desktop",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        SensitiveToggleButton(
          showSensitive = showSensitive,
          onToggleSensitive = onToggleSensitive,
          tag = "toggle_sensitive_saldos_button",
        )
      }

      saldos.contas.forEach { conta ->
        LinhaSaldo(
          rotulo = conta.apelido,
          detalhe = conta.conciliadoAte?.let { UiFormatters.rotuloConciliacao(it) },
          centavos = conta.saldoCentavos,
          showSensitive = showSensitive,
        )
      }
      HorizontalDivider()
      LinhaSaldo(
        rotulo = "Total",
        detalhe = null,
        centavos = saldos.totalCentavos,
        showSensitive = showSensitive,
        destaque = true,
      )
      Text(
        text = UiFormatters.rotuloConciliacao(saldos.conciliadoAte),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("saldos_conciliado_ate"),
      )
      if (onAbrirContas != null) {
        TextButton(
          onClick = onAbrirContas,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("abrir_contas_button"),
        ) {
          Text("Ver contas")
        }
      }
    }
  }
}

@Composable
private fun LinhaSaldo(
  rotulo: String,
  detalhe: String?,
  centavos: Long,
  showSensitive: Boolean,
  destaque: Boolean = false,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = rotulo,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (destaque) FontWeight.SemiBold else null,
      )
      if (detalhe != null) {
        Text(
          text = detalhe,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Text(
      text = if (showSensitive) UiFormatters.formatarSaldo(centavos) else UiFormatters.VALOR_OCULTO,
      style = if (destaque) {
        MaterialTheme.typography.titleMedium
      } else {
        MaterialTheme.typography.titleSmall
      },
      fontWeight = FontWeight.Bold,
    )
  }
}
