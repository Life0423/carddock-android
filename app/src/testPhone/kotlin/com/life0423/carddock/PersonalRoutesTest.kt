package com.life0423.carddock

import android.app.Application
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.data.LocalSpace
import com.life0423.carddock.ui.canCreateSpaceCard
import com.life0423.carddock.ui.findNoticeRoute
import com.wangzan101.mika.core.replay.Route
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import com.wangzan101.mika.task.TaskNotice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 从受控复验回执出发，验证实际发布入口、实例化和空间投影。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PersonalRoutesTest {
    @Test
    fun routeReceiptsAndOldNotificationsOnlyFollowTheirLocalSpace() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val other = LocalSpace.fresh()
        val original = DockRoutes(context)
        val account = DockRoutes(context, other.prefix)
        val id = original.saveGoal("查看我的闹钟")
        val row = requireNotNull(original.get(id)).copy(taskId = "task-a", resultTaskId = "old-a",
            phase = DockRoute.Phase.Ready, saved = true)
        assertTrue(original.prefs.edit().putString(id, Json.encodeToString(DockRoute.serializer(), row)).commit())
        val notice = TaskNotice(taskId = "task-a", routeId = id)
        assertEquals(row, original.findNoticeRoute(notice))
        assertEquals(row, original.findNoticeRoute(TaskNotice(taskId = "old-a")))
        assertNull(account.findNoticeRoute(notice))
        assertNull(account.findNoticeRoute(TaskNotice(taskId = "task-a")))
        assertTrue(phoneCardSource(context, other).cards.first().isEmpty())
        val draft = account.saveGoal("查看日历")
        assertNull(original.get(draft))
        assertEquals("查看日历", DockRoutes(context, other.prefix).get(draft)?.goal)
        // 重开旧格式的路线卡会补齐模板 ID，旧卡与新拆出的模板都必须留在原空间。
        val reopened = DockRoutes(context, LocalSpace.Original.prefix)
        assertEquals(row.copy(templateId = "template:$id"), reopened.get(id))
        assertTrue(requireNotNull(reopened.get("template:$id")).isTemplate)
        assertNull(account.get("template:$id"))
    }

    @Test
    fun onlyPublishedRouteCreatesCardsWithIndependentParametersAndReceipts() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val store = DockRoutes(context)
        val draft = store.saveGoal("查看时钟的闹钟")
        val record = requireNotNull(store.get(draft))
        val route = Route("clock", "查看时钟的{1}", 1, listOf("com.android.BBKClock"),
            emptyMap(), emptyList(), lastUsedMs = 42)
        val ready = record.copy(phase = DockRoute.Phase.Ready, route = route, slots = listOf("闹钟"),
            scope = "读取闹钟标签", result = "闹钟", resultAt = 123)
        fun write(row: DockRoute) {
            assertTrue(store.prefs.edit().putString(row.id, Json.encodeToString(DockRoute.serializer(), row)).commit())
        }

        assertFalse(record.canCreateSpaceCard)
        write(ready)
        assertFalse(ready.canCreateSpaceCard)
        assertTrue(phoneCardSource(context).cards.first().isEmpty())
        val template = store.save(draft)
        assertTrue(requireNotNull(DockRoutes(context).get(template)).canCreateSpaceCard)

        val a = store.createAndRun(template, listOf("世界时钟"))
        val b = store.createAndRun(template, listOf("秒表"))
        assertNotEquals(a, b)
        val first = requireNotNull(store.get(a))
        val second = requireNotNull(store.get(b))
        assertEquals("读取世界时钟标签", first.scope)
        assertEquals("读取秒表标签", second.scope)
        assertNull(first.spaceCard().snapshot)
        assertNull(second.spaceCard().snapshot)
        assertEquals(listOf("闹钟"), store.get(template)?.slots)

        // 此处以两条设备成功回执代替真机执行，仍经过真实终态落盘与空间回读。
        write(first.copy(phase = DockRoute.Phase.Running))
        write(second.copy(phase = DockRoute.Phase.Running))
        store.settled(a, "世界时钟", true, null, first.slots, "", at = 200)
        store.settled(b, "秒表", true, null, second.slots, "", at = 210)

        val cards = phoneCardSource(context).cards.first().associateBy { it.id }
        assertEquals(setOf(a, b), cards.keys)
        assertEquals(RunPhase.SUCCEEDED, cards.getValue(a).run?.phase)
        assertEquals(200L, cards.getValue(a).snapshot?.fetchedAt)
        assertEquals(210L, cards.getValue(b).snapshot?.fetchedAt)
        assertEquals("世界时钟", cards.getValue(a).snapshot?.fields?.first()?.value)
        assertEquals("秒表", cards.getValue(b).snapshot?.fields?.first()?.value)
    }
}
