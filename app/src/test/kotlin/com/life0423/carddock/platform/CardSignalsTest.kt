package com.life0423.carddock.platform

import android.app.Application
import android.content.Context
import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.model.*
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.ui.CardDot
import com.life0423.carddock.ui.faceSummary
import com.life0423.carddock.ui.summaryLine
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 使用实际的本机偏好和卡片，覆盖通知与核验数据的边界。 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class CardSignalsTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val app = CardRecord("entry", "菜鸟", page = PageTarget(null, 1, controlActivity = "$CAINIAO_PACKAGE/.Launcher"))
    private val task = CardRecord("task", "取包裹", rule = cainiaoSummaryTemplate.rule,
        snapshot = CardSnapshot(listOf(FieldValue("count", "件数", "2"),
            FieldValue("details", "取件信息", "敏感地址 3-222-7410")), 20, "菜鸟"))
    private val order = task.copy(id = "other", rule = task.rule!!.copy(sourceId = MEITUAN_PACKAGE))
    private fun store(name: String = "guest") = CardSignals(context, name).apply { sync(listOf(app, task, order)) }

    @Test fun selectedCardOnlyPersistsMinimalMetadataAndReadingSurvivesRestart() {
        val store = store()
        assertFalse(store.accepts(CAINIAO_PACKAGE))
        store.posted(CAINIAO_PACKAGE, 30)
        assertNull(store.option(app))
        store.configure(app, true, task.id, 40)
        assertTrue(store.accepts(CAINIAO_PACKAGE))
        store.posted(MEITUAN_PACKAGE, 50)
        store.posted(CAINIAO_PACKAGE, 39)
        assertFalse(store.option(app)!!.unread)
        store.posted(CAINIAO_PACKAGE, 51)
        assertTrue(store.option(app)!!.unread)
        assertEquals(task, store.linked(app))
        assertNull(store.option(task))
        val raw = context.getSharedPreferences("guest-card-signals", Context.MODE_PRIVATE).all
        assertEquals(setOf(app.id), raw.keys)
        assertFalse(raw.toString().contains("3-222-7410"))
        assertFalse(raw.toString().contains("取包裹"))
        val reopened = store()
        assertTrue(reopened.option(app)!!.unread)
        reopened.seen(app)
        reopened.posted(CAINIAO_PACKAGE, 51)
        assertFalse(store().option(app)!!.unread)
        reopened.posted(CAINIAO_PACKAGE, 52)
        assertTrue(reopened.option(app)!!.unread)
        assertNull(store("account").option(app))
        assertFalse(store("account").accepts(CAINIAO_PACKAGE))
    }

    @Test fun disablingNoticesKeepsTheChosenTaskButLosesTheLastPost() {
        val store = store()
        store.configure(app, true, task.id, 40)
        store.posted(CAINIAO_PACKAGE, 51)
        store.configure(app, false, task.id)
        store.posted(CAINIAO_PACKAGE, 52)
        assertEquals(CardSignal(CAINIAO_PACKAGE, linkedTask = task.id), store.option(app))
        assertFalse(store.accepts(CAINIAO_PACKAGE))
        assertEquals(task, store.linked(app))
        store.configure(app, true, task.id, 80)
        store.posted(CAINIAO_PACKAGE, 70)
        assertFalse(store.option(app)!!.unread)
        store.sync(listOf(app))
        assertNull(store.option(app)?.linkedTask)
        assertTrue(store.accepts(CAINIAO_PACKAGE))
        store.sync(listOf(app.copy(page = PageTarget(null, 1, controlActivity = "$MEITUAN_PACKAGE/.Other"))))
        assertNull(store().option(app))
    }

    @Test fun linkRequiresMatchingPackageAndAnExistingVerifiedResult() {
        val store = store()
        assertEquals(listOf(task), store.candidates(app))
        store.configure(app, false, order.id)
        assertNull(store.linked(app))
        store.sync(listOf(task.copy(snapshot = null), app))
        assertTrue(store.candidates(app).isEmpty())
        val page = PageRoute("com.example.eat", "外卖", emptyList(), "订单")
        assertEquals(page.packageName, task.copy(rule = PageFieldTarget(page, "status").template().rule).signalSource())
        assertNull(task.copy(rule = task.rule!!.copy(sourceId = PAGE_FIELD_SOURCE, targetKey = "{")).signalSource())
        assertNull(app.copy(page = PageTarget("https://example.org", 1)).signalSource())
        assertNull(app.copy(page = app.page!!.copy(route = page)).signalSource())
        assertEquals(MEITUAN_PACKAGE, task.copy(rule = task.rule!!.copy(sourceId = LUNCH_SOURCE)).signalSource())
        store.configure(app, true, null, 50)
        store.sync(emptyList())
        assertNull(store().option(app))
    }

    @Test fun summaryAllowlistNeverExposesPickupCodesOrArbitraryValues() {
        assertEquals("2 件待取", task.faceSummary())
        assertEquals("有新通知 · 待核实", task.summaryLine(CardDot.Notification))
        assertEquals("2 件待取", task.summaryLine(CardDot.Result))
        fun withField(card: CardRecord, key: String, value: String) = card.copy(
            snapshot = CardSnapshot(listOf(FieldValue(key, "信息", value)), 80))
        assertEquals("暂无待取包裹", withField(task, "count", "0").faceSummary())
        assertEquals("骑手已取餐", withField(order, "status", "骑手已取餐").faceSummary())
        assertEquals("已核验 · 查看详情", withField(order, "status", "地址 1234").faceSummary())
        assertEquals("已核验 · 查看详情", withField(task, "count", "129008").faceSummary())
        val arbitrary = withField(task.copy(rule = null), "value", "最新第 42 章 · 读者 18000000000")
        assertEquals("已核验 · 查看详情", arbitrary.faceSummary())
        assertEquals("最新第 42 章", arbitrary.copy(guidedComparison = GuidedComparison.LATEST_CHAPTER).faceSummary())
    }
}
