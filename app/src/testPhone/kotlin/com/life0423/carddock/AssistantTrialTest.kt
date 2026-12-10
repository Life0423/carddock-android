package com.life0423.carddock

import android.app.Application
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
    @Test fun handoffOnlyExportsNavigationHints() {
        val evidence = TaskPageEvidence("books", "读书", "长夜", "books:id/chapter", "第807章", 123456789)
        val hint = evidence.sourceHint()
        assertEquals("books", hint.pkg)
        assertTrue(hint.instruction.contains("长夜"))
        assertTrue(hint.instruction.contains("books:id/chapter"))
        assertFalse(hint.instruction.contains("807"))
        assertFalse(hint.instruction.contains("123456789"))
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
        assertTrue(current().result.contains("首次建立基准"))
        assertFalse(current().result.contains("999"))
        assertEquals(id, store.saveCheckedCard(id))
        assertEquals(id, store.saveCheckedCard(id))
        assertEquals(id, current().assistantTrialStatus().cardId)
        assertTrue(requireNotNull(store.get(requireNotNull(current().templateId))).isTemplate)
        write(current().copy(taskId = "refresh", phase = DockRoute.Phase.Running))
        store.settled("refresh", "未更新", true, null, emptyList(), "", events = read("42"))
        assertTrue(current().result.contains("有新增章节"))
        write(current().copy(taskId = "bad", phase = DockRoute.Phase.Running))
        store.settled("bad", "模型猜测999", true, null, emptyList(), "", events = read("37"))
        assertEquals(DockRoute.Phase.Failed, current().phase)
        assertNull(current().assistantTrialStatus().evidence)
        assertEquals("42", current().observedValue)
        assertEquals("refresh", current().resultTaskId)
    }
}
