package com.example.avisos

import android.content.Context
import android.content.Intent
import com.example.MainActivity

/**
 * Tela que o toque no aviso abre: a aba Limites, se [limites]; senão o Detalhe de [registroId] ou,
 * se null, a aba Revisar.
 */
data class DestinoAviso(val registroId: String?, val limites: Boolean = false) {

  fun intent(context: Context): Intent = Intent(context, MainActivity::class.java).apply {
    // A action diferencia os PendingIntents de cada captura; extras não entram na comparação.
    action = if (limites) ACAO_ABRIR_LIMITES else "$ACAO_ABRIR:${registroId.orEmpty()}"
    putExtra(EXTRA_ABRIR, true)
    putExtra(EXTRA_REGISTRO_ID, registroId)
    putExtra(EXTRA_LIMITES, limites)
    addFlags(
      Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_CLEAR_TOP or
        Intent.FLAG_ACTIVITY_SINGLE_TOP
    )
  }

  companion object {
    val LIMITES = DestinoAviso(registroId = null, limites = true)

    private const val ACAO_ABRIR = "com.example.avisos.ABRIR"
    private const val ACAO_ABRIR_LIMITES = "com.example.avisos.ABRIR_LIMITES"
    private const val EXTRA_ABRIR = "com.example.avisos.extra.ABRIR"
    private const val EXTRA_REGISTRO_ID = "com.example.avisos.extra.REGISTRO_ID"
    private const val EXTRA_LIMITES = "com.example.avisos.extra.LIMITES"

    /** null se a tela não foi aberta por um aviso, ou se foi reaberta pela lista de recentes. */
    fun de(intent: Intent?): DestinoAviso? {
      if (intent == null || !intent.getBooleanExtra(EXTRA_ABRIR, false)) return null
      if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
      return DestinoAviso(
        registroId = intent.getStringExtra(EXTRA_REGISTRO_ID),
        limites = intent.getBooleanExtra(EXTRA_LIMITES, false),
      )
    }
  }
}
