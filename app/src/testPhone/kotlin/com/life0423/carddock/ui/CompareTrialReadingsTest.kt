package com.life0423.carddock.ui

import com.life0423.carddock.ai.*
import com.wangzan101.mika.core.record.RunEvent
import org.junit.Assert.*
import org.junit.Test

class CompareTrialReadingsTest {
    private val member = CompareMember("甲套餐卡", "外卖", "甲套餐")
    private val plan = ComparePlan("比价", "哪家便宜", "同规格", listOf("读取", "对照"),
        listOf(CompareField("规格", true), CompareField("原价"), CompareField("配送费")), listOf(member))
    private fun observed(at: Long, name: String, pkg: String = "qa.food", window: String = pkg, tool: String = "phone_query") =
        RunEvent.ToolResult(at, 1, tool, """{"ok":true,"currentApp":"$pkg","truncated":false,"matches":[{"windowPackage":"$window","name":"$name"}]}""", null, null)

    @Test fun usesOnlyCurrentMemberAndSourceReceiptAndPreservesSeparateFieldTimes() {
        val events = listOf(observed(1, "乙套餐 原价：1元"), observed(2, "甲套餐 原价：2元", "other.app"),
            observed(3, "甲套餐 原价：3元", window = "other.app"), observed(4, "甲套餐 配送费：免", tool = "finish"),
            observed(5, "甲套餐 规格：标准份"), observed(6, "甲套餐 原价：22元"))
        val actual = requireNotNull(compareTrialReadings(plan, member, "qa.food", "外卖", events))
        assertEquals(listOf("标准份", "22元"), actual.map { it.value })
        assertEquals(listOf(5L, 6L), actual.map { it.observedAt })
        assertTrue(actual.all { it.objectLabel == "甲套餐" && it.packageName == "qa.food" })
        assertEquals(listOf("1元"), compareTrialReadings(plan, member.copy(subject = "乙套餐"), "qa.food", "外卖", events)!!.map { it.value })
    }

    @Test fun conflictingRawPricesInOneRunDoNotProduceAClaim() {
        val events = listOf(observed(1, "甲套餐 原价：2元"), observed(2, "甲套餐 原价：3元"))
        assertTrue(compareTrialReadings(plan, member, "qa.food", "外卖", events)!!.isEmpty())
    }
    @Test fun completeObservationOfSubjectWithNoFieldsIsDifferentFromAnUnavailableReceipt() {
        fun batch(vararg events: RunEvent) = compareTrialReadings(plan, member, "qa.food", "外卖", events.toList())
        assertEquals(emptyList<CompareReading>(), batch(observed(1, "甲套餐")))
        assertNull(batch())
        assertNull(batch(observed(1, "乙套餐")))
        assertNull(batch(observed(1, "甲套餐", pkg = "other.app")))
        assertNull(batch(observed(1, "甲套餐").copy(resultJson = "{")))
    }
}
