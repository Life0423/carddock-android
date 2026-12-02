package com.life0423.carddock.phone.business

import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private val countText = Regex("""(?:0|[1-9]\d{0,8}|[1-9]\d{0,2}(?:,\d{3}){1,2})\s*(?:项|个|条|件|份|张|次)?""")

/** 读取指定页签和分类的同一容器内唯一数量。导航的目标须在已识别的页签栏内。 */
internal suspend fun readVisibleCount(source: String, page: String, subject: String,
    connected: () -> Boolean, observe: () -> DetailWindow?, tap: (DetailNode, android.graphics.Rect) -> Boolean,
): DeviceResponse {
    var switched = false
    var waiting = "没有读到来源页面。"
    return withTimeoutOrNull(35000) {
        while (connected()) {
            delay(250)
            val window = observe() ?: continue
            if (window.password) return@withTimeoutOrNull DeviceResponse.NeedsUser("请先在来源应用完成登录。")
            val nodes = window.nodes
            fun lineage(index: Int) = generateSequence(index) { nodes[it].parent.takeIf { parent -> parent >= 0 } }
            // 同组同类标签里须有唯一选中项。内容区的 navigation_host 不能授权点击普通文本。
            waiting = "未找到可核验的同名导航页签。"
            val tabs = nodes.indices.filter { i ->
                val id = nodes[i].id.orEmpty().substringAfterLast('/').lowercase()
                nodes[i].visible && nodes[i].role == "android.widget.TextView" && nodes[i].label == page &&
                    (("navigation" in id && "item" in id) || id.startsWith("tab_") || id.endsWith("_tab"))
            }
            val tab = tabs.singleOrNull() ?: continue
            fun group(index: Int) = lineage(index).drop(1).firstOrNull {
                val id = nodes[it].id.orEmpty().substringAfterLast('/').lowercase()
                ("navigation" in id || "tab" in id) && "item" !in id && "label" !in id
            }
            val bar = group(tab) ?: continue
            val peers = nodes.indices.filter { nodes[it].visible && nodes[it].id == nodes[tab].id && group(it) == bar }
            if (peers.map { nodes[it].label }.distinct().size < 2) continue
            waiting = "无法确认当前选中的导航页签。"
            val selected = peers.singleOrNull { i -> lineage(i).takeWhile { it != bar }.any { nodes[it].selected } } ?: continue
            if (tab != selected) {
                waiting = if (switched) "已点选页签，但来源未显示为已选中。" else "未能点选指定的导航项。"
                val cell = lineage(tab).takeWhile { it != bar }.lastOrNull { ancestor ->
                    peers.none { it != tab && ancestor in lineage(it) }
                }?.let { nodes[it].bounds } ?: continue
                if (!switched) switched = tap(nodes[tab], cell)
                continue
            }
            waiting = "页面中未找到指定分类。"
            val visible = nodes.indices.filter { nodes[it].visible && nodes[it].parent >= 0 }
            val exact = visible.filter { nodes[it].label == subject }
            val values = exact.flatMap { label ->
                val siblings = visible.filter { nodes[it].parent == nodes[label].parent && nodes[it].label.isNotBlank() }
                val otherLabels = siblings.filter { it != label && !countText.matches(nodes[it].label) }
                val owned = if (otherLabels.isEmpty()) siblings else
                    siblings.dropWhile { it != label }.drop(1).takeWhile { it !in otherLabels }
                owned.filter { it != label && countText.matches(nodes[it].label) }
            }
            if (values.isEmpty()) continue
            val value = values.singleOrNull() ?: return@withTimeoutOrNull DeviceResponse.NeedsUser("无法唯一核对分类的数量。")
            return@withTimeoutOrNull DeviceResponse.Ready(DeviceSnapshot(source, COUNT_TARGET, mapOf("quantity" to nodes[value].label), "本机页面核验"))
        }
        DeviceResponse.NeedsUser("卡坞离开前台或页面读取中断。")
    } ?: DeviceResponse.NeedsUser(waiting)
}

internal const val COUNT_TARGET = "visible-count"
