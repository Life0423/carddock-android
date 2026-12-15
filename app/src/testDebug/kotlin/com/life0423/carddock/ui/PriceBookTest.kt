package com.life0423.carddock.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 使用真实本机存储验证按卡组隔离，不把卡片标题或当前排序用作键。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PriceBookTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun pastedYuanAmountsAreExactAndNeverRoundedOrSilentlyTruncated() {
        assertEquals(0, parsePriceCents("0"))
        assertEquals(1, parsePriceCents(".01"))
        assertEquals(230, parsePriceCents("  ¥2.3 "))
        assertEquals(2999, parsePriceCents("￥29.99"))
        assertEquals(9900, parsePriceCents("99."))
        for (invalid in listOf("", ".", "-", "-1", "2.345", "1e2", "1,20", "12345678", "1 0", "12元起")) {
            assertNull(invalid, parsePriceCents(invalid))
        }
    }

    @Test fun partialTiedAndMissingQuotesStayDistinct() {
        assertNull(PriceSummary(emptyMap()).difference("missing"))
        val a = PriceNote(1001, 1)
        val b = PriceNote(1031, 2)
        assertNull(PriceSummary(mapOf("a" to a)).difference("a"))
        val summary = PriceSummary(mapOf("a" to a, "b" to b))
        assertEquals("已记最低", summary.difference("a")?.label)
        assertEquals(PriceDifference(30, false), summary.difference("b"))
        assertNull(summary.difference("c"))
        val tied = PriceSummary(mapOf("a" to a, "b" to b, "c" to a))
        assertEquals("并列最低", tied.difference("c")?.label)
        assertEquals(PriceDifference(0, true), tied.difference("a"))
        assertEquals("贵 ¥0.30", tied.difference("b")?.label)
    }

    @Test fun changingTheDestinationKeepsTheOldQuoteOutOfTheTotalsUntilConfirmed() {
        val route = PageRoute("example.shop", "商店", emptyList(), "大杯奶茶", secondLabel = "少冰")
        val a = CardRecord("a", "午茶", page = PageTarget(null, 10, route))
        val b = CardRecord("b", "另一家", page = PageTarget(null, 0, controlActivity = "example.b/.Home"))
        val first = PriceNote(1300, 1000, a.priceDestination())
        // 固定旧版直达摘要，否则读写两端一起改格式时，往返测试仍会通过。
        assertEquals("aeacfdca4ea8ee044631d189435f419e1397e989af42ba14ec90a5b763cf2ea8", first.destination)
        val second = PriceNote(1850, 2000)
        val prices = mapOf(a.id to first, b.id to second)
        PriceBook(context).save("tea", prices)
        val notes = PriceBook(context).read("tea")
        val renamed = a.copy(title = "早餐", page = PageTarget(null, 20, route.copy(appName = "茶饮")))
        assertEquals(prices, notes.confirmedFor(listOf(b, renamed)))
        val changed = a.copy(page = PageTarget(null, 20, route.copy(secondLabel = "标准冰")))
        assertEquals(mapOf(b.id to second), notes.confirmedFor(listOf(changed, b)))
        assertEquals(prices, PriceBook(context).read("tea"))
        assertTrue(mapOf(a.id to second).confirmedFor(listOf(a)).isEmpty())
    }

    @Test fun legacyWebQuotesNeedConfirmationWhilePlainAppsStillUseCardIds() {
        val web = CardRecord("web", "午茶", page = PageTarget("https://example.org/item?sku=tea-a", 10))
        val app = CardRecord("app", "另一家", page = PageTarget(null, 0, controlActivity = "example.b/.Home"))
        val legacy = PriceNote(1300, 1000)
        val book = PriceBook(context)
        book.save("tea", mapOf(web.id to legacy, app.id to legacy))
        assertEquals(mapOf(app.id to legacy), book.read("tea").confirmedFor(listOf(web, app)))

        val bound = legacy.copy(destination = web.priceDestination())
        book.save("tea", mapOf(web.id to bound, app.id to legacy))
        val notes = PriceBook(context).read("tea")
        assertTrue(notes.getValue(web.id).destination.orEmpty().matches(Regex("[0-9a-f]{64}")))
        val renamed = web.copy(title = "早餐", page = web.page!!.copy(verifiedAt = 20))
        assertEquals(mapOf(web.id to bound), notes.confirmedFor(listOf(renamed)))
        val changed = web.copy(page = PageTarget("https://example.org/other?sku=tea-a", 10))
        assertTrue(notes.confirmedFor(listOf(changed)).isEmpty())
        assertTrue(notes.confirmedFor(listOf(app.copy(id = "other"))).isEmpty())
    }

    @Test fun recordedPricesSurviveRenameAndRestartButNeverMoveToAnotherGroup() {
        val book = PriceBook(context)
        val meal = CompareGroup("meal", "吃饭", listOf("a", "b", "c"))
        val shops = CompareGroup("shop", "购物", listOf("a", "b"))
        val first = PriceNote(1610, 1000)
        val second = PriceNote(1900, 2000)
        book.save(meal.id, mapOf("a" to first, "c" to second))
        book.save(shops.id, mapOf("a" to second))
        val reopened = PriceBook(context)
        assertEquals(2, reopened.removedCount(meal))
        assertEquals(0, reopened.removedCount(meal, "b"))
        assertEquals(1, reopened.removedCount(meal, "a"))
        assertEquals(1, reopened.removedCount(shops, "b"))
        assertEquals(0, reopened.removedCount(shops, "c"))
        reopened.retain(listOf(meal.copy(name = "晚饭", memberCardIds = listOf("b", "a")), shops))
        assertEquals(mapOf("a" to first), reopened.read(meal.id))
        assertEquals(mapOf("a" to second), reopened.read(shops.id))
        reopened.retain(listOf(shops))
        assertTrue(PriceBook(context).read(meal.id).isEmpty())
        assertEquals(mapOf("a" to second), reopened.read(shops.id))
        reopened.save(shops.id, emptyMap())
        assertTrue(PriceBook(context).read(shops.id).isEmpty())
    }
}
