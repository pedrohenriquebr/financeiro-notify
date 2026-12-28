package com.example.avisos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.FinanceiroApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Botão "Confirmar" do aviso. Não exportado: só o PendingIntent do próprio app chega aqui.
 *
 * "Outra" e "Categorizar" não passam por este receiver, pois o Android 12+ proíbe abrir telas a
 * partir de um receiver acionado por notificação; elas abrem a MainActivity direto. Dispensar é o
 * gesto do sistema e não grava nada: a pendência continua em Revisar.
 */
class ConfirmarAvisoReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action?.startsWith(ACAO_CONFIRMAR) != true) return
    val registroId = intent.getStringExtra(EXTRA_REGISTRO_ID) ?: return
    val categoriaId = intent.getStringExtra(EXTRA_CATEGORIA_ID) ?: return
    val avisos = (context.applicationContext as FinanceiroApp).container.avisosCategorizar

    val pendente = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        // Em caso de falha o aviso continua na barra e a pendência, em Revisar.
        runCatching { avisos.confirmar(registroId, categoriaId) }
      } finally {
        pendente.finish()
      }
    }
  }

  companion object {
    private const val ACAO_CONFIRMAR = "com.example.avisos.CONFIRMAR"
    private const val EXTRA_REGISTRO_ID = "com.example.avisos.extra.REGISTRO_ID"
    private const val EXTRA_CATEGORIA_ID = "com.example.avisos.extra.CATEGORIA_ID"

    /**
     * A action leva captura e categoria para que cada aviso tenha seu próprio PendingIntent: um
     * toque no aviso antigo nunca confirma a captura que o substituiu.
     */
    fun intent(context: Context, registroId: String, categoriaId: String): Intent =
      Intent(context, ConfirmarAvisoReceiver::class.java).apply {
        action = "$ACAO_CONFIRMAR:$registroId:$categoriaId"
        putExtra(EXTRA_REGISTRO_ID, registroId)
        putExtra(EXTRA_CATEGORIA_ID, categoriaId)
      }
  }
}
