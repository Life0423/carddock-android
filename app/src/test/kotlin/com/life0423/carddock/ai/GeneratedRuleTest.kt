package com.life0423.carddock.ai

import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.engine.EngineResult
import com.life0423.carddock.core.engine.RuleEngine
import com.life0423.carddock.core.port.DeviceGateway
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.data.SkillFile
import com.life0423.carddock.platform.LunchPreferences
import com.life0423.carddock.platform.lunchTemplate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GeneratedRuleTest {
    @Test fun createsFieldOrderAndKeepsIdentityChecks() = runBlocking {
        val base = cainiaoSummaryTemplate
        val generated = generateRule("先看地点", listOf(base), false) { _, _ ->
            """{"source":1,"fields":[{"index":2,"label":"驿站"},{"index":1,"label":"包裹数"}]}"""
        }
        assertEquals(base.rule.targetKey, generated.rule.targetKey)
        assertEquals(listOf("驿站","包裹数"), generated.rule.steps.filterIsInstance<RuleStep.ReadField>().map { it.label })
        assertTrue(RuleStep.RequireField("count") in generated.rule.steps)
    }

    @Test fun repairingAnEditedLunchKeepsItsTargetAliasesAndRequirementsAndCanRestoreAnOptionalField() = runBlocking {
        val base = lunchTemplate(requireNotNull(LunchPreferences.fromKey("18|清淡|near")))
        val draft = base.copy(rule = base.rule.copy(id = "edited-lunch", steps = listOf(
            RuleStep.AssertTarget(base.rule.targetKey), RuleStep.ReadField("meal", "choice", "我的餐品"),
            RuleStep.RequireField("choice"), RuleStep.ReadField("scope", "range", "这次范围"), RuleStep.RequireField("range"),
        )))
        val available = SkillFile.portableTemplate(draft.rule, listOf(base))
        val result = generateRule("再加回评价摘录", listOf(draft), true, available) { _, input ->
            val fields = Json.parseToJsonElement(input).jsonObject.getValue("sources").jsonArray[0].jsonObject
                .getValue("fields").jsonArray
            assertEquals(listOf("我的餐品", "这次范围", "评价摘录"), fields.take(3).map { it.jsonObject.getValue("label").jsonPrimitive.content })
            assertEquals(listOf("true", "true", "false"), fields.take(3).map { it.jsonObject.getValue("selected").jsonPrimitive.content })
            assertEquals("true", fields[1].jsonObject.getValue("required").jsonPrimitive.content)
            """{"source":1,"fields":[{"index":1,"label":"我的餐品"},{"index":2,"label":"这次范围"},{"index":3,"label":"评价"}]}"""
        }
        assertEquals(draft.rule.id, result.rule.id)
        assertEquals("18|清淡|near", result.rule.targetKey)
        assertTrue(RuleStep.RequireField("range") in result.rule.steps)
        val engine = RuleEngine(object : DeviceGateway {
            override suspend fun inspect(sourceId: String, targetKey: String): DeviceResponse {
                assertEquals(base.rule.targetKey, targetKey)
                return DeviceResponse.Ready(DeviceSnapshot(sourceId, targetKey, mapOf(
                    "meal" to "青菜面", "scope" to "当前可见菜单", "reviews" to "口味清淡",
                )))
            }
        })
        val preview = engine.execute(result.rule) as EngineResult.Success
        assertEquals(listOf("choice", "range", "reviews"), preview.snapshot.fields.map { it.key })
    }

    @Test fun repairCannotDropRequiredEvidenceOrAccessAnotherSource() {
        listOf("""{"source":1,"fields":[{"index":2,"label":"地点"}]}""","""{"source":2,"fields":[]}""").forEach { answer ->
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { generateRule("修复", listOf(cainiaoSummaryTemplate), true) { _, _ -> answer } }
            }
        }
    }
}
