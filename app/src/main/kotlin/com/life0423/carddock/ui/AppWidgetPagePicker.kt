package com.life0423.carddock.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun rememberPageWidgetRequest(widgets: CoverWidgets, onBound: (Int, AppWidgetProviderInfo) -> Unit):
    (AppWidgetProviderInfo?) -> Unit {
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val id = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0) ?: 0
            if (id > 0) {
                val info = widgets.manager.getAppWidgetInfo(id)
                if (info == null) widgets.host.deleteAppWidgetId(id) else onBound(id, info)
            }
        }
    }
    return { provider ->
        request.launch(Intent(context, AppWidgetPagePickerActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider?.provider?.flattenToString()))
    }
}

/** 系统选择、授权和来源配置共用一次分配。只有配置完成才把 ID 移交给卡片。 */
class AppWidgetPagePickerActivity : Activity() {
    private val widgets by lazy { CoverWidgets(this) }
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private val expectedProvider by lazy {
        intent.getStringExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER)?.let(ComponentName::unflattenFromString)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            widgetId = savedInstanceState.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID)
            return
        }
        widgetId = widgets.host.allocateAppWidgetId()
        if (widgetId <= 0) {
            unavailable()
            return
        }
        val provider = expectedProvider
        if (provider != null && widgets.manager.bindAppWidgetIdIfAllowed(widgetId, provider)) {
            finishBinding(configured = false)
        } else {
            val action = if (provider == null) AppWidgetManager.ACTION_APPWIDGET_PICK else AppWidgetManager.ACTION_APPWIDGET_BIND
            launchSystem {
                startActivityForResult(Intent(action).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider), SELECT)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        super.onSaveInstanceState(outState)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != SELECT && requestCode != CONFIGURE) return
        val returnedId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId) ?: widgetId
        when {
            resultCode != RESULT_OK -> finish()
            returnedId != widgetId -> unavailable()
            else -> finishBinding(configured = requestCode == CONFIGURE)
        }
    }

    private fun finishBinding(configured: Boolean) {
        val info = widgets.manager.getAppWidgetInfo(widgetId)
        if (info == null || expectedProvider?.let { it != info.provider } == true) {
            unavailable()
            return
        }
        val optional = if (Build.VERSION.SDK_INT >= 31) {
            val optionalFlags = AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL or
                AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
            info.widgetFeatures and optionalFlags == optionalFlags
        } else false
        if (info.configure != null && !optional && !configured) {
            launchSystem { widgets.host.startAppWidgetConfigureActivityForResult(this, widgetId, 0, CONFIGURE, null) }
        } else {
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
            finish()
        }
    }

    private fun launchSystem(launch: () -> Unit) {
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            unavailable()
        } catch (_: SecurityException) {
            unavailable()
        }
    }

    private fun unavailable() {
        Toast.makeText(this, "当前无法添加这个应用组件", Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun finish() {
        releasePendingId()
        super.finish()
    }

    override fun onDestroy() {
        if (isFinishing) releasePendingId()
        super.onDestroy()
    }

    private fun releasePendingId() {
        if (widgetId > 0) {
            widgets.host.deleteAppWidgetId(widgetId)
            widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        }
    }

    private companion object {
        const val SELECT = 1
        const val CONFIGURE = 2
    }
}
