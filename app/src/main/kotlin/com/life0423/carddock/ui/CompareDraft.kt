package com.life0423.carddock.ui

import android.content.Context
import com.life0423.carddock.data.LocalSpace
import android.net.Uri
import com.life0423.carddock.ai.CompareMember
import com.life0423.carddock.ai.ComparePlan
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.CompareGroupField
import com.life0423.carddock.core.model.FieldValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.math.BigDecimal
import java.util.UUID

@Serializable
internal data class CompareEntry(
    val member: CompareMember,
    val id: String = UUID.randomUUID().toString(),
    val readings: List<CompareReading> = emptyList(),
    val confirmed: Boolean = false,
    val cover: String? = null,
    val trialId: String? = null,
) {
    fun card(): CardRecord {
        val first = readings.first()
        return CardRecord(id = id, title = member.title, coverUri = cover, comparisonReadings = readings, comparisonExpectedObject = member.subject,
            snapshot = CardSnapshot(readings.map { FieldValue(it.field, it.field, it.value) },
                readings.minOf { it.observedAt }, "${first.appName} · ${first.objectLabel}"))
    }
}

@Serializable
internal data class CompareDraft(
    val id: String,
    val prompts: List<String> = emptyList(),
    val plan: ComparePlan? = null,
    val pending: Boolean = false,
    val plannedThrough: Int = 0,
    val entries: List<CompareEntry> = emptyList(),
    val cursor: Int? = null,
    val name: String = "",
    val groupId: String? = null,
    val updatedAt: Long = 0,
    val unsent: String = "",
    val inputOrigin: String? = null,
) {
    val firstInput get() = prompts.isEmpty() && plan == null && entries.isEmpty() && groupId == null

    fun start(): CompareDraft {
        val understood = requireNotNull(plan)
        return copy(entries = understood.members.map { CompareEntry(it) }, cursor = 0, unsent = "", inputOrigin = null,
            name = understood.goal.take(30))
    }

    fun replace(index: Int, entry: CompareEntry) =
        copy(entries = entries.mapIndexed { i, old -> if (i == index) entry else old })

    /** 一次完成的试读替换整张卡的字段；本轮没读到的项不能从旧结果补齐。 */
    fun accept(index: Int, batch: List<CompareReading>): CompareDraft {
        val old = entries[index]
        val fields = requireNotNull(plan).fields.map { it.name }
        require(batch.all { it.field in fields && it.value.isNotBlank() }) { "本次含有未约定的字段或空值。" }
        val source = old.readings.firstOrNull() ?: batch.firstOrNull()
        require(source == null || batch.all { it.packageName == source.packageName && it.objectLabel == source.objectLabel }) {
            "来源或对象已改变，请先重新取这张卡。"
        }
        val current = batch.associateBy { it.field }
        return replace(index, old.copy(readings = fields.mapNotNull(current::get), confirmed = false))
    }

    fun confirm(index: Int): CompareDraft {
        require(entries[index].readings.isNotEmpty())
        val next = replace(index, entries[index].copy(confirmed = true))
        return next.copy(cursor = next.entries.indexOfFirst { !it.confirmed }.takeIf { it >= 0 })
    }
}

/** 未完成的组和封面都留在草稿内。最终提交后，封面文件的所有权转给真实卡片。 */
internal class CompareDrafts(context: Context, space: LocalSpace = LocalSpace.Original) {
    private val prefs = space.preferences(context, "compare-creation-v1")
    private val coverDir = File(context.filesDir, "mika-covers")
    fun load(id: String) = prefs.getString(id, null)?.let { Json.decodeFromString<CompareDraft>(it) } ?: CompareDraft(id)
    fun history() = prefs.all.keys.map(::load).sortedByDescending { it.updatedAt }
    /** 只自动带回从同一入口写的第一条草稿。已发出的会话由用户从历史选择。 */
    fun resume(id: String, origin: String?): String {
        if (origin == null || prefs.contains(id)) return id
        return history().firstOrNull { it.firstInput && it.inputOrigin == origin && it.unsent.isNotBlank() }?.id ?: id
    }

    fun edit(draft: CompareDraft, text: String, origin: String?): CompareDraft {
        val next = draft.copy(unsent = text, inputOrigin = if (draft.firstInput) draft.inputOrigin ?: origin else null)
        if (next.firstInput && text.isBlank()) prefs.edit().remove(next.id).apply() else save(next)
        return next
    }
    fun save(draft: CompareDraft) {
        prefs.edit().putString(draft.id, Json.encodeToString(draft.copy(updatedAt = System.currentTimeMillis()))).apply()
    }
    fun release(value: String?) {
        val uri = value?.let(Uri::parse) ?: return
        if (uri.scheme == "file") uri.path?.let(::File)?.takeIf {
            it.parentFile == coverDir && it.name.startsWith("task-")
        }?.delete()
    }
    fun discard(draft: CompareDraft) {
        prefs.edit().remove(draft.id).apply()
        if (draft.groupId == null) draft.entries.forEach { release(it.cover) }
    }
}

internal fun compareWarnings(fields: List<CompareGroupField>, cards: List<CardRecord>): List<String> = buildList {
    val seen = mutableSetOf<Pair<String, String>>()
    for (card in cards) {
        val actual = card.comparisonReadings.firstOrNull() ?: continue
        if (card.comparisonExpectedObject?.trim()?.let { !it.equals(actual.objectLabel.trim(), ignoreCase = true) } == true)
            add("${card.title}的计划对象「${card.comparisonExpectedObject}」与实测「${actual.objectLabel}」不同")
        if (!seen.add(actual.packageName to actual.objectLabel.trim())) add("多张卡读取了同一应用中的「${actual.objectLabel}」")
    }
    for (f in fields) {
        val raw = cards.map { c -> c.comparisonReadings.find { it.field == f.name }?.value?.trim() }
        if (raw.any { it.isNullOrBlank() }) add("${f.name}缺少读数")
        else if (f.condition && raw.distinct().size > 1) add("${f.name}不同")
    }
}

/** 仅能直接比较完整且同币种的单一金额。缺资料仍显示原始值，不猜单位、费用组成或结论。 */
internal fun compareNotes(fields: List<CompareGroupField>, cards: List<CardRecord>): List<String> {
    if (cards.size < 2) return emptyList()
    val notes = compareWarnings(fields, cards)
    if (notes.isNotEmpty()) return notes + "条件不齐，仅并排展示。"
    fun values(field: String) = cards.map { card -> card.comparisonReadings.find { it.field == field }?.value?.trim() }
    if (cards.size != 2) return emptyList()
    val money = Regex("""^(?:[¥￥]\s*(\d+(?:\.\d{1,2})?)|(\d+(?:\.\d{1,2})?)\s*(?:元|人民币))$""")
    return fields.filterNot { it.condition }.mapNotNull { field ->
        val nums = values(field.name).map { value ->
            val m = money.matchEntire(value.orEmpty()) ?: return@mapNotNull null
            BigDecimal(m.groupValues[1].ifEmpty { m.groupValues[2] })
        }
        // 币种符号 ¥ 也可表示日元；没有中文货币单位的两笔金额只给符号差，不转换货币。
        val delta = (nums[0] - nums[1]).abs().stripTrailingZeros().toPlainString()
        val raw = values(field.name)
        val onlySymbols = raw.all { it!!.startsWith("¥") || it.startsWith("￥") }
        val onlyYuan = raw.all { it!!.endsWith("元") || it.endsWith("人民币") }
        if (!onlySymbols && !onlyYuan) return@mapNotNull null
        if (nums[0].compareTo(nums[1]) == 0) "${field.name}相同"
        else "${field.name}相差 " + (if (onlySymbols) "¥$delta" else "${delta} 元")
    }
}
