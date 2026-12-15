package com.life0423.carddock.platform

import android.view.accessibility.AccessibilityNodeInfo

internal sealed interface MeituanPage {
    data object WAITING : MeituanPage
    data object HOME : MeituanPage
    data object NEEDS_LOGIN : MeituanPage
    data object NEEDS_JUMP_APPROVAL : MeituanPage
    data object WRONG_ORDER : MeituanPage
    data object EXPANDED : MeituanPage
    data class Verified(val fields: Map<String, String>) : MeituanPage
}

private const val DETAIL_ID = "$MEITUAN_PACKAGE:id/ifs"
private const val HEADER_ID = "$MEITUAN_PACKAGE:id/r19"
private const val HOME_TAB_ID = "$MEITUAN_PACKAGE:id/fqa"
private val formatCharacters = Regex("\\p{Cf}")
private val loginLabels = setOf("手机号登录", "验证码登录")
private val deliveryStatuses = setOf("配送中", "骑手配送中", "骑手已接单", "商家已接单", "骑手已取餐", "已送达", "订单已完成")
private val arrivalText = Regex("""预计(?:送达(?:时间)?[：:]?\s*\d{1,2}:\d{2}|\s*(?:\d{1,2}:\d{2}|\d{1,3}\s*分钟)\s*(?:内)?送达)""")
private val riderDistanceText = Regex("""(?:骑手距(?:您|你)|骑手距离(?:您|你)?)[：:]?\s*\d+(?:\.\d+)?\s*(?:公里|千米|米|km|m)""", RegexOption.IGNORE_CASE)

/** 在同一订单详情内查找完成状态和订单号码。采样节点不传回会话层。 */
@Suppress("DEPRECATION")
internal fun CardDockAccessibilityService.inspectMeituanPage(orderNumber: String, allowExpansion: Boolean, delivery: Boolean = false): MeituanPage {
    val root = rootInActiveWindow ?: return MeituanPage.WAITING
    val nodes = mutableListOf<OrderNode>()
    try {
        when (root.packageName?.toString()) {
            "com.vivo.appfilter" -> return MeituanPage.NEEDS_JUMP_APPROVAL
            MEITUAN_PACKAGE -> Unit
            else -> return MeituanPage.WAITING
        }
        fun visit(info: AccessibilityNodeInfo, parent: OrderNode?) {
            if (info.packageName?.toString() != MEITUAN_PACKAGE) {
                info.recycle()
                return
            }
            val node = OrderNode(info, parent)
            nodes += node
            parent?.children?.add(node)
            if (!info.isPassword) for (index in 0 until info.childCount) info.getChild(index)?.let { visit(it, node) }
        }
        visit(root, null)
        val visible = nodes.filter { it.info.isVisibleToUser }
        if (visible.any { it.info.isPassword || it.label in loginLabels }) return MeituanPage.NEEDS_LOGIN

        // 旧版 12.68.402 优先走精确容器 ID；新版混淆改名后按同一订单详情结构定位，不依赖易变混淆 ID。
        val legacyDetails = visible.filter { it.info.viewIdResourceName == DETAIL_ID }
        val section = if (legacyDetails.isNotEmpty()) {
            resolveLegacyDetail(legacyDetails, delivery)
        } else {
            resolveStructuredDetail(visible, delivery)
        }
        if (section == null) {
            val isHome = visible.any { it.label == "外卖" } && visible.any { it.label == "我的" } &&
                visible.none { it.label == "订单信息" || it.label == "订单号码" }
            val hasHomeTab = visible.any { it.info.viewIdResourceName == HOME_TAB_ID && it.label == "外卖" }
            return if ((legacyDetails.isEmpty() && isHome) || hasHomeTab) MeituanPage.HOME else MeituanPage.WAITING
        }

        val infoRows = section.orderInfo.visibleSubtree().toList()
        val numberLabels = infoRows.filter { it.label == "订单号码" }
        if (numberLabels.isEmpty() && allowExpansion) {
            val control = infoRows.singleOrNull { it.label == "配送骑手/支付方式等" } ?: return MeituanPage.WAITING
            // 仅允许点击同一个「订单信息」块里的明确展开控件。
            val button = generateSequence(control) { if (it === section.orderInfo) null else it.parent }
                .firstOrNull { it.info.isClickable && it.info.isVisibleToUser && it.info.isEnabled }
            if (button?.info?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return MeituanPage.EXPANDED
        }
        val numberLabel = numberLabels.singleOrNull() ?: return MeituanPage.WAITING
        val observedNumber = extractOrderNumber(numberLabel, section.orderInfo) ?: return MeituanPage.WAITING
        if (observedNumber != orderNumber) return MeituanPage.WRONG_ORDER
        return MeituanPage.Verified(buildMap {
            put("status", section.status)
            if (delivery) {
                put("arrival", section.headerTexts.singleOrNull(arrivalText::matches).orEmpty())
                put("distance", section.headerTexts.singleOrNull(riderDistanceText::matches).orEmpty())
            }
        })
    } finally {
        if (nodes.isEmpty()) root.recycle() else nodes.forEach { it.info.recycle() }
    }
}

/** 订单详情页内已通过归属核验的状态头部与「订单信息」区块。 */
private class OrderDetailSection(
    val status: String,
    val headerTexts: Set<String>,
    val orderInfo: OrderNode,
)

/** 旧版美团（如 12.68.402）精确容器 ID 匹配，保持原有兼容行为。 */
private fun resolveLegacyDetail(details: List<OrderNode>, delivery: Boolean): OrderDetailSection? {
    val detail = details.singleOrNull() ?: return null
    val rows = detail.visibleSubtree()
    val header = rows.singleOrNull { it.info.viewIdResourceName == HEADER_ID } ?: return null
    val headerText = header.visibleSubtree().map { it.label }.filter(String::isNotEmpty).toSet()
    val status = headerText.singleOrNull { matchesOrderStatus(it, delivery) } ?: return null
    val orderInfo = rows.singleOrNull { it.label == "订单信息" }?.parent ?: return null
    return OrderDetailSection(status, headerText, orderInfo)
}

/**
 * 新版美团（如 12.71.202）混淆 ID 变更后的结构化详情核验：
 * 要求同一窗口内「订单信息」与目标状态均唯一，杜绝把订单列表或多个订单状态误认为当前详情。
 */
private fun resolveStructuredDetail(visible: List<OrderNode>, delivery: Boolean): OrderDetailSection? {
    val infoLabel = visible.singleOrNull { it.label == "订单信息" } ?: return null
    val statusNode = visible.singleOrNull { matchesOrderStatus(it.label, delivery) } ?: return null
    val commonAncestor = lowestCommonAncestor(infoLabel, statusNode) ?: return null
    val scopeNodes = commonAncestor.visibleSubtree().toList()
    if (scopeNodes.count { it.label == "订单号码" } > 1) return null
    val orderInfo = findOrderInfoContainer(infoLabel, commonAncestor) ?: return null
    // 配送态仅在状态节点附近的头部容器读取预计送达与骑手距离，且严格不越过公共祖先，避免串读商家距离或其他区域文字。
    val headerContainer = generateSequence(statusNode.parent?.takeUnless { it === commonAncestor }) { parent ->
        parent.parent?.takeUnless { it === commonAncestor }
    }.take(2).lastOrNull() ?: statusNode
    val headerTexts = headerContainer.visibleSubtree().map { it.label }.filter(String::isNotEmpty).toSet()
    return OrderDetailSection(statusNode.label, headerTexts, orderInfo)
}

private fun matchesOrderStatus(label: String, delivery: Boolean): Boolean =
    if (delivery) label in deliveryStatuses else label == "订单已完成"

/** 沿「订单信息」标题向上最多查找两层（不越过详情公共祖先），定位包含订单号码或展开控件的区块容器。 */
private fun findOrderInfoContainer(infoLabel: OrderNode, boundary: OrderNode): OrderNode? {
    val direct = infoLabel.parent ?: return null
    val candidates = listOfNotNull(direct, direct.parent?.takeUnless { it === boundary })
    return candidates.firstOrNull { box ->
        box.visibleSubtree().any { it.label == "订单号码" || it.label == "配送骑手/支付方式等" }
    } ?: direct
}

/** 在「订单号码」所在行（必要时向上一层但不越过订单信息区块）中提取唯一合法订单号。 */
private fun extractOrderNumber(numberLabel: OrderNode, orderInfo: OrderNode): String? {
    val directRow = numberLabel.parent ?: return null
    val directMatch = directRow.visibleSubtree().map { it.label.filterNot(Char::isWhitespace) }
        .singleOrNull(meituanOrderNumberPattern::matches)
    if (directMatch != null) return directMatch
    val upperRow = directRow.parent?.takeIf { directRow !== orderInfo } ?: return null
    if (upperRow.visibleSubtree().count { it.label == "订单号码" } != 1) return null
    return upperRow.visibleSubtree().map { it.label.filterNot(Char::isWhitespace) }
        .singleOrNull(meituanOrderNumberPattern::matches)
}

/** 计算同一棵树中两个节点的最近公共祖先。 */
private fun lowestCommonAncestor(first: OrderNode, second: OrderNode): OrderNode? {
    val ancestors = generateSequence(first) { it.parent }.toSet()
    return generateSequence(second) { it.parent }.firstOrNull { it in ancestors }
}

private class OrderNode(val info: AccessibilityNodeInfo, val parent: OrderNode?) {
    val children = mutableListOf<OrderNode>()
    val label: String get() = if (info.isPassword || info.isEditable) "" else (info.text ?: info.contentDescription)
        ?.toString().orEmpty().replace(formatCharacters, "").trim()

    fun visibleSubtree(): Sequence<OrderNode> = sequence {
        if (info.isVisibleToUser) yield(this@OrderNode)
        for (child in children) yieldAll(child.visibleSubtree())
    }
}
