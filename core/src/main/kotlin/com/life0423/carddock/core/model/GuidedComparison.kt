package com.life0423.carddock.core.model

import kotlinx.serialization.Serializable

/** 用户已确认的判定口径。保存原始字段，只有新的核验读数才能推进基准。 */
@Serializable
enum class GuidedComparison(val valueLabel: String) {
    FIELD_CHANGE("所选内容"), LATEST_CHAPTER("最新章节");

    fun compare(previous: CardSnapshot?, current: CardSnapshot): CardSnapshot? {
        val reading = current.fields.singleOrNull { it.key == "value" } ?: return null
        val value = reading.value.trim().takeIf { it.isNotEmpty() } ?: return null
        val old = previous?.fields?.singleOrNull { it.key == "value" }?.value
        val result = when (this) {
            FIELD_CHANGE -> when (old) {
                null -> "首次检查，已记下基准"
                value -> "与上次相同"
                else -> "字段已变化"
            }
            LATEST_CHAPTER -> {
                val next = chapterNumber(value) ?: return null
                val before = old?.let(::chapterNumber)
                when {
                    old == null -> "首次检查，已记下最新章"
                    before == null || next < before -> return null
                    next == before -> "未发现新增章节"
                    else -> "有新增章节 · 第${before}章 → 第${next}章"
                }
            }
        }
        // 重放时采集端的字段名可能是系统控件 ID。维持用户建卡时看到的名称。
        val field = reading.copy(label = valueLabel)
        return current.copy(fields = listOf(FieldValue("comparison", "检查结果", result), field))
    }
}

// 只认来源明确标出的章号。“更新于 12:30”、阅读进度、同屏多章都不能当最新章。
private val chapter = Regex("""第\s*([0-9０-９零〇一二两三四五六七八九十百千]+)\s*章""")
fun chapterNumber(value: String): Int? {
    val match = chapter.findAll(value).singleOrNull() ?: return null
    if (Regex("阅读进度|上次阅读|上次读到|读至|读到|已读|阅读至").containsMatchIn(value.take(match.range.first))) return null
    val s = match.groupValues[1]
    val digits = "零一二三四五六七八九"
    val normalized = s.replace('〇', '零').replace('两', '二')
    if (normalized.none { it in "十百千" }) {
        return normalized.map {
            (it.digitToIntOrNull() ?: digits.indexOf(it).takeIf { n -> n >= 0 } ?: return null)
        }.joinToString("").toIntOrNull()
    }
    var total = 0
    var lastUnit = 10_000
    var number = 0
    for ((index, c) in normalized.withIndex()) {
        val unit = when (c) { '十' -> 10; '百' -> 100; '千' -> 1000; else -> 0 }
        if (unit == 0) {
            if (number != 0) return null
            number = digits.indexOf(c).takeIf { it >= 0 } ?: return null
        } else {
            if (unit >= lastUnit || number == 0 && !(unit == 10 && index == 0)) return null
            total += (if (number == 0) 1 else number) * unit
            number = 0
            lastUnit = unit
        }
    }
    return total + number
}
