package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.data.LocalSpace
import java.math.BigDecimal
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 金额按整数分保留。输入只接受到手价，不从商品描述里猜价格或舍入多余小数。 */
private val yuanInput = Regex("""[¥￥]?\s*([0-9]{1,7}(?:\.[0-9]{0,2})?|\.[0-9]{1,2})""")

internal fun parsePriceCents(text: String): Int? {
    val amount = yuanInput.matchEntire(text.trim())?.groupValues?.get(1) ?: return null
    return BigDecimal(amount).movePointRight(2).intValueExact()
}

internal fun priceInYuan(cents: Int): String = BigDecimal.valueOf(cents.toLong(), 2).toPlainString()

/** 普通应用入口仍按卡片 ID 识别，未绑定目标的直达页和网页旧报价需确认一次。 */
@Serializable
internal data class PriceNote(val cents: Int, val recordedAt: Long, val destination: String? = null)

/** 共享网页换商品时卡片 ID 可不变，查询参数也能区分商品。只存摘要，直达路线沿用原序列化格式。 */
internal fun CardRecord.priceDestination(): String? {
    val source = page ?: return null
    val target = source.route?.let { Json.encodeToString(it.copy(appName = "")) } ?: source.url ?: return null
    return MessageDigest.getInstance("SHA-256").digest(target.encodeToByteArray())
        .joinToString("") { "%02x".format(it) }
}

/** 首页进度、续填焦点和组内差额只计入当前页面已确认的报价。 */
internal fun Map<String, PriceNote>.confirmedFor(members: List<CardRecord>) = members.mapNotNull { card ->
    get(card.id)?.takeIf { it.destination == card.priceDestination() }?.let { card.id to it }
}.toMap()

/** 金额差和并列状态决定文案及配色，避免依赖某个语言版本的显示文字。 */
internal data class PriceDifference(val extraCents: Int, val tied: Boolean) {
    val label: String get() = when {
        extraCents > 0 -> "贵 ¥${priceInYuan(extraCents)}"
        tied -> "并列最低"
        else -> "已记最低"
    }
}

/** 只在有两条以上记录时比较。未填的成员不参与计算，也不把记录值当作实时售价。 */
internal class PriceSummary(private val notes: Map<String, PriceNote>) {
    private val lowest = notes.values.minOfOrNull { it.cents }
    private val tied = notes.values.count { it.cents == lowest } > 1

    fun difference(id: String): PriceDifference? {
        val price = notes[id]?.cents ?: return null
        if (lowest == null || notes.size < 2) return null
        return PriceDifference(price - lowest, price == lowest && tied)
    }
}

/** 每个卡组在本机只留一轮。按组、卡的稳定 ID 区分，同一张卡在不同组互不干扰。 */
internal class PriceBook(context: Context, space: LocalSpace = LocalSpace.Original) {
    private val prefs = space.preferences(context, "group-prices-v1")
    var revision by mutableIntStateOf(0)
        private set

    fun hasRound(groupId: String): Boolean = prefs.contains(groupId)

    /** 两张卡中移出任一张都会解散该组，连同另一张的价格也会清空。 */
    fun removedCount(group: CompareGroup, memberId: String? = null): Int {
        if (memberId != null && memberId !in group.memberCardIds) return 0
        val notes = read(group.id)
        return if (memberId == null || group.memberCardIds.size == 2) {
            group.memberCardIds.count { it in notes }
        } else if (memberId in notes) 1 else 0
    }

    fun read(groupId: String): Map<String, PriceNote> {
        val saved = prefs.getString(groupId, null) ?: return emptyMap()
        return try {
            Json.decodeFromString<Map<String, PriceNote>>(saved)
                .filterValues { it.cents in 0..999_999_999 && it.recordedAt > 0L }
        } catch (_: SerializationException) {
            // 单组记录损坏时仍可正常开卡和重新记价。
            emptyMap()
        }
    }

    fun save(groupId: String, notes: Map<String, PriceNote>) {
        val edit = prefs.edit()
        if (notes.isEmpty()) edit.remove(groupId) else edit.putString(groupId, Json.encodeToString(notes))
        edit.apply()
        revision++
    }

    /** 只在卡组成功读完后调用。解散组或移除成员时不留下已无入口的记录。 */
    fun retain(groups: List<CompareGroup>) {
        val valid = groups.associateBy { it.id }
        for (id in prefs.all.keys) {
            val group = valid[id]
            if (group == null) {
                save(id, emptyMap())
            } else {
                val notes = read(id)
                val kept = notes.filterKeys { it in group.memberCardIds }
                if (kept.size != notes.size) save(id, kept)
            }
        }
    }
}
