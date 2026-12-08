package com.life0423.carddock.platform.routes

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.graphics.Rect
import android.view.accessibility.AccessibilityWindowInfo
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.PixelFormat
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import androidx.compose.ui.graphics.toArgb
import com.life0423.carddock.ui.theme.dockPaletteFor
import com.life0423.carddock.MainActivity
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 仅用户选定的导航会话可读取可见项目。系统事件不记录用户的点击、输入或浏览历史。 */
class PageRouteService : AccessibilityService() {
    private val manager get() = getSystemService(WindowManager::class.java)
    private var panel: View? = null
    private var running: Job? = null
    private val previewSources = mutableMapOf<Int, String>()
    @Volatile private var controlSource: String? = null
    private var source = ""
    private var appName = ""
    private val steps = mutableListOf<PageNavigationStep>()
    private val seenBefore = mutableSetOf<String>()
    private var verifying = false
    private var nextStep = 0
    internal var navigationOwner: String? = null
        private set
    internal var verified: PageRoute? = null
        private set
    internal var selectedField: String? = null
        private set
    private var choosingField = false
    private data class FieldRead(val target: PageFieldTarget, val key: String, val result: CompletableDeferred<DeviceResponse>)
    private var fieldRead: FieldRead? = null

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        stop()
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** 从卡坞选定来源后建立一次示范或重放会话。上次被取消的路线不会混入本次。 */
    internal fun start(owner: String, packageName: String, label: String, route: PageRoute?, pickField: Boolean = false) {
        prepareSource(packageName, label)
        navigationOwner = owner
        choosingField = pickField
        if (route == null) recordBar("选择前往目标页的入口")
        else replayRoute(route)
    }

    private fun prepareSource(packageName: String, label: String) {
        navigationOwner = null
        stop()
        source = packageName
        subscribeToSources()
        appName = label
        verified = null
        selectedField = null
        choosingField = false
        verifying = false
        nextStep = 0
        steps.clear()
        seenBefore.clear()
    }

    internal fun endNavigation(owner: String) {
        if (navigationOwner != owner) return
        navigationOwner = null
        stop()
    }

    private fun recordBar(message: String) = show(message, buildList {
        if (steps.isNotEmpty()) add("选目标" to { pick(target = true) })
        add("选导航" to { pick(target = false) })
        add("取消" to ::returnToCardDock)
    })

    private fun pick(target: Boolean) {
        val screen = RouteWindow.read(this, Display.DEFAULT_DISPLAY, source)
        if (screen == null) {
            recordBar("请回到来源页面，完成登录或收起键盘后重试。")
            return
        }
        val navigation = screen.actions.keys.associateWith { PageNavigationStep(it) }.toMutableMap()
        for (forward in listOf(true, false)) {
            // 在列表边缘取实际可见文字，重放时只有同一列表仍含该标识才允许滚动。
            val candidates = screen.scrolls.keys.filter { it.scrollForward == forward }
            val step = if (forward) candidates.lastOrNull() else candidates.firstOrNull()
            if (step != null) navigation[if (forward) "向下浏览 · ${step.label}" else "向上浏览 · ${step.label}"] = step
        }
        val choices = if (target) screen.labels - seenBefore else navigation.keys
        if (choices.isEmpty()) {
            val message = if (target) "当前页面没有新的目标标识" else "当前页面没有可单独操作的导航入口"
            show(message, buildList {
                if (steps.isNotEmpty()) add("上一步" to { recordBar("已示范 ${steps.size} 步") })
                add("返回建卡" to ::returnToCardDock)
                add("再试一次" to { pick(target) })
            })
            return
        }
        val message = if (target) "选择能辨认此页的文字" else "选择本次要进入的项目"
        show(message, listOf("返回" to { recordBar("已演示 ${steps.size} 步") }), choices.toList()) { label ->
            val current = RouteWindow.read(this, Display.DEFAULT_DISPLAY, source)
            if (target && current != null && label in current.labels && label !in seenBefore) {
                if (current.title != null && current.title != appName && current.title != label) {
                    verifyFromStart(PageRoute(source, appName, steps.toList(), label, current.title))
                } else {
                    val others = current.labels - label
                    show("再选一个能区分此页的标识", listOf("返回" to { pick(true) }), others.toList()) { second ->
                        val checked = RouteWindow.read(this, Display.DEFAULT_DISPLAY, source)
                        if (checked != null && label in checked.labels && second in checked.labels) {
                            verifyFromStart(PageRoute(source, appName, steps.toList(), label, checked.title, second))
                        } else recordBar("页面已经变化，请重新选择。")
                    }
                }
            } else if (!target && current != null && navigation[label]?.let(current::perform) == true) {
                seenBefore.addAll(current.labels)
                steps += navigation.getValue(label).copy(windowTitle = current.title)
                recordBar("已演示 ${steps.size} 步")
            } else recordBar("页面已经变化，请重新选择。")
        }
    }

    private fun verifyFromStart(route: PageRoute) {
        verifying = true
        nextStep = 0
        show("请在来源应用返回起点，然后让卡坞独立重走这条路线。", listOf(
            "从起点验证" to { replayRoute(route) }, "取消" to ::returnToCardDock,
        ))
    }

    /** 重放时用户可随时接管；继续只从已确认的位置执行，已经派发的操作不会再次点击。 */
    private fun replayRoute(route: PageRoute) {
        running?.cancel()
        running = CoroutineScope(Dispatchers.Main.immediate).launch {
            show("正在打开 · ${route.targetLabel}", listOf("我来操作" to { paused("已暂停，完成操作后可以继续。", route) }, "结束" to ::returnToCardDock))
            val result = follow(route, Display.DEFAULT_DISPLAY, nextStep, verifying) { nextStep = it }
            when (result) {
                null -> {
                    val request = fieldRead
                    if (request != null) {
                        val current = RouteWindow.read(this@PageRouteService, Display.DEFAULT_DISPLAY, source, request.target.resourceId)
                        val value = current?.takeIf { route.matches(it.title, it.labels, it.headings) }?.fields?.get(request.target.resourceId)
                        if (value == null) paused("未在已核对的页面找到唯一字段，可以接管后继续。", route)
                        else returnToCardDock(DeviceResponse.Ready(DeviceSnapshot(PAGE_FIELD_SOURCE, request.key,
                            mapOf("value" to value), "${route.appName} · ${route.targetLabel}")))
                    } else if (choosingField) chooseField(route)
                    else if (verifying) {
                        verified = route
                        returnToCardDock()
                    } else show("已核对目标 · ${route.targetLabel}", listOf("收起" to ::stop, "返回卡坞" to ::returnToCardDock))
                }
                else -> paused(result, route)
            }
        }
    }

    private fun paused(message: String, route: PageRoute) {
        running?.cancel()
        show(message, listOf("继续" to { replayRoute(route) }, "取消" to ::returnToCardDock))
    }

    /** 复用页面导航的前台工具条和接管机制，重新核对页面后才交付本次读数。 */
    internal suspend fun readField(target: PageFieldTarget, key: String): DeviceResponse {
        if (panel != null) return DeviceResponse.NeedsUser("请先结束正在使用的页面导航。")
        val route = target.route
        val launch = packageManager.getLaunchIntentForPackage(route.packageName)
            ?: return DeviceResponse.NeedsUser("请先安装${route.appName}。")
        try {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            return DeviceResponse.NeedsUser("来源应用暂时无法打开。")
        } catch (_: SecurityException) {
            return DeviceResponse.NeedsUser("系统未允许打开来源应用，请从卡坞前台重试。")
        }
        prepareSource(route.packageName, route.appName)
        val request = FieldRead(target, key, CompletableDeferred())
        fieldRead = request
        try {
            replayRoute(route)
            val response = withTimeoutOrNull(90_000) { request.result.await() }
                ?: DeviceResponse.NeedsUser("未在来源页完成核验，可以回卡坞重试。")
            if (response is DeviceResponse.Ready && withTimeoutOrNull(2000) {
                while (rootInActiveWindow?.packageName?.toString() != packageName) delay(100)
                true
            } != true) return DeviceResponse.NeedsUser("已读到字段，请回卡坞前台再继续。")
            return response
        } finally {
            if (fieldRead === request) returnToCardDock()
        }
    }

    private fun chooseField(route: PageRoute) {
        val screen = RouteWindow.read(this, Display.DEFAULT_DISPLAY, source, fieldId = "")
        if (screen == null || !route.matches(screen.title, screen.labels, screen.headings) || screen.fields.isEmpty()) {
            paused("当前目标页没有可唯一辨认的只读字段。", route)
            return
        }
        val labels = screen.fields.entries.associateBy { "${it.key.removePrefix("$source:id/")} · ${it.value.take(60)}" }
        show("选择每次要重新读取的字段", listOf("取消" to ::returnToCardDock), labels.keys.toList()) { label ->
            val id = labels.getValue(label).key
            val current = RouteWindow.read(this, Display.DEFAULT_DISPLAY, source, fieldId = id)
            if (current != null && route.matches(current.title, current.labels, current.headings) && id in current.fields) {
                selectedField = id
                verified = route
                returnToCardDock()
            } else paused("页面或字段已变化，请重新核对。", route)
        }
    }

    /** 普通来源与授权预览共用同一套有可见标识的动作；超时只交还控制，不尝试坐标。 */
    internal suspend fun follow(route: PageRoute, display: Int, from: Int = 0, checkFromStart: Boolean = false,
        advanced: (Int) -> Unit = {}): String? {
        if (display == Display.DEFAULT_DISPLAY) return followSteps(route, display, from, checkFromStart, advanced)
        if (panel != null) return "请先结束前台的页面导航。"
        // 会话只订阅所选包，确保虚拟屏切换后系统提供最新窗口树。
        previewSources[display] = route.packageName
        subscribeToSources()
        try {
            return followSteps(route, display, from, checkFromStart, advanced)
        } finally {
            previewSources.remove(display)
            if (instance === this) subscribeToSources()
        }
    }

    private suspend fun followSteps(route: PageRoute, display: Int, from: Int, checkFromStart: Boolean,
        advanced: (Int) -> Unit): String? {
        var step = from
        var skippedOpeningAd = false
        var deadline = android.os.SystemClock.elapsedRealtime() + 9000L
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            val current = RouteWindow.read(this, display, route.packageName)
            if (current != null) {
                if (route.matches(current.title, current.labels, current.headings)) {
                    if (checkFromStart && step < route.steps.size) return "请先返回来源的起点，再继续验证。"
                    return null
                }
                val expected = route.steps.getOrNull(step)
                if (expected != null && current.perform(expected)) {
                    step++
                    advanced(step)
                    deadline = android.os.SystemClock.elapsedRealtime() + 9000L
                    // 同名连续步骤必须先看到原入口消失，不能在页面切换前再次触发旧按钮。
                    if (expected == route.steps.getOrNull(step)) {
                        while (android.os.SystemClock.elapsedRealtime() < deadline &&
                            expected.label in RouteWindow.read(this, display, route.packageName)?.actions.orEmpty()) delay(160)
                    }
                    delay(250)
                } else if (step == 0 && !skippedOpeningAd && current.openingAdSkip != null) {
                    skippedOpeningAd = current.openingAdSkip.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                }
            }
            delay(160)
        }
        return "未看到「${route.steps.getOrNull(step)?.label ?: route.targetLabel}」。请核对当前页面，若需登录请手动完成。"
    }

    /** 工具条不抢占来源窗口焦点，仅在已启动的用户会话中存在。 */
    private fun show(message: String, commands: List<Pair<String, () -> Unit>>, choices: List<String> = emptyList(),
        select: (String) -> Unit = {}) {
        panel?.let(manager::removeView)
        val palette = dockPaletteFor(this)
        val metrics = resources.displayMetrics
        fun dp(value: Int) = (value * metrics.density + .5f).toInt()
        fun surface(color: Int, radius: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
        fun button(label: String, primary: Boolean, row: Boolean = false, click: () -> Unit) =
            Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                text = label
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                minHeight = dp(48)
                setPadding(dp(if (row) 12 else 4), dp(5), dp(if (row) 12 else 4), dp(5))
                textSize = 15f
                setTextColor((if (primary) palette.accent else palette.ink).toArgb())
                gravity = if (row) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
                stateListAnimator = null
                background = RippleDrawable(ColorStateList.valueOf(palette.outlineStrong.toArgb()),
                    surface((if (primary) palette.accentSoft else palette.surface).toArgb(), 12), null)
                setOnClickListener { click() }
            }
        val group = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = surface(palette.surface.toArgb(), 18).apply { setStroke(dp(1), palette.outlineStrong.toArgb()) }
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        group.addView(TextView(this).apply {
            text = message
            textSize = 16f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            setTextColor(palette.ink.toArgb())
            setPadding(dp(8), dp(4), dp(8), dp(8))
        })
        if (choices.isNotEmpty()) {
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            choices.forEach { label -> list.addView(button(label, primary = false, row = true) { select(label) }) }
            val scroll = object : ScrollView(this) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val limit = minOf(MeasureSpec.getSize(heightMeasureSpec), dp(210), metrics.heightPixels / 3)
                    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
                }
            }
            scroll.addView(list)
            group.addView(scroll)
        }
        val bar = LinearLayout(this)
        commands.forEachIndexed { index, (label, action) ->
            bar.addView(button(label, primary = index == 0 && choices.isEmpty(), click = action),
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        group.addView(bar)
        val width = minOf(dp(336), metrics.widthPixels - dp(24))
        val params = WindowManager.LayoutParams(width, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(8)
        }
        manager.addView(group, params)
        panel = group
    }

    /** 分屏操作卡独占一次前台会话，关闭后恢复原来的事件订阅。 */
    internal fun beginControls(packageName: String): Boolean {
        if (panel != null || (controlSource != null && controlSource != packageName)) return false
        controlSource = packageName
        subscribeToSources()
        return true
    }

    internal fun endControls(packageName: String) {
        if (controlSource == packageName) {
            controlSource = null
            subscribeToSources()
        }
    }

    /** 只读卡坞旁边最上层的应用窗口。弹窗盖住来源时不向下面的应用传递操作。 */
    @androidx.annotation.RequiresApi(32)
    internal fun controlWindow(host: Activity, target: String): RouteWindow? {
        if (controlSource != target || !host.isInMultiWindowMode) return null
        val visible = windowsOnAllDisplays[host.display?.displayId ?: return null].orEmpty()
        if (visible.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
                it.type == AccessibilityWindowInfo.TYPE_SYSTEM && (it.isActive || it.isFocused) }) return null
        val hostBounds = host.windowManager.currentWindowMetrics.bounds
        val bounds = Rect()
        val window = visible.sortedByDescending { it.layer }.firstOrNull {
            it.getBoundsInScreen(bounds)
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !hostBounds.contains(bounds)
        } ?: return null
        if (Rect.intersects(hostBounds, bounds)) return null
        val root = window.root ?: return null
        return RouteWindow.fromRoot(root, window.title?.toString(), target, manualControls = true)
    }

    private fun subscribeToSources() {
        val packages = previewSources.values + listOfNotNull(source.takeIf { it.isNotEmpty() }, controlSource)
        // 系统断开无障碍连接时会先清空 serviceInfo，晚到的面板清理无需再更新订阅。
        val info = serviceInfo ?: return
        info.packageNames = packages.ifEmpty { listOf(packageName) }.distinct().toTypedArray()
        serviceInfo = info
    }

    private fun stop() {
        fieldRead?.let { request ->
            fieldRead = null
            request.result.complete(DeviceResponse.NeedsUser("页面读取已结束，原结果已保留。"))
        }
        if (source.isNotEmpty()) {
            source = ""
            subscribeToSources()
        }
        running?.cancel()
        running = null
        panel?.let(manager::removeView)
        panel = null
    }

    private fun returnToCardDock() = returnToCardDock(null)

    private fun returnToCardDock(result: DeviceResponse?) {
        val request = fieldRead
        fieldRead = null
        stop()
        if (request != null) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            request.result.complete(result ?: DeviceResponse.NeedsUser("页面读取已结束，原结果已保留。"))
            return
        }
        startActivity(Intent(this, PageRouteActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            .setAction(PageRouteActivity.RETURN).putExtra(PageRouteActivity.NAVIGATION_ID, navigationOwner))
    }

    companion object {
        internal var instance: PageRouteService? = null
            private set
    }
}
