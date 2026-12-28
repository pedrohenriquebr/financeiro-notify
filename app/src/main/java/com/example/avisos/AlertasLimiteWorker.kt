package com.example.avisos

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.FinanceiroApp
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Entrega, no fim do silêncio, os alertas de limite adiados. Não usa rede. */
class AlertasLimiteWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? FinanceiroApp ?: return Result.failure()
    return try {
      if (app.container.avisosLimite.entregarAdiados()) Result.success() else Result.retry()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.retry()
    }
  }

  companion object {
    const val UNIQUE_WORK = "financeiro_alertas_limite_adiados"

    /** Um só trabalho por vez: ele entrega todos os adiados. REPLACE acerta a hora se ela mudou. */
    fun agendar(context: Context, atrasoMs: Long) {
      val request = OneTimeWorkRequestBuilder<AlertasLimiteWorker>()
        .setInitialDelay(atrasoMs, TimeUnit.MILLISECONDS)
        .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.MINUTES)
        .build()
      WorkManager.getInstance(context.applicationContext)
        .enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.REPLACE, request)
    }
  }
}
