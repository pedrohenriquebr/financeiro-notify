package com.example.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CifraPrefs
import com.example.data.MonitoredApp
import com.example.data.QuedaBruscaPendente
import com.example.domain.DiaSemana
import com.example.listener.InstalledAppInfo
import com.example.listener.InstalledAppsProvider
import java.time.LocalTime

@Composable
fun SettingsScreen(
  state: AppUiState,
  configState: ConfigUiState,
  onImportConfig: () -> Unit,
  onConfirmImportConfig: () -> Unit,
  onCancelImportConfig: () -> Unit,
  estadoState: EstadoUiState,
  onImportEstado: () -> Unit,
  onConfirmImportEstado: () -> Unit,
  onCancelImportEstado: () -> Unit,
  onConnectDrive: () -> Unit,
  onCreateNewFolder: () -> Unit,
  onTestConnection: () -> Unit,
  onCopyFolderId: (String) -> Unit,
  onOpenFolderInDrive: (String) -> Unit,
  onToggleApp: (MonitoredApp, Boolean) -> Unit,
  onAddOrUpdateApp: (pacote: String, banco: String) -> Unit,
  onRemoveApp: (String) -> Unit,
  onConfirmCleanup: () -> Unit,
  onOpenBatterySettings: () -> Unit,
  onRefreshCleanupCount: () -> Unit,
  onToggleAvisos: (Boolean) -> Unit,
  onToggleOcultarValoresAvisos: (Boolean) -> Unit,
  onPermitirAvisos: () -> Unit,
  onAbrirAjustesAvisos: () -> Unit,
  lembreteState: LembreteUiState,
  onToggleLembrete: (Boolean) -> Unit,
  onHorarioLembrete: (LocalTime) -> Unit,
  onAlternarDiaLembrete: (DiaSemana) -> Unit,
  onLiberarLembrete: () -> Unit,
  onCriarCaixas: () -> Unit,
  onToggleCanal: (Boolean) -> Unit,
  onConfirmarQuedaBrusca: (QuedaBruscaPendente) -> Unit,
  modifier: Modifier = Modifier,
  /** null = início de Ajustes, com as sete seções. */
  secao: SecaoAjustes? = null,
  onAbrirSecao: (SecaoAjustes) -> Unit = {},
  cifraPrefs: CifraPrefs = CifraPrefs(),
  extratoState: ExtratoUiState = ExtratoUiState(),
  onImportExtrato: () -> Unit = {},
  onSyncNow: () -> Unit = {},
  /** Cartões com estado próprio, da seção aberta. */
  cartoesExtras: LazyListScope.(SecaoAjustes) -> Unit = {},
) {
  val context = LocalContext.current
  var showManualDialog by remember { mutableStateOf(false) }
  var showInstalledPicker by remember { mutableStateOf(false) }
  var showCleanupDialog by remember { mutableStateOf(false) }
  var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }

  LaunchedEffect(Unit) {
    onRefreshCleanupCount()
  }

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 680.dp)
        .testTag("ajustes_lista"),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (secao == null) {
        item(key = "saude") {
          SaudeCard(state = state, estadoVersao = estadoState.atual?.estadoVersao)
        }
        item(key = "atencao") {
          PrecisaDeAtencaoCard(
            pendencias = PendenciasAjustes.calcular(
              state = state,
              estadoVersaoAtual = estadoState.atual?.estadoVersao,
              cifra = cifraPrefs,
              erroExtrato = extratoState.prefs.erro,
            ),
            onAbrirSecao = onAbrirSecao,
          )
        }
        item(key = "atalhos") {
          AtalhosCard(
            extrato = extratoState,
            configState = configState,
            estadoState = estadoState,
            onImportExtrato = onImportExtrato,
            onImportEstado = onImportEstado,
            onImportConfig = onImportConfig,
          )
        }
        items(items = SecaoAjustes.entries, key = { "secao_${it.name}" }) { linha ->
          LinhaDeSecao(secao = linha, onAbrir = { onAbrirSecao(linha) })
        }
      }

      if (secao == SecaoAjustes.CONTAS) {
        item(key = "sync_summary") {
          SyncSummaryCard(state = state, onSyncNow = onSyncNow)
        }

        item(key = "drive_section") {
          DriveSettingsCard(
            state = state,
            onConnectDrive = onConnectDrive,
            onCreateNewFolder = onCreateNewFolder,
            onTestConnection = onTestConnection,
            onCopyFolderId = onCopyFolderId,
            onOpenFolderInDrive = onOpenFolderInDrive,
          )
        }

        item(key = "decisoes_envio_section") {
          DecisoesEnvioCard(envio = state.decisoesEnvio)
        }

        item(key = "canal_automatico_section") {
          CanalAutomaticoCard(
            canal = state.canal,
            driveConectado = !state.driveFolderId.isNullOrBlank() && !state.driveReconnectRequired,
            ocupado = state.isWorking,
            estadoVersaoAtual = estadoState.atual?.estadoVersao,
            onCriarCaixas = onCriarCaixas,
            onToggle = onToggleCanal,
            onConfirmarQuedaBrusca = onConfirmarQuedaBrusca,
          )
        }
      }

      if (secao == SecaoAjustes.DADOS) {
        item(key = "estado_section") {
          EstadoDesktopCard(state = estadoState, onImport = onImportEstado)
        }

        item(key = "config_section") {
          ConfigDesktopCard(state = configState, onImport = onImportConfig)
        }
      }

      if (secao != null) cartoesExtras(secao)

      if (secao == SecaoAjustes.CAPTURA) {
        item(key = "apps_section") {
          MonitoredAppsCard(
            apps = state.monitoredApps,
            onToggleApp = onToggleApp,
            onRemoveApp = onRemoveApp,
            onOpenManualDialog = { showManualDialog = true },
            onOpenInstalledPicker = {
              installedApps = InstalledAppsProvider.listLaunchableApps(context)
              showInstalledPicker = true
            },
          )
        }

        item(key = "battery_section") {
          BatteryCard(onOpenBatterySettings = onOpenBatterySettings)
        }

        item(key = "discards_section") {
          DiscardCountersCard(counts = state.discardCounts)
        }

        item(key = "cleanup_section") {
          CleanupCard(
            oldSentCount = state.oldSentCountForCleanup,
            onRequestCleanup = {
              onRefreshCleanupCount()
              showCleanupDialog = true
            },
          )
        }
      }

      if (secao == SecaoAjustes.AVISOS) {
        item(key = "avisos_section") {
          AvisosCategorizarCard(
            prefs = state.avisos,
            permitidos = state.avisosPermitidos,
            onToggleAvisos = onToggleAvisos,
            onToggleOcultarValores = onToggleOcultarValoresAvisos,
            onPermitir = onPermitirAvisos,
            onAbrirAjustes = onAbrirAjustesAvisos,
          )
        }

        item(key = "lembrete_almoco_section") {
          LembreteAlmocoCard(
            state = lembreteState,
            onToggle = onToggleLembrete,
            onHorario = onHorarioLembrete,
            onAlternarDia = onAlternarDiaLembrete,
            onLiberarImportacao = onLiberarLembrete,
            onPermitir = onPermitirAvisos,
          )
        }
      }

      if (secao == SecaoAjustes.SOBRE) {
        item(key = "version_section") {
          AppVersionCard()
        }
      }
    }
  }

  configState.resumo?.let { resumo ->
    ConfirmarConfigDialog(
      resumo = resumo,
      onConfirm = onConfirmImportConfig,
      onCancel = onCancelImportConfig,
    )
  }

  estadoState.resumo?.let { resumo ->
    ConfirmarEstadoDialog(
      resumo = resumo,
      onConfirm = onConfirmImportEstado,
      onCancel = onCancelImportEstado,
    )
  }

  if (showManualDialog) {
    AddAppDialog(
      initialPackage = "",
      onDismiss = { showManualDialog = false },
      onSave = { pkg, slug ->
        onAddOrUpdateApp(pkg, slug)
        showManualDialog = false
      },
    )
  }

  if (showInstalledPicker) {
    InstalledAppPickerDialog(
      apps = installedApps,
      onDismiss = { showInstalledPicker = false },
      onSelect = { selected ->
        onAddOrUpdateApp(selected.first, selected.second)
        showInstalledPicker = false
      },
    )
  }

  if (showCleanupDialog) {
    AlertDialog(
      onDismissRequest = { showCleanupDialog = false },
      title = { Text("Confirmar limpeza manual") },
      text = {
        Text(
          "Deseja remover ${state.oldSentCountForCleanup} registro(s) já enviado(s) há mais de 90 dias?\n\nRegistros pendentes e com erro nunca são apagados por esta ação."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onConfirmCleanup()
            showCleanupDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_cleanup_button"),
        ) {
          Text("Remover antigos")
        }
      },
      dismissButton = {
        TextButton(onClick = { showCleanupDialog = false }) {
          Text("Cancelar")
        }
      },
    )
  }
}

@Composable
private fun DriveSettingsCard(
  state: AppUiState,
  onConnectDrive: () -> Unit,
  onCreateNewFolder: () -> Unit,
  onTestConnection: () -> Unit,
  onCopyFolderId: (String) -> Unit,
  onOpenFolderInDrive: (String) -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("drive_settings_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Google Drive",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Escopo exclusivo drive.file. A pasta criada pelo app deve ser compartilhada como leitor com a conta do agente.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      val folderId = state.driveFolderId
      if (!folderId.isNullOrBlank()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Pasta: ${state.driveFolderName ?: "Financeiro Notificações"}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = folderId,
              style = MaterialTheme.typography.bodySmall,
              fontFamily = FontFamily.Monospace,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = { onCopyFolderId(folderId) },
              modifier = Modifier.testTag("copy_folder_id_button"),
            ) {
              Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar ID da pasta")
            }
            IconButton(
              onClick = { onOpenFolderInDrive(folderId) },
              modifier = Modifier.testTag("open_folder_drive_button"),
            ) {
              Icon(Icons.Rounded.OpenInNew, contentDescription = "Abrir pasta no Drive")
            }
          }
        }
      }

      if (!state.driveFolderError.isNullOrBlank()) {
        Text(
          text = state.driveFolderError,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
        OutlinedButton(
          onClick = onCreateNewFolder,
          enabled = !state.isWorking,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("create_new_folder_button"),
        ) {
          Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(8.dp))
          Text("Criar nova pasta no Drive")
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onConnectDrive,
          enabled = !state.isWorking,
          modifier = Modifier
            .weight(1f)
            .testTag("connect_drive_button"),
        ) {
          Text(
            if (state.driveFolderId.isNullOrBlank() || state.driveReconnectRequired) {
              "Conectar Drive"
            } else {
              "Reconectar"
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        OutlinedButton(
          onClick = onTestConnection,
          enabled = !state.isWorking,
          modifier = Modifier
            .weight(1f)
            .testTag("test_drive_connection_button"),
        ) {
          Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Testar", maxLines = 1)
        }
      }
    }
  }
}

@Composable
private fun BatteryCard(onOpenBatterySettings: () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Bateria e execução em segundo plano",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Ajuste a economia de bateria do fabricante para evitar que o sistema interrompa a captura. Forçar parada encerra o serviço.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedButton(
        onClick = onOpenBatterySettings,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("open_battery_settings_button"),
      ) {
        Icon(Icons.Rounded.BatterySaver, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.size(8.dp))
        Text("Abrir ajustes de bateria do app")
      }
    }
  }
}

@Composable
private fun MonitoredAppsCard(
  apps: List<MonitoredApp>,
  onToggleApp: (MonitoredApp, Boolean) -> Unit,
  onRemoveApp: (String) -> Unit,
  onOpenManualDialog: () -> Unit,
  onOpenInstalledPicker: () -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("monitored_apps_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Apps monitorados",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Confirme os pacotes de Inter e Itaú no aparelho e associe o app da Contabilizei Bank ao slug \"contabilizei\".",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      apps.forEach { app ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "${UiFormatters.rotuloBanco(app.banco)} (${app.banco})",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = app.pacote,
              style = MaterialTheme.typography.bodySmall,
              fontFamily = FontFamily.Monospace,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Switch(
            checked = app.ativo,
            onCheckedChange = { onToggleApp(app, it) },
            modifier = Modifier
              .testTag("switch_app_${app.banco}")
              .semantics {
                contentDescription = "Monitorar ${UiFormatters.rotuloBanco(app.banco)}"
              },
          )
          IconButton(
            onClick = { onRemoveApp(app.pacote) },
            modifier = Modifier.testTag("remove_app_${app.banco}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Remover ${app.pacote}",
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onOpenInstalledPicker,
          modifier = Modifier
            .weight(1f)
            .testTag("pick_installed_app_button"),
        ) {
          Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Escolher app", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
          onClick = onOpenManualDialog,
          modifier = Modifier
            .weight(1f)
            .testTag("add_manual_app_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Digitar pacote", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

@Composable
private fun DiscardCountersCard(counts: Map<String, Int>) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("discard_counters_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = "Contadores de descarte",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Apenas quantidades por motivo; nenhum conteúdo descartado é gravado.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      counts.entries.forEach { (codigo, qtd) ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = UiFormatters.rotuloMotivoDescarte(codigo),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = qtd.toString(),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }
}

@Composable
private fun CleanupCard(
  oldSentCount: Int,
  onRequestCleanup: () -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("cleanup_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Limpeza manual (enviados > 90 dias)",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "$oldSentCount registro(s) enviado(s) elegível(is). Pendentes e com erro nunca são removidos.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedButton(
        onClick = onRequestCleanup,
        enabled = oldSentCount > 0,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("request_cleanup_button"),
      ) {
        Text("Limpar enviados antigos")
      }
    }
  }
}

@Composable
private fun AddAppDialog(
  initialPackage: String,
  onDismiss: () -> Unit,
  onSave: (pacote: String, banco: String) -> Unit,
) {
  var packageText by remember { mutableStateOf(initialPackage) }
  var bankSlug by remember { mutableStateOf(MonitoredApp.SLUG_CONTABILIZEI) }
  val presets = listOf(
    MonitoredApp.SLUG_INTER,
    MonitoredApp.SLUG_ITAU,
    MonitoredApp.SLUG_CONTABILIZEI,
  )

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Adicionar app monitorado") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = packageText,
          onValueChange = { packageText = it },
          label = { Text("Nome do pacote") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("manual_package_input"),
        )
        Text(
          text = "Banco (slug)",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          presets.forEach { slug ->
            FilterChip(
              selected = bankSlug == slug,
              onClick = { bankSlug = slug },
              label = { Text(slug) },
              leadingIcon = iconeDeMarcado(bankSlug == slug),
            )
          }
        }
        OutlinedTextField(
          value = bankSlug,
          onValueChange = { bankSlug = it.lowercase() },
          label = { Text("Slug personalizado") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(packageText, bankSlug) },
        enabled = packageText.isNotBlank() && bankSlug.isNotBlank(),
        modifier = Modifier.testTag("save_manual_app_button"),
      ) {
        Text("Salvar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@Composable
private fun InstalledAppPickerDialog(
  apps: List<InstalledAppInfo>,
  onDismiss: () -> Unit,
  onSelect: (Pair<String, String>) -> Unit,
) {
  var selectedSlug by remember { mutableStateOf(MonitoredApp.SLUG_CONTABILIZEI) }
  var filterText by remember { mutableStateOf("") }
  val filtered = remember(apps, filterText) {
    if (filterText.isBlank()) apps
    else apps.filter {
      it.label.contains(filterText, ignoreCase = true) ||
        it.packageName.contains(filterText, ignoreCase = true)
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Escolher app instalado") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(
            MonitoredApp.SLUG_CONTABILIZEI,
            MonitoredApp.SLUG_INTER,
            MonitoredApp.SLUG_ITAU,
          ).forEach { slug ->
            FilterChip(
              selected = selectedSlug == slug,
              onClick = { selectedSlug = slug },
              label = { Text(slug) },
              leadingIcon = iconeDeMarcado(selectedSlug == slug),
            )
          }
        }
        OutlinedTextField(
          value = filterText,
          onValueChange = { filterText = it },
          label = { Text("Filtrar por nome ou pacote") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          items(items = filtered, key = { it.packageName }) { app ->
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelect(app.packageName to selectedSlug) }
                .padding(vertical = 10.dp, horizontal = 6.dp),
            ) {
              Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
              Text(
                app.packageName,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Fechar") }
    },
  )
}
