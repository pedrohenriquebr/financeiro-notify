package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.NotificationRecordEntity
import com.example.domain.SaldosOficiais
import com.example.ui.theme.AmberReview
import com.example.ui.theme.AmberReviewContainer

@Composable
fun MainScreen(
  state: AppUiState,
  onOpenNotificationSettings: () -> Unit,
  onReconnectService: () -> Unit,
  onSyncNow: () -> Unit,
  onReconnectDrive: () -> Unit,
  onToggleSensitive: () -> Unit,
  modifier: Modifier = Modifier,
  /** null sem retrato importado: a tela fica sem a seção de saldos. */
  saldos: SaldosOficiais? = null,
  /** O mesmo estado da aba Limites; null deixa a tela sem o card. */
  limites: LimitesUiState? = null,
  onAbrirLimites: () -> Unit = {},
) {
  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 680.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Presente já durante a carga: um item inserido depois no topo da lista ficaria fora da vista.
      if (limites != null) {
        item(key = "limites_inicio") {
          LimitesInicioCard(
            state = limites,
            showSensitive = state.showSensitiveValues,
            onToggleSensitive = onToggleSensitive,
            onAbrirLimites = onAbrirLimites,
          )
        }
      }

      if (saldos != null) {
        item(key = "saldos_oficiais") {
          SaldosOficiaisCard(
            saldos = saldos,
            showSensitive = state.showSensitiveValues,
            onToggleSensitive = onToggleSensitive,
          )
        }
      }

      item(key = "service_status") {
        ServiceStatusCard(
          state = state,
          onOpenNotificationSettings = onOpenNotificationSettings,
          onReconnectService = onReconnectService,
        )
      }

      if (state.driveReconnectRequired) {
        item(key = "drive_reconnect_banner") {
          ReconnectDriveBanner(onReconnectDrive = onReconnectDrive)
        }
      }

      item(key = "sync_summary") {
        SyncSummaryCard(
          state = state,
          onSyncNow = onSyncNow,
        )
      }

      item(key = "captures_header") {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Últimas 50 capturas",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = if (state.showSensitiveValues) {
                "Valores e textos visíveis"
              } else {
                "Valores e textos ocultos por padrão"
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          SensitiveToggleButton(
            showSensitive = state.showSensitiveValues,
            onToggleSensitive = onToggleSensitive,
          )
        }
      }

      if (state.recentRecords.isEmpty()) {
        item(key = "empty_captures") {
          Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "Nenhuma captura registrada ainda",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
              )
              Text(
                text = "A ausência de capturas não prova falha. O app registra apenas notificações elegíveis dos bancos monitorados.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        items(items = state.recentRecords, key = { it.id }) { record ->
          CaptureItemCard(
            record = record,
            showSensitive = state.showSensitiveValues,
          )
        }
      }
    }
  }
}

@Composable
internal fun SensitiveToggleButton(
  showSensitive: Boolean,
  onToggleSensitive: () -> Unit,
  tag: String = "toggle_sensitive_button",
) {
  TextButton(
    onClick = onToggleSensitive,
    modifier = Modifier.testTag(tag),
  ) {
    Icon(
      imageVector = if (showSensitive) {
        Icons.Rounded.VisibilityOff
      } else {
        Icons.Rounded.Visibility
      },
      contentDescription = if (showSensitive) {
        "Ocultar valores e textos"
      } else {
        "Mostrar valores e textos"
      },
      modifier = Modifier.size(18.dp),
    )
    Spacer(modifier = Modifier.size(6.dp))
    Text(if (showSensitive) "Ocultar" else "Mostrar")
  }
}

@Composable
private fun ServiceStatusCard(
  state: AppUiState,
  onOpenNotificationSettings: () -> Unit,
  onReconnectService: () -> Unit,
) {
  val (title, subtitle, icon, tint, containerColor) = when (state.serviceStatus) {
    ServiceStatusKind.PERMISSION_MISSING -> StatusVisual(
      title = "Permissão ausente",
      subtitle = "Conceda acesso às notificações para capturar alertas dos bancos monitorados.",
      icon = Icons.Rounded.NotificationsOff,
      tint = MaterialTheme.colorScheme.error,
      containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
    )
    ServiceStatusKind.PERMISSION_GRANTED_DISCONNECTED -> StatusVisual(
      title = "Permissão concedida, serviço desconectado",
      subtitle = "O sistema desconectou o listener. Toque em Reconectar serviço se persistir.",
      icon = Icons.Rounded.CloudOff,
      tint = AmberReview,
      containerColor = AmberReviewContainer,
    )
    ServiceStatusKind.CONNECTED -> StatusVisual(
      title = "Serviço conectado",
      subtitle = "Monitorando notificações dos bancos ativos em segundo plano.",
      icon = Icons.Rounded.CheckCircle,
      tint = MaterialTheme.colorScheme.primary,
      containerColor = MaterialTheme.colorScheme.primaryContainer,
    )
  }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("service_status_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(
        color = containerColor,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = title,
            tint = tint,
            modifier = Modifier.size(28.dp),
          )
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        InfoRow("Última conexão", UiFormatters.formatarDataHora(state.lastConnectedAtMs))
        InfoRow("Última captura", UiFormatters.formatarDataHora(state.lastCaptureAtMs))
        Text(
          text = "Ausência de captura não prova falha: o banco pode não ter enviado notificação ou o Android 15+ pode ocultar conteúdo sensível.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onOpenNotificationSettings,
          modifier = Modifier
            .weight(1f)
            .testTag("open_notification_settings_button"),
        ) {
          Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Permissão", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
          onClick = onReconnectService,
          modifier = Modifier
            .weight(1f)
            .testTag("reconnect_service_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Reconectar serviço", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

private data class StatusVisual(
  val title: String,
  val subtitle: String,
  val icon: androidx.compose.ui.graphics.vector.ImageVector,
  val tint: androidx.compose.ui.graphics.Color,
  val containerColor: androidx.compose.ui.graphics.Color,
)

@Composable
private fun ReconnectDriveBanner(onReconnectDrive: () -> Unit) {
  Card(
    colors = CardDefaults.cardColors(containerColor = AmberReviewContainer),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("drive_reconnect_banner"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.WarningAmber,
        contentDescription = "Reconexão necessária",
        tint = AmberReview,
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Reconexão necessária",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = AmberReview,
        )
        Text(
          text = "A fila local foi preservada. Reconecte o Google Drive para retomar o envio.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Button(
        onClick = onReconnectDrive,
        colors = ButtonDefaults.buttonColors(containerColor = AmberReview),
        modifier = Modifier.testTag("banner_reconnect_drive_button"),
      ) {
        Text("Reconectar")
      }
    }
  }
}

@Composable
private fun SyncSummaryCard(
  state: AppUiState,
  onSyncNow: () -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("sync_summary_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MetricPill(label = "Pendentes", count = state.pendingCount, modifier = Modifier.weight(1f))
        MetricPill(label = "Enviados", count = state.sentCount, modifier = Modifier.weight(1f))
        MetricPill(
          label = "Erros",
          count = state.errorCount,
          isError = state.errorCount > 0,
          modifier = Modifier.weight(1f),
        )
      }

      InfoRow("Última sincronização", UiFormatters.formatarDataHora(state.lastSyncSuccessAtMs))

      if (!state.lastSyncError.isNullOrBlank()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(
              color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
              shape = RoundedCornerShape(8.dp),
            )
            .padding(10.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = "Último erro",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = state.lastSyncError,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      Button(
        onClick = onSyncNow,
        enabled = !state.isWorking,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("sync_now_button"),
      ) {
        Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.size(8.dp))
        Text("Sincronizar agora")
      }
    }
  }
}

@Composable
private fun MetricPill(
  label: String,
  count: Int,
  modifier: Modifier = Modifier,
  isError: Boolean = false,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(10.dp),
    color = if (isError) {
      MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant
    },
  ) {
    Column(
      modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = count.toString(),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
internal fun InfoRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall,
      fontWeight = FontWeight.Medium,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
internal fun CaptureItemCard(
  record: NotificationRecordEntity,
  showSensitive: Boolean,
  nota: String? = null,
  classificacao: String? = null,
  onClick: (() -> Unit)? = null,
) {
  val toque = if (onClick != null) {
    Modifier
      .clip(CardDefaults.shape)
      .clickable(onClickLabel = "Abrir detalhe", onClick = onClick)
  } else {
    Modifier
  }
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("capture_item_card")
      .then(toque),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${UiFormatters.rotuloBanco(record.banco)} • ${UiFormatters.rotuloTipo(record.tipo)}",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = if (showSensitive) {
            UiFormatters.formatarCentavos(record.valorCentavos, record.moeda, record.sinal)
          } else {
            UiFormatters.VALOR_OCULTO
          },
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
          Text(
            text = UiFormatters.rotuloSituacao(record.situacao),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
        if (record.revisar) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = AmberReviewContainer,
          ) {
            Text(
              text = "Revisar",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = AmberReview,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(
          text = UiFormatters.formatarDataHora(record.quandoMs),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Text(
        text = if (showSensitive) {
          record.texto.ifBlank { record.titulo }
        } else {
          "Conteúdo oculto — toque em Mostrar para visualizar"
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (classificacao != null) {
        Text(
          text = classificacao,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )
      }
      if (nota != null) {
        Text(
          text = nota,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Spacer(modifier = Modifier.height(1.dp))
    }
  }
}
