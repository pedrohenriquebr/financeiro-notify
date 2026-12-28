package com.example

import android.app.Application
import androidx.work.WorkManager

class FinanceiroApp : Application() {

  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    container.avisosCategorizar.criarCanal()
    container.avisosLimite.criarCanal()
    container.avisoAlmoco.criarCanal()
    // No Android real o WorkManagerInitializer roda antes de Application.onCreate().
    // Em testes Robolectric sem inicializador do androidx.startup, evita falha na subida.
    if (WorkManager.isInitialized()) {
      container.syncScheduler.ensurePeriodicSafetyNet()
    }
  }
}
