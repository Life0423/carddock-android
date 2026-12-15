package com.life0423.carddock.platform

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

internal sealed interface MeituanPage {
    data object OUTSIDE : MeituanPage
    data object WAITING : MeituanPage
    data object HOME : MeituanPage
    data object NEEDS_LOGIN : MeituanPage
    data object NEEDS_USER : MeituanPage
    data object NEEDS_JUMP_APPROVAL : MeituanPage
    data object OPENING_AD : MeituanPage
    data object WRONG_ORDER : MeituanPage
    data object EXPANDED : MeituanPage
    data class Verified(val fields: Map<String, String>) : MeituanPage
}

private const val DETAIL_ID = "$MEITUAN_PACKAGE:id/ifs"
private const val HEADER_ID = "$MEITUAN_PACKAGE:id/r19"
private const val EXPAND_LABEL = "配送骑手/支付方式等"
private val formatCharacters = Regex("\\p{Cf}")
private val loginLabels = setOf("登录", "手机号登录", "验证码登录", "登录/注册", "登录美团", "获取验证码", "身份核实",
    "请拖动下方滑块完成拼图", "安全验证", "切换账号", "选择账号", "切换帐号", "选择帐号")
private val manualLabels = setOf("同意", "允许", "同意并继续", "同意并授权", "授权登录", "确认支付", "立即支付", "输入支付密码")
private val orderListTitles = setOf("订单列表", "我的订单", "全部订单")
private val adLabel = Regex("""广告|关闭广告|(?:跳过广告|跳过|Skip ad|Skip)(?:\s*[（(]?\s*[0-9]{1,2}\s*[s秒]?\s*[）)]?)?""", RegexOption.IGNORE_CASE)
private val numberLabel = Regex("""(?:订单号码|订单编号|订单号)\s*[:：]?\s*([0-9*＊][0-9*＊\s]*)?""")
private val deliveryStatuses = setOf("配送中", "骑手配送中", "骑手已接单", "商家已接单", "骑手已取餐", "已送达", "订单已完成")
internal val orderStatuses = deliveryStatuses + setOf("已取消", "订单已取消", "待付款", "交易关闭", "已退款")
private val arrivalText = Regex("""预计(?:送达(?:时间)?[：:]?\s*\d{1,2}:\d{2}|\s*(?:\d{1,2}:\d{2}|\d{1,3}\s*分钟)\s*(?:内)?送达)""")
private val riderDistanceText = Regex("""(?:骑手距(?:您|你)|骑手距离(?:您|你)?)[：:]?\s*\d+(?:\.\d+)?\s*(?:公里|千米|米|km|m)""", RegexOption.IGNORE_CASE)

/** 只在本次美团窗口内核对完整订单号和状态。仅支持的路由可展开订单信息，节点不跨帧保存。 */
@Suppress("DEPRECATION")
internal fun CardDockAccessibilityService.inspectMeituanPage(orderNumber: String, allowExpansion: Boolean, delivery: Boolean = false): MeituanPage {
    val root = rootInActiveWindow ?: return MeituanPage.OUTSIDE
    val nodes = mutableListOf<OrderNode>()
    try {
        when (root.packageName?.toString()) {
            "com.vivo.appfilter", "com.android.intentresolver" -> return MeituanPage.NEEDS_JUMP_APPROVAL
            MEITUAN_PACKAGE -> Unit
            else -> return MeituanPage.OUTSIDE
        }
        fun visit(info: AccessibilityNodeInfo, parent: OrderNode?) {
            if (info.packageName?.toString() != MEITUAN_PACKAGE) {
                info.recycle()
                return
            }
            val node = OrderNode(info, parent)
            nodes += node
            parent?.children?.add(node)
            if (!node.privateField) for (index in 0 until info.childCount) info.getChild(index)?.let { visit(it, node) }
        }
        visit(root, null)
        val visible = nodes.filter { it.info.isVisibleToUser }
        if (visible.any { it.info.isPassword || it.labels.any(loginLabels::contains) }) return MeituanPage.NEEDS_LOGIN
        if (visible.any { it.labels.any(manualLabels::contains) }) return MeituanPage.NEEDS_USER
        // 启动广告可覆盖仍在无障碍树中的旧详情。只等待用户处理，不点击广告或授权按钮。
        if (visible.any { it.labels.any(adLabel::matches) }) return MeituanPage.OPENING_AD
        val numberCount = visible.sumOf { it.numberFields.size }
        if (visible.any { it.label == "外卖" } && visible.any { it.label == "我的" }) {
            return if (numberCount == 0 && visible.none { it.label == "订单信息" }) MeituanPage.HOME else MeituanPage.WAITING
        }
        // 先排除并列的订单，再按历史／配送模式筛选。否则历史模式会忽略另一笔「配送中」。
        if (visible.any { it.label in orderListTitles } || visible.count { it.label == "订单信息" } != 1 || numberCount > 1 ||
            visible.sumOf { it.labels.count(orderStatuses::contains) } != 1) return MeituanPage.WAITING

        // 旧版 12.68.402 优先走精确容器 ID；新版混淆改名后按同一订单详情结构定位，不依赖易变混淆 ID。
        val legacyDetails = nodes.filter { it.info.viewIdResourceName == DETAIL_ID }
        val section = if (legacyDetails.isNotEmpty()) {
            resolveLegacyDetail(legacyDetails, delivery)
        } else {
            resolveStructuredDetail(visible, delivery)
        }
        if (section == null) return MeituanPage.WAITING

        val infoRows = section.orderInfo.visibleSubtree().toList()
        if (allowExpansion && numberCount == 0) {
            val control = infoRows.singleOrNull { it.label == EXPAND_LABEL } ?: return MeituanPage.WAITING
            // 仅允许点击同一个「订单信息」块里的明确展开控件。
            val button = generateSequence(control) { if (it === section.orderInfo) null else it.parent }
                .firstOrNull { it.info.isClickable && it.info.isVisibleToUser && it.info.isEnabled }
            if (button != null && button.visibleSubtree().flatMap { it.labels }.all { it == EXPAND_LABEL || it == "订单信息" } &&
                button.info.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return MeituanPage.EXPANDED
        }
        val numberNode = infoRows.singleOrNull { it.numberFields.isNotEmpty() } ?: return MeituanPage.WAITING
        val observedNumber = extractOrderNumber(numberNode, section.orderInfo) ?: return MeituanPage.WAITING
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
    val detail = details.singleOrNull()?.takeIf { it.info.isVisibleToUser } ?: return null
    val rows = detail.visibleSubtree()
    val header = rows.singleOrNull { it.info.viewIdResourceName == HEADER_ID } ?: return null
    val headerText = header.visibleSubtree().map { it.label }.filter(String::isNotEmpty).toSet()
    val status = headerText.singleOrNull { matchesOrderStatus(it, delivery) } ?: return null
    val orderInfo = rows.singleOrNull { it.label == "订单信息" }?.parent ?: return null
    return OrderDetailSection(status, headerText, orderInfo)
}

/**
 * 新版美团（如 12.71.202）混淆 ID 变更后，按唯一的状态与订单信息定位详情。
 * 配送字段只取状态所在的局部头部，不从详情正文补齐。
 */
private fun resolveStructuredDetail(visible: List<OrderNode>, delivery: Boolean): OrderDetailSection? {
    val infoLabel = visible.singleOrNull { it.label == "订单信息" } ?: return null
    val statusNode = visible.singleOrNull { matchesOrderStatus(it.label, delivery) } ?: return null
    val commonAncestor = lowestCommonAncestor(infoLabel, statusNode) ?: return null
    // 仅共享窗口根节点不足以证明同单，例如切页时新旧两个页面同时在树上。
    if (commonAncestor.parent == null || commonAncestor === statusNode || commonAncestor === infoLabel) return null
    val orderInfo = findOrderInfoContainer(infoLabel, commonAncestor) ?: return null
    // 12.71.202 样例中，状态上方可能多包一层标题容器。
    val headerContainer = generateSequence(statusNode.parent?.takeUnless { it === commonAncestor }) { parent ->
        parent.parent?.takeUnless { it === commonAncestor }
    }.take(2).lastOrNull() ?: statusNode
    if (headerContainer.parent !== commonAncestor) return null
    // 通常状态头和信息区并列。dev 的 ii7 样例中，信息区单独包在同一详情的 kr1 列表里。
    val list = orderInfo.parent ?: return null
    if (list !== commonAncestor && !(commonAncestor.info.viewIdResourceName == "$MEITUAN_PACKAGE:id/ii7" &&
            headerContainer.info.viewIdResourceName == "$MEITUAN_PACKAGE:id/sur" &&
            list.info.viewIdResourceName == "$MEITUAN_PACKAGE:id/kr1" && list.parent === commonAncestor)) return null
    val headerTexts = headerContainer.visibleSubtree().map { it.label }.filter(String::isNotEmpty).toSet()
    return OrderDetailSection(statusNode.label, headerTexts, orderInfo)
}

private fun matchesOrderStatus(label: String, delivery: Boolean): Boolean =
    if (delivery) label in deliveryStatuses else label == "订单已完成"

/** 沿「订单信息」标题向上最多查找两层（不越过详情公共祖先），定位包含订单号码或展开控件的区块容器。 */
private fun findOrderInfoContainer(infoLabel: OrderNode, boundary: OrderNode): OrderNode? {
    return generateSequence(infoLabel.parent) { it.parent }.takeWhile { it !== boundary }.take(2).firstOrNull { box ->
        box.visibleSubtree().any { it.numberFields.isNotEmpty() || it.label == EXPAND_LABEL }
    }
}

/** 在「订单号码」所在行（必要时向上一层但不越过订单信息区块）中提取唯一合法订单号。 */
private fun extractOrderNumber(numberNode: OrderNode, orderInfo: OrderNode): String? {
    val row = numberNode.parent ?: return null
    val inline = numberNode.numberFields.single().groupValues[1].filterNot(Char::isWhitespace)
    if (row === orderInfo && inline.isEmpty()) return null
    // 只有纯标签包装层可以上移。号码被遮挡时，旁边「原订单号」的完整数字不属于本单。
    val box = if (inline.isEmpty() && row.labels.isEmpty() && row.children.singleOrNull() === numberNode) {
        row.parent?.takeUnless { it === orderInfo } ?: return null
    } else row
    val values = box.visibleSubtree().flatMap { it.labels }
        .filterNot { numberLabel.matches(it) || it == "复制" }
        .map { it.filterNot(Char::isWhitespace) }.toList()
    if (inline.isNotEmpty()) return inline.takeIf { meituanOrderNumberPattern.matches(it) &&
        values.none { value -> meituanOrderNumberPattern.matches(value) && value != inline } }
    return values.singleOrNull()?.takeIf(meituanOrderNumberPattern::matches)
}

/** 计算同一棵树中两个节点的最近公共祖先。 */
private fun lowestCommonAncestor(first: OrderNode, second: OrderNode): OrderNode? {
    val ancestors = generateSequence(first) { it.parent }.toSet()
    return generateSequence(second) { it.parent }.firstOrNull { it in ancestors }
}

private class OrderNode(val info: AccessibilityNodeInfo, val parent: OrderNode?) {
    val children = mutableListOf<OrderNode>()
    val privateField = info.isPassword || info.isEditable || (Build.VERSION.SDK_INT >= 34 && info.isAccessibilityDataSensitive)
    val labels = if (privateField || !info.isVisibleToUser) emptyList() else listOfNotNull(info.text, info.contentDescription)
        .map { it.toString().replace(formatCharacters, "").trim() }.filter(String::isNotEmpty).distinct()
    val label = labels.firstOrNull().orEmpty()
    // 文本与无障碍描述可能分别声明订单号。冲突时不能仅采用排在前面的值。
    val numberFields = labels.mapNotNull(numberLabel::matchEntire)

    fun visibleSubtree(): Sequence<OrderNode> = sequence {
        if (info.isVisibleToUser) yield(this@OrderNode)
        for (child in children) yieldAll(child.visibleSubtree())
    }
}
