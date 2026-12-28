package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.listener.NotificationAccessHelper
import com.example.ui.AppViewModel
import com.example.ui.MainScreen
import com.example.ui.MovimentosScreen
import com.example.ui.MovimentosViewModel
import com.example.ui.SettingsScreen
import com.example.ui.UiEvent
import com.example.ui.theme.MyApplicationTheme

private enum class AppTab(val label: String) {
  HOME("Principal"),
  MOVIMENTOS("Movimentos"),
  SETTINGS("Ajustes"),
}

class MainActivity : ComponentActivity() {

  private lateinit var appViewModel: AppViewModel

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.setFlags(
      WindowManager.LayoutParams.FLAG_SECURE,
      WindowManager.LayoutParams.FLAG_SECURE,
    )
    enableEdgeToEdge()

    val app = application as FinanceiroApp
    appViewModel = AppViewModel.Factory(app.container).create(AppViewModel::class.java)

    setContent {
      MyApplicationTheme {
        val vm: AppViewModel = viewModel(
          factory = AppViewModel.Factory(app.container)
        )
        val movimentosVm: MovimentosViewModel = viewModel(
          factory = MovimentosViewModel.Factory(app.container.dao)
        )
        FinanceiroRootScreen(viewModel = vm, movimentosViewModel = movimentosVm)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    if (::appViewModel.isInitialized) {
      appViewModel.updatePermissionState(
        NotificationAccessHelper.isNotificationAccessGranted(this)
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinanceiroRootScreen(
  viewModel: AppViewModel,
  movimentosViewModel: MovimentosViewModel,
) {
  val context = LocalContext.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var currentTab by rememberSaveable { mutableStateOf(AppTab.HOME) }

  val authLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartIntentSenderForResult()
  ) { result ->
    viewModel.onDriveAuthorizationActivityResult(result.data)
  }

  val configState by viewModel.configState.collectAsStateWithLifecycle()
  val configLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) viewModel.prepararImportacaoConfig(uri)
  }

  LaunchedEffect(Unit) {
    viewModel.updatePermissionState(
      NotificationAccessHelper.isNotificationAccessGranted(context)
    )
    viewModel.events.collect { event ->
      when (event) {
        is UiEvent.LaunchDriveAuthorization -> {
          val request = IntentSenderRequest.Builder(event.pendingIntent.intentSender).build()
          authLauncher.launch(request)
        }
        is UiEvent.ToastMessage -> {
          snackbarHostState.showSnackbar(event.message)
        }
      }
    }
  }

  // Atualiza status de permissão sempre que o usuário alterna abas.
  LaunchedEffect(currentTab) {
    viewModel.updatePermissionState(
      NotificationAccessHelper.isNotificationAccessGranted(context)
    )
  }

  if (currentTab != AppTab.HOME) {
    BackHandler { currentTab = AppTab.HOME }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = if (currentTab == AppTab.HOME) {
                stringResource(R.string.app_name)
              } else {
                currentTab.label
              }
            )
          }
        )
      },
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      bottomBar = {
        if (!useRail) {
          NavigationBar {
            NavigationBarItem(
              selected = currentTab == AppTab.HOME,
              onClick = { currentTab = AppTab.HOME },
              icon = { Icon(Icons.Rounded.Home, contentDescription = "Principal") },
              label = { Text(AppTab.HOME.label) },
              modifier = Modifier.testTag("nav_home"),
            )
            NavigationBarItem(
              selected = currentTab == AppTab.MOVIMENTOS,
              onClick = { currentTab = AppTab.MOVIMENTOS },
              icon = { Icon(Icons.Rounded.SwapVert, contentDescription = "Movimentos") },
              label = { Text(AppTab.MOVIMENTOS.label) },
              modifier = Modifier.testTag("nav_movimentos"),
            )
            NavigationBarItem(
              selected = currentTab == AppTab.SETTINGS,
              onClick = { currentTab = AppTab.SETTINGS },
              icon = { Icon(Icons.Rounded.Settings, contentDescription = "Ajustes") },
              label = { Text(AppTab.SETTINGS.label) },
              modifier = Modifier.testTag("nav_settings"),
            )
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding)
      ) {
        if (useRail) {
          NavigationRail {
            NavigationRailItem(
              selected = currentTab == AppTab.HOME,
              onClick = { currentTab = AppTab.HOME },
              icon = { Icon(Icons.Rounded.Home, contentDescription = "Principal") },
              label = { Text(AppTab.HOME.label) },
              modifier = Modifier.testTag("rail_home"),
            )
            NavigationRailItem(
              selected = currentTab == AppTab.MOVIMENTOS,
              onClick = { currentTab = AppTab.MOVIMENTOS },
              icon = { Icon(Icons.Rounded.SwapVert, contentDescription = "Movimentos") },
              label = { Text(AppTab.MOVIMENTOS.label) },
              modifier = Modifier.testTag("rail_movimentos"),
            )
            NavigationRailItem(
              selected = currentTab == AppTab.SETTINGS,
              onClick = { currentTab = AppTab.SETTINGS },
              icon = { Icon(Icons.Rounded.Settings, contentDescription = "Ajustes") },
              label = { Text(AppTab.SETTINGS.label) },
              modifier = Modifier.testTag("rail_settings"),
            )
          }
        }

        when (currentTab) {
          AppTab.HOME -> MainScreen(
            state = state,
            onOpenNotificationSettings = {
              runCatching {
                context.startActivity(NotificationAccessHelper.createNotificationListenerSettingsIntent())
              }.onFailure {
                Toast.makeText(context, "Não foi possível abrir os ajustes de notificações.", Toast.LENGTH_SHORT).show()
              }
            },
            onReconnectService = {
              val ok = NotificationAccessHelper.requestServiceRebind(context)
              val msg = if (ok) {
                "Solicitação de reconexão enviada ao sistema."
              } else {
                "Não foi possível solicitar reconexão."
              }
              Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            },
            onSyncNow = viewModel::syncNow,
            onReconnectDrive = viewModel::connectOrReconnectDrive,
            onToggleSensitive = viewModel::toggleSensitiveVisibility,
          )

          AppTab.MOVIMENTOS -> {
            val movimentosState by movimentosViewModel.uiState.collectAsStateWithLifecycle()
            MovimentosScreen(
              state = movimentosState,
              showSensitive = state.showSensitiveValues,
              onMesAnterior = movimentosViewModel::mesAnterior,
              onProximoMes = movimentosViewModel::proximoMes,
              onToggleSensitive = viewModel::toggleSensitiveVisibility,
            )
          }

          AppTab.SETTINGS -> SettingsScreen(
            state = state,
            configState = configState,
            onImportConfig = {
              runCatching {
                // O Drive pode informar octet-stream para .json; vale a validação do conteúdo.
                configLauncher.launch(arrayOf("application/json", "*/*"))
              }.onFailure {
                Toast.makeText(context, "Nenhum seletor de arquivos disponível.", Toast.LENGTH_SHORT).show()
              }
            },
            onConfirmImportConfig = viewModel::confirmarImportacaoConfig,
            onCancelImportConfig = viewModel::cancelarImportacaoConfig,
            onConnectDrive = viewModel::connectOrReconnectDrive,
            onCreateNewFolder = viewModel::createNewDriveFolder,
            onTestConnection = viewModel::testDriveConnection,
            onCopyFolderId = { folderId ->
              val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              clipboard.setPrimaryClip(ClipData.newPlainText("ID da pasta do Drive", folderId))
              Toast.makeText(context, "ID da pasta copiado.", Toast.LENGTH_SHORT).show()
            },
            onOpenFolderInDrive = { folderId ->
              val uri = Uri.parse("https://drive.google.com/drive/folders/$folderId")
              runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
              }.onFailure {
                Toast.makeText(context, "Nenhum app disponível para abrir o Drive.", Toast.LENGTH_SHORT).show()
              }
            },
            onToggleApp = viewModel::toggleMonitoredApp,
            onAddOrUpdateApp = viewModel::upsertMonitoredApp,
            onRemoveApp = viewModel::removeMonitoredApp,
            onConfirmCleanup = viewModel::executeManualCleanup,
            onOpenBatterySettings = {
              runCatching {
                context.startActivity(NotificationAccessHelper.createAppBatterySettingsIntent(context))
              }.onFailure {
                Toast.makeText(context, "Não foi possível abrir os ajustes do app.", Toast.LENGTH_SHORT).show()
              }
            },
            onRefreshCleanupCount = viewModel::refreshOldSentCount,
          )
        }
      }
    }
  }
}
