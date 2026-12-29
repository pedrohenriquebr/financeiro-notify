package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesStore
import com.example.data.CifraPrefs
import com.example.sync.CifraDoCanal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CifraUiState(
  val prefs: CifraPrefs = CifraPrefs(),
  val driveConectado: Boolean = false,
  val ocupado: Boolean = false,
)

class CifraViewModel(
  private val cifra: CifraDoCanal,
  prefs: AppPreferencesStore,
) : ViewModel() {

  private val ocupado = MutableStateFlow(false)

  val uiState = combine(prefs.cifraFlow, prefs.snapshotFlow, ocupado) { salvas, app, emCurso ->
    CifraUiState(
      prefs = salvas,
      driveConectado = !app.driveFolderId.isNullOrBlank() && !app.driveReconnectRequired,
      ocupado = emCurso,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CifraUiState())

  fun gerarEPublicar(trocar: Boolean = false) {
    if (ocupado.value) return
    ocupado.value = true
    viewModelScope.launch {
      try {
        cifra.gerarEPublicar(trocar)
      } finally {
        ocupado.value = false
      }
    }
  }

  fun setLigada(ligada: Boolean) {
    viewModelScope.launch { cifra.setLigada(ligada) }
  }

  fun confirmarDesktop(vista: String) {
    viewModelScope.launch { cifra.confirmarDesktop(vista) }
  }

  fun recusarDesktop(vista: String) {
    viewModelScope.launch { cifra.recusarDesktop(vista) }
  }

  class Factory(
    private val cifra: CifraDoCanal,
    private val prefs: AppPreferencesStore,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      CifraViewModel(cifra, prefs) as T
  }
}
