package com.example.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.FinanceiroApp

/** Importação pelo canal automático. A chave é conferida em [CanalAutomatico.atualizar]. */
class CanalAutomaticoWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? FinanceiroApp ?: return Result.failure()
    return when (app.container.canalAutomatico.atualizar()) {
      ResultadoCanal.Concluido -> Result.success()
      is ResultadoCanal.TentarDeNovo -> Result.retry()
      // O trabalho periódico continua agendado e confere de novo no próximo ciclo.
      is ResultadoCanal.Falha -> Result.failure()
    }
  }
}
