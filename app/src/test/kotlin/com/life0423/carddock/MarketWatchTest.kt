package com.life0423.carddock

import android.app.Application
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Context
import com.life0423.carddock.data.AtomicFileCardStore
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import com.life0423.carddock.core.model.*
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.platform.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 数据固定用于验证来源边界、已保存跟踪卡与通知。价格变动由测试输入构造。 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MarketWatchTest {
    private val page = """<script type="application/json" id="metrics">{"data":{"currency":"CNY","products":[{"partNumber":"MFEX4CH/A","category":"display","name":"Studio Display - Standard glass - Tilt-adjustable stand","price":{"fullPrice":11999.0}}]}}</script>"""

    @Test fun verifiesCurrencyFamilyAndPriceBeforeRanking() {
        val offers = parseDisplayOffers(page, "studio-display")
        val catalog = DisplayCatalog(offers, 123)
        assertTrue("¥11999" in (catalog.snapshot(PRICE_RANK) as DeviceResponse.Ready).snapshot.fields.getValue("ranking"))
        assertTrue(catalog.snapshot("missing") is DeviceResponse.NeedsUser)
        for (invalid in listOf(page.replace("CNY","USD"), page.replace("11999.0","0.0"), page.replace("Studio Display -","Studio Display XDR -"))) {
            assertThrows(IllegalArgumentException::class.java) { parseDisplayOffers(invalid, "studio-display") }
        }
        val watch = watchTemplate(offers.single())
        val restored = com.life0423.carddock.data.SkillFile.portableTemplate(watch.rule, listOf(displayRankTemplate))
        assertEquals(offers.single().part, restored!!.rule.targetKey)
        assertEquals(watch.rule, restored.rule)
    }

    @Test fun devCardRejoinsExistingPartHistoryAfterUpgrade() = runBlocking {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val offer = parseDisplayOffers(page, "studio-display").single()
        val watch = watchTemplate(offer)
        val oldRule = Json.encodeToString(watch.rule)
        val file = File(ctx.filesDir, "cards-v1.json")
        file.writeText("""{"version":1,"cards":[{"id":"old-price","title":"我的显示器","kind":"SHOPPING",
            "rule":$oldRule,"favorite":true,"snapshot":{"fields":[
              {"key":"price","label":"官网标价","value":"¥11999"},{"key":"part","label":"订货号","value":"MFEX4CH/A"}],
              "fetchedAt":10,"sourceLabel":"Apple 中国大陆官网 · 人民币标准零售价"}}]}""")
        val history = ctx.getSharedPreferences("official-price-history", Context.MODE_PRIVATE)
        history.edit().putString("series",
            """{"MFEX4CH/A":{"changes":[{"yuan":12000,"at":5}],"checkedAt":5,"backgroundChecks":[5]}}""").commit()
        val store = AtomicFileCardStore(ctx, Json, listOf(displayRankTemplate))
        val space = store.loadSpace()!!
        val card = space.cards.single()
        assertEquals("old-price",card.id)
        assertEquals(watch.rule, card.rule)
        assertTrue(card.isMarketWatch())
        val tracker = MarketWatch(ctx)
        tracker.sync(listOf(card))
        store.saveSpace(space)
        assertEquals(card, store.load()!!.single())
        assertEquals(listOf(12000,11999), tracker.state.value.getValue(offer.part).changes.map { it.yuan })
        assertEquals(listOf(5L), tracker.state.value.getValue(offer.part).backgroundChecks)
    }

    @Test fun savedWatchSchedulesAndNotifiesOnlyOnFreshComparableDrop() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val watch = MarketWatch(ctx)
        val offer = parseDisplayOffers(page, "studio-display").single()
        val template = watchTemplate(offer)
        fun card(at: Long, yuan: Int, part: String = offer.part) = CardRecord("watch", template.title, template.kind, template.rule,
            snapshot = CardSnapshot(listOf(FieldValue("price", "官网标价", "¥$yuan"), FieldValue("part", "订货号", part)), at, PRICE_BASIS))
        val scheduler = ctx.getSystemService(JobScheduler::class.java)
        val notices = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        watch.sync(listOf(card(10, 12000)))
        assertNotNull(scheduler.getPendingJob(WATCH_JOB))
        assertEquals(0, notices.size())
        watch.sync(listOf(card(15, 3000, "OTHERCH/A")))
        assertEquals(0, notices.size())
        assertEquals(10L, watch.state.value.getValue(offer.part).checkedAt)
        watch.sync(listOf(card(20, 11999)))
        assertEquals(1, notices.size())
        assertTrue(watch.state.value.getValue(offer.part).backgroundChecks.isEmpty())
        watch.recordBackground(card(20, 11999))
        watch.recordBackground(card(20, 11999))
        watch.sync(listOf(card(18, 10000)))
        watch.sync(listOf(card(21, 11999)))
        assertEquals(listOf(12000,11999), watch.state.value.getValue(offer.part).changes.map { it.yuan })
        assertEquals(21L, MarketWatch(ctx).state.value.getValue(offer.part).checkedAt)
        assertEquals(listOf(20L), MarketWatch(ctx).state.value.getValue(offer.part).backgroundChecks)
        watch.sync(emptyList())
        assertNull(scheduler.getPendingJob(WATCH_JOB))
        assertTrue(watch.state.value.isEmpty())
        assertEquals(0, notices.size())
    }
}
