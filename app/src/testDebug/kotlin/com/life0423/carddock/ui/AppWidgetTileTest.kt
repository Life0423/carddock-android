package com.life0423.carddock.ui

import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.WidgetPage
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 覆盖首页普通区与置顶区共用的组件选择规则，不触发系统绑定。 */
class AppWidgetTileTest {
    private val logistics = "$CAINIAO_PACKAGE.widget.NewLogisticsWidgetSmall"
    private val route = PageRoute(CAINIAO_PACKAGE, "菜鸟", emptyList(), "待取件")
    private val target = PageTarget(null, 100L, route, controlActivity = "$CAINIAO_PACKAGE/.Main")
    private val card = CardRecord("parcel", "下班取件", page = target)

    @Test fun widgetsKeepAnEntireRowAndOnlyNeighbouringAppsShareRows() {
        val cards = listOf("a", "b", "c", "timer", "d", "e").map { card.copy(id = it) }
        val outerPairs = mapOf("a" to "b", "b" to "a", "d" to "e", "e" to "d")
        val middlePair = mapOf("c" to "timer", "timer" to "c")
        assertEquals(outerPairs + middlePair, appTileNeighbors(cards, emptySet()).mapValues { it.value.id })
        assertEquals(outerPairs, appTileNeighbors(cards, setOf("timer")).mapValues { it.value.id })
        assertTrue(appTileNeighbors(cards, setOf("b", "timer", "e")).isEmpty())
        assertEquals(outerPairs - "d" - "e" + middlePair, appTileNeighbors(cards.dropLast(1), emptySet()).mapValues { it.value.id })
    }

    @Test
    fun cainiaoDirectAndLegacyRouteCardsAcceptTheirBoundWidget() {
        val legacy = card.copy(page = target.copy(controlActivity = null))
        for (source in listOf(card, legacy)) {
            assertTrue(source.acceptsWidgetCover(CAINIAO_PACKAGE, logistics))
            assertTrue(source.copy(pinOrder = 0).acceptsWidgetCover(CAINIAO_PACKAGE, logistics))
            assertFalse(source.acceptsWidgetCover("other.app", logistics))
        }
    }

    @Test
    fun missingBindingAndPersonalCoverKeepTheOriginalTile() {
        assertFalse(card.acceptsWidgetCover(null, null))
        assertFalse(card.copy(coverUri = "content://covers/parcel").acceptsWidgetCover(CAINIAO_PACKAGE, logistics))
    }

    @Test
    fun appWithoutRouteUsesItsOwnActivityPackage() {
        val control = PageTarget(null, 0L, controlActivity = "example.reader/.Main")
        val embedded = PageTarget(null, 0L, embeddedActivity = "example.reader/example.reader.Main")
        for (page in listOf(control, embedded)) {
            val reader = CardRecord("reader", "阅读", page = page)
            assertTrue(reader.acceptsWidgetCover("example.reader", "example.reader.Bookmarks"))
            assertFalse(reader.acceptsWidgetCover(CAINIAO_PACKAGE, logistics))
            assertFalse(reader.acceptsWidgetCover(null, null))
        }
    }

    @Test
    fun standaloneWidgetRequiresTheExactProviderAndWebCardsRejectWidgets() {
        val widget = WidgetPage(CAINIAO_PACKAGE, logistics, "菜鸟")
        val standalone = card.copy(page = PageTarget(null, 0L, widget = widget))
        assertTrue(standalone.acceptsWidgetCover(CAINIAO_PACKAGE, logistics))
        assertFalse(standalone.acceptsWidgetCover(CAINIAO_PACKAGE, "$CAINIAO_PACKAGE.widget.Other"))
        assertFalse(standalone.acceptsWidgetCover("other.app", logistics))
        val web = card.copy(page = PageTarget("https://example.org", 0L))
        assertFalse(web.acceptsWidgetCover(CAINIAO_PACKAGE, logistics))
    }

    @Test
    fun logisticsTaskStillRequiresACainiaoProvider() {
        val template = cainiaoSummaryTemplate
        val task = CardRecord("parcel", template.title, kind = template.kind, rule = template.rule)
        assertTrue(task.acceptsWidgetCover(CAINIAO_PACKAGE, logistics))
        assertFalse(task.acceptsWidgetCover("other.app", logistics))
    }
}
