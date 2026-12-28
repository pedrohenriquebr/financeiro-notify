package com.example.avisos

import android.content.Context
import android.content.Intent
import com.example.MainActivity

/** Tela que o toque no aviso abre: o Detalhe de [registroId] ou, se null, a aba Revisar. */
data class DestinoAviso(val registroId: String?) {

  fun intent(context: Context): Intent = Intent(context, MainActivity::class.java).apply {
    // A action diferencia os PendingIntents de cada captura; extras não entram na comparação.
    action = "$ACAO_ABRIR:${registroId.orEmpty()}"
    putExtra(EXTRA_ABRIR, true)
    putExtra(EXTRA_REGISTRO_ID, registroId)
    addFlags(
      Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_CLEAR_TOP or
        Intent.FLAG_ACTIVITY_SINGLE_TOP
    )
  }

  companion object {
    private const val ACAO_ABRIR = "com.example.avisos.ABRIR"
    private const val EXTRA_ABRIR = "com.example.avisos.extra.ABRIR"
    private const val EXTRA_REGISTRO_ID = "com.example.avisos.extra.REGISTRO_ID"

    /** null se a tela não foi aberta por um aviso, ou se foi reaberta pela lista de recentes. */
    fun de(intent: Intent?): DestinoAviso? {
      if (intent == null || !intent.getBooleanExtra(EXTRA_ABRIR, false)) return null
      if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
      return DestinoAviso(intent.getStringExtra(EXTRA_REGISTRO_ID))
    }
  }
}
