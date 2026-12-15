package com.life0423.carddock

import android.app.Application
import com.life0423.carddock.ai.TaskUnderstanding
import com.life0423.carddock.ai.TaskEvidenceKind
import com.life0423.carddock.ui.fieldWatch
import com.life0423.carddock.ui.sourceHint
import com.life0423.carddock.platform.routes.TaskPageEvidence
import com.life0423.carddock.ui.assistantTrialStatus
import com.wangzan101.mika.core.record.RunEvent
import com.wangzan101.mika.core.replay.Route
import com.wangzan101.mika.core.verify.DockFieldWatch
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AssistantTrialTest {
    @Test fun scopeAndFailureDoNotClaimRunningOrTalkAboutChaptersForOtherFields() {
        val store = DockRoutes(RuntimeEnvironment.getApplication())
        val id = store.saveGoal("查看包裹配送进度")
        val row = requireNotNull(store.get(id))
        assertFalse(row.assistantTrialStatus().phase.contains("已交给助手"))
        val trial = row.copy(taskId = "parcel", phase = DockRoute.Phase.Trial,
            watch = DockFieldWatch("示例包裹", "配送进度", false))
        assertTrue(trial.assistantTrialStatus().phase.contains("已交给助手"))
        assertTrue(store.prefs.edit().putString(id, Json.encodeToString(DockRoute.serializer(), trial)).commit())
        store.settled("parcel", "到站", true, null, emptyList(), "")
        val status = requireNotNull(store.get(id)).assistantTrialStatus()
        assertEquals("本次未完成", status.phase)
        assertTrue(status.issue!!.contains("配送进度"))
        assertFalse(status.issue.contains("章"))
        assertFalse(status.issue.contains("上次"))
        assertNull(status.evidence)
    }

    @Test fun handoffOnlyExportsNavigationHints() {
        val evidence = TaskPageEvidence("books", "读书", "长夜", "books:id/chapter", "第807章", 123456789)
        val hint = evidence.sourceHint()
        assertEquals("books", hint.pkg)
        assertTrue(hint.instruction.contains("长夜"))
        assertTrue(hint.instruction.contains("books:id/chapter"))
        assertFalse(hint.instruction.contains("807"))
        assertFalse(hint.instruction.contains("123456789"))
    }

    @Test fun assistantUsesTheConfirmedObjectAndLabeledFieldWithoutBorrowingAnotherRow() {
        val source = TaskPageEvidence("com.cainiao.wireless", "菜鸟", "取包裹", "", "暂无待取包裹", 1)
        val plan = TaskUnderstanding("查包裹", "待取数量", listOf("取包裹"), "核验待取件数",
            TaskEvidenceKind.FIELD_CHANGE, subject = "Cainiao", fieldName = "待取件数")
        val updated = plan.withHandoff(source)
        assertEquals("取包裹", updated.subject)
        val watch = requireNotNull(plan.fieldWatch(source))
        assertEquals(watch, updated.fieldWatch(source))
        assertNull(watch.fieldId)
        assertEquals("取包裹", watch.subject)
        assertFalse(source.sourceHint().instruction.contains("暂无待取包裹"))
        fun checkPage(parent: String, label: String) = watch.read(listOf(RunEvent.ToolResult(1, 1, "phone_query",
            """{"ok":true,"currentApp":"com.cainiao.wireless","truncated":false,"matches":[{"windowPackage":"com.cainiao.wireless","name":"$label","parents":["$parent"]}]}""",
            null, null)), source.packageName)
        assertEquals("2", checkPage("取包裹", "待取件数：2"))
        assertNull(checkPage("其他包裹", "待取件数：2"))
        assertNull(checkPage("取包裹", "2"))
        assertThrows(IllegalArgumentException::class.java) { plan.copy(subject = "包裹 A").fieldWatch(source) }
        assertThrows(IllegalArgumentException::class.java) { plan.fieldWatch(source.copy(packageName = "other")) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(evidenceKind = TaskEvidenceKind.LATEST_CHAPTER).fieldWatch(source) }
    }

    @Test fun independentReceiptPersistsCardIdentityAndComparesOnlyActualField() {
        val store = DockRoutes(RuntimeEnvironment.getApplication())
        val id = store.saveGoal("查询长夜的最新章")
        val route = Route("books-route", "查询长夜的最新章", 0, listOf("books"), emptyMap(), emptyList(), lastUsedMs = 1)
        val row = requireNotNull(store.get(id)).copy(taskId = "first", phase = DockRoute.Phase.Trial,
            sourcePackage = "books", watch = DockFieldWatch("长夜", "最新章节", true))
        fun write(r: DockRoute) { assertTrue(store.prefs.edit().putString(id, Json.encodeToString(DockRoute.serializer(), r)).commit()) }
        fun current() = requireNotNull(store.get(id))
        fun read(value: String) = listOf(RunEvent.ToolResult(1, 1, "phone_query",
            """{"ok":true,"currentApp":"books","truncated":false,"matches":[{"windowPackage":"books","name":"更新至第${value}章","parents":["长夜"]}]}""", null, null))
        write(row)
        store.settled("first", "模型猜测999", true, route, emptyList(), "", events = read("40"))
        assertTrue(current().assistantTrialStatus().canVerify)
        assertFalse(current().assistantTrialStatus().canSave)
        assertThrows(IllegalStateException::class.java) { store.saveCheckedCard(id) }
        write(current().copy(taskId = "independent", phase = DockRoute.Phase.Checking))
        store.settled("independent", "模型猜测999", true, route, emptyList(), "", events = read("41"))
        assertEquals("41", current().observedValue)
        assertEquals("41", current().spaceCard().snapshot?.observedValue)
        assertTrue(current().result.contains("首次建立基准"))
        assertFalse(current().result.contains("999"))
        assertEquals(id, store.saveCheckedCard(id))
        assertEquals(id, store.saveCheckedCard(id))
        assertEquals(id, current().assistantTrialStatus().cardId)
        assertTrue(requireNotNull(store.get(requireNotNull(current().templateId))).isTemplate)
        write(current().copy(taskId = "refresh", phase = DockRoute.Phase.Running))
        store.settled("refresh", "未更新", true, null, emptyList(), "", events = read("42"))
        assertTrue(current().result.contains("有新增章节"))
        assertEquals("42", current().spaceCard().snapshot?.observedValue)
        write(current().copy(taskId = "bad", phase = DockRoute.Phase.Running))
        store.settled("bad", "模型猜测999", true, null, emptyList(), "", events = read("37"))
        assertEquals(DockRoute.Phase.Failed, current().phase)
        assertNull(current().assistantTrialStatus().evidence)
        assertEquals("42", current().observedValue)
        assertEquals("refresh", current().resultTaskId)
    }
}
