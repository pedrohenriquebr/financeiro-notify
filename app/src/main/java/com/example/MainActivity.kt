package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.itau.pdf.PdfTextExtractor
import com.example.domain.Extrato
import com.example.avisos.DestinoAviso
import com.example.listener.NotificationAccessHelper
import com.example.trava.FaseTrava
import com.example.trava.TravaPin
import com.example.ui.AppViewModel
import com.example.ui.CifraCanalCard
import com.example.ui.CifraViewModel
import com.example.ui.ConfirmarExtratoDialog
import com.example.ui.DetalheScreen
import com.example.ui.ExtratoCard
import com.example.ui.ExtratoViewModel
import com.example.ui.LimiteFormScreen
import com.example.ui.LimitesScreen
import com.example.ui.LimitesViewModel
import com.example.ui.MainScreen
import com.example.ui.MovimentosScreen
import com.example.ui.MovimentosViewModel
import com.example.ui.RegrasCard
import com.example.ui.RegrasScreen
import com.example.ui.RegrasViewModel
import com.example.ui.importitau.ImportarItauCard
import com.example.ui.importitau.ImportarItauViewModel
import com.example.ui.importitau.PreviaItauDialog
import com.example.ui.RevisarScreen
import com.example.ui.RevisarViewModel
import com.example.ui.SettingsScreen
import com.example.ui.TravaPinCard
import com.example.ui.TravaPinScreen
import com.example.ui.UiEvent
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Abas da navegação; Ajustes fica na engrenagem do topo.
 * [tag] completa os testTags nav_* (barra inferior) e rail_* (trilho lateral).
 */
private enum class AppTab(val label: String, val icone: ImageVector, val tag: String) {
  HOME("Principal", Icons.Rounded.Home, "home"),
  MOVIMENTOS("Movimentos", Icons.Rounded.SwapVert, "movimentos"),
  REVISAR("Revisar", Icons.Rounded.TaskAlt, "revisar"),
  LIMITES("Limites", Icons.Rounded.Speed, "limites"),
}

class MainActivity : ComponentActivity() {

  private lateinit var appViewModel: AppViewModel

  /** Tela pedida pelo toque em um aviso, até ser aberta. */
  private val destinoAviso = MutableStateFlow<DestinoAviso?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    // Ao recriar a tela (rotação), o intent é o mesmo e já foi atendido.
    if (savedInstanceState == null) destinoAviso.value = DestinoAviso.de(intent)

    val app = application as FinanceiroApp
    appViewModel = AppViewModel.Factory(app.container).create(AppViewModel::class.java)

    setContent {
      MyApplicationTheme {
        val vm: AppViewModel = viewModel(
          factory = AppViewModel.Factory(app.container)
        )
        val movimentosVm: MovimentosViewModel = viewModel(
          factory = MovimentosViewModel.Factory(
            dao = app.container.dao,
            decisoesRepository = app.container.decisoesRepository,
            estadoRepository = app.container.estadoRepository,
            configRepository = app.container.configRepository,
          )
        )
        val revisarVm: RevisarViewModel = viewModel(
          factory = RevisarViewModel.Factory(
            dao = app.container.dao,
            decisoesRepository = app.container.decisoesRepository,
            configRepository = app.container.configRepository,
            estadoRepository = app.container.estadoRepository,
            aoDecidir = { evento ->
              // Um aviso não depende do outro: a falha do primeiro não impede o de limite.
              try {
                app.container.avisosCategorizar.atualizar()
              } finally {
                evento?.let { app.container.avisosLimite.aoDecidir(it) }
              }
            },
          )
        )
        val limitesVm: LimitesViewModel = viewModel(
          factory = LimitesViewModel.Factory(
            dao = app.container.dao,
            decisoesRepository = app.container.decisoesRepository,
            configRepository = app.container.configRepository,
            estadoRepository = app.container.estadoRepository,
            limitesRepository = app.container.limitesRepository,
          )
        )
        val regrasVm: RegrasViewModel = viewModel(
          factory = RegrasViewModel.Factory(
            dao = app.container.dao,
            configRepository = app.container.configRepository,
            estadoRepository = app.container.estadoRepository,
          )
        )
        val extratoVm: ExtratoViewModel = viewModel(
          factory = ExtratoViewModel.Factory(
            envio = app.container.envioExtrato,
            prefs = app.container.preferencesStore,
            contentResolver = app.contentResolver,
          )
        )
        val itauVm: ImportarItauViewModel = viewModel(
          factory = ImportarItauViewModel.Factory(
            extrator = app.container.pdfTextExtractor,
            envio = app.container.envioExtrato,
            prefs = app.container.preferencesStore,
          )
        )
        val cifraVm: CifraViewModel = viewModel(
          factory = CifraViewModel.Factory(
            cifra = app.container.cifraDoCanal,
            prefs = app.container.preferencesStore,
          )
        )
        val destino by destinoAviso.collectAsStateWithLifecycle()
        FinanceiroRootScreen(
          viewModel = vm,
          movimentosViewModel = movimentosVm,
          revisarViewModel = revisarVm,
          limitesViewModel = limitesVm,
          extratoViewModel = extratoVm,
          itauViewModel = itauVm,
          regrasViewModel = regrasVm,
          cifraViewModel = cifraVm,
          destinoAviso = destino,
          onDestinoAberto = { destinoAviso.value = null },
          trava = app.container.trava,
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    DestinoAviso.de(intent)?.let { destinoAviso.value = it }
  }

  override fun onStop() {
    super.onStop()
    (application as FinanceiroApp).container.trava.aoPararTela(isChangingConfigurations)
  }

  override fun onStart() {
    super.onStart()
    (application as FinanceiroApp).container.trava.aoIniciarTela()
    // Com a chave desligada, nem o trabalho é agendado.
    lifecycleScope.launch {
      runCatching {
        val container = (application as FinanceiroApp).container
        if (container.preferencesStore.getCanal().ativo) container.syncScheduler.agendarCanal()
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
    // Só os adiados pelo silêncio que o WorkManager ainda não entregou; não avalia limites.
    lifecycleScope.launch {
      runCatching { (application as FinanceiroApp).container.avisosLimite.entregarAdiados() }
    }
    lifecycleScope.launch {
      runCatching { (application as FinanceiroApp).container.avisoAlmoco.garantirAgendamento() }
    }
  }
}

@Composable
private fun IconeDaAba(aba: AppTab, pendencias: Int) {
  BadgedBox(
    badge = {
      if (aba == AppTab.REVISAR && pendencias > 0) {
        Badge(
          modifier = Modifier.semantics { contentDescription = "$pendencias para revisar" },
        ) {
          Text(if (pendencias > 99) "99+" else pendencias.toString())
        }
      }
    },
  ) {
    Icon(aba.icone, contentDescription = aba.label)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinanceiroRootScreen(
  viewModel: AppViewModel,
  movimentosViewModel: MovimentosViewModel,
  revisarViewModel: RevisarViewModel,
  limitesViewModel: LimitesViewModel,
  extratoViewModel: ExtratoViewModel,
  itauViewModel: ImportarItauViewModel,
  regrasViewModel: RegrasViewModel,
  cifraViewModel: CifraViewModel,
  destinoAviso: DestinoAviso?,
  onDestinoAberto: () -> Unit,
  trava: TravaPin,
) {
  // Launchers, navegação e eventos ficam acima da trava; só a interface sai de composição.
  val estadoTrava by trava.estado.collectAsState()
  val desbloqueado = estadoTrava.fase == FaseTrava.LIVRE
  val telaProtegida = rememberSaveableStateHolder()
  val context = LocalContext.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val revisarState by revisarViewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var currentTab by rememberSaveable { mutableStateOf(AppTab.HOME) }
  // Detalhe e Ajustes são telas secundárias: abrem por cima da aba e fecham com Voltar ou ao
  // trocar de aba.
  var detalheId by rememberSaveable { mutableStateOf<String?>(null) }
  var ajustesAberto by rememberSaveable { mutableStateOf(false) }
  // Regras abre de dentro de Ajustes; Voltar retorna a ele.
  var regrasAberto by rememberSaveable { mutableStateOf(false) }
  val abrirAba: (AppTab) -> Unit = { aba ->
    detalheId = null
    ajustesAberto = false
    regrasAberto = false
    currentTab = aba
  }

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

  val lembreteState by viewModel.lembreteState.collectAsStateWithLifecycle()
  val estadoState by viewModel.estadoState.collectAsStateWithLifecycle()
  val saldos by viewModel.saldosState.collectAsStateWithLifecycle()
  val estadoLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) viewModel.prepararImportacaoEstado(uri)
  }

  val extratoState by extratoViewModel.uiState.collectAsStateWithLifecycle()
  val cifraState by cifraViewModel.uiState.collectAsStateWithLifecycle()
  val extratoLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) extratoViewModel.preparar(uri)
  }
  val itauState by itauViewModel.uiState.collectAsStateWithLifecycle()
  val itauLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      val resolver = context.applicationContext.contentResolver
      // Só leitura, sem permissão persistente nem cópia em disco.
      itauViewModel.preparar {
        checkNotNull(resolver.openInputStream(uri)).use {
          Extrato.lerComLimite(it, PdfTextExtractor.LIMITE_BYTES)
        }
      }
    }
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

  // Atualiza status de permissão sempre que o usuário alterna abas ou abre Ajustes.
  LaunchedEffect(currentTab, ajustesAberto) {
    viewModel.updatePermissionState(
      NotificationAccessHelper.isNotificationAccessGranted(context)
    )
  }

  LaunchedEffect(detalheId) { revisarViewModel.abrirDetalhe(detalheId) }

  // Voltar do Detalhe aberto por um aviso leva a Revisar.
  LaunchedEffect(destinoAviso) {
    if (destinoAviso != null) {
      abrirAba(if (destinoAviso.limites) AppTab.LIMITES else AppTab.REVISAR)
      detalheId = destinoAviso.registroId
      onDestinoAberto()
    }
  }

  LifecycleResumeEffect(viewModel) {
    viewModel.atualizarPermissaoAvisos()
    onPauseOrDispose {}
  }

  val permissaoAvisosLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) {
    viewModel.atualizarPermissaoAvisos()
  }
  val abrirAjustesAvisos: () -> Unit = {
    runCatching {
      context.startActivity(NotificationAccessHelper.createAppNotificationSettingsIntent(context))
    }.onFailure {
      Toast.makeText(context, "Não foi possível abrir os ajustes de avisos.", Toast.LENGTH_SHORT).show()
    }
  }
  // Se o usuário já negou de vez, o Android não mostra o pedido; resta o botão dos ajustes.
  val permitirAvisos: () -> Unit = {
    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      permissaoAvisosLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      abrirAjustesAvisos()
    }
  }

  // Uma decisão nova substitui o aviso da anterior; as antigas se desfazem pelo Detalhe.
  LaunchedEffect(Unit) {
    revisarViewModel.avisos.collectLatest { aviso ->
      val registro = aviso.desfazer
      val resultado = snackbarHostState.showSnackbar(
        message = aviso.mensagem,
        actionLabel = if (registro != null) "Desfazer" else null,
        duration = if (registro != null) SnackbarDuration.Long else SnackbarDuration.Short,
      )
      if (registro != null && resultado == SnackbarResult.ActionPerformed) {
        revisarViewModel.desfazer(registro)
      }
    }
  }

  LaunchedEffect(Unit) {
    limitesViewModel.mensagens.collect { snackbarHostState.showSnackbar(it) }
  }

  // Trocar de aba ou abrir Ajustes não perde o limite em edição; só Voltar, Cancelar ou salvar.
  val edicaoLimite = limitesViewModel.edicao
  if (!desbloqueado) {
    // Voltar na tela de bloqueio sai do app sem mexer na navegação escondida.
  } else if (detalheId != null) {
    BackHandler { detalheId = null }
  } else if (regrasAberto) {
    BackHandler { regrasAberto = false }
  } else if (ajustesAberto) {
    BackHandler { ajustesAberto = false }
  } else if (currentTab == AppTab.LIMITES && edicaoLimite != null) {
    BackHandler { limitesViewModel.fechar() }
  } else if (currentTab != AppTab.HOME) {
    BackHandler { currentTab = AppTab.HOME }
  }

  if (!desbloqueado) {
    TravaPinScreen(fase = estadoTrava.fase, trava = trava)
    return
  }

  telaProtegida.SaveableStateProvider("app") {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useRail = maxWidth >= 600.dp

      Scaffold(
        topBar = {
          TopAppBar(
            title = {
              Text(
                text = when {
                  detalheId != null -> "Detalhe"
                  regrasAberto -> "Regras"
                  ajustesAberto -> "Ajustes"
                  currentTab == AppTab.HOME -> stringResource(R.string.app_name)
                  else -> currentTab.label
                }
              )
            },
            navigationIcon = {
              if (detalheId != null) {
                IconButton(
                  onClick = { detalheId = null },
                  modifier = Modifier.testTag("fechar_detalhe_button"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar")
                }
              } else if (regrasAberto) {
                IconButton(
                  onClick = { regrasAberto = false },
                  modifier = Modifier.testTag("fechar_regras_button"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar")
                }
              } else if (ajustesAberto) {
                IconButton(
                  onClick = { ajustesAberto = false },
                  modifier = Modifier.testTag("fechar_ajustes_button"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar")
                }
              }
            },
            actions = {
              if (detalheId == null && !ajustesAberto) {
                IconButton(
                  onClick = { ajustesAberto = true },
                  modifier = Modifier.testTag("abrir_ajustes_button"),
                ) {
                  Icon(Icons.Rounded.Settings, contentDescription = "Ajustes")
                }
              }
            },
          )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
          if (!useRail) {
            NavigationBar {
              AppTab.entries.forEach { aba ->
                NavigationBarItem(
                  selected = currentTab == aba,
                  onClick = { abrirAba(aba) },
                  icon = { IconeDaAba(aba, revisarState.total) },
                  label = { Text(aba.label) },
                  modifier = Modifier.testTag("nav_${aba.tag}"),
                )
              }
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
              AppTab.entries.forEach { aba ->
                NavigationRailItem(
                  selected = currentTab == aba,
                  onClick = { abrirAba(aba) },
                  icon = { IconeDaAba(aba, revisarState.total) },
                  label = { Text(aba.label) },
                  modifier = Modifier.testTag("rail_${aba.tag}"),
                )
              }
            }
          }

          if (detalheId != null) {
            val detalheState by revisarViewModel.detalheState.collectAsStateWithLifecycle()
            DetalheScreen(
              state = detalheState,
              showSensitive = state.showSensitiveValues,
              onToggleSensitive = viewModel::toggleSensitiveVisibility,
              onConfirmar = revisarViewModel::confirmar,
              onIgnorar = revisarViewModel::ignorar,
              onDesfazer = revisarViewModel::desfazer,
            )
          } else if (regrasAberto) {
            val regrasState by regrasViewModel.uiState.collectAsStateWithLifecycle()
            RegrasScreen(state = regrasState)
          } else when (currentTab.takeUnless { ajustesAberto }) {
            AppTab.HOME -> {
              val limitesState by limitesViewModel.uiState.collectAsStateWithLifecycle()
              MainScreen(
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
                saldos = saldos,
                limites = limitesState,
                onAbrirLimites = { abrirAba(AppTab.LIMITES) },
              )
            }

            AppTab.MOVIMENTOS -> {
              val movimentosState by movimentosViewModel.uiState.collectAsStateWithLifecycle()
              val oficiaisState by movimentosViewModel.oficiaisState.collectAsStateWithLifecycle()
              val fonte by movimentosViewModel.fonte.collectAsStateWithLifecycle()
              MovimentosScreen(
                state = movimentosState,
                fonte = fonte,
                oficiais = oficiaisState,
                showSensitive = state.showSensitiveValues,
                onEscolherFonte = movimentosViewModel::escolherFonte,
                onMesAnterior = movimentosViewModel::mesAnterior,
                onProximoMes = movimentosViewModel::proximoMes,
                onToggleSensitive = viewModel::toggleSensitiveVisibility,
                onAbrirDetalhe = { detalheId = it },
              )
            }

            AppTab.REVISAR -> RevisarScreen(
              state = revisarState,
              showSensitive = state.showSensitiveValues,
              onToggleSensitive = viewModel::toggleSensitiveVisibility,
              onConfirmar = revisarViewModel::confirmar,
              onIgnorar = revisarViewModel::ignorar,
              onDecidirDepois = revisarViewModel::decidirDepois,
              onAbrirDetalhe = { detalheId = it },
            )

            AppTab.LIMITES -> {
              val limitesState by limitesViewModel.uiState.collectAsStateWithLifecycle()
              if (edicaoLimite != null) {
                LimiteFormScreen(
                  edicao = edicaoLimite,
                  configImportada = limitesState.configImportada,
                  categorias = limitesState.categorias,
                  showSensitive = state.showSensitiveValues,
                  onToggleSensitive = viewModel::toggleSensitiveVisibility,
                  onAlterar = limitesViewModel::alterar,
                  onSalvar = limitesViewModel::salvar,
                  onExcluir = limitesViewModel::excluir,
                  onCancelar = limitesViewModel::fechar,
                )
              } else {
                LimitesScreen(
                  state = limitesState,
                  showSensitive = state.showSensitiveValues,
                  onToggleSensitive = viewModel::toggleSensitiveVisibility,
                  onCriar = limitesViewModel::criar,
                  onEditar = limitesViewModel::editar,
                  onConfigurarMeta = limitesViewModel::configurarMeta,
                  onCriarDoOrcamento = limitesViewModel::criarDoOrcamento,
                )
              }
            }

            // Ajustes aberto por cima da aba.
            null -> SettingsScreen(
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
              estadoState = estadoState,
              onImportEstado = {
                runCatching {
                  estadoLauncher.launch(arrayOf("application/json", "*/*"))
                }.onFailure {
                  Toast.makeText(context, "Nenhum seletor de arquivos disponível.", Toast.LENGTH_SHORT).show()
                }
              },
              onConfirmImportEstado = viewModel::confirmarImportacaoEstado,
              onCancelImportEstado = viewModel::cancelarImportacaoEstado,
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
              onToggleAvisos = { ligado ->
                viewModel.setAvisosLigado(ligado)
                if (ligado && !state.avisosPermitidos) permitirAvisos()
              },
              onToggleOcultarValoresAvisos = viewModel::setAvisosOcultarValores,
              onPermitirAvisos = permitirAvisos,
              onAbrirAjustesAvisos = abrirAjustesAvisos,
              lembreteState = lembreteState,
              onToggleLembrete = { ligado ->
                viewModel.setLembreteLigado(ligado)
                if (ligado && !lembreteState.permitido) permitirAvisos()
              },
              onHorarioLembrete = viewModel::setLembreteHorario,
              onAlternarDiaLembrete = viewModel::alternarDiaLembrete,
              onLiberarLembrete = viewModel::liberarLembreteParaImportacao,
              onCriarCaixas = viewModel::criarCaixas,
              onToggleCanal = viewModel::setCanalLigado,
              onConfirmarQuedaBrusca = viewModel::confirmarQuedaBrusca,
              cartoesExtras = {
                item(key = "cifra_canal_section") {
                  CifraCanalCard(
                    state = cifraState,
                    onPublicar = { cifraViewModel.gerarEPublicar() },
                    onTrocarPar = { cifraViewModel.gerarEPublicar(trocar = true) },
                    onToggle = cifraViewModel::setLigada,
                    onConfirmar = cifraViewModel::confirmarDesktop,
                    onRecusar = cifraViewModel::recusarDesktop,
                  )
                }
                item(key = "trava_pin_section") {
                  TravaPinCard(estado = estadoTrava, trava = trava)
                }
                item(key = "regras_section") {
                  RegrasCard(onAbrir = { regrasAberto = true })
                }
                item(key = "extrato_section") {
                  ExtratoCard(
                    state = extratoState,
                    onEscolher = {
                      runCatching {
                        // O tipo informado para OFX varia entre apps; vale a validação do conteúdo.
                        extratoLauncher.launch(arrayOf("*/*"))
                      }.onFailure {
                        Toast.makeText(context, "Nenhum seletor de arquivos disponível.", Toast.LENGTH_SHORT).show()
                      }
                    },
                  )
                }
                item(key = "itau_section") {
                  ImportarItauCard(
                    state = itauState,
                    onContaRef = itauViewModel::definirConta,
                    onEscolher = {
                      runCatching { itauLauncher.launch(arrayOf("application/pdf")) }.onFailure {
                        Toast.makeText(context, "Nenhum seletor de arquivos disponível.", Toast.LENGTH_SHORT).show()
                      }
                    },
                    onCancelar = itauViewModel::cancelar,
                  )
                }
              },
            )
          }
        }
      }
    }

    ConfirmarExtratoDialog(
      state = extratoState,
      cifraLigada = cifraState.prefs.ligada,
      onConfirmar = extratoViewModel::confirmar,
      onCancelar = extratoViewModel::cancelar,
    )
    PreviaItauDialog(
      state = itauState,
      onConfirmar = itauViewModel::confirmar,
      onCancelar = itauViewModel::cancelar,
    )
  }
}
