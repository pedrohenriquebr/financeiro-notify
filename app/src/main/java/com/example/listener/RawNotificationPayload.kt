package com.example.listener

/**
 * Campos mínimos copiados da notificação fora da main thread (sem tipos Android).
 */
data class RawNotificationPayload(
  val pacote: String,
  val sbnKey: String,
  val notificationWhenMs: Long,
  val postTimeMs: Long,
  val titulo: String?,
  val texto: String?,
  val isGroupSummary: Boolean = false,
  val hasActiveChildInGroup: Boolean = false,
)
