package com.life0423.carddock.platform.routes

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.Display
import com.life0423.carddock.core.model.PageNavigationStep

/** 一次观察只针对所选屏最上层的来源窗口。编辑、认证以及有歧义的文字不作为导航操作。 */
internal class RouteWindow(
    val title: String?,
    val labels: Set<String>,
    val headings: Set<String>,
    val actions: Map<String, AccessibilityNodeInfo>,
    val scrolls: Map<PageNavigationStep, AccessibilityNodeInfo>,
    val fields: Map<String, String>,
    val openingAdSkip: AccessibilityNodeInfo?,
) {
    fun perform(step: PageNavigationStep): Boolean = (step.windowTitle == null || title == step.windowTitle) && when (step.scrollForward) {
        null -> actions[step.label]?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        true -> scrolls[step.copy(windowTitle = null)]?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        false -> scrolls[step.copy(windowTitle = null)]?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    } == true

    companion object {
        private val skipLabel = Regex("""(?:跳过广告|跳过|Skip ad|Skip)(?:\s*[（(]?\s*\d{1,2}\s*[s秒]?\s*[）)]?)?""", RegexOption.IGNORE_CASE)

        internal fun isAdSkip(label: String, viewId: String): Boolean = skipLabel.matches(label) &&
            (label.startsWith("跳过广告") || label.startsWith("Skip ad", ignoreCase = true) ||
                listOf("splash", "ad_skip", "skip_ad").any { it in viewId.substringAfterLast('/').lowercase() })
        private val privateAction = Regex(
            "登录|登陆|注册|验证码|密码|支付|付款|下单|购买|删除|清除|提交|发送|授权|允许|卸载|" +
                "sign.?in|log.?in|password|verification code|pay\\b|buy\\b|purchase|delete|erase|submit|send\\b|allow|uninstall",
            RegexOption.IGNORE_CASE,
        )

        fun read(service: AccessibilityService, display: Int, source: String, fieldId: String? = null): RouteWindow? {
            val windows = if (Build.VERSION.SDK_INT >= 30) service.windowsOnAllDisplays[display].orEmpty()
                else if (display == Display.DEFAULT_DISPLAY) service.windows else return null
            if (windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
                    it.type == AccessibilityWindowInfo.TYPE_SYSTEM && (it.isActive || it.isFocused) }) return null
            val window = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .maxByOrNull { it.layer } ?: return null
            val root = window.root ?: return null
            return fromRoot(root, window.title?.toString(), source, fieldId)
        }

        internal fun fromRoot(root: AccessibilityNodeInfo, title: String?, source: String, fieldId: String? = null,
                              manualControls: Boolean = false): RouteWindow? {
            if (root.packageName?.toString() != source) return null
            val labels = mutableSetOf<String>()
            val headings = mutableSetOf<String>()
            val byLabel = mutableMapOf<String, MutableSet<AccessibilityNodeInfo>>()
            // Files 的一行由可点击布局和独立的标题节点构成。只能用唯一的子标题给无名按钮命名。
            val childNames = if (manualControls) mutableMapOf<AccessibilityNodeInfo, MutableSet<String>>() else null
            val scrolls = mutableMapOf<PageNavigationStep, MutableSet<AccessibilityNodeInfo>>()
            val fields = mutableMapOf<String, String>()
            val adSkips = mutableSetOf<AccessibilityNodeInfo>()
            val seenIds = mutableSetOf<String>()
            var locked = false

            fun collect(node: AccessibilityNodeInfo, ancestor: AccessibilityNodeInfo?, list: AccessibilityNodeInfo?) {
                if (!node.isVisibleToUser || node.packageName?.toString() != source) return
                if (node.isPassword) {
                    locked = true
                    return
                }
                if (node.isEditable || node.isCheckable || Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive) return
                val id = node.viewIdResourceName
                if (fieldId != null && id != null && (id.startsWith("$source:id/") || id.startsWith("android:id/")) &&
                    (fieldId.isEmpty() || id == fieldId)) {
                    val value = (node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
                    if (!seenIds.add(id)) fields.remove(id)
                    else if (value.length in 1..512 && !privateAction.containsMatchIn(value) && !privateAction.containsMatchIn(id)) fields[id] = value
                }
                val listNode = if (node.isScrollable) node else list
                val action = if (node.isClickable) node.takeIf { it.isEnabled } else ancestor
                for (value in listOf(node.text, node.contentDescription)) {
                    val label = value?.toString()?.trim().orEmpty()
                    if (node != action && action != null && label.isNotEmpty())
                        childNames?.getOrPut(action) { mutableSetOf() }?.add(label)
                    if (label.isEmpty() || label.length > 90 || label.contains('\n') || privateAction.containsMatchIn(label)) continue
                    labels += label
                    // 部分应用在虚拟屏上只报告应用名，但仍提供真实的当前页工具栏标题。
                    if ((Build.VERSION.SDK_INT >= 28 && node.isHeading) ||
                        node.viewIdResourceName?.substringAfterLast('/') in setOf("action_bar_title", "toolbar_title", "collapsing_toolbar")) {
                        headings += label
                    }
                    if (listNode != null) {
                        for (forward in listOf(true, false)) {
                            val id = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                            if (listNode.actionList.any { it.id == id }) {
                                scrolls.getOrPut(PageNavigationStep(label, forward)) { mutableSetOf() }.add(listNode)
                            }
                        }
                    }
                    if (action != null) {
                        byLabel.getOrPut(label) { mutableSetOf() }.add(action)
                        if (isAdSkip(label, id.orEmpty()) || isAdSkip(label, action.viewIdResourceName.orEmpty())) adSkips += action
                    }
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, action, listNode) }
            }
            collect(root, null, null)
            if (locked) return null
            return RouteWindow(title?.trim()?.takeIf { it.isNotEmpty() && it.length <= 90 }, labels, headings, byLabel.mapNotNull { (label, matches) ->
                val button = matches.singleOrNull() ?: return@mapNotNull null
                if (manualControls) {
                    val names = listOfNotNull(button.text, button.contentDescription).map { it.toString().trim() }.filter { it.isNotEmpty() }
                    if (if (names.isEmpty()) childNames?.get(button)?.singleOrNull() != label else label !in names) return@mapNotNull null
                }
                label to button
            }.toMap(), scrolls.mapNotNull { (step, matches) ->
                matches.singleOrNull()?.let { step to it }
            }.toMap(), fields, adSkips.singleOrNull())
        }
    }
}
