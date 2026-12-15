package com.life0423.carddock.platform

import android.view.accessibility.AccessibilityNodeInfo
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal const val FANQIE_PACKAGE = "com.dragon.read"
private const val SHELF_TARGET = "shelf.visible.finished-unread"
internal val fanqieShelf = TemplateDefinition(
    "fanqie-finished-unread", "找完结未读书", "试运行后切到番茄书架，仅核对当前可见书目。",
    TemplateKind.READING, "从书架找出已完结且我没读过的书",
    RuleSpec(id = "fanqie-finished-unread-v1", sourceId = FANQIE_PACKAGE, targetKey = SHELF_TARGET, steps = listOf(
        RuleStep.AssertTarget(SHELF_TARGET), RuleStep.ReadField("books", "books", "完结未读书目"),
        RuleStep.RequireField("books"), RuleStep.ReadField("scope", "scope", "核验范围"),
    )),
)

internal data class ShelfRow(val title: String?, val status: String?, val progress: String?)

internal fun checkedShelf(rows: List<ShelfRow>): DeviceResponse? {
    val complete = rows.filter { it.title != null && it.status != null && it.progress != null }
    if (complete.isEmpty()) return null
    val matches = complete.filter { it.status == "完结" && it.progress == "未读过" }.mapNotNull { it.title }
    if (matches.isEmpty() && complete.size < rows.size) return null
    val books = if (matches.isEmpty()) "本页已核验书目中没有完结且未读过的书" else matches.joinToString("\n")
    return DeviceResponse.Ready(DeviceSnapshot(FANQIE_PACKAGE, SHELF_TARGET, mapOf(
        "books" to books, "scope" to "当前可见书架核验 ${complete.size} 本，匹配 ${matches.size} 本。" +
            if (rows.size > complete.size) "另有 ${rows.size - complete.size} 行字段不完整。" else "",
    ), "番茄免费小说 · 当前可见书架"))
}

/** 7.4.7.32 的书行是书架 GridView 的直接子项，推荐和筛选面板均在该网格之外。 */
@Suppress("DEPRECATION")
internal fun readShelf(root: AccessibilityNodeInfo): DeviceResponse? {
    if (root.packageName?.toString() != FANQIE_PACKAGE) return null
    val grids = root.findAccessibilityNodeInfosByViewId("$FANQIE_PACKAGE:id/l0").orEmpty()
    try {
        val grid = grids.singleOrNull { it.isVisibleToUser && it.className == "android.widget.GridView" }
            ?: return readEmptyShelf(root)
        val rows = mutableListOf<ShelfRow>()
        for (i in 0 until grid.childCount) {
            val row = grid.getChild(i) ?: continue
            try {
                if (!row.isVisibleToUser || row.isPassword || row.className != "android.view.ViewGroup" ||
                    row.viewIdResourceName != "$FANQIE_PACKAGE:id/content") continue
                fun field(id: String): String? {
                    val nodes = row.findAccessibilityNodeInfosByViewId("$FANQIE_PACKAGE:id/$id").orEmpty()
                    return try {
                        nodes.singleOrNull { it.isVisibleToUser && !it.isPassword && it.packageName?.toString() == FANQIE_PACKAGE }
                            ?.text?.toString()?.trim()?.takeIf(String::isNotEmpty)
                    } finally { nodes.forEach { it.recycle() } }
                }
                rows += ShelfRow(field("jsx"), field("jcm"), field("kc_"))
            } finally { row.recycle() }
        }
        return checkedShelf(rows)
    } finally { grids.forEach { it.recycle() } }
}

@Suppress("DEPRECATION")
private fun readEmptyShelf(root: AccessibilityNodeInfo): DeviceResponse? {
    fun AccessibilityNodeInfo.hasLabel(id: String, label: String, requireSelected: Boolean = false): Boolean {
        val nodes = findAccessibilityNodeInfosByViewId("$FANQIE_PACKAGE:id/$id").orEmpty()
        return try {
            nodes.any { it.isVisibleToUser && it.packageName?.toString() == FANQIE_PACKAGE &&
                it.className == "android.widget.TextView" && it.text?.toString() == label && (!requireSelected || it.isSelected) }
        } finally { nodes.forEach { it.recycle() } }
    }
    // 普通读取服务看到的精简节点树将空态文案和按钮直接放在书架内容区。
    val panels = root.findAccessibilityNodeInfosByViewId("$FANQIE_PACKAGE:id/hr9").orEmpty()
    try {
        val panel = panels.singleOrNull { it.isVisibleToUser && it.packageName?.toString() == FANQIE_PACKAGE } ?: return null
        if (!panel.hasLabel("dga", "书架暂无书籍") || !panel.hasLabel("azu", "去书城找书") ||
            !root.hasLabel("gev", "书架", requireSelected = true)) return null
        return DeviceResponse.Ready(DeviceSnapshot(FANQIE_PACKAGE, SHELF_TARGET, mapOf(
            "books" to "书架暂无书籍", "scope" to "当前可见书架 · 0 本",
        ), "番茄免费小说 · 当前可见书架"))
    } finally { panels.forEach { it.recycle() } }
}

@Suppress("DEPRECATION")
internal suspend fun inspectShelf(target: String, visibleOnly: Boolean = false): DeviceResponse {
    if (target != SHELF_TARGET) return DeviceResponse.Failed("未接入该番茄书架任务。")
    return withTimeoutOrNull(25_000) {
        var result: DeviceResponse? = null
        while (result == null) {
            val service = CardDockAccessibilityService.instance ?: return@withTimeoutOrNull pageReadingRequired
            service.rootInActiveWindow?.let { root -> try { result = readShelf(root) } finally { root.recycle() } }
            if (result == null && visibleOnly) return@withTimeoutOrNull DeviceResponse.NeedsUser(
                "等待番茄书架可见。", waitingForPage = true)
            if (result == null) delay(450)
        }
        result
    } ?: DeviceResponse.NeedsUser("未能核验当前书架书行。请打开番茄的书架且保持书名、完结状态和阅读进度可见，再试运行。")
}
