package com.life0423.carddock.platform.routes

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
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
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import androidx.core.widget.doAfterTextChanged
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.platform.pageChanged
import com.life0423.carddock.platform.signalSource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import com.life0423.carddock.ui.theme.dockPaletteFor
import com.life0423.carddock.MainActivity
import com.life0423.carddock.core.model.ComparisonFieldReading
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@kotlinx.serialization.Serializable
internal data class PageComparison(val packageName: String, val objectLabel: String, val readings: List<ComparisonFieldReading>)

/** 仅用户选定的导航会话可读取可见项目。系统事件不记录用户的点击、输入或浏览历史。 */
class PageRouteService : AccessibilityService() {
    private val manager get() = getSystemService(WindowManager::class.java)
    private var panel: View? = null
    private var running: Job? = null
    private val previewSources = mutableMapOf<Int, String>()
    private var pendingSources = emptySet<String>()
    @Volatile private var controlSource: String? = null
    private var source = ""
    private var includeShortcutButtons = false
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
    private var taskHandoff = false
    private var subject: String? = null
    private var latestChapter = false
    private var compareFields: List<String> = emptyList()
    internal var comparisonResult: PageComparison? = null
        private set
    private var sampleInRow = false
    private var recordingTaskRoute = false
    private var sample: TaskPageEvidence? = null
    internal var taskEvidence: TaskPageEvidence? = null
        private set
    private data class FieldRead(val target: PageFieldTarget, val key: String, val result: CompletableDeferred<DeviceResponse>)
    private var fieldRead: FieldRead? = null

    override fun onServiceConnected() {
        instance = this
        subscribeToSources()
        val container = (application as? com.life0423.carddock.CardDockApplication)?.container ?: return
        watchPending(container.workspace?.controller?.state?.value?.cards.orEmpty())
        container.retryScheduled(PAGE_FIELD_SOURCE)
    }

    /** 只为已经到期且还在等条件的任务订阅来源切页。完成、取消或切换账号时撤回。 */
    internal fun watchPending(cards: List<CardRecord>) {
        // 旧系统无法在只读补查前清理无障碍缓存，不为无法执行的检查扩大事件范围。
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val selected = cards.asSequence().filter {
            it.refreshDeferred && it.refreshSchedule != null && it.refreshPendingAt != null && it.rule?.sourceId == PAGE_FIELD_SOURCE
        }.mapNotNull { it.signalSource() }.toSet()
        if (selected == pendingSources) return
        pendingSources = selected
        subscribeToSources()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (instance !== this || event?.pageChanged() != true ||
            event.packageName?.toString() !in pendingSources) return
        (application as? com.life0423.carddock.CardDockApplication)?.container?.retryScheduled(PAGE_FIELD_SOURCE, afterWindowChange = true)
    }

    /** 不同带路任务共用一个规则来源 ID，入队前须按每张卡保存的应用包名过滤。 */
    @Suppress("DEPRECATION")
    internal fun isVisibleSource(expected: String?): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 33 || expected == null || panel != null ||
            controlSource != null || previewSources.isNotEmpty()) return false
        val root = rootInActiveWindow ?: return false
        return try { root.packageName?.toString() == expected } finally { root.recycle() }
    }
    override fun onInterrupt() = Unit

    // 关闭系统开关时解绑先于销毁。旧服务不能继续接单，也不能清掉后来重新绑定的实例。
    private fun disconnect() {
        if (instance === this) instance = null
        previewSources.clear()
        pendingSources = emptySet()
        controlSource = null
        stop()
        navigationOwner = null
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    /** 从卡坞选定来源后建立一次示范或重放会话。上次被取消的路线不会混入本次。 */
    internal fun start(owner: String, packageName: String, label: String, route: PageRoute?, pickField: Boolean = false,
                       taskHandoff: Boolean = false, subject: String? = null, latestChapter: Boolean = false,
                       compareFields: List<String> = emptyList()) {
        // 淘宝首页的可点击小程序按钮在精简树里可能只剩不带操作的朗读外壳。
        // 只在用户设置或重放直达页时请求该层级，任务交接、字段读取和补查保持原状。
        prepareSource(packageName, label, includeButtons = packageName == "com.taobao.taobao" &&
            !pickField && !taskHandoff && !latestChapter && compareFields.isEmpty())
        navigationOwner = owner
        choosingField = pickField
        this.taskHandoff = taskHandoff
        this.compareFields = compareFields
        this.latestChapter = latestChapter
        this.subject = subject?.trim()?.takeIf { it.isNotEmpty() }
        if (taskHandoff) handoffBar(if (compareFields.isEmpty()) "建卡请从首页记录路线。只看这次结果，可直接到目标页。" else "打开要检查的页面，准备好后交给卡坞。")
        else if (route == null) recordBar("选择前往目标页的入口")
        else replayRoute(route)
    }

    private fun prepareSource(packageName: String, label: String, includeButtons: Boolean = false) {
        navigationOwner = null
        stop()
        source = packageName
        includeShortcutButtons = includeButtons
        subscribeToSources()
        appName = label
        verified = null
        selectedField = null
        choosingField = false
        taskHandoff = false
        recordingTaskRoute = false
        taskEvidence = null
        compareFields = emptyList()
        comparisonResult = null
        sample = null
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

    private fun recordBar(message: String) {
        if (taskHandoff) { handoffBar(message); return }
        show(message, buildList {
        if (steps.isNotEmpty()) add("选目标" to { pick(target = true) })
        add("选导航" to { pick(target = false) })
        add("取消" to ::returnToCardDock)
        })
    }

    private fun pick(target: Boolean) {
        val screen = recordingWindow() ?: return
        val back = "返回" to { recordBar("已演示 ${steps.size} 步") }
        if (target) {
            val choices = screen.labels - seenBefore
            if (choices.isEmpty()) {
                recordBar("当前页面没有新的目标标识")
                return
            }
            show("选择能辨认此页的文字", listOf(back), choices.toList()) { label ->
                val current = RouteWindow.read(this, Display.DEFAULT_DISPLAY, source)
                if (current == null || label !in current.labels || label in seenBefore) {
                    recordBar("页面已经变化，请重新选择。")
                } else if (current.title != null && current.title != appName && current.title != label) {
                    verifyFromStart(PageRoute(source, appName, steps.toList(), label, current.title))
                } else {
                    show("再选一个能区分此页的标识", listOf("返回" to { pick(true) }), (current.labels - label).toList()) { second ->
                        val checked = RouteWindow.read(this, Display.DEFAULT_DISPLAY, source)
                        if (checked != null && label in checked.labels && second in checked.labels) {
                            verifyFromStart(PageRoute(source, appName, steps.toList(), label, checked.title, second))
                        } else recordBar("页面已经变化，请重新选择。")
                    }
                }
            }
            return
        }

        val navigation = (screen.actions.keys + screen.tabs.keys).associateWith {
            PageNavigationStep(it, isTab = it in screen.tabs)
        }.toMutableMap()
        for (forward in listOf(true, false)) {
            val candidates = screen.scrolls.keys.filter { it.scrollForward == forward }
            val step = if (forward) candidates.lastOrNull() else candidates.firstOrNull()
            if (step != null) navigation[if (forward) "向下浏览 · ${step.label}" else "向上浏览 · ${step.label}"] = step
        }
        if (navigation.isEmpty()) {
            recordBar("当前页面没有可单独操作的导航入口")
            return
        }

        fun select(label: String) {
            // 搜索浮层先收起输入法，再从来源应用重新核对入口。搜索词本身不会成为操作。
            running?.cancel()
            running = CoroutineScope(Dispatchers.Main.immediate).launch {
                show("正在核对入口", listOf("取消" to ::returnToCardDock))
                val current = withTimeoutOrNull(1800) {
                    var window = RouteWindow.read(this@PageRouteService, Display.DEFAULT_DISPLAY, source)
                    while (window == null) {
                        delay(100)
                        window = RouteWindow.read(this@PageRouteService, Display.DEFAULT_DISPLAY, source)
                    }
                    window
                }
                val step = navigation.getValue(label).copy(windowTitle = screen.title)
                if (current == null || !current.perform(step)) {
                    recordBar("页面已经变化，请重新选择。")
                    return@launch
                }
                seenBefore.addAll(current.labels)
                steps += step
                if (taskHandoff || !step.isTab) {
                    recordBar("已演示 ${steps.size} 步")
                    return@launch
                }

                val selected = withTimeoutOrNull(2400) {
                    var window = RouteWindow.read(this@PageRouteService, Display.DEFAULT_DISPLAY, source)
                    while (window?.tabs?.get(label) != true) {
                        delay(120)
                        window = RouteWindow.read(this@PageRouteService, Display.DEFAULT_DISPLAY, source)
                    }
                    window
                }
                if (selected != null) {
                    // 记录切换后的窗口及同组标签，避免在另一个同名栏目误报到达。
                    val route = PageRoute(source, appName, steps.toList(), label, selected.title,
                        selected.tabs.keys.firstOrNull { it != label }, targetIsTab = true)
                    show("将「${label}」设为直达页？", listOf("设为直达页" to {
                        val now = RouteWindow.read(this@PageRouteService, Display.DEFAULT_DISPLAY, source)
                        if (now != null && route.matches(now.title, now.labels, now.headings, now.tabs)) {
                            // 已停在目标标签时，本次没有执行切页。先从其他页重走一次再保存。
                            if (steps.size > 1 || current.tabs[label] == true) verifyFromStart(route) else {
                                verified = route
                                returnToCardDock()
                            }
                        } else recordBar("标签已切换，请重新选择。")
                    }, "继续选入口" to { pick(false) }, "取消" to ::returnToCardDock))
                } else recordBar("未能确认「${label}」已选中，可手动选目标")
            }
        }
        val hasTabs = screen.tabs.isNotEmpty()
        fun showEntries(searching: Boolean) {
            if (searching) show("搜索当前页面的入口", listOf(if (hasTabs) "返回" to { showEntries(false) } else back),
                choices = navigation.keys.toList(), searchable = true, select = ::select)
            else show("要打开哪个页面？", listOf("其他入口…" to { showEntries(true) }, back),
                tabs = screen.tabs.keys.toList(), select = ::select)
        }
        showEntries(searching = !hasTabs)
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
            val checking = taskHandoff && verifying
            val controls = buildList<Pair<String, () -> Unit>> {
                if (!checking) add("我来操作" to { paused("已暂停，完成操作后可以继续。", route) })
                add("结束" to ::returnToCardDock)
            }
            val opening = if (checking) "正在独立复查 · ${route.targetLabel}" else "正在打开 · ${route.targetLabel}"
            show(opening, controls)
            val result = followSteps(route, Display.DEFAULT_DISPLAY, nextStep, verifying, { nextStep = it },
                if (checking) sample?.objectLabel else fieldRead?.target?.objectLabel) { block ->
                show(when (block) {
                    RouteBlock.AD -> "正在等广告结束。你也可以手动关闭广告。"
                    RouteBlock.OTHER_APP -> "正在等「${route.appName}」回到前台，不会操作其他应用。"
                    null -> opening
                }, controls)
            }
            when (result) {
                null -> {
                    val recorded = sample
                    if (taskHandoff && recorded != null) {
                        val target = PageFieldTarget(route, recorded.fieldId, recorded.objectLabel, sampleInRow, latestChapter)
                        val fresh = observed(target)
                        if (fresh == null) handoffReplayFailed("重走后没有找到同一对象的同一字段。", route)
                        else {
                            taskEvidence = recorded.copy(value = fresh, observedAt = System.currentTimeMillis(), target = target)
                            returnToCardDock()
                        }
                        return@launch
                    }
                    val request = fieldRead
                    if (request != null) {
                        val value = observed(request.target)
                        if (value == null) paused("未在已核对的页面找到唯一字段，可以接管后继续。", route)
                        else returnToCardDock(DeviceResponse.Ready(DeviceSnapshot(PAGE_FIELD_SOURCE, request.key,
                            mapOf("value" to value), "${route.appName} · ${route.targetLabel}")))
                    } else if (choosingField) chooseField(route)
                    else if (verifying) {
                        verified = route
                        returnToCardDock()
                    } else {
                        // 回放也须在页面特征匹配后交回原路线。只打开应用或中途取消不会产出回执。
                        verified = route
                        if (includeShortcutButtons) {
                            includeShortcutButtons = false
                            subscribeToSources()
                        }
                        show("已核对目标 · ${route.targetLabel}", listOf("收起" to ::stop, "返回卡坞" to ::returnToCardDock))
                    }
                }
                else -> if (taskHandoff && sample != null) handoffReplayFailed(result, route) else paused(result, route)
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
        if (screen == null || !route.matches(screen.title, screen.labels, screen.headings, screen.tabs) || screen.fields.isEmpty()) {
            paused("当前目标页没有可唯一辨认的只读字段。", route)
            return
        }
        val labels = screen.fields.entries.associateBy { "${it.key.removePrefix("$source:id/")} · ${it.value.take(60)}" }
        show("选择每次要重新读取的字段", listOf("取消" to ::returnToCardDock), labels.keys.toList()) { label ->
            val id = labels.getValue(label).key
            val current = RouteWindow.read(this, Display.DEFAULT_DISPLAY, source, fieldId = id)
            if (current != null && route.matches(current.title, current.labels, current.headings, current.tabs) && id in current.fields) {
                selectedField = id
                verified = route
                returnToCardDock()
            } else paused("页面或字段已变化，请重新核对。", route)
        }
    }

    // 普通带路不订阅点击、不抓取页面。只有在用户选择记录或点击“到了”后才显式读取。
    private fun handoffBar(message: String): Unit = show(message, buildList {
        add("到了，从这里继续" to ::handoffObject)
        if (recordingTaskRoute) add("选下一步" to { pick(false) })
        else if (compareFields.isEmpty()) add("记录路线…" to {
            show("请回到来源应用首页。只记录你通过「选下一步」指定的入口，不记录其他操作。", listOf(
                "从首页开始" to { recordingTaskRoute = true; handoffBar("先选下一步，到达后再交接。") },
                "不用记录" to { handoffBar("请直接操作原应用。") }))
        })
        add("取消" to ::returnToCardDock)
    })

    /** 录制和手动交接只读取当前来源。不可读时保留原步骤，用户处理遮挡后可再次选取。 */
    private fun recordingWindow(label: String? = null): RouteWindow? {
        var block: RouteBlock? = null
        val window = RouteWindow.read(this, Display.DEFAULT_DISPLAY, source, label?.let { "" }, label) { block = it }
        if (window == null) recordBar(when (block) {
            RouteBlock.AD -> "请等广告结束或手动关闭广告，再重新选择。"
            RouteBlock.OTHER_APP -> "当前不在「$appName」。请回到该应用的目标页后重试。"
            null -> "暂时无法读取「$appName」。请确认目标页面已显示且没有被遮挡，再重新选择。"
        })
        return window
    }

    private fun handoffObject() {
        // 书名和比较成员可能恰巧与应用同名，不允许在找不到指定对象时换成任意可见文字。
        val expected = subject?.takeUnless { !latestChapter && compareFields.isEmpty() && matchesSourceApp(source, it) }
        if (expected != null) {
            handoffFields(expected)
            return
        }
        val screen = recordingWindow() ?: return
        val prompt = if (subject == null) "请在「$appName」中选择要跟踪的对象"
            else "「$subject」对应来源「$appName」。请在本页选择要跟踪的对象"
        if (screen.labels.isEmpty()) handoffBar("页面没有可辨认的文字。可以进入详情后重试。")
        else show(prompt, listOf("返回" to { handoffBar("请直接操作原应用。") }),
            screen.labels.toList(), searchable = true) { label ->
                running?.cancel()
                running = CoroutineScope(Dispatchers.Main.immediate).launch {
                    // 搜索对象后输入法可能尚未收起，须重新取得来源窗口。
                    show("正在确认「$label」", listOf("取消" to ::returnToCardDock))
                    withTimeoutOrNull(1800) {
                        while (RouteWindow.read(this@PageRouteService, Display.DEFAULT_DISPLAY, source) == null) delay(100)
                    }
                    handoffFields(displayedObject(label).name, selectedText = label)
                }
            }
    }

    /** 只有列表行或页标题证明归属后，才能确认展示格式。确认时再读一次，不能用旧选项覆盖新页面。 */
    private fun handoffFields(label: String, confirmed: RouteWindow? = null, selectedText: String? = null) {
        val screen = recordingWindow(label) ?: return
        if (!screen.objectFound) {
            handoffBar(when (screen.objectCount) {
                0 -> if (latestChapter) "没有看到「$label」。请打开对应书目或详情，再交接。"
                    else "没有看到「$label」。请打开对应对象的详情页，再交接。"
                1 -> "无法确认哪些内容属于「$label」。请打开以它为标题的详情页后重试。"
                else -> "页面有多个「$label」。请打开其中一个的详情页后重试。"
            })
            return
        }
        if ((confirmed != null && !screen.sameObjectAs(confirmed)) || (selectedText != null && screen.objectDisplay != selectedText)) {
            handoffBar("页面或对象已变化，请重新交接。")
            return
        }
        if (confirmed == null && screen.objectDisplay != label) {
            show("页面显示「${screen.objectDisplay}」。确认这是要跟踪的「$label」？", listOf(
                "确认对象" to { handoffFields(label, screen) },
                "返回" to { handoffBar("请打开目标详情页后再交接。") }, "取消" to ::returnToCardDock))
            return
        }
        if (compareFields.isNotEmpty()) {
            collectComparison(label, screen)
            return
        }
        // 无稳定字段 ID 的文字只能作为这次观察，不发放可重复执行的定位规则。
        val options = buildMap<String, Pair<String, String>> {
            for ((id, value) in screen.fields) if (value != label && (!latestChapter || isLatestChapter(id, value)))
                put("${id.substringAfterLast('/')} · $value", id to value)
            for (value in screen.objectTexts - screen.fields.values.toSet()) if (!latestChapter || isLatestChapter("", value)) put("本次读取 · $value", "" to value)
        }
        if (options.isEmpty()) {
            handoffBar(if (latestChapter) "没有看到「$label」的最新章节。请进入这本书的详情或目录，显示带有「最新」或「更新至」的章号后再交接。"
                else "没有看到可归给「$label」的字段。请进入它的详情后再交接。")
            return
        }
        show("「$label」要检查哪一项？", listOf("返回" to ::handoffObject), options.keys.toList()) { option ->
            val (id, value) = options.getValue(option)
            // 工具条不会阻止来源切页，选字段和最终带回时均须核对当时显示的原文。
            fun checkedSelection(): RouteWindow? {
                val current = recordingWindow(label) ?: return null
                val unchanged = if (id.isEmpty()) value in current.objectTexts else current.fields[id] == value
                if (current.sameObjectAs(screen) && unchanged) return current
                handoffBar("页面或读数已变化，请重新交接。")
                return null
            }
            val fresh = checkedSelection() ?: return@show
            val result = TaskPageEvidence(source, appName, label, id, value, System.currentTimeMillis())
            fun bringBack() {
                checkedSelection() ?: return
                taskEvidence = result
                returnToCardDock()
            }
            sample = result
            sampleInRow = fresh.objectInListRow
            val commands = buildList<Pair<String, () -> Unit>> {
                add("带回本次结果" to ::bringBack)
                if (recordingTaskRoute && steps.isNotEmpty() && id.isNotEmpty()) add("复验路线" to {
                    val marks = (fresh.pageLabels - label - value).sortedBy { it !in fresh.headings && it in seenBefore }
                    if (marks.isEmpty()) {
                        show("缺少能辨认目标页的独立标识，仅保留本次读数。", listOf(
                            "带回结果" to ::bringBack, "重新交接" to ::handoffObject))
                    } else show("选择页面标识，例如分组名。不要选会变化的数值。", listOf("只带回结果" to ::bringBack), marks) { mark ->
                        // 对象名与页面标识都须重现，且字段须仍在同一对象内。
                        verifyFromStart(PageRoute(source, appName, steps.toList(), label, fresh.title, mark))
                    }
                })
                add("重选" to ::handoffObject)
            }
            show("本次读到「$label」：$value", commands)
        }
    }

    private fun RouteWindow.sameObjectAs(previous: RouteWindow): Boolean =
        objectFound && matchedObject == previous.matchedObject && objectDisplay == previous.objectDisplay &&
            objectInListRow == previous.objectInListRow && title == previous.title

    /** 整张成员卡来自一次显式交接的一次现场观察，之后只在本机将该对象的可见原文映射到共同字段。 */
    private fun collectComparison(label: String, screen: RouteWindow) {
        val at = System.currentTimeMillis()
        val selected = mutableListOf<ComparisonFieldReading>()
        val options = buildMap {
            for ((id, value) in screen.fields) put("${id.substringAfterLast('/')} · $value", value)
            for (value in screen.objectTexts - screen.fields.values.toSet()) put(value, value)
            put("当前对象 · $label", label)
        }
        // “本页无读数”会清空成员读数，和带回原文一样必须再次确认仍是同一个来源对象。
        fun confirm() {
            val current = recordingWindow(label) ?: return
            if (!current.sameObjectAs(screen) || selected.any {
                it.value != label && it.value !in current.fields.values && it.value !in current.objectTexts
            }) {
                handoffBar("页面或读数已变化，请重新交接。")
                return
            }
            comparisonResult = PageComparison(source, label, selected.toList())
            returnToCardDock()
        }
        fun field(index: Int) {
            if (index == compareFields.size) {
                show("「$label」已选 ${selected.size} 项，缺少的字段会标为未读取。", buildList {
                    add((if (selected.isEmpty()) "确认本页无读数" else "带回结果") to ::confirm)
                    add("重新选择" to { selected.clear(); field(0) })
                    add("取消" to ::returnToCardDock)
                })
                return
            }
            val name = compareFields[index]
            show("「$label」· ${index + 1}/${compareFields.size}：哪项原文对应「$name」？",
                listOf("本页没有" to { field(index + 1) }, "取消" to ::returnToCardDock), options.keys.toList()) { option ->
                    selected += ComparisonFieldReading(name, options.getValue(option), source, appName, label, at)
                    field(index + 1)
                }
        }
        field(0)
    }

    private fun handoffReplayFailed(message: String, route: PageRoute) = show(message, listOf(
        "从起点重试" to { nextStep = 0; replayRoute(route) },
        "只带回本次结果" to { taskEvidence = sample; returnToCardDock() },
        "取消" to ::returnToCardDock))

    private fun observed(target: PageFieldTarget): String? {
        val route = target.route
        val window = RouteWindow.read(this, Display.DEFAULT_DISPLAY, route.packageName, target.resourceId, target.objectLabel)
        return window?.let(target::valueOn)
    }

    /** 定时检查只观察当前窗口，不拉起应用、不显示浮层，也不替用户切页。 */
    internal fun readVisibleField(target: PageFieldTarget, key: String): DeviceResponse {
        if (panel != null || controlSource != null) return DeviceResponse.NeedsUser("请先结束当前的页面操作。")
        // 空闲服务平时不订阅其他包，读取前清除系统节点缓存，以免把上次在场的值报告成新读数。
        if (android.os.Build.VERSION.SDK_INT < 33 || isCacheEnabled && !clearCache())
            return DeviceResponse.NeedsUser("当前系统无法确认来源页面已刷新，请手动检查。")
        val value = observed(target)
        return if (value == null) DeviceResponse.NeedsUser("来源页或指定字段当前不可读取。", waitingForPage = true)
        else DeviceResponse.Ready(DeviceSnapshot(PAGE_FIELD_SOURCE, key, mapOf("value" to value),
            "${target.route.appName} · ${target.route.targetLabel}"))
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
            if (instance === this) subscribeToSources(resumeChecks = true)
        }
    }

    /** 一步通常等 9 秒。广告、跨应用共用最多 15 秒缓冲，反复出现也不能无限延时。 */
    private suspend fun followSteps(route: PageRoute, display: Int, from: Int, checkFromStart: Boolean,
        advanced: (Int) -> Unit, objectLabel: String? = null, waiting: (RouteBlock?) -> Unit = {}): String? {
        var step = from
        var repeated = false
        var lastBlock: RouteBlock? = null
        var readable = false
        var stepStarted = SystemClock.elapsedRealtime()
        var deadline = stepStarted + 9_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            var block: RouteBlock? = null
            val current = RouteWindow.read(this, display, route.packageName, objectLabel = objectLabel) { block = it }
            readable = current != null
            if (block != lastBlock) {
                lastBlock = block
                waiting(block)
            }
            if (block != null) {
                // 只补回实际被遮挡的时间，给切回来的来源留出加载和重新核对的机会。
                deadline = minOf(stepStarted + 24_000L, SystemClock.elapsedRealtime() + 9_000L)
            }
            if (current != null) {
                if (current.matches(route, objectLabel)) {
                    if (checkFromStart && step < route.steps.size) return "请先返回来源的起点，再继续验证。"
                    return null
                }
                val expected = route.steps.getOrNull(step)
                // 外部应用或广告短暂遮挡不能证明旧入口已消失，必须在来源窗口中看到它离开。
                if (repeated && expected != null && expected.label !in current.actions) repeated = false
                if (!repeated && expected != null && current.perform(expected)) {
                    step++
                    advanced(step)
                    stepStarted = SystemClock.elapsedRealtime()
                    deadline = stepStarted + 9_000L
                    repeated = expected == route.steps.getOrNull(step)
                    delay(250)
                }
            }
            delay(160)
        }
        val next = route.steps.getOrNull(step)?.label ?: route.targetLabel
        return when (lastBlock) {
            RouteBlock.AD -> "等待广告结束超时。请手动关闭广告，回到「${route.appName}」后重试。"
            RouteBlock.OTHER_APP -> "等待跳转超时。请回到「${route.appName}」，确认当前页面后重试。"
            null -> if (!readable) "暂时无法读取「${route.appName}」。请确认目标页面已显示且没有被遮挡，再继续。"
                else "未能核对「$next」。请确认「${route.appName}」的当前页面后重试。"
        }
    }

    /** 只有搜索框需要接管键盘焦点，普通工具条保持来源页面可操作。 */
    private fun show(message: String, commands: List<Pair<String, () -> Unit>>, choices: List<String> = emptyList(),
        tabs: List<String> = emptyList(), searchable: Boolean = false, select: (String) -> Unit = {}) {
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
        val search = if (searchable) EditText(this).apply {
            hint = if (taskHandoff && message.contains("跟踪的对象")) "搜索书名或对象名称" else "搜索当前页面的入口"
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setTextColor(palette.ink.toArgb())
            setHintTextColor(palette.muted.toArgb())
            textSize = 16f
            group.addView(this)
        } else null

        // 搜索结果只返回选中的真实入口。先撤走自己的输入窗口，再由录制流程重新核对来源。
        fun leaveSearch() {
            if (search != null) {
                getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
                manager.removeView(group)
                panel = null
            }
        }
        if (tabs.isNotEmpty()) {
            val strip = LinearLayout(this)
            tabs.forEach { label ->
                strip.addView(button(label, primary = true) { select(label) }.apply {
                    minWidth = dp(52)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                })
            }
            group.addView(HorizontalScrollView(this).apply { addView(strip) })
        }
        if (choices.isNotEmpty() || searchable) {
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            choices.forEach { label ->
                list.addView(button(label, primary = false, row = true) { leaveSearch(); select(label) })
            }
            if (search != null) {
                val empty = TextView(this).apply {
                    text = if (taskHandoff && message.contains("跟踪的对象")) "没有找到匹配的对象" else "没有找到匹配的入口"
                    setTextColor(palette.muted.toArgb())
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    visibility = if (choices.isEmpty()) View.VISIBLE else View.GONE
                }
                list.addView(empty)
                search.doAfterTextChanged { input ->
                    val query = input.toString().trim()
                    var matches = false
                    choices.forEachIndexed { index, label ->
                        val visible = label.contains(query, ignoreCase = true)
                        list.getChildAt(index).visibility = if (visible) View.VISIBLE else View.GONE
                        if (visible) matches = true
                    }
                    empty.visibility = if (matches) View.GONE else View.VISIBLE
                }
            }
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
            bar.addView(button(label, primary = index == 0 && choices.isEmpty() && tabs.isEmpty()) { leaveSearch(); action() },
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        group.addView(bar)
        val width = minOf(dp(336), metrics.widthPixels - dp(24))
        val params = WindowManager.LayoutParams(width, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            if (searchable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            if (searchable) softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(8)
        }
        manager.addView(group, params)
        panel = group
        if (search != null) {
            search.requestFocus()
            search.post { getSystemService(InputMethodManager::class.java).showSoftInput(search, InputMethodManager.SHOW_IMPLICIT) }
        }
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
            subscribeToSources(resumeChecks = true)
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

    private fun subscribeToSources(resumeChecks: Boolean = false) {
        // 系统对全部订阅包共用一份事件类型。手动操作时只跟踪其窗口，结束后再恢复补查。
        val active = previewSources.values + listOfNotNull(source.takeIf { it.isNotEmpty() }, controlSource)
        val watching = active.isEmpty() && pendingSources.isNotEmpty()
        // 系统断开无障碍连接时会先清空 serviceInfo，晚到的面板清理无需再更新订阅。
        val info = serviceInfo ?: return
        val include = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        info.flags = if (includeShortcutButtons && previewSources.isEmpty() && controlSource == null)
            info.flags or include else info.flags and include.inv()
        info.packageNames = if (watching) pendingSources.toTypedArray()
            else active.ifEmpty { listOf(packageName) }.distinct().toTypedArray()
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            if (watching) AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED else 0
        serviceInfo = info
        if (watching && resumeChecks && instance === this) {
            (application as? com.life0423.carddock.CardDockApplication)?.container
                ?.retryScheduled(PAGE_FIELD_SOURCE, afterWindowChange = true)
        }
    }

    private fun stop() {
        fieldRead?.let { request ->
            fieldRead = null
            val disconnected = instance !== this
            val reason = if (disconnected) "页面导航已断开，请在「我的 → 页面服务」检查连接。"
                else "页面读取已结束，原结果已保留。"
            request.result.complete(DeviceResponse.NeedsUser(reason, requiresPageReading = disconnected))
        }
        if (source.isNotEmpty()) {
            source = ""
            includeShortcutButtons = false
            if (instance === this) subscribeToSources(resumeChecks = true)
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
        // 服务连接和返回设置页的顺序由系统决定，页面直接观察实际连接。
        internal var instance by mutableStateOf<PageRouteService?>(null)
            private set
    }
}
