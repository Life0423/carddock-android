package com.life0423.carddock.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewedReadingTest {
    private val clock = "com.android.BBKClock"
    private val demand = "Open the system Clock app and list the current tabs in Chinese."
    private val actualList = """
        1. 「闹钟」
        2. 「世界时钟」
        3. 「秒表」
        4. 「计时器」
    """.trimIndent()

    @Test fun keepsTheObservedOrderAndOnlyMarksAnExplicitSelection() {
        val observed = reviewedReading(
            "$actualList\n\n页面范围：在这条底部导航栏上，当前选中的是第 4 个标签「计时器」。",
            demand, clock,
        )
        assertEquals(listOf("闹钟", "世界时钟", "秒表", "计时器"), observed.labels)
        assertEquals("计时器", observed.selected)
        assertEquals("计时器", reviewedReading("$actualList（当前选中）", demand, clock).selected)
        assertNull(reviewedReading("$actualList\n页面标题为「计时器」。", demand, clock).selected)
    }

    @Test fun leavesUnsupportedTextAndDifferentSourcesUnstructured() {
        val text = "可能找到了四个标签，但本次未读取到导航栏。"
        assertTrue(reviewedReading(text, demand, clock).labels.isEmpty())
        assertEquals(text, reviewedReading(text, demand, clock).excerpt)
        assertTrue(reviewedReading(actualList, demand, "com.example.notes").labels.isEmpty())
        assertTrue(reviewedReading(actualList, "读取系统时钟当前时间", clock).labels.isEmpty())
    }
}
