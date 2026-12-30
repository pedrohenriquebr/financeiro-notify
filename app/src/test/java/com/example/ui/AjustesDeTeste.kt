package com.example.ui

import androidx.compose.runtime.Composable

/** Ajustes com estados FICTICIOS e ações sem efeito. */
@Composable
internal fun AjustesDeTeste(
  state: AppUiState = AppUiState(),
  estadoState: EstadoUiState = EstadoUiState(),
  secao: SecaoAjustes? = null,
  onAbrirSecao: (SecaoAjustes) -> Unit = {},
) {
  SettingsScreen(
    state = state,
    configState = ConfigUiState(),
    onImportConfig = {},
    onConfirmImportConfig = {},
    onCancelImportConfig = {},
    estadoState = estadoState,
    onImportEstado = {},
    onConfirmImportEstado = {},
    onCancelImportEstado = {},
    onConnectDrive = {},
    onCreateNewFolder = {},
    onTestConnection = {},
    onCopyFolderId = {},
    onOpenFolderInDrive = {},
    onToggleApp = { _, _ -> },
    onAddOrUpdateApp = { _, _ -> },
    onRemoveApp = {},
    onConfirmCleanup = {},
    onOpenBatterySettings = {},
    onRefreshCleanupCount = {},
    onToggleAvisos = {},
    onToggleOcultarValoresAvisos = {},
    onPermitirAvisos = {},
    onAbrirAjustesAvisos = {},
    lembreteState = LembreteUiState(),
    onToggleLembrete = {},
    onHorarioLembrete = {},
    onAlternarDiaLembrete = {},
    onLiberarLembrete = {},
    onCriarCaixas = {},
    onToggleCanal = {},
    onConfirmarQuedaBrusca = {},
    secao = secao,
    onAbrirSecao = onAbrirSecao,
  )
}
