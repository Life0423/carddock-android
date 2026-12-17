package com.life0423.carddock.platform.routes

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.Display
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute

/** 只报告可以从前台包名或明确广告标识确认的阻碍。系统弹窗、输入法及受保护窗口仍返回不可读。 */
internal enum class RouteBlock { OTHER_APP, AD }

/** 一次观察只针对所选屏最上层的来源窗口。编辑、认证以及有歧义的文字不作为导航操作。 */
internal class RouteWindow(
    val title: String?,
    val labels: Set<String>,
    val headings: Set<String>,
    val actions: Map<String, AccessibilityNodeInfo>,
    val scrolls: Map<PageNavigationStep, AccessibilityNodeInfo>,
    val fields: Map<String, String>,
    val tabs: Map<String, Boolean>,
    val objectInListRow: Boolean = false,
    val matchedObject: String? = null,
    val objectDisplay: String? = null,
    val objectCount: Int = 0,
    val objectTexts: Set<String> = emptySet(),
    val pageLabels: Set<String> = emptySet(),
) {
    val objectFound get() = matchedObject != null

    /** 只有本次唯一核对过的对象才能替代展示格式。第二个标识必须独立于列表中的对象和读数。 */
    fun matches(route: PageRoute, expected: String?): Boolean {
        if (expected != matchedObject) return false
        val second = route.secondLabel
        if (expected != null && second != null && second !in pageLabels) return false
        val markers = if (expected == null) labels else pageLabels + expected
        return route.matches(title, markers, headings, tabs)
    }

    fun perform(step: PageNavigationStep): Boolean = (step.windowTitle == null || title == step.windowTitle) && when (step.scrollForward) {
        null -> when {
            step.isTab && step.label !in tabs -> false
            step.isTab && tabs[step.label] == true -> true
            else -> actions[step.label]?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        true -> scrolls[step.copy(windowTitle = null)]?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        false -> scrolls[step.copy(windowTitle = null)]?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    } == true

    companion object {
        private val skipLabel = Regex("""(?:跳过广告|跳过|Skip ad|Skip)(?:\s*[（(]?\s*\d{1,2}\s*[s秒]?\s*[）)]?)?""", RegexOption.IGNORE_CASE)
        private val adCountdown = Regex("""(?:(?:广告(?:剩余)?|跳过)\s*\d{1,2}\s*[s秒]|\d{1,2}\s*[s秒]\s*后跳过(?:广告)?)""", RegexOption.IGNORE_CASE)
        private val adControl = Regex("""(?:^|_)(?:splash|ad_skip|skip_ad)(?:_|$)""", RegexOption.IGNORE_CASE)

        internal fun isAdSkip(label: String, viewId: String): Boolean = skipLabel.matches(label) &&
            (label.startsWith("跳过广告") || label.startsWith("Skip ad", ignoreCase = true) ||
                adControl.containsMatchIn(viewId.substringAfterLast('/')))
        private val privateAction = Regex(
            "登录|登陆|注册|验证码|密码|支付|付款|下单|购买|删除|清除|提交|发送|授权|允许|卸载|" +
                "sign.?in|log.?in|password|verification code|pay\\b|buy\\b|purchase|delete|erase|submit|send\\b|allow|uninstall",
            RegexOption.IGNORE_CASE,
        )

        private val tabClasses = setOf("TabWidget", "TabLayout", "TabView", "Tab", "BottomNavigationView",
            "NavigationBarItemView", "BottomNavigationItemView", "BottomNavigationMenuView")
        private val tabRoles = setOf("tab", "标签页", "标签", "选项卡")
        private data class TabLabel(val name: String, val selected: Boolean, val semantic: Boolean, val id: String?,
            val bounds: Rect, val action: AccessibilityNodeInfo?, val isText: Boolean, val parent: AccessibilityNodeInfo?)

        /** 标签可能借用祖先的点击动作，需保留标签本身的来源才能区分重复描述与独立入口。 */
        private class ActionMatch(val node: AccessibilityNodeInfo, val action: AccessibilityNodeInfo,
            val parent: AccessibilityNodeInfo?, val crossesScroll: Boolean)

        private fun isPrivateControl(node: AccessibilityNodeInfo) =
            privateAction.containsMatchIn(node.viewIdResourceName.orEmpty().replace('_', ' ')) ||
                privateAction.containsMatchIn(node.text ?: "") || privateAction.containsMatchIn(node.contentDescription ?: "")

        private fun uniqueAction(label: String, matches: List<ActionMatch>): AccessibilityNodeInfo? {
            val first = matches.first().action
            if (matches.all { it.action == first }) {
                if (isPrivateControl(first)) return null
                if (matches.any { it.node == first }) return first
                // 内部按钮禁用或消失后，外壳的朗读说明可能是唯一剩余标签。它只描述自身区域，
                // 不能借给更大的祖先。普通行标题仍能命名同一滚动区域内的可点击行。
                for (match in matches) {
                    if (match.crossesScroll || !match.node.isEnabled || isPrivateControl(match.node)) return null
                    if (match.node.contentDescription?.toString()?.trim() == label) {
                        val area = Rect().also(match.node::getBoundsInScreen)
                        if (area.isEmpty || area != Rect().also(first::getBoundsInScreen)) return null
                    }
                }
                return first
            }

            // 非点击外壳与内部按钮有时重复声明同一个名称。只排除外壳借来的大容器动作，
            // 不按屏幕位置合并兄弟节点，也不在两个自带名称的可点击入口间猜测。
            val button = matches.singleOrNull { it.node == it.action } ?: return null
            val wrapper = matches.singleOrNull { it.action != button.action } ?: return null
            if (wrapper.node != button.parent || !wrapper.node.isEnabled) return null
            for (node in listOf(wrapper.node, button.node)) {
                if (isPrivateControl(node) ||
                    listOfNotNull(node.text, node.contentDescription).any { it.isNotBlank() && it.toString().trim() != label }) return null
            }
            val bounds = Rect().also(button.node::getBoundsInScreen)
            if (bounds.isEmpty || bounds != Rect().also(wrapper.node::getBoundsInScreen)) return null
            val container = Rect().also(wrapper.action::getBoundsInScreen)
            return button.action.takeIf { container != bounds && container.contains(bounds) }
        }

        /** 同一基线上的显式标签优先。未声明角色时，仅采信底边同排、具有唯一选中态的兄弟入口或同资源 ID 标签。 */
        private fun navigationTabs(nodes: List<TabLabel>, window: Rect,
            actions: Map<String, AccessibilityNodeInfo>): Map<String, Boolean> {
            for (seed in nodes.sortedWith(compareByDescending<TabLabel> { it.semantic }.thenByDescending { it.selected }
                .thenByDescending { it.bounds.centerY() })) {
                if (!seed.semantic && (!seed.selected || window.isEmpty ||
                        seed.bounds.centerY() < window.bottom - window.height() / 6)) continue
                val aligned = nodes.filter {
                    it.semantic == seed.semantic && (seed.semantic || (seed.id != null && it.id == seed.id) ||
                        (seed.parent != null && it.parent == seed.parent && it.isText == seed.isText)) &&
                        kotlin.math.abs(it.bounds.centerY() - seed.bounds.centerY()) <= minOf(it.bounds.height(), seed.bounds.height()) / 2
                }
                // Material 标签可在同一按钮上同时暴露外层说明和可见文字；展示内层文字一次。
                val row = aligned.groupBy { it.action ?: it }.values.map { labels ->
                    labels.firstOrNull { it.isText } ?: labels.first()
                }.sortedBy { it.bounds.left }
                if (row.size < 2 || row.count { it.selected } > 1 || row.distinctBy { it.name }.size != row.size ||
                    row.zipWithNext().any { (a, b) -> a.bounds.right > b.bounds.left }) continue
                if (!seed.semantic && row.last().bounds.centerX() - row.first().bounds.centerX() < window.width() / 2) continue
                val available = row.filter { it.selected || (it.action != null && actions[it.name] == it.action) }
                if (available.size >= 2) return available.associate { it.name to it.selected }
            }
            return emptyMap()
        }

        fun read(service: AccessibilityService, display: Int, source: String, fieldId: String? = null, objectLabel: String? = null,
                 blocked: (RouteBlock) -> Unit = {}): RouteWindow? {
            val windows = if (Build.VERSION.SDK_INT >= 30) service.windowsOnAllDisplays[display].orEmpty()
                else if (display == Display.DEFAULT_DISPLAY) service.windows else return null
            if (windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
                    it.type == AccessibilityWindowInfo.TYPE_SYSTEM && (it.isActive || it.isFocused) }) return null
            val window = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .maxByOrNull { it.layer } ?: return null
            val root = window.root ?: return null
            // 过渡窗口只核对包名，不读取其他应用的标题或控件，也不查找其下层的来源窗口。
            val owner = root.packageName?.toString() ?: return null
            if (owner != source) {
                blocked(RouteBlock.OTHER_APP)
                return null
            }
            return fromRoot(root, window.title?.toString(), source, fieldId, objectLabel = objectLabel, blocked = blocked)
        }

        internal fun fromRoot(root: AccessibilityNodeInfo, title: String?, source: String, fieldId: String? = null,
                              manualControls: Boolean = false, objectLabel: String? = null,
                              blocked: (RouteBlock) -> Unit = {}): RouteWindow? {
            if (root.packageName?.toString() != source) return null
            val labels = mutableSetOf<String>()
            val headings = mutableSetOf<String>()
            val byLabel = mutableMapOf<String, MutableList<ActionMatch>>()
            // Files 的一行由可点击布局和独立的标题节点构成。只能用唯一的子标题给无名按钮命名。
            val childNames = if (manualControls) mutableMapOf<AccessibilityNodeInfo, MutableSet<String>>() else null
            val scrolls = mutableMapOf<PageNavigationStep, MutableSet<AccessibilityNodeInfo>>()
            // 同一个字段 ID 可以在其他书行中重复。交接读取只接受目标文字所属的那一行。
            val fieldsByRow = mutableMapOf<AccessibilityNodeInfo?, MutableMap<String, String>>()
            val idsByRow = mutableMapOf<AccessibilityNodeInfo?, MutableSet<String>>()
            val expected = objectLabel?.trim()?.removeSurrounding("《", "》")?.trim()?.takeIf { it.isNotEmpty() }
            val objectRows = mutableListOf<Pair<AccessibilityNodeInfo?, String>>()
            val pageLabels = mutableSetOf<String>()
            val textsByRow = mutableMapOf<AccessibilityNodeInfo?, MutableSet<String>>()
            var adVisible = false
            val windowBounds = Rect().also(root::getBoundsInScreen)
            val tabLabels = mutableListOf<TabLabel>()
            var locked = false

            fun collect(node: AccessibilityNodeInfo, ancestor: AccessibilityNodeInfo?, list: AccessibilityNodeInfo?,
                        inTabs: Boolean, selectedItem: Boolean, parent: AccessibilityNodeInfo?, inheritedRow: AccessibilityNodeInfo?,
                        inheritedAcrossScroll: Boolean = false) {
                if (!node.isVisibleToUser || node.packageName?.toString() != source) return
                if (node.isPassword) {
                    locked = true
                    return
                }
                if (node.isEditable || Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive) return
                val tab = inTabs || node.className?.toString()?.substringAfterLast('.')?.substringAfterLast('$') in tabClasses ||
                    node.extras.getCharSequence("AccessibilityNodeInfo.roleDescription")?.toString()?.lowercase() in tabRoles
                if (node.isCheckable && !tab) return
                val selected = selectedItem || node.isSelected || node.collectionItemInfo?.isSelected == true ||
                    (tab && node.isCheckable && node.isChecked)
                val row = if (objectLabel != null && (node.collectionItemInfo != null || parent?.collectionInfo != null ||
                    parent?.className?.toString()?.substringAfterLast('.') in setOf("GridView", "ListView", "RecyclerView"))) node else inheritedRow
                val id = node.viewIdResourceName
                val values = listOfNotNull(node.text, node.contentDescription).map { it.toString().trim() }.distinct()
                // 朗读说明不能覆盖可见的另一个名称。同一节点只计一次，不合并不同节点的同名对象。
                val readableId = !privateAction.containsMatchIn(id.orEmpty())
                val primary = values.firstOrNull { it.isNotEmpty() }.orEmpty()
                val identity = if (expected == null || !readableId || primary.length !in 1..90 ||
                    privateAction.containsMatchIn(primary)) null else displayedObject(primary).takeIf {
                    primary == objectLabel || it.name == expected
                }
                if (identity != null) {
                    objectRows += row to primary
                    identity.chapter?.let { textsByRow.getOrPut(row) { mutableSetOf() }.add(it) }
                }
                if (fieldId != null && id != null && (id.startsWith("$source:id/") || id.startsWith("android:id/")) &&
                    (fieldId.isEmpty() || id == fieldId)) {
                    val value = if (identity == null) values.firstOrNull().orEmpty() else identity.chapter.orEmpty()
                    val fields = fieldsByRow.getOrPut(row) { mutableMapOf() }
                    if (!idsByRow.getOrPut(row) { mutableSetOf() }.add(id)) fields.remove(id)
                    else if (value.length in 1..512 && !privateAction.containsMatchIn(value) && readableId) fields[id] = value
                }
                val listNode = if (node.isScrollable) node else list
                val action = if (node.isClickable) node.takeIf { it.isEnabled } else ancestor
                val crossesScroll = !node.isClickable && (inheritedAcrossScroll || node.isScrollable)
                val tabName = (node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription)?.toString()?.trim()
                for (label in values) {
                    if (node != action && action != null && label.isNotEmpty())
                        childNames?.getOrPut(action) { mutableSetOf() }?.add(label)
                    if (label.isEmpty() || label.length > 90 || privateAction.containsMatchIn(label)) continue
                    if (isAdSkip(label, id.orEmpty()) || isAdSkip(label, action?.viewIdResourceName.orEmpty()) ||
                        adCountdown.matches(label)) adVisible = true
                    if ('\n' in label) continue
                    labels += label
                    if (objectLabel != null && identity == null && readableId) {
                        textsByRow.getOrPut(row) { mutableSetOf() }.add(label)
                        if (row == null) pageLabels += label
                    }
                    if (label == tabName && (action != null || selected) && (tab || listNode == null)) {
                        val bounds = Rect().also(node::getBoundsInScreen)
                        if (!bounds.isEmpty && (tab || bounds.centerY() >= windowBounds.bottom - windowBounds.height() / 6)) {
                            tabLabels += TabLabel(label, selected, tab, id, bounds, action, !node.text.isNullOrBlank(), parent)
                        }
                    }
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
                    if (action != null) byLabel.getOrPut(label) { mutableListOf() }.add(ActionMatch(node, action, parent, crossesScroll))
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let {
                    collect(it, action, listNode, tab, selected, node, row, crossesScroll)
                }
            }
            collect(root, null, null, false, false, null, null)
            if (locked) return null
            // 广告可能覆盖仍暴露控件的旧页面。无论跳过按钮是否可点，都不把窗口交给导航或读数。
            if (adVisible) {
                blocked(RouteBlock.AD)
                return null
            }
            val actions = byLabel.mapNotNull { (label, matches) ->
                val button = uniqueAction(label, matches) ?: return@mapNotNull null
                if (manualControls) {
                    val names = listOfNotNull(button.text, button.contentDescription).map { it.toString().trim() }.filter { it.isNotEmpty() }
                    if (if (names.isEmpty()) childNames?.get(button)?.singleOrNull() != label else label !in names) return@mapNotNull null
                }
                label to button
            }.toMap()
            val objectRow = objectRows.singleOrNull()?.first
            val display = objectRows.singleOrNull()?.second
            // 无列表语义时只有页标题能证明整页属于该对象，避免把相邻书的状态归给它。
            val objectFound = display != null && (objectRow != null || display in headings ||
                title != null && displayedObject(title).name == expected)
            val fields = if (objectLabel == null || objectFound) fieldsByRow[objectRow].orEmpty() else emptyMap()
            return RouteWindow(title?.trim()?.takeIf { it.isNotEmpty() && it.length <= 90 }, labels, headings, actions, scrolls.mapNotNull { (step, matches) ->
                matches.singleOrNull()?.let { step to it }
            }.toMap(), fields, navigationTabs(tabLabels, windowBounds, actions), objectRow != null,
                objectLabel.takeIf { objectFound }, display, objectRows.size,
                if (objectFound) textsByRow[objectRow].orEmpty() else emptySet(), pageLabels)
        }
    }
}
