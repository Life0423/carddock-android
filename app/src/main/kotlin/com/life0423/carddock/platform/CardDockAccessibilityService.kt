package com.life0423.carddock.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.accessibilityservice.AccessibilityService
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.platform.routes.PageRouteService

internal enum class AccessibilityServiceState { CONNECTED, ENABLED_NOT_BOUND, DISABLED, UNAVAILABLE }

/** 连接以服务实例为准。区分已勾选未绑定、未勾选与系统不允许读取设置。 */
internal fun accessibilityServiceState(
    context: Context,
    serviceClass: Class<out AccessibilityService>,
    connected: Boolean,
): AccessibilityServiceState {
    if (connected) return AccessibilityServiceState.CONNECTED
    // 服务被系统中止时总开关也可能暂时为 0。只看本包的组件是否仍在用户的勾选列表里。
    val services = try {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    } catch (_: SecurityException) {
        return AccessibilityServiceState.UNAVAILABLE
    }
    val target = ComponentName(context, serviceClass)
    val listed = services.split(':').any { entry ->
        ComponentName.unflattenFromString(entry.trim()) == target
    }
    return if (listed) AccessibilityServiceState.ENABLED_NOT_BOUND else AccessibilityServiceState.DISABLED
}

/** 绑定回调与从设置返回的顺序不固定，任一发生都更新当前页。 */
@Composable
internal fun rememberPageService(serviceClass: Class<out AccessibilityService>, connected: Boolean): AccessibilityServiceState {
    val context = LocalContext.current
    var state by remember(context, serviceClass, connected) {
        mutableStateOf(accessibilityServiceState(context, serviceClass, connected))
    }
    LifecycleResumeEffect(context, serviceClass, connected) {
        state = accessibilityServiceState(context, serviceClass, connected)
        onPauseOrDispose {}
    }
    return state
}

internal val pageReadingRequired = DeviceResponse.NeedsUser(
    "请在系统设置中开启「卡坞 · 页面读取」。", requiresPageReading = true,
)

/** 手动带路、分屏和自动核验都依赖导航服务，恢复路径与页面读取相互独立。 */
internal fun navigationPrompt(state: AccessibilityServiceState): String = when (state) {
    AccessibilityServiceState.ENABLED_NOT_BOUND ->
        "「卡坞 · 页面导航」已开启，正在等待连接。若仍未连接，请在无障碍设置中关闭后重新开启。"
    AccessibilityServiceState.UNAVAILABLE -> "无法读取「卡坞 · 页面导航」的状态，请在无障碍设置中检查。"
    AccessibilityServiceState.CONNECTED -> "页面导航已重新连接，请再试一次。"
    AccessibilityServiceState.DISABLED -> "请先在无障碍设置中开启「卡坞 · 页面导航」。"
}

internal fun navigationRequired(context: Context) = DeviceResponse.NeedsUser(
    navigationPrompt(accessibilityServiceState(context, PageRouteService::class.java, PageRouteService.instance != null)),
    requiresPageReading = true,
)

/** 根据服务是否已勾选但异常解绑，返回准确的页面读取恢复提示。 */
internal fun pageReadingPrompt(context: Context): DeviceResponse.NeedsUser =
    pageReadingPrompt(accessibilityServiceState(context, CardDockAccessibilityService::class.java, CardDockAccessibilityService.instance != null))

internal fun pageReadingPrompt(state: AccessibilityServiceState): DeviceResponse.NeedsUser =
    when (state) {
        AccessibilityServiceState.ENABLED_NOT_BOUND -> DeviceResponse.NeedsUser(
            "「卡坞 · 页面读取」已开启但未连接。请稍后重试，仍未连接时在系统无障碍设置中关闭后重新开启。",
            requiresPageReading = true)
        AccessibilityServiceState.UNAVAILABLE -> DeviceResponse.NeedsUser(
            "无法确认「卡坞 · 页面读取」的状态，请在系统无障碍设置中检查。", requiresPageReading = true)
        AccessibilityServiceState.CONNECTED -> DeviceResponse.NeedsUser("页面读取已重新连接，请再试一次。")
        AccessibilityServiceState.DISABLED -> pageReadingRequired
    }

/** 单 Activity 的应用从列表进详情时可能只替换视图树。忽略光标、输入和纯文字事件。 */
internal fun AccessibilityEvent.pageChanged(): Boolean =
    eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
        eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            contentChangeTypes and AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE != 0

/** 仅当用户运行任务或指定的定时检查到期后才读取窗口，事件回调不采集、不缓存页面。 */
class CardDockAccessibilityService : AccessibilityService() {
    private val supported = setOf(CAINIAO_PACKAGE, FANQIE_PACKAGE, MEITUAN_PACKAGE)
    private var pendingSources = emptySet<String>()

    override fun onServiceConnected() {
        instance = this
        val container = (application as? CardDockApplication)?.container ?: return
        watchPending(container.workspace?.controller?.state?.value?.cards.orEmpty())
        container.retryScheduled()
    }

    /** 到期时只为等待中的原生来源开启结构变化事件，任务结束即恢复清单过滤器。 */
    internal fun watchPending(cards: List<CardRecord>) {
        val selected = cards.asSequence().filter { it.refreshDeferred && it.refreshPendingAt != null && it.refreshSchedule != null }
            .mapNotNull { it.rule?.sourceId }.filter { it in supported }.toSet()
        if (pendingSources == selected) return
        val info = serviceInfo ?: return
        pendingSources = selected
        info.packageNames = selected.ifEmpty { supported }.toTypedArray()
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            if (selected.isEmpty()) 0 else AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (instance !== this || event?.pageChanged() != true) return
        val source = event.packageName?.toString() ?: return
        if (source in pendingSources) {
            (application as? CardDockApplication)?.container?.retryScheduled(source, afterWindowChange = true)
        }
    }
    // onInterrupt 仅表示反馈被打断，不代表系统解绑。
    override fun onInterrupt() = Unit
    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** 仅用于确认跨应用前台交接，不读取节点文本。 */
    @Suppress("DEPRECATION")
    internal fun activePackage(): String? = rootInActiveWindow?.let { root ->
        try { root.packageName?.toString() } finally { root.recycle() }
    }

    /** 单次观察结束即释放所有节点，密码节点仅记录存在性，不读取文本。 */
    @Suppress("DEPRECATION")
    internal fun observe(includePickupDetails: Boolean = false): CainiaoObservation? {
        val root = rootInActiveWindow ?: return null
        val packageName = root.packageName?.toString()
        if (packageName != CAINIAO_PACKAGE) {
            root.recycle()
            return CainiaoObservation(packageName, emptySet(), false)
        }
        val labels = mutableSetOf<String>()
        val counts = mutableSetOf<Int>()
        val stations = mutableSetOf<String>()
        val codes = mutableSetOf<String>()
        var password = false
        fun visit(node: AccessibilityNodeInfo) {
            try {
                if (node.isVisibleToUser && node.packageName?.toString() == CAINIAO_PACKAGE) {
                    if (node.isPassword) password = true
                    else if (!node.isEditable) listOfNotNull(node.text, node.contentDescription).forEach { value ->
                        val text = value.toString().trim()
                        // 仅读取页面明示的取件字段，认证输入不参与包裹识别。
                        when {
                            pickupCountText.matches(text) -> pickupCountText.matchEntire(text)?.groupValues
                                ?.drop(1)?.firstNotNullOfOrNull { it.toIntOrNull() }?.let(counts::add)
                            includePickupDetails && stationText.matches(text) -> stations.add(stationText.matchEntire(text)!!.groupValues[1])
                            includePickupDetails && pickupCodeText.matches(text) -> codes.add(pickupCodeText.matchEntire(text)!!.groupValues[1])
                            text in setOf("我的", "取包裹", "暂无待取包裹", "手机号登录", "登录/注册", "登录") -> labels.add(text)
                            text.contains(CAINIAO_SLIDER_PROMPT) -> labels.add(CAINIAO_SLIDER_PROMPT)
                            text.contains("手机号") -> labels.add("手机号")
                            text.contains("验证码") -> labels.add("验证码")
                        }
                    }
                }
                if (node.isPassword) return
                for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
            } finally {
                node.recycle()
            }
        }
        visit(root)
        return CainiaoObservation(packageName, labels, password, counts, stations, codes)
    }

    companion object {
        internal var instance by mutableStateOf<CardDockAccessibilityService?>(null)
            private set
    }
}
