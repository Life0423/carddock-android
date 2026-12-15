package com.life0423.carddock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.GuidedComparison
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.chapterNumber
import com.life0423.carddock.demo.DELIVERY_SOURCE
import com.life0423.carddock.demo.EXPRESS_SOURCE
import com.life0423.carddock.demo.TRAVEL_SOURCE
import com.life0423.carddock.platform.*
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.ui.theme.DockColors

private val pickupCount = Regex("[0-9]{1,3}")
private val guidedPickup = Regex("""待取件数\s*[:：]\s*([0-9]{1,3})(?:\s*件)?""")
private val shelfCount = Regex("匹配 ([0-9]{1,4}) 本")
private val departureTime = Regex("[0-2][0-9]:[0-5][0-9]")

/** 分栏显示的待取数量仍保留单位标签，不带出同一快照里的取件明细。 */
internal fun CardRecord.pickupPieces(): Int? = when (rule?.sourceId) {
    CAINIAO_PACKAGE -> snapshot?.fields?.singleOrNull { it.key == "count" }?.value?.takeIf(pickupCount::matches)?.toInt()
    PAGE_FIELD_SOURCE -> if (guidedComparison == GuidedComparison.FIELD_CHANGE) {
        snapshot?.fields?.singleOrNull { it.key == "value" }?.value?.trim()
            ?.let(guidedPickup::matchEntire)?.groupValues?.get(1)?.toInt()
    } else null
    else -> null
}

/** 卡面只摘取有明确含义的状态和数量。任意页面字段、助手原文、取件码和地址仅在详情内展示。 */
internal fun CardRecord.faceSummary(): String {
    val values = snapshot ?: return "尚未核验"
    fun field(key: String) = values.fields.singleOrNull { it.key == key }?.value
    val status = field("status")
    val summary = when (rule?.sourceId) {
        CAINIAO_PACKAGE -> {
            val count = pickupPieces()
            when {
                count == 0 || status == "暂无待取包裹" -> "暂无待取包裹"
                count != null -> "$count 件待取"
                else -> null
            }
        }
        EXPRESS_SOURCE -> status?.takeIf { it == "待取件" || it == "已取件" }
        DELIVERY_SOURCE, MEITUAN_PACKAGE -> status?.takeIf { it in orderStatuses }
        TRAVEL_SOURCE -> field("departure")?.takeIf(departureTime::matches)?.let { "$it 出发" }
        FANQIE_PACKAGE -> shelfCount.find(field("scope").orEmpty())?.value
            ?: if (field("books") == "书架暂无书籍") "书架暂无书籍" else null
        else -> when (guidedComparison) {
            GuidedComparison.LATEST_CHAPTER -> field("value")?.let(::chapterNumber)?.let { "最新第 $it 章" }
            GuidedComparison.FIELD_CHANGE -> pickupPieces()?.let { if (it == 0) "暂无待取包裹" else "$it 件待取" }
                ?: when (field("comparison")) {
                "字段已变化" -> "字段已变化"
                "与上次相同" -> "与上次相同"
                else -> null
            }
            null -> null
        }
    }
    return summary ?: "已核验 · 查看详情"
}

/** 来源提醒和已核验的变化使用不同的无障碍名称，红点本身不显示推测的数量。 */
internal enum class CardDot(val label: String) {
    Notification("有新通知，尚未核实"), Result("核验结果有变化")
}

/** 未核验的通知只改变提示，核验失败时明确标出仍在显示上次结果。 */
internal fun CardRecord.summaryLine(dot: CardDot?): String = when {
    dot == CardDot.Notification -> "有新通知 · 待核实"
    refreshPendingAt != null || latestPhase() !in listOf(RunPhase.SUCCEEDED, RunPhase.IDLE) -> "上次 · ${faceSummary()}"
    else -> faceSummary()
}

/** 卡面和详情按同一份快照消除过期提醒，通知绝不覆盖之后完成的核验。 */
internal fun CardRecord.awaitingVerification(post: Long): Boolean = post > (snapshot?.fetchedAt ?: 0L)

@Composable
internal fun CardRecord.cardDot(): CardDot? {
    val signals = LocalCardSignals.current
    val reading = signals?.linked(this) ?: this
    val notice = signals?.option(this)
    return when {
        notice?.unread == true && reading.awaitingVerification(notice.lastPost) -> CardDot.Notification
        reading.unreadResult -> CardDot.Result
        else -> null
    }
}

@Composable
internal fun CardDot.Mark() {
    Box(Modifier.size(8.dp).background(Color(0xFFE4503B), CircleShape).semantics { contentDescription = label })
}

@Composable
internal fun FaceTitle(title: String, style: TextStyle, dot: CardDot?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.weight(1f, fill = false), style = style, color = DockColors.Text,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        dot?.Mark()
    }
}
