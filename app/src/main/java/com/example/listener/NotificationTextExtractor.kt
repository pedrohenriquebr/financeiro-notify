package com.example.listener

import android.app.Notification
import androidx.core.app.NotificationCompat
import com.example.parser.TextNormalizer

/**
 * Extrai título e textos de uma Notification aceitando nulos e CharSequence,
 * sem repetir trechos equivalentes.
 */
object NotificationTextExtractor {

  fun isOngoingOrProgress(notification: Notification): Boolean {
    if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return true
    val extras = notification.extras ?: return false
    val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
    val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
    return progressMax > 0 || indeterminate
  }

  fun isGroupSummary(notification: Notification): Boolean {
    return (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
  }

  fun extractTitleAndBody(notification: Notification): Pair<String, String> {
    val extras = notification.extras
    val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()

    val parts = mutableListOf<String>()
    val seenNormalized = mutableSetOf<String>()

    fun addUnique(candidate: CharSequence?) {
      val cleaned = TextNormalizer.limparParaExibicao(candidate?.toString())
      if (cleaned.isEmpty()) return
      val norm = TextNormalizer.normalizar(cleaned)
      if (norm.isEmpty()) return
      // Evita duplicação exata ou quando um texto já contém integralmente outro mais curto.
      if (norm in seenNormalized) return
      if (title.isNotEmpty() && norm == TextNormalizer.normalizar(title)) return
      if (seenNormalized.any { it.contains(norm) }) return
      // Se o novo candidato contém um anterior mais curto, substitui o menor para não repetir.
      val existingShorter = seenNormalized.filter { norm.contains(it) }.toSet()
      if (existingShorter.isNotEmpty()) {
        seenNormalized.removeAll(existingShorter)
        parts.removeAll { TextNormalizer.normalizar(it) in existingShorter }
      }
      seenNormalized.add(norm)
      parts.add(cleaned)
    }

    if (extras != null) {
      addUnique(extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
      addUnique(extras.getCharSequence(Notification.EXTRA_TEXT))
      val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
      if (lines != null) {
        for (line in lines) {
          addUnique(line)
        }
      }
    }

    val messagingStyle = runCatching {
      NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
    }.getOrNull()
    if (messagingStyle != null) {
      for (message in messagingStyle.messages) {
        addUnique(message.text)
      }
    }

    return title to parts.joinToString(separator = "\n")
  }
}
