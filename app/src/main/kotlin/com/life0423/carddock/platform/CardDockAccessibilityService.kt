package com.life0423.carddock.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.accessibilityservice.AccessibilityService
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.life0423.carddock.core.port.DeviceResponse

internal enum class AccessibilityServiceState { CONNECTED, ENABLED_NOT_BOUND, DISABLED }

/** 区分无障碍服务的已连接、系统已勾选但未绑定（运行异常）、未开启三种状态。 */
internal fun accessibilityServiceState(
    context: Context,
    serviceClass: Class<*>,
    connected: Boolean,
): AccessibilityServiceState {
    if (connected) return AccessibilityServiceState.CONNECTED
    val enabled = runCatching {
        Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
    }.getOrDefault(false)
    if (!enabled) return AccessibilityServiceState.DISABLED
    val services = runCatching {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    }.getOrNull().orEmpty()
    val target = ComponentName(context, serviceClass)
    val listed = services.split(':').any { entry ->
        ComponentName.unflattenFromString(entry.trim()) == target
    }
    return if (listed) AccessibilityServiceState.ENABLED_NOT_BOUND else AccessibilityServiceState.DISABLED
}

internal val pageReadingRequired = DeviceResponse.NeedsUser(
    "请在系统设置中开启「卡坞 · 页面读取」。", requiresPageReading = true,
)

/** 根据服务是否已勾选但异常解绑，返回准确的页面读取恢复提示。 */
internal fun pageReadingPrompt(context: Context): DeviceResponse.NeedsUser =
    if (accessibilityServiceState(context, CardDockAccessibilityService::class.java, CardDockAccessibilityService.instance != null) ==
        AccessibilityServiceState.ENABLED_NOT_BOUND) {
        DeviceResponse.NeedsUser(
            "「卡坞 · 页面读取」已开启但未运行，请在系统无障碍设置中关闭后重新开启。",
            requiresPageReading = true,
        )
    } else pageReadingRequired

/** 用户主动运行卡片时才观察窗口；事件回调不采集、不缓存页面。 */
class CardDockAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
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
