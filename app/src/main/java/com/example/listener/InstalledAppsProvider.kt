package com.example.listener

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

data class InstalledAppInfo(
  val label: String,
  val packageName: String,
)

/**
 * Lista apps com intent MAIN/LAUNCHER usando apenas <queries> (sem QUERY_ALL_PACKAGES).
 */
object InstalledAppsProvider {

  fun listLaunchableApps(context: Context): List<InstalledAppInfo> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
      @Suppress("DEPRECATION")
      pm.queryIntentActivities(intent, 0)
    }

    return resolveInfos
      .mapNotNull { info ->
        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
        if (pkg == context.packageName) return@mapNotNull null
        val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
        InstalledAppInfo(label = label, packageName = pkg)
      }
      .distinctBy { it.packageName }
      .sortedBy { it.label.lowercase() }
  }
}
