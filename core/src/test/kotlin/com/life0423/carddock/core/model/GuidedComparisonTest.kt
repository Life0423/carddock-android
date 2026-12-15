package com.life0423.carddock.core.model

import org.junit.Assert.*
import org.junit.Test

class GuidedComparisonTest {
    private fun sample(value: String) = CardSnapshot(listOf(FieldValue("value", "最新章", value)), 7L, "读书")
    private fun chapter(before: String?, after: String) =
        GuidedComparison.LATEST_CHAPTER.compare(before?.let(::sample), sample(after))?.fields?.first()?.value

    @Test fun establishesBaselineThenComparesChapterNumbers() {
        assertEquals("首次检查，已记下最新章", chapter(null, "第一百二十八章 山行"))
        assertEquals("有新增章节 · 第128章 → 第129章", chapter("第一百二十八章 山行", "最新章节 第１２９章"))
        assertEquals("未发现新增章节", chapter("第128章 初稿", "第128章 修订"))
    }

    @Test fun refusesMissingAmbiguousOrBackwardsReadings() {
        assertNull(chapter(null, "更新于 12:30"))
        assertNull(chapter(null, "上次读到第128章"))
        assertNull(chapter(null, "第1章 至 第3章"))
        assertNull(chapter("第128章", "第2章"))
    }

    @Test fun comparesAnOrdinaryFieldWithoutClaimingAChapterUpdate() {
        val comparison = GuidedComparison.FIELD_CHANGE
        val baseline = comparison.compare(null, sample("已发货"))!!
        assertEquals("与上次相同", comparison.compare(baseline, sample("已发货"))!!.fields.first().value)
        assertEquals("字段已变化", comparison.compare(baseline, sample("已签收"))!!.fields.first().value)
        assertEquals("所选内容", comparison.compare(baseline, sample("已签收"))!!.fields.last().label)
        assertNull(comparison.compare(baseline, sample("  ")))
    }
}
