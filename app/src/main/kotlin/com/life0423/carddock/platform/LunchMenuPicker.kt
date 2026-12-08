package com.life0423.carddock.platform

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.MainThread
import androidx.compose.ui.graphics.toArgb
import com.life0423.carddock.MainActivity
import com.life0423.carddock.ui.theme.dockPaletteFor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 点读取返回 true，点取消返回 false；用户切走或来源不可见时返回 null。 */
@MainThread
internal suspend fun CardDockAccessibilityService.awaitLunchSelection(): Boolean? = coroutineScope {
    val service = this@awaitLunchSelection
    val palette = dockPaletteFor(service)
    val manager = service.getSystemService(WindowManager::class.java)
    val choice = CompletableDeferred<Boolean?>()
    fun dp(value: Int) = (value * service.resources.displayMetrics.density).roundToInt()
    fun surface(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(16).toFloat()
    }
    fun action(label: String, read: Boolean) = Button(service, null, android.R.attr.borderlessButtonStyle).apply {
        text = label
        contentDescription = "卡坞，$label"
        textSize = 15f
        minHeight = dp(48)
        minWidth = dp(48)
        setPadding(dp(12), 0, dp(12), 0)
        setTextColor(if (read) Color.WHITE else palette.muted.toArgb())
        stateListAnimator = null
        background = RippleDrawable(ColorStateList.valueOf(palette.outlineStrong.toArgb()),
            surface((if (read) palette.accent else palette.surface).toArgb()), null)
        setOnClickListener { choice.complete(read) }
    }

    val panel = LinearLayout(service).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(4), dp(4), dp(4))
        background = surface(palette.surface.toArgb()).apply { setStroke(dp(1), palette.outlineStrong.toArgb()) }
        addView(TextView(service).apply {
            text = "卡坞"
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.ink.toArgb())
            setPadding(dp(10), 0, dp(10), 0)
        })
        addView(action("读取此页", true))
        addView(action("取消", false))
    }
    val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.BOTTOM or Gravity.END
        x = dp(8)
        y = dp(10)
        title = "卡坞 · 选择午餐菜单"
    }
    manager.addView(panel, params)
    val monitor = launch {
        var missingSamples = 0
        while (!choice.isCompleted) {
            delay(400)
            if (CardDockAccessibilityService.instance !== service || MainActivity.resumedTaskId != null) {
                choice.complete(null)
                break
            }
            when (service.activePackage()) {
                MEITUAN_PACKAGE -> missingSamples = 0
                null -> if (++missingSamples >= 8) choice.complete(null)
                else -> choice.complete(null)
            }
        }
    }
    try {
        choice.await()
    } finally {
        monitor.cancel()
        if (panel.parent != null) manager.removeViewImmediate(panel)
    }
}
