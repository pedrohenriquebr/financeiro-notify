package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.Extrato
import com.example.parser.MotivoDescarte
import com.example.sync.FilaPainel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.financeiroDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "financeiro_prefs"
)

data class AppPrefsSnapshot(
  val monitoredApps: List<MonitoredApp>,
  val discardCounts: Map<String, Int>,
  val listenerConnected: Boolean,
  val lastConnectedAtMs: Long?,
  val lastDisconnectedAtMs: Long?,
  val lastCaptureAtMs: Long?,
  val driveFolderId: String?,
  val driveFolderName: String?,
  val driveFolderError: String?,
  val driveReconnectRequired: Boolean,
  val lastSyncSuccessAtMs: Long?,
  val lastSyncError: String?,
  val ultimoEnvioEventosMs: Long?,
  val ultimoErroEventos: String?,
  val avisos: AvisosPrefs,
  val canal: CanalAutomaticoPrefs,
)

/** Arquivo de eventos em envio, persistido para que a retomada repita o mesmo conteúdo. */
@Serializable
data class ReservaEnvioEventos(
  val eventoIds: List<String>,
  /** ID reservado no Drive; null quando é preciso reservar outro. */
  val driveFileId: String?,
)

/** Preferências do aviso de categorizar. */
data class AvisosPrefs(
  val ligado: Boolean = true,
  /** Nem com o celular desbloqueado o aviso mostra valor ou nome. */
  val ocultarValores: Boolean = false,
)

/**
 * Armazena preferências locais, apps monitorados, contadores de descarte e estado da pasta.
 * Nunca persiste access token do Google nem conteúdo de notificações descartadas.
 */
class AppPreferencesStore(private val dataStore: DataStore<Preferences>) {

  constructor(context: Context) : this(context.applicationContext.financeiroDataStore)

  private val json = Json { ignoreUnknownKeys = true }

  val snapshotFlow: Flow<AppPrefsSnapshot> = dataStore.data.map { prefs ->
    AppPrefsSnapshot(
      monitoredApps = decodeApps(prefs[KEY_MONITORED_APPS]),
      discardCounts = mapOf(
        MotivoDescarte.AUTENTICACAO.codigo to (prefs[KEY_DISCARD_AUTH] ?: 0),
        MotivoDescarte.PROMOCIONAL.codigo to (prefs[KEY_DISCARD_PROMO] ?: 0),
        MotivoDescarte.CODIGO_ISOLADO.codigo to (prefs[KEY_DISCARD_CODIGO] ?: 0),
        MotivoDescarte.SEM_VALOR_NEM_TERMO.codigo to (prefs[KEY_DISCARD_SEM_VALOR] ?: 0),
      ),
      listenerConnected = prefs[KEY_LISTENER_CONNECTED] ?: false,
      lastConnectedAtMs = prefs[KEY_LAST_CONNECTED_AT],
      lastDisconnectedAtMs = prefs[KEY_LAST_DISCONNECTED_AT],
      lastCaptureAtMs = prefs[KEY_LAST_CAPTURE_AT],
      driveFolderId = prefs[KEY_DRIVE_FOLDER_ID],
      driveFolderName = prefs[KEY_DRIVE_FOLDER_NAME],
      driveFolderError = prefs[KEY_DRIVE_FOLDER_ERROR],
      driveReconnectRequired = prefs[KEY_DRIVE_RECONNECT_REQUIRED] ?: false,
      lastSyncSuccessAtMs = prefs[KEY_LAST_SYNC_SUCCESS_AT],
      lastSyncError = prefs[KEY_LAST_SYNC_ERROR],
      ultimoEnvioEventosMs = prefs[KEY_EVENTOS_ULTIMO_ENVIO],
      ultimoErroEventos = prefs[KEY_EVENTOS_ULTIMO_ERRO],
      avisos = lerAvisos(prefs),
      canal = lerCanal(prefs),
    )
  }

  suspend fun getCanal(): CanalAutomaticoPrefs = lerCanal(dataStore.data.first())

  /** Lê, altera e grava de forma atômica; devolve o que ficou gravado. */
  suspend fun editarCanal(
    alterar: (CanalAutomaticoPrefs) -> CanalAutomaticoPrefs,
  ): CanalAutomaticoPrefs = lerCanal(
    dataStore.edit { prefs ->
      prefs[KEY_CANAL_AUTOMATICO] = json.encodeToString(alterar(lerCanal(prefs)))
    }
  )

  val cifraFlow: Flow<CifraPrefs> = dataStore.data.map { prefs -> lerCifra(prefs) }

  suspend fun getCifra(): CifraPrefs = cifraFlow.first()

  /** Lê, altera e grava de forma atômica; devolve o que ficou gravado. */
  suspend fun editarCifra(alterar: (CifraPrefs) -> CifraPrefs): CifraPrefs = lerCifra(
    dataStore.edit { prefs ->
      val nova = alterar(lerCifra(prefs))
      prefs[KEY_CIFRA] = json.encodeToString(nova)
      prefs[KEY_CIFRA_LIGADA] = nova.ligada
    }
  )

  val extratoFlow: Flow<ExtratoPrefs> = dataStore.data.map { lerExtrato(it, KEY_EXTRATO) }

  /** Estado do JSON do importador de PDF, separado para não apagar o do OFX/CSV. */
  val extratoItauFlow: Flow<ExtratoPrefs> = dataStore.data.map { lerExtrato(it, KEY_EXTRATO_ITAU) }

  suspend fun getExtrato(tipo: String = Extrato.TIPO): ExtratoPrefs =
    lerExtrato(dataStore.data.first(), chaveExtrato(tipo))

  suspend fun editarExtrato(tipo: String = Extrato.TIPO, alterar: (ExtratoPrefs) -> ExtratoPrefs) {
    val chave = chaveExtrato(tipo)
    dataStore.edit { prefs ->
      prefs[chave] = json.encodeToString(alterar(lerExtrato(prefs, chave)))
    }
  }

  private fun chaveExtrato(tipo: String) =
    if (tipo == Extrato.TIPO_ITAU_CC) KEY_EXTRATO_ITAU else KEY_EXTRATO

  suspend fun getAvisosPrefs(): AvisosPrefs = lerAvisos(dataStore.data.first())

  suspend fun setAvisosLigado(ligado: Boolean) {
    dataStore.edit { prefs -> prefs[KEY_AVISOS_LIGADO] = ligado }
  }

  suspend fun setAvisosOcultarValores(ocultar: Boolean) {
    dataStore.edit { prefs -> prefs[KEY_AVISOS_OCULTAR_VALORES] = ocultar }
  }

  /** false até a primeira avaliação de limites por estado (1.11.2) ser mostrada. */
  suspend fun alertasLimiteIniciados(): Boolean =
    dataStore.data.first()[KEY_ALERTAS_LIMITE_INICIADOS] ?: false

  suspend fun marcarAlertasLimiteIniciados() {
    dataStore.edit { prefs -> prefs[KEY_ALERTAS_LIMITE_INICIADOS] = true }
  }

  /** Último painel válido, como veio do desktop; ver [PainelRepository]. */
  val painelFlow: Flow<String?> = dataStore.data.map { it[KEY_PAINEL] }

  suspend fun setPainel(bloco: String?) {
    dataStore.edit { prefs ->
      if (bloco != null) prefs[KEY_PAINEL] = bloco else prefs.remove(KEY_PAINEL)
    }
  }

  suspend fun getFilaPainel(): FilaPainel = lerFilaPainel(dataStore.data.first())

  /** Lê, altera e grava de forma atômica; devolve o que ficou gravado. */
  suspend fun editarFilaPainel(alterar: (FilaPainel) -> FilaPainel): FilaPainel = lerFilaPainel(
    dataStore.edit { prefs ->
      prefs[KEY_PAINEL_FILA] = json.encodeToString(alterar(lerFilaPainel(prefs)))
    }
  )

  private fun lerFilaPainel(prefs: Preferences): FilaPainel = prefs[KEY_PAINEL_FILA]
    ?.let { runCatching { json.decodeFromString<FilaPainel>(it) }.getOrNull() }
    ?: FilaPainel()

  val monitoredAppsFlow: Flow<List<MonitoredApp>> =
    dataStore.data.map { prefs -> decodeApps(prefs[KEY_MONITORED_APPS]) }

  suspend fun getMonitoredApps(): List<MonitoredApp> = monitoredAppsFlow.first()

  suspend fun saveMonitoredApps(apps: List<MonitoredApp>) {
    dataStore.edit { prefs ->
      prefs[KEY_MONITORED_APPS] = json.encodeToString(apps)
    }
  }

  suspend fun upsertMonitoredApp(app: MonitoredApp) {
    dataStore.edit { prefs ->
      val current = decodeApps(prefs[KEY_MONITORED_APPS]).toMutableList()
      val index = current.indexOfFirst { it.pacote == app.pacote }
      if (index >= 0) {
        current[index] = app
      } else {
        current.add(app)
      }
      prefs[KEY_MONITORED_APPS] = json.encodeToString(current)
    }
  }

  suspend fun removeMonitoredApp(pacote: String) {
    dataStore.edit { prefs ->
      val updated = decodeApps(prefs[KEY_MONITORED_APPS]).filterNot { it.pacote == pacote }
      prefs[KEY_MONITORED_APPS] = json.encodeToString(updated)
    }
  }

  suspend fun incrementDiscardCounter(motivo: MotivoDescarte) {
    val key = when (motivo) {
      MotivoDescarte.AUTENTICACAO -> KEY_DISCARD_AUTH
      MotivoDescarte.PROMOCIONAL -> KEY_DISCARD_PROMO
      MotivoDescarte.CODIGO_ISOLADO -> KEY_DISCARD_CODIGO
      MotivoDescarte.SEM_VALOR_NEM_TERMO -> KEY_DISCARD_SEM_VALOR
    }
    dataStore.edit { prefs ->
      prefs[key] = (prefs[key] ?: 0) + 1
    }
  }

  suspend fun setListenerConnected(timestampMs: Long) {
    dataStore.edit { prefs ->
      prefs[KEY_LISTENER_CONNECTED] = true
      prefs[KEY_LAST_CONNECTED_AT] = timestampMs
    }
  }

  suspend fun setListenerDisconnected(timestampMs: Long) {
    dataStore.edit { prefs ->
      prefs[KEY_LISTENER_CONNECTED] = false
      prefs[KEY_LAST_DISCONNECTED_AT] = timestampMs
    }
  }

  suspend fun setLastCaptureAt(timestampMs: Long) {
    dataStore.edit { prefs ->
      prefs[KEY_LAST_CAPTURE_AT] = timestampMs
    }
  }

  suspend fun getDriveFolderId(): String? = dataStore.data.first()[KEY_DRIVE_FOLDER_ID]

  suspend fun setDriveFolder(folderId: String?, folderName: String?) {
    dataStore.edit { prefs ->
      if (folderId != null) {
        prefs[KEY_DRIVE_FOLDER_ID] = folderId
      } else {
        prefs.remove(KEY_DRIVE_FOLDER_ID)
      }
      if (folderName != null) {
        prefs[KEY_DRIVE_FOLDER_NAME] = folderName
      } else {
        prefs.remove(KEY_DRIVE_FOLDER_NAME)
      }
      prefs.remove(KEY_DRIVE_FOLDER_ERROR)
    }
  }

  suspend fun setDriveFolderError(error: String?) {
    dataStore.edit { prefs ->
      if (error != null) {
        prefs[KEY_DRIVE_FOLDER_ERROR] = error
      } else {
        prefs.remove(KEY_DRIVE_FOLDER_ERROR)
      }
    }
  }

  suspend fun setDriveReconnectRequired(required: Boolean) {
    dataStore.edit { prefs ->
      prefs[KEY_DRIVE_RECONNECT_REQUIRED] = required
    }
  }

  suspend fun setSyncSuccess(timestampMs: Long) {
    dataStore.edit { prefs ->
      prefs[KEY_LAST_SYNC_SUCCESS_AT] = timestampMs
      prefs.remove(KEY_LAST_SYNC_ERROR)
      prefs[KEY_DRIVE_RECONNECT_REQUIRED] = false
    }
  }

  suspend fun setSyncError(message: String?) {
    dataStore.edit { prefs ->
      if (message != null) {
        prefs[KEY_LAST_SYNC_ERROR] = message
      } else {
        prefs.remove(KEY_LAST_SYNC_ERROR)
      }
    }
  }

  suspend fun getReservaEventos(): ReservaEnvioEventos? {
    val raw = dataStore.data.first()[KEY_EVENTOS_RESERVA] ?: return null
    return runCatching { json.decodeFromString<ReservaEnvioEventos>(raw) }.getOrNull()
  }

  suspend fun setReservaEventos(reserva: ReservaEnvioEventos?) {
    dataStore.edit { prefs ->
      if (reserva != null) {
        prefs[KEY_EVENTOS_RESERVA] = json.encodeToString(reserva)
      } else {
        prefs.remove(KEY_EVENTOS_RESERVA)
      }
    }
  }

  /** Conclui a reserva atual e limpa o erro dos eventos; não altera o último envio dos lotes. */
  suspend fun setEventosEnviados(timestampMs: Long) {
    dataStore.edit { prefs ->
      prefs[KEY_EVENTOS_ULTIMO_ENVIO] = timestampMs
      prefs.remove(KEY_EVENTOS_ULTIMO_ERRO)
      prefs.remove(KEY_EVENTOS_RESERVA)
      prefs[KEY_DRIVE_RECONNECT_REQUIRED] = false
    }
  }

  suspend fun setEventosErro(message: String) {
    dataStore.edit { prefs -> prefs[KEY_EVENTOS_ULTIMO_ERRO] = message }
  }

  /** UUID aleatório desta instalação, gerado uma única vez; o edit do DataStore é atômico. */
  suspend fun obterOuCriarDispositivoId(): String {
    val prefs = dataStore.edit { prefs ->
      if (prefs[KEY_DISPOSITIVO_ID] == null) {
        prefs[KEY_DISPOSITIVO_ID] = UUID.randomUUID().toString()
      }
    }
    return checkNotNull(prefs[KEY_DISPOSITIVO_ID])
  }

  private fun lerAvisos(prefs: Preferences): AvisosPrefs {
    val padrao = AvisosPrefs()
    return AvisosPrefs(
      ligado = prefs[KEY_AVISOS_LIGADO] ?: padrao.ligado,
      ocultarValores = prefs[KEY_AVISOS_OCULTAR_VALORES] ?: padrao.ocultarValores,
    )
  }

  private fun lerCanal(prefs: Preferences): CanalAutomaticoPrefs {
    val raw = prefs[KEY_CANAL_AUTOMATICO] ?: return CanalAutomaticoPrefs()
    return runCatching { json.decodeFromString<CanalAutomaticoPrefs>(raw) }
      .getOrDefault(CanalAutomaticoPrefs())
  }

  private fun lerCifra(prefs: Preferences): CifraPrefs {
    val salva = prefs[KEY_CIFRA]?.let {
      runCatching { json.decodeFromString<CifraPrefs>(it) }.getOrNull()
    } ?: CifraPrefs()
    return salva.copy(ligada = prefs[KEY_CIFRA_LIGADA] ?: false)
  }

  private fun lerExtrato(prefs: Preferences, chave: Preferences.Key<String>): ExtratoPrefs {
    val raw = prefs[chave] ?: return ExtratoPrefs()
    return runCatching { json.decodeFromString<ExtratoPrefs>(raw) }.getOrDefault(ExtratoPrefs())
  }

  private fun decodeApps(raw: String?): List<MonitoredApp> {
    if (raw.isNullOrBlank()) return MonitoredApp.PADRAO
    return runCatching {
      json.decodeFromString<List<MonitoredApp>>(raw)
    }.getOrDefault(MonitoredApp.PADRAO)
  }

  companion object {
    private val KEY_MONITORED_APPS = stringPreferencesKey("monitored_apps_json")
    private val KEY_DISCARD_AUTH = intPreferencesKey("discard_autenticacao")
    private val KEY_DISCARD_PROMO = intPreferencesKey("discard_promocional")
    private val KEY_DISCARD_CODIGO = intPreferencesKey("discard_codigo_isolado")
    private val KEY_DISCARD_SEM_VALOR = intPreferencesKey("discard_sem_valor_nem_termo")
    private val KEY_LISTENER_CONNECTED = booleanPreferencesKey("listener_connected")
    private val KEY_LAST_CONNECTED_AT = longPreferencesKey("last_connected_at_ms")
    private val KEY_LAST_DISCONNECTED_AT = longPreferencesKey("last_disconnected_at_ms")
    private val KEY_LAST_CAPTURE_AT = longPreferencesKey("last_capture_at_ms")
    private val KEY_DRIVE_FOLDER_ID = stringPreferencesKey("drive_folder_id")
    private val KEY_DRIVE_FOLDER_NAME = stringPreferencesKey("drive_folder_name")
    private val KEY_DRIVE_FOLDER_ERROR = stringPreferencesKey("drive_folder_error")
    private val KEY_DRIVE_RECONNECT_REQUIRED = booleanPreferencesKey("drive_reconnect_required")
    private val KEY_LAST_SYNC_SUCCESS_AT = longPreferencesKey("last_sync_success_at_ms")
    private val KEY_LAST_SYNC_ERROR = stringPreferencesKey("last_sync_error")
    private val KEY_PAINEL = stringPreferencesKey("painel_ultimo")
    private val KEY_PAINEL_FILA = stringPreferencesKey("painel_fila")
    private val KEY_EVENTOS_RESERVA = stringPreferencesKey("eventos_reserva_envio_json")
    private val KEY_EVENTOS_ULTIMO_ENVIO = longPreferencesKey("eventos_ultimo_envio_ms")
    private val KEY_EVENTOS_ULTIMO_ERRO = stringPreferencesKey("eventos_ultimo_erro")
    private val KEY_DISPOSITIVO_ID = stringPreferencesKey("dispositivo_id")
    private val KEY_CANAL_AUTOMATICO = stringPreferencesKey("canal_automatico_json")
    private val KEY_EXTRATO = stringPreferencesKey("extrato_json")
    private val KEY_EXTRATO_ITAU = stringPreferencesKey("extrato_itau_cc_json")
    private val KEY_CIFRA = stringPreferencesKey("cifra_canal_json")
    private val KEY_CIFRA_LIGADA = booleanPreferencesKey("cifra_canal_ligada")
    private val KEY_AVISOS_LIGADO = booleanPreferencesKey("avisos_categorizar_ligado")
    private val KEY_AVISOS_OCULTAR_VALORES = booleanPreferencesKey("avisos_ocultar_valores")
    private val KEY_ALERTAS_LIMITE_INICIADOS = booleanPreferencesKey("alertas_limite_iniciados")
  }
}
