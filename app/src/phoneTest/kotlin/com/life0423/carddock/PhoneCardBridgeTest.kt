package com.life0423.carddock

import android.app.Application
import android.content.Context
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.port.PhoneCardAction
import com.life0423.carddock.core.port.PhoneStepResult
import com.wangzan101.mika.core.replay.Route
import com.life0423.carddock.data.CloudCard
import com.wangzan101.mika.core.verify.CardPrice
import com.wangzan101.mika.core.verify.PriceKey
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 用实际路线库写回执。模板和草稿不进入卡片空间，失败回执留住上一笔已核实价格。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhoneCardBridgeTest {
    /** 通过真实草稿、发布、实例化和回退入口验证两张卡的独立绑定；设备回执用预置读数。 */
    @Test fun routeDraftVersionsAndInstancesKeepIndependentTargets() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val store = DockRoutes(context)
        val draft = store.saveGoal("查询上海天气")
        assertEquals(DockRoute.Phase.Draft, DockRoutes(context).get(draft)!!.phase)
        val route = Route("weather", "查询{1}天气", 1, listOf("weather.app"), emptyMap(), emptyList(), lastUsedMs = 42)
        val verified = store.get(draft)!!.copy(route = route, slots = listOf("上海"), scope = "核对上海天气",
            phase = DockRoute.Phase.Ready, resultAt = 123, result = "晴", resultGoal = "查询上海天气")
        store.prefs.edit().putString(draft, Json.encodeToString(DockRoute.serializer(), verified)).commit()
        val template = store.save(draft)
        val a = store.createAndRun(template, listOf("北京"))
        val b = store.createAndRun(template, listOf("成都"))
        assertEquals("核对北京天气", store.get(a)!!.scope)
        assertEquals("查询成都天气", store.get(b)!!.spaceCard().title)
        val edit = store.saveGoal("查询明日天气", store.get(template))
        assertEquals("查询上海天气", store.get(template)!!.demand())
        assertEquals(template, DockRoutes(context).get(edit)!!.templateId)
        store.setAppearance(template, listOf("target", "result"), "海蓝")
        assertEquals(2, store.get(template)!!.version)
        assertEquals(1, store.get(a)!!.version)
        store.configure(template, listOf("广州"), ask = true)
        store.adopt(a)
        assertEquals("查询广州天气", store.get(a)!!.demand())
        assertTrue(store.get(a)!!.requiresParameters)
        assertFalse(store.get(a)!!.workflowAllowed)
        assertEquals("海蓝", store.get(a)!!.spaceCard().phoneTone)
        store.restorePrevious(template)
        val restored = DockRoutes(context).get(template)!!
        assertEquals("查询上海天气", restored.demand())
        assertEquals(listOf("target", "result"), restored.fieldOrder)
        assertEquals(listOf("target", "result"), restored.spaceCard().snapshot!!.fields.map { it.key })
        assertEquals("查询成都天气", store.get(b)!!.demand())
        assertEquals("核对成都天气", store.get(b)!!.scope)
        assertTrue(store.get(b)!!.workflowAllowed)
        assertFalse(store.get(b)!!.copy(openPageOnRun = true).workflowAllowed)
        // 此测试没有真机服务；该次临时参数启动失败后也必须还原默认值。
        store.execute(b, listOf("杭州"))
        assertEquals("查询成都天气", store.get(b)!!.demand())
        assertEquals("核对成都天气", store.get(b)!!.scope)
    }

    /** 组合恢复只能接受本步骤自身的已核验回执，缓存的成功时间不能推进组合。 */
    @Test fun workflowResumeMatchesVerifiedReceiptAndRejectsConfirmation() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val store = DockRoutes(context)
        val bridge = phoneCardSource(context)
        val row = DockRoute("weather", "查询上海天气", "current", DockRoute.Phase.Ready, saved = true,
            templateId = "template", resultAt = 42, result = "晴", resultTaskId = "previous")
        fun write(item: DockRoute) {
            store.prefs.edit().putString(item.id, Json.encodeToString(DockRoute.serializer(), item)).commit()
        }
        write(row)
        assertEquals(PhoneStepResult.FAILED, bridge.workflowStep(row.id, "current", true))
        assertEquals(PhoneStepResult.FAILED, bridge.workflowStep(row.id, "previous", true))
        write(row.copy(phase = DockRoute.Phase.Running))
        store.settled("current", "多云", true, null, emptyList(), "", at = 43)
        assertEquals(PhoneStepResult.VERIFIED, bridge.workflowStep(row.id, "current", true))
        write(row.copy(phase = DockRoute.Phase.Failed))
        assertEquals(PhoneStepResult.FAILED, bridge.workflowStep(row.id, "current", true))
        write(row.copy(slots = listOf("上海"), askEachTime = true))
        assertEquals(PhoneStepResult.FAILED, bridge.workflowStep(row.id, "new", false))
        assertEquals("current", store.get(row.id)!!.taskId)
    }

    @Test fun scheduledRefreshRespectsConfirmationOnAnOlderSubscribedCard() {
        val context: Context = RuntimeEnvironment.getApplication()
        val routes = DockRoutes(context)
        val row = DockRoute("confirm-price", "核价", "last-success", DockRoute.Phase.Ready,
            saved = true, askEachTime = true, daily = true, slots = listOf("蓝色"), resultAt = 125)
        routes.prefs.edit().putString(row.id, Json.encodeToString(DockRoute.serializer(), row)).commit()
        routes.execute(row.id, scheduled = true)
        assertEquals(row, routes.get(row.id))
    }

    @Test fun savedReceiptsKeepLastSuccessUntilSourceConfirmsRemoval() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val routes = DockRoutes(context)
        val price = CardPrice(PriceKey("shop.app", "商品", "蓝色", "标价"), 1688)
        val row = DockRoute("old-card", "跟踪我的商品", "receipt-1", DockRoute.Phase.Ready,
            saved = true, templateId = "template", sourcePackage = "shop.app", sample = "private trial",
            result = "已核验商品", resultAt = 1234, price = price)
        fun write(item: DockRoute) {
            assertTrue(routes.prefs.edit().putString(item.id, Json.encodeToString(DockRoute.serializer(), item)).commit())
        }
        write(row)
        write(row.copy(id = "template", templateId = null, isTemplate = true))
        write(row.copy(id = "draft", saved = false, phase = DockRoute.Phase.Draft))
        val bridge = phoneCardSource(context)
        val shown = bridge.cards.first().single()
        assertEquals("old-card", shown.id)
        assertEquals("¥16.88", shown.snapshot!!.fields.first().value)
        assertEquals("shop.app", shown.snapshot!!.sourceLabel)
        assertEquals(1234L, shown.snapshot!!.fetchedAt)
        assertNull(CloudCard.from(shown, emptyList(), "fixture"))
        write(row.copy(taskId = "receipt-2", phase = DockRoute.Phase.Running))
        routes.fail("receipt-2", "未核验")
        val failed = bridge.cards.first().single()
        assertEquals(RunPhase.FAILED, failed.run!!.phase)
        assertEquals(shown.snapshot, failed.snapshot)
        bridge.perform(row.id, PhoneCardAction.DELETE, "receipt-2")
        assertTrue(bridge.cards.first().isEmpty())
        assertNotNull(routes.get("template"))
    }
}
