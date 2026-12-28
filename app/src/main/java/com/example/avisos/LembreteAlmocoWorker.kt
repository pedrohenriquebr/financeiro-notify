package com.example.avisos

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.FinanceiroApp
import kotlinx.coroutines.CancellationException
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Um disparo do lembrete de almoço; cada um agenda o seguinte. Não usa rede. O WorkManager
 * conserva o agendamento depois de reiniciar o aparelho, mas o horário não é exato.
 */
class LembreteAlmocoWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? FinanceiroApp ?: return Result.failure()
    val dia = inputData.getString(CHAVE_DIA)?.let { LocalDate.parse(it) } ?: return Result.failure()
    return try {
      if (app.container.avisoAlmoco.disparar(dia)) Result.success() else Result.retry()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.retry()
    }
  }

  companion object {
    private const val TAG = "financeiro_lembrete_almoco"
    private const val CHAVE_DIA = "dia"

    /**
     * O nome leva o dia: assim, um disparo agenda o próximo sem cancelar a si mesmo, e abrir o app
     * com o de hoje atrasado não o perde.
     */
    fun agenda(context: Context): AgendaLembrete = object : AgendaLembrete {
      private val workManager: WorkManager
        get() = WorkManager.getInstance(context.applicationContext)

      override fun agendar(quando: ZonedDateTime, agora: ZonedDateTime) {
        val dia = quando.toLocalDate().toString()
        val request = OneTimeWorkRequestBuilder<LembreteAlmocoWorker>()
          .setInputData(Data.Builder().putString(CHAVE_DIA, dia).build())
          .setInitialDelay(Duration.between(agora, quando).toMillis(), TimeUnit.MILLISECONDS)
          .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.MINUTES)
          .addTag(TAG)
          .build()
        workManager.enqueueUniqueWork("${TAG}_$dia", ExistingWorkPolicy.KEEP, request)
      }

      override fun cancelarTudo() {
        workManager.cancelAllWorkByTag(TAG)
      }
    }
  }
}
