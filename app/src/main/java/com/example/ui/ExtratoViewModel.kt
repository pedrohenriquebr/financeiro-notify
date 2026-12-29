package com.example.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesStore
import com.example.data.ExtratoPrefs
import com.example.domain.Extrato
import com.example.sync.EnvioExtrato
import com.example.sync.ExtratoLido
import com.example.sync.ResultadoEnvioExtrato
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ExtratoUiState(
  val prefs: ExtratoPrefs = ExtratoPrefs(),
  val driveConectado: Boolean = false,
  val pasta: String? = null,
  val lendo: Boolean = false,
  val enviando: Boolean = false,
  /** Arquivo escolhido à espera da confirmação; nada saiu do aparelho ainda. */
  val aguardandoConfirmacao: ExtratoLido? = null,
  val erroLeitura: String? = null,
  val aviso: String? = null,
) {
  val ocupado: Boolean get() = lendo || enviando
}

class ExtratoViewModel(
  private val envio: EnvioExtrato,
  prefs: AppPreferencesStore,
  private val contentResolver: ContentResolver,
) : ViewModel() {

  private val local = MutableStateFlow(ExtratoUiState())

  val uiState = combine(local, prefs.extratoFlow, prefs.snapshotFlow) { tela, extrato, app ->
    tela.copy(
      prefs = extrato,
      driveConectado = !app.driveFolderId.isNullOrBlank() && !app.driveReconnectRequired,
      pasta = app.driveFolderName,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExtratoUiState())

  /** Lê e valida o arquivo escolhido. O arquivo só é aberto para leitura. */
  fun preparar(uri: Uri) {
    if (local.value.ocupado) return
    local.value = ExtratoUiState(lendo = true)
    viewModelScope.launch {
      local.value = try {
        withContext(Dispatchers.IO) { ler(uri) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        ExtratoUiState(erroLeitura = "Não foi possível ler o arquivo.")
      }
    }
  }

  private fun ler(uri: Uri): ExtratoUiState {
    val nome = contentResolver
      .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
      ?.use { if (it.moveToFirst()) it.getString(0) else null }
    val entrada = contentResolver.openInputStream(uri) ?: error("Sem acesso ao arquivo.")
    val bytes = entrada.use { Extrato.lerComLimite(it) }
      ?: return ExtratoUiState(erroLeitura = Extrato.MENSAGEM_GRANDE)
    return when (val validacao = Extrato.validar(bytes, nome)) {
      is Extrato.Validacao.Invalido -> ExtratoUiState(erroLeitura = validacao.mensagem)
      is Extrato.Validacao.Valido ->
        ExtratoUiState(aguardandoConfirmacao = ExtratoLido(bytes, validacao.formato, nome))
    }
  }

  fun cancelar() = local.update { it.copy(aguardandoConfirmacao = null) }

  fun confirmar() {
    val extrato = local.value.aguardandoConfirmacao ?: return
    local.value = ExtratoUiState(enviando = true)
    viewModelScope.launch {
      local.value = when (envio.enviar(extrato)) {
        ResultadoEnvioExtrato.Enviado -> ExtratoUiState(aviso = "Extrato enviado.")
        ResultadoEnvioExtrato.JaEnviado ->
          ExtratoUiState(aviso = "Esse arquivo já foi enviado. Nada a fazer.")
        // O erro fica salvo e aparece pelo estado persistido.
        is ResultadoEnvioExtrato.Falha -> ExtratoUiState()
      }
    }
  }

  class Factory(
    private val envio: EnvioExtrato,
    private val prefs: AppPreferencesStore,
    private val contentResolver: ContentResolver,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      ExtratoViewModel(envio, prefs, contentResolver) as T
  }
}
