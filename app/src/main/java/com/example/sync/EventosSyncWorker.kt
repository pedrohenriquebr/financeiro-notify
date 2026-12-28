package com.example.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.FinanceiroApp

/** Envio dos eventos de decisão, separado do [SyncWorker] para um não travar o outro. */
class EventosSyncWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? FinanceiroApp ?: return Result.failure()
    return when (app.container.eventosSyncEngine.enviarPendentes()) {
      is SyncRunResult.Success -> Result.success()
      SyncRunResult.AlreadyRunning -> Result.success()
      is SyncRunResult.Retry -> Result.retry()
      is SyncRunResult.NeedsReconnection -> Result.failure()
      is SyncRunResult.Failed -> Result.failure()
    }
  }
}
