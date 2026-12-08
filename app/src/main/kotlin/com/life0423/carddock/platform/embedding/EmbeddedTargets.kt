package com.life0423.carddock.platform.embedding

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build

/** The source app decides whether this host may display its Activity. Android enforces the same decision at launch. */
@Suppress("DEPRECATION")
internal fun Context.canEmbedActivity(component: ComponentName): Boolean {
    if (Build.VERSION.SDK_INT < 33 || component.packageName == packageName) return false
    val pm = packageManager
    try {
        val entry = pm.getActivityInfo(component, 0)
        if (!entry.exported || !entry.enabled || !entry.applicationInfo.enabled ||
            entry.permission?.let { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED } == true) return false
        // Android uses the target's embedding policy for an activity-alias.
        val info = entry.targetActivity?.let { pm.getActivityInfo(ComponentName(component.packageName, it), 0) } ?: entry
        if (info.launchMode !in ActivityInfo.LAUNCH_MULTIPLE..ActivityInfo.LAUNCH_SINGLE_TOP ||
            info.documentLaunchMode == ActivityInfo.DOCUMENT_LAUNCH_ALWAYS ||
            info.documentLaunchMode == ActivityInfo.DOCUMENT_LAUNCH_INTO_EXISTING) return false
        return info.flags and ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING != 0 ||
            info.knownActivityEmbeddingCerts.any { digest ->
                digest.length == 64 && digest.all { it.digitToIntOrNull(16) != null } && pm.hasSigningCertificate(packageName,
                    ByteArray(32) { i -> digest.substring(2 * i, 2 * i + 2).toInt(16).toByte() },
                    PackageManager.CERT_INPUT_SHA256)
            }
    } catch (_: PackageManager.NameNotFoundException) {
        return false
    }
}

internal const val CARD_WIDGET_HOST_ID = 1

internal fun Context.isCardWidgetEditor(component: ComponentName, widgetId: Int): Boolean {
    if (Build.VERSION.SDK_INT < 33 || widgetId !in AppWidgetHost(this, CARD_WIDGET_HOST_ID).appWidgetIds) return false
    val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId) ?: return false
    return component == info.configure && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
}
