package com.life0423.carddock

import android.app.Application
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.ui.canCreateSpaceCard
import com.wangzan101.mika.core.replay.Route
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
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

    @Test
    fun readableRouteIssueStripsInternalToolAndPackageIdentifiers() {
        val raw = "第 2 步未匹配。预期：phone_tap\n(the foreground app is not com.vivo.appfilter)。当前页面：com.cainiao.wireless（个人页面内容已隐藏）。"
        val cleaned = com.life0423.carddock.ui.readableRouteIssue(null, raw)
        assertFalse(cleaned.contains("phone_tap"))
        assertFalse(cleaned.contains("com.vivo.appfilter"))
        assertFalse(cleaned.contains("com.cainiao.wireless"))
        assertFalse(cleaned.contains("个人页面内容已隐藏"))
        assertEquals("第 2 步页面与上次记录不一致，未能自动完成核验。", cleaned)

        val spaced = "第 3 步页面与上次记录不一致（当前页面： com.unknown.app），未能自动完成核验。"
        assertEquals("第 3 步页面与上次记录不一致，未能自动完成核验。", com.life0423.carddock.ui.readableRouteIssue(null, spaced))
    }
}
