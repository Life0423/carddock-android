package com.life0423.carddock.ai

import org.junit.Assert.*
import org.junit.Test

class TaskUnderstandingTest {
    private val reply = """{"goal":"跟踪《长夜》","problem":"判断是否值得继续追读","steps":["找书","核对最新章"],"criterion":"核对新发表的章号","evidenceKind":"LATEST_CHAPTER","subject":"长夜","question":" "}"""

    @Test fun decodesUnderstandingAndClarificationWithoutExecuting() {
        val plan = decodeTaskUnderstanding("```json\n$reply\n```", "我想跟踪长夜")
        assertEquals("长夜", plan.subject)
        assertNull(plan.question)
        assertEquals(TaskEvidenceKind.LATEST_CHAPTER, plan.evidenceKind)
        assertEquals("找书 -> 核对最新章", plan.steps.joinToString(" -> "))
        assertEquals("具体是哪本书？", decodeTaskUnderstanding(reply.replace("\" \"", "\"具体是哪本书？\""), "长夜").question)
    }

    @Test fun ungroundedBookCanBeSelectedOnDeviceButOtherAmbiguitiesMustBeClarified() {
        val missing = decodeTaskUnderstanding(reply, "我想跟踪指定书")
        assertNull(missing.subject)
        assertNotNull(missing.question)
        assertTrue(missing.pickSubjectOnPage)
        assertFalse(decodeTaskUnderstanding(reply.replace("LATEST_CHAPTER", "FIELD_CHANGE"), "我想跟踪指定字段").pickSubjectOnPage)
        assertFalse(decodeTaskUnderstanding(reply.replace("\" \"", "\"是未读还是最新章节？\""), "我想跟踪指定书").pickSubjectOnPage)
        assertEquals("长夜", decodeTaskUnderstanding(reply, "只看最新章", "长夜").subject)
    }

    @Test fun incompleteOrInventedSchemaDoesNotBecomeRunnable() {
        for (bad in listOf("已完成任务", reply.replace("LATEST_CHAPTER", "SUCCESS"),
            reply.replace("判断是否值得继续追读", ""), reply.replace("[\"找书\",\"核对最新章\"]", "[]"))) {
            assertThrows(WorkspaceModelException::class.java) { decodeTaskUnderstanding(bad, "长夜") }
        }
    }
}
