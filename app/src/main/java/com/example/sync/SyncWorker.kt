package com.example.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.FinanceiroApp

/**
 * Worker de sincronização executado sem expedited work e sem foreground service.
 */
class SyncWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? FinanceiroApp ?: return Result.failure()
    val retryErrors = inputData.getBoolean(KEY_RETRY_ERROR_BATCHES, false)
    return when (app.container.syncEngine.syncPending(retryErrorBatches = retryErrors)) {
      is SyncRunResult.Success -> Result.success()
      SyncRunResult.AlreadyRunning -> Result.success()
      is SyncRunResult.Retry -> Result.retry()
      is SyncRunResult.NeedsReconnection -> Result.failure()
      is SyncRunResult.Failed -> Result.failure()
    }
  }

  companion object {
    const val KEY_RETRY_ERROR_BATCHES = "retry_error_batches"
  }
}
