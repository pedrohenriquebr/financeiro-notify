package com.example.listener

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Helpers para checar permissão de acesso a notificações e abrir ajustes do sistema.
 */
object NotificationAccessHelper {

  fun isNotificationAccessGranted(context: Context): Boolean {
    val flat = Settings.Secure.getString(
      context.contentResolver,
      "enabled_notification_listeners",
    ) ?: return false
    val expected = ComponentName(context, BankNotificationListenerService::class.java)
    return flat.split(':').any { entry ->
      val component = ComponentName.unflattenFromString(entry)
      component != null && component == expected
    }
  }

  fun requestServiceRebind(context: Context): Boolean {
    val component = ComponentName(context, BankNotificationListenerService::class.java)
    return runCatching {
      NotificationListenerService.requestRebind(component)
      true
    }.getOrDefault(false)
  }

  fun createNotificationListenerSettingsIntent(): Intent {
    return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  /** Avisos exibidos por este app, não o acesso às notificações dos outros. */
  fun createAppNotificationSettingsIntent(context: Context): Intent {
    return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
      putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  fun createAppBatterySettingsIntent(context: Context): Intent {
    return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.fromParts("package", context.packageName, null)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }
}
