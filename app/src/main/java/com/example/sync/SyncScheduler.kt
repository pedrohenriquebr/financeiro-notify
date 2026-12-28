package com.example.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Agendamento WorkManager conforme seção 10:
 * - Rede conectada e backoff exponencial.
 * - Captura -> trabalho único com atraso ~1 min e política KEEP.
 * - Periódico a cada 6 horas como rede de segurança.
 * - "Sincronizar agora" -> mesmo nome sob demanda, REPLACE e sem atraso.
 *
 * Os eventos de decisão seguem as mesmas regras em trabalhos com nomes próprios, para que a
 * espera ou a falha de um envio não atrase o outro.
 */
class SyncScheduler(private val context: Context) {

  private val workManager: WorkManager
    get() = WorkManager.getInstance(context.applicationContext)

  private val networkConstraints: Constraints
    get() = Constraints.Builder()
      .setRequiredNetworkType(NetworkType.CONNECTED)
      .build()

  fun enqueueAfterCapture() {
    val request = OneTimeWorkRequestBuilder<SyncWorker>()
      .setConstraints(networkConstraints)
      .setInitialDelay(1, TimeUnit.MINUTES)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
      .build()
    workManager.enqueueUniqueWork(UNIQUE_ONE_TIME_WORK, ExistingWorkPolicy.KEEP, request)
  }

  fun enqueueAfterDecision() {
    val request = OneTimeWorkRequestBuilder<EventosSyncWorker>()
      .setConstraints(networkConstraints)
      .setInitialDelay(1, TimeUnit.MINUTES)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
      .build()
    workManager.enqueueUniqueWork(UNIQUE_ONE_TIME_EVENTOS_WORK, ExistingWorkPolicy.KEEP, request)
  }

  /** Envia agora os lotes de captura e os eventos de decisão. */
  fun enqueueSyncNow() {
    val input = Data.Builder()
      .putBoolean(SyncWorker.KEY_RETRY_ERROR_BATCHES, true)
      .build()
    val request = OneTimeWorkRequestBuilder<SyncWorker>()
      .setConstraints(networkConstraints)
      .setInputData(input)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
      .build()
    workManager.enqueueUniqueWork(UNIQUE_ONE_TIME_WORK, ExistingWorkPolicy.REPLACE, request)

    val eventosRequest = OneTimeWorkRequestBuilder<EventosSyncWorker>()
      .setConstraints(networkConstraints)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
      .build()
    workManager.enqueueUniqueWork(
      UNIQUE_ONE_TIME_EVENTOS_WORK,
      ExistingWorkPolicy.REPLACE,
      eventosRequest,
    )
  }

  fun ensurePeriodicSafetyNet() {
    val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
      .setConstraints(networkConstraints)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
      .build()
    workManager.enqueueUniquePeriodicWork(
      UNIQUE_PERIODIC_WORK,
      ExistingPeriodicWorkPolicy.KEEP,
      request,
    )

    val eventosRequest = PeriodicWorkRequestBuilder<EventosSyncWorker>(6, TimeUnit.HOURS)
      .setConstraints(networkConstraints)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
      .build()
    workManager.enqueueUniquePeriodicWork(
      UNIQUE_PERIODIC_EVENTOS_WORK,
      ExistingPeriodicWorkPolicy.KEEP,
      eventosRequest,
    )
  }

  /**
   * Canal automático: confere agora e garante a conferência periódica. Chamar só com a chave
   * ligada. O REPLACE descarta uma nova tentativa que esteja esperando o backoff, para que abrir o
   * app confira na hora; interromper uma execução é seguro (ver CanalAutomatico).
   */
  fun agendarCanal() {
    val request = OneTimeWorkRequestBuilder<CanalAutomaticoWorker>()
      .setConstraints(networkConstraints)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
      .build()
    workManager.enqueueUniqueWork(UNIQUE_ONE_TIME_CANAL_WORK, ExistingWorkPolicy.REPLACE, request)

    val periodicRequest = PeriodicWorkRequestBuilder<CanalAutomaticoWorker>(6, TimeUnit.HOURS)
      .setConstraints(networkConstraints)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
      .build()
    workManager.enqueueUniquePeriodicWork(
      UNIQUE_PERIODIC_CANAL_WORK,
      ExistingPeriodicWorkPolicy.KEEP,
      periodicRequest,
    )
  }

  fun cancelarCanal() {
    workManager.cancelUniqueWork(UNIQUE_ONE_TIME_CANAL_WORK)
    workManager.cancelUniqueWork(UNIQUE_PERIODIC_CANAL_WORK)
  }

  companion object {
    const val UNIQUE_ONE_TIME_CANAL_WORK = "financeiro_canal_once"
    const val UNIQUE_PERIODIC_CANAL_WORK = "financeiro_canal_periodic"
    const val UNIQUE_ONE_TIME_WORK = "financeiro_sync_once"
    const val UNIQUE_PERIODIC_WORK = "financeiro_sync_periodic"
    const val UNIQUE_ONE_TIME_EVENTOS_WORK = "financeiro_eventos_once"
    const val UNIQUE_PERIODIC_EVENTOS_WORK = "financeiro_eventos_periodic"
  }
}
