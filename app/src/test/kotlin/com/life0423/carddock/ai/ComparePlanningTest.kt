package com.life0423.carddock.ai

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ComparePlanningTest {
    private val plan = ComparePlan("同款比价", "确认哪家划算", "相同规格比实付金额",
        listOf("采集甲", "采集乙", "核对规格"), listOf(CompareField("规格", true), CompareField("实付金额")),
        listOf(CompareMember("甲店套餐", "外卖", "甲套餐"), CompareMember("乙店套餐", "外卖", "乙套餐")))

    @Test fun permitsDistinctMembersInOneSourceAndRetainsFieldRoles() {
        assertEquals(plan, decodeComparePlan(Json.encodeToString(plan)))
    }

    @Test fun incompleteDraftMustAskForClarification() {
        val draft = plan.copy(members = emptyList(), fields = emptyList(), question = "比较哪些来源的套餐？")
        assertEquals(draft, decodeComparePlan(Json.encodeToString(draft)))
        for (invalid in listOf(draft.copy(question = null), plan.copy(fields = listOf(CompareField("规格"), CompareField(" 规格 "))),
            plan.copy(members = listOf(plan.members[0], plan.members[0])))) {
            assertThrows(WorkspaceModelException::class.java) { decodeComparePlan(Json.encodeToString(invalid)) }
        }
    }
}
