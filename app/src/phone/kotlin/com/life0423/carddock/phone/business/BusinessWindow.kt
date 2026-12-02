package com.life0423.carddock.phone.business

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.platform.MEITUAN_PACKAGE

/** 仅在主动试运行中采样指定包。离开来源时只返回包名，密码控件始终不读。 */
@Suppress("DEPRECATION")
internal fun CardDockAccessibilityService.observeDetail(expected: String, project: (String) -> String = { it }): DetailWindow? {
    val root = rootInActiveWindow ?: return null
    val source = root.packageName?.toString()
    val nodes = mutableListOf<DetailNode>()
    var password = false
    fun read(node: AccessibilityNodeInfo, parent: Int) {
        try {
            if (node.packageName?.toString() != expected) return
            if (node.isPassword) {
                password = true
                return
            }
            val index = nodes.size
            val visible = node.isVisibleToUser
            val searchField = expected == "com.taobao.taobao" && node.viewIdResourceName == "$expected:id/searchEdit"
            val text = if (visible && (!node.isEditable || searchField)) (node.text ?: node.contentDescription)?.toString().orEmpty()
                .replace(formatCharacters, "").trim() else ""
            nodes += DetailNode(parent, node.viewIdResourceName, node.className?.toString(), project(text),
                visible, Rect().also(node::getBoundsInScreen), node.isScrollable, node.isSelected,
                node.isClickable, node.isCheckable, node.isChecked)
            for (i in 0 until node.childCount) node.getChild(i)?.let { read(it, index) }
        } finally { node.recycle() }
    }
    read(root, -1)
    return DetailWindow(source, nodes, password)
}

/** 仅执行已核对的可见菜单、筛选或详情导航，每次重新匹配包名、文字及位置。 */
@Suppress("DEPRECATION")
internal fun CardDockAccessibilityService.tapDetail(expected: String, target: DetailNode, area: Rect? = null): Boolean {
    val box = target.bounds ?: return false
    val root = rootInActiveWindow ?: return false
    try {
        if (root.packageName?.toString() != expected) return false
        val hits = root.findAccessibilityNodeInfosByText(target.label)
        try {
            val hit = hits.singleOrNull {
                it.packageName?.toString() == expected && it.isVisibleToUser &&
                    (it.text ?: it.contentDescription)?.toString()?.replace(formatCharacters, "")?.trim() == target.label &&
                    Rect().also(it::getBoundsInScreen) == box
            } ?: return false
            var current: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(hit)
            while (current != null) {
                val node = current
                try {
                    val bounds = Rect().also(node::getBoundsInScreen)
                    if (area != null && !area.contains(bounds)) return false
                    if (bounds.height() > box.height() * 6 || bounds.width() > box.width() * 6) return false
                    if (node.isClickable && node.isEnabled) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    current = node.parent
                } finally { node.recycle() }
            }
        } finally { hits.forEach { it.recycle() } }
    } finally { root.recycle() }
    return false
}

/** 安卓可能把筛选状态放在文字的可选父控件；控件未表达选中状态时交还用户。 */
internal fun DetailWindow.filterSelection(target: DetailNode): Boolean? {
    if (source != MEITUAN_PACKAGE || isLogin() || nodes.none { it.visible && it.label == "订单筛选" }) return null
    val index = nodes.indexOfFirst { it.visible && it.label == target.label && it.bounds == target.bounds }
    if (index < 0) return null
    return generateSequence(index) { nodes[it].parent.takeIf { parent -> parent >= 0 } }
        .map(nodes::get).takeWhile { (it.bounds?.height() ?: 0) <= (target.bounds?.height() ?: 0) * 4 }
        .firstOrNull { it.checkable || it.selected }?.let { it.checked || it.selected }
}
