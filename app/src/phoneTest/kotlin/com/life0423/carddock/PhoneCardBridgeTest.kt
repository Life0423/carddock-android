package com.life0423.carddock

import android.app.Application
import android.content.Context
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.port.PhoneCardAction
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
