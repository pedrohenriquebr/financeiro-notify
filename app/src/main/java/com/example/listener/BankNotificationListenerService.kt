package com.example.listener

import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.FinanceiroApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * Captura notificações apenas de pacotes monitorados ativos.
 * Notificações de outros pacotes retornam imediatamente sem ler extras, gravar ou logar.
 * Sem foreground service, sem wake lock manual e sem polling.
 */
class BankNotificationListenerService : NotificationListenerService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val payloadQueue = Channel<RawNotificationPayload>(capacity = Channel.UNLIMITED)
  private val activePackagesRef = AtomicReference<Set<String>>(emptySet())

  override fun onCreate() {
    super.onCreate()
    val container = (application as FinanceiroApp).container

    // Mantém em memória apenas os pacotes ativos para retorno imediato no callback.
    serviceScope.launch {
      container.preferencesStore.monitoredAppsFlow.collectLatest { apps ->
        activePackagesRef.set(apps.filter { it.ativo }.map { it.pacote }.toSet())
      }
    }

    // Processamento estritamente em série fora da main thread.
    serviceScope.launch {
      for (payload in payloadQueue) {
        runCatching {
          container.captureRepository.processIncoming(payload)
        }
      }
    }
  }

  override fun onDestroy() {
    payloadQueue.close()
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onListenerConnected() {
    super.onListenerConnected()
    val container = (application as FinanceiroApp).container
    val nowMs = System.currentTimeMillis()
    serviceScope.launch {
      container.preferencesStore.setListenerConnected(nowMs)
      // Garante cache atualizado antes da varredura inicial.
      val activeSet = container.preferencesStore.getMonitoredApps()
        .filter { it.ativo }
        .map { it.pacote }
        .toSet()
      activePackagesRef.set(activeSet)

      val actives = runCatching { activeNotifications }.getOrNull() ?: return@launch
      for (sbn in actives) {
        enqueueIfEligible(sbn, actives)
      }
    }
  }

  override fun onListenerDisconnected() {
    super.onListenerDisconnected()
    val container = (application as FinanceiroApp).container
    val nowMs = System.currentTimeMillis()
    serviceScope.launch {
      container.preferencesStore.setListenerDisconnected(nowMs)
    }
    runCatching {
      requestRebind(ComponentName(this, BankNotificationListenerService::class.java))
    }
  }

  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    if (sbn == null) return
    // Regra de ouro: pacote fora da lista retorna imediatamente sem ler extras, gravar ou logar.
    val packageName = sbn.packageName ?: return
    if (packageName !in activePackagesRef.get()) return

    val snapshotActives = runCatching { activeNotifications }.getOrNull()
    enqueueIfEligible(sbn, snapshotActives)
  }

  override fun onNotificationRemoved(sbn: StatusBarNotification?) {
    // A remoção de uma notificação não altera registros já persistidos.
  }

  private fun enqueueIfEligible(
    sbn: StatusBarNotification,
    activesSnapshot: Array<StatusBarNotification>?,
  ) {
    val pkg = sbn.packageName ?: return
    if (pkg !in activePackagesRef.get()) return

    val notification = sbn.notification ?: return
    if (NotificationTextExtractor.isOngoingOrProgress(notification)) return

    val isSummary = NotificationTextExtractor.isGroupSummary(notification)
    val hasActiveChild = if (isSummary) {
      hasActiveChildInGroup(summary = sbn, actives = activesSnapshot)
    } else {
      false
    }

    // Se há filha ativa no mesmo grupo, descarta o resumo sem ler os extras.
    if (isSummary && hasActiveChild) return

    val (titulo, texto) = NotificationTextExtractor.extractTitleAndBody(notification)
    val payload = RawNotificationPayload(
      pacote = pkg,
      sbnKey = sbn.key ?: "$pkg|${sbn.id}|${sbn.tag.orEmpty()}",
      notificationWhenMs = notification.`when`,
      postTimeMs = sbn.postTime,
      titulo = titulo,
      texto = texto,
      isGroupSummary = isSummary,
      hasActiveChildInGroup = false,
    )
    payloadQueue.trySend(payload)
  }

  private fun hasActiveChildInGroup(
    summary: StatusBarNotification,
    actives: Array<StatusBarNotification>?,
  ): Boolean {
    if (actives == null) return false
    val groupKey = summary.groupKey ?: return false
    return actives.any { candidate ->
      candidate.key != summary.key &&
        candidate.packageName == summary.packageName &&
        candidate.groupKey == groupKey &&
        candidate.notification != null &&
        !NotificationTextExtractor.isGroupSummary(candidate.notification)
    }
  }
}
