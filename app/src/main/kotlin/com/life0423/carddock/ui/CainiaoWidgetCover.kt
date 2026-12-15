package com.life0423.carddock.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import com.life0423.carddock.data.LocalSpace
import android.content.Intent
import android.os.Build
import android.util.SizeF
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.embedding.CARD_WIDGET_HOST_ID
import kotlin.math.roundToInt

// Android 分配的组件 ID 只在当前安装内有效，单独保存在本机。
internal class CoverWidgets(context: Context, space: LocalSpace = LocalSpace.Original) {
    var providerRevision by mutableIntStateOf(0)
        private set
    val host: AppWidgetHost = object : AppWidgetHost(context.applicationContext, CARD_WIDGET_HOST_ID) {
        override fun onProvidersChanged() { providerRevision++ }
    }
    val manager = AppWidgetManager.getInstance(context)
    private val prefs = space.preferences(context, "cover_widgets")
    val ids = mutableStateMapOf<String, Int>().apply {
        prefs.all.forEach { (card, id) -> if (id is Int) put(card, id) }
    }

    fun startListening() {
        host.startListening()
        providerRevision++
    }

    fun smallLogisticsProvider(): AppWidgetProviderInfo? {
        val providers = manager.getInstalledProvidersForPackage(CAINIAO_PACKAGE, android.os.Process.myUserHandle())
            .filter { it.configure == null }
        return listOf("NewLogisticsWidgetSmall", "LogisticsWidgetSmall").firstNotNullOfOrNull { name ->
            providers.find { it.provider.className.substringAfterLast('.') == name }
        }
    }

    fun remove(card: String) {
        val id = ids.remove(card) ?: return
        prefs.edit().remove(card).apply()
        host.deleteAppWidgetId(id)
    }

    fun bind(card: String, id: Int) {
        remove(card)
        ids[card] = id
        prefs.edit().putInt(card, id).apply()
    }
}

internal val LocalCoverWidgets = staticCompositionLocalOf<CoverWidgets?> { null }

// 展开到整行或打开详情后，按来源声明的尺寸分配空间。
internal val AppWidgetProviderInfo.contentAspect: Float
    get() = if (minWidth > 0 && minHeight > 0) minWidth.toFloat() / minHeight else 1f

@Composable
internal fun CainiaoWidgetChoice(card: CardRecord, widgets: CoverWidgets,
    provider: AppWidgetProviderInfo? = remember(widgets, widgets.providerRevision) { widgets.smallLogisticsProvider() },
    content: @Composable (Boolean, () -> Unit) -> Unit = { selected, bind ->
        FilterChip(selected = selected, onClick = bind, label = { Text("菜鸟物流组件") })
    }, onBound: () -> Unit) {
    val info = provider ?: return
    val id = widgets.ids[card.id]
    val bind = rememberLogisticsWidgetRequest(widgets, info) { widgetId ->
        widgets.bind(card.id, widgetId)
        onBound()
    }
    val selected = id != null && widgets.manager.getAppWidgetInfo(id) != null && card.coverUri == null
    content(selected) { if (!selected) bind() }
}

@Composable
internal fun rememberLogisticsWidgetRequest(widgets: CoverWidgets, info: AppWidgetProviderInfo, onGranted: (Int) -> Unit): () -> Unit {
    var pending by rememberSaveable { mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (pending != AppWidgetManager.INVALID_APPWIDGET_ID) {
            if (result.resultCode == Activity.RESULT_OK && widgets.manager.getAppWidgetInfo(pending)?.provider == info.provider) {
                onGranted(pending)
            } else widgets.host.deleteAppWidgetId(pending)
            pending = AppWidgetManager.INVALID_APPWIDGET_ID
        }
    }
    return {
        val widgetId = widgets.host.allocateAppWidgetId()
        if (widgets.manager.bindAppWidgetIdIfAllowed(widgetId, info.provider)) onGranted(widgetId)
        else {
            pending = widgetId
            request.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider))
        }
    }
}

@Composable
internal fun WidgetCover(widgets: CoverWidgets, id: Int, info: AppWidgetProviderInfo, respectMinSize: Boolean = false) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = if (respectMinSize && constraints.maxWidth > 0 && constraints.maxHeight > 0)
            minOf(1f, constraints.maxWidth.toFloat() / info.minWidth.coerceAtLeast(1),
                constraints.maxHeight.toFloat() / info.minHeight.coerceAtLeast(1))
        else 1f
        val widthPx = (constraints.maxWidth / scale).roundToInt()
        val heightPx = (constraints.maxHeight / scale).roundToInt()
        val width = maxWidth.value / scale
        val height = maxHeight.value / scale
        key(id) {
            AndroidView(factory = { context ->
                FrameLayout(context).apply {
                    addView(widgets.host.createView(context, id, info).apply {
                        setPadding(0, 0, 0, 0)
                        pivotX = 0f
                        pivotY = 0f
                    })
                }
            }, modifier = Modifier.fillMaxSize(), update = { frame ->
                // 原生父视图把同一缩放用于绘制、触摸坐标和无障碍节点。
                val view = frame.getChildAt(0) as AppWidgetHostView
                val params = view.layoutParams
                if (params.width != widthPx || params.height != heightPx) {
                    params.width = widthPx
                    params.height = heightPx
                    view.layoutParams = params
                }
                view.scaleX = scale
                view.scaleY = scale
                if (Build.VERSION.SDK_INT >= 31) {
                    view.updateAppWidgetSize(android.os.Bundle(), listOf(SizeF(width, height)))
                } else {
                    @Suppress("DEPRECATION")
                    view.updateAppWidgetSize(null, width.toInt(), height.toInt(), width.toInt(), height.toInt())
                }
            })
        }
    }
}
