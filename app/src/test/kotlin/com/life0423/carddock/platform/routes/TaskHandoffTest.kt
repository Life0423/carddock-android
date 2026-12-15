package com.life0423.carddock.platform.routes

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Button
import android.widget.TextView
import androidx.core.view.descendants
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardRefreshSchedule
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.port.DeviceResponse
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [NavigationServiceShadow::class])
class TaskHandoffTest {
    private val source = "example.reader"
    private val chapterId = "$source:id/latest_chapter"
    private val route = PageRoute(source, "阅读", listOf(PageNavigationStep("书架")), "甲书", "阅读", "养书")
    private val target = PageFieldTarget(route, chapterId, "甲书", inListRow = true, latestChapter = true)

    @Test fun onlyDueGuidedCardsSubscribeToTheirOwnPackageAndRestoreTheIdleFilter() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        try {
            val card = CardRecord("book", "查更新", rule = target.template().rule, refreshDeferred = true,
                refreshSchedule = CardRefreshSchedule(8, 0), refreshPendingAt = 100L)
            val other = card.copy(id = "other", refreshDeferred = false,
                rule = target.copy(route = route.copy(packageName = "other.app")).template().rule)
            service.watchPending(listOf(card, other))
            assertEquals(listOf(source), service.serviceInfo.packageNames.toList())
            assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                service.serviceInfo.eventTypes)
            val shadow = shadowOf(service) as NavigationServiceShadow
            assertTrue(service.beginControls("other.app"))
            assertEquals(listOf("other.app"), service.serviceInfo.packageNames.toList())
            assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, service.serviceInfo.eventTypes)
            service.endControls("other.app")
            assertEquals(listOf(source), service.serviceInfo.packageNames.toList())
            assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                service.serviceInfo.eventTypes)
            shadow.visibleRoot = node("书架")
            assertTrue(service.isVisibleSource(source))
            shadow.visibleRoot = node("书架")
            assertFalse(service.isVisibleSource("other.app"))
            service.watchPending(listOf(card.copy(refreshPendingAt = null), other))
            assertEquals(listOf(service.packageName), service.serviceInfo.packageNames.toList())
            assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, service.serviceInfo.eventTypes)
            service.watchPending(listOf(card))
            service.watchPending(emptyList())
            assertEquals(listOf(service.packageName), service.serviceInfo.packageNames.toList())
        } finally { controller.destroy() }
    }

    @Suppress("DEPRECATION")
    private fun node(label: String = "", id: String? = null, vararg children: AccessibilityNodeInfo) =
        AccessibilityNodeInfo.obtain(View(RuntimeEnvironment.getApplication())).apply {
            packageName = source
            isVisibleToUser = true
            isEnabled = true
            text = label
            viewIdResourceName = id
            for (child in children) shadowOf(this).addChild(child)
        }

    private fun row(name: String, value: String) = node("", null, node(name), node(value, chapterId))
    private fun library(group: String, vararg rows: AccessibilityNodeInfo) = node("", null, node(group),
        node("", null, *rows).apply { className = "androidx.recyclerview.widget.RecyclerView" })
    private fun observe(root: AccessibilityNodeInfo) = RouteWindow.fromRoot(root, "阅读", source, chapterId, objectLabel = "甲书")!!

    @Test fun chapterMustBelongToOneObjectAndOneFieldOnTheChosenPage() {
        val other = row("乙书", "第999章")
        assertEquals("第9章", target.valueOn(observe(library("养书", other, row("甲书", "第9章")))))
        assertEquals("第10章", target.valueOn(observe(library("养书", row("甲书", "第10章"), other))))
        assertNull(target.valueOn(observe(library("已读", row("甲书", "第11章")))))
        assertNull(target.valueOn(observe(library("养书", node("甲书"), other))))
        assertNull(target.valueOn(observe(library("养书", row("甲书", "第9章"), row("甲书", "第10章")))))
        assertNull(target.valueOn(observe(library("养书", node("", null, node("甲书"), node("第9章", chapterId), node("第10章", chapterId))))))
        assertNull(target.valueOn(observe(library("养书", row("甲书", "上次阅读第7章")))))
        assertNull(target.valueOn(observe(node("", null, node("养书"), node("甲书"), node("第999章", chapterId)))))
        assertFalse(isLatestChapter("read_progress", "第7章"))
        assertTrue(isLatestChapter("", "更新至 第九章 山中"))
    }

    @Test fun explicitTitleFormatsStillRequireOneRowAndAnIndependentPageMarker() {
        val other = row("甲书续", "第999章")
        for (name in listOf("《甲书》", "书名： 《甲书》", "书名: 甲书")) {
            assertEquals("第9章", target.valueOn(observe(library("养书", other, row(name, "第9章")))))
        }
        val combined = node("《甲书》\n最新章节：第103章 远行", chapterId)
        assertEquals("最新章节：第103章 远行", target.valueOn(observe(library("养书", other, combined))))
        for (name in listOf("甲书续", "甲书 2", "甲书·番外", "《甲书》修订版", "推荐《甲书》", "书名：甲书（上）")) {
            assertNull(target.valueOn(observe(library("养书", row(name, "第88章")))))
        }
        assertFalse(observe(library("养书", row("甲书", "第1章"), row("《甲书》", "第2章"))).objectFound)
        assertNull(target.valueOn(observe(library("养书", node("《甲书》"), other))))
        assertNull(target.valueOn(observe(library("其他组", row("甲书", "第1章"), row("养书", "第2章")))))
        val page = library("养书", row("甲书", "第9章"), row("乙书", "第88章"))
        assertNull(target.valueOn(RouteWindow.fromRoot(page, "阅读", source, chapterId, objectLabel = "乙书")!!))
        val sensitive = node("《甲书》").apply { isAccessibilityDataSensitive = true }
        assertFalse(observe(library("养书", node("", null, sensitive, node("第9章", chapterId)))).objectFound)
        val conflicting = node("甲书续").apply { contentDescription = "甲书" }
        assertFalse(observe(library("养书", node("", null, conflicting, node("第99章", chapterId)))).objectFound)
    }

    @Test fun formattedTitleRequiresConfirmationAndCannotBeReplacedByAnotherRow() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        try {
            fun buttons() = ReflectionHelpers.getField<ViewGroup>(service, "panel").descendants.filterIsInstance<Button>()
            fun click(text: String) = buttons().single { it.text.toString() == text }.performClick()
            val window = AccessibilityWindowInfo.obtain().also {
                shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                shadowOf(it).setTitle("阅读")
                shadowOf(it).setRoot(library("养书", row("《甲书》", "第9章"), row("甲书续", "第99章")))
            }
            shadowOf(service).setWindowsOnDisplay(0, listOf(window))
            service.start("owner", source, "阅读", null, taskHandoff = true, subject = "甲书", latestChapter = true)
            click("到了，从这里继续")
            assertFalse(buttons().any { "章" in it.text })
            shadowOf(window).setRoot(library("养书", row("甲书续", "第99章")))
            click("确认对象")
            assertNull(service.taskEvidence)
            assertFalse(buttons().any { "第99章" in it.text })
            shadowOf(window).setRoot(library("养书", row("《甲书》", "第10章")))
            click("到了，从这里继续")
            click("确认对象")
            click("latest_chapter · 第10章")
            assertNull(service.taskEvidence)
            shadowOf(window).setRoot(library("养书", row("《甲书》", "第11章")))
            click("带回本次结果")
            assertNull(service.taskEvidence)
            click("到了，从这里继续")
            click("确认对象")
            click("latest_chapter · 第11章")
            click("带回本次结果")
            assertEquals("甲书", service.taskEvidence?.objectLabel)
            assertEquals("第11章", service.taskEvidence?.value)
            assertNull(service.taskEvidence?.target)
        } finally {
            controller.destroy()
        }
    }

    @Test fun verifiedTargetRequiresLeavingThePageAndReplayingTheRecordedAction() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        try {
            fun click(text: String) {
                val panel = ReflectionHelpers.getField<ViewGroup>(service, "panel")
                panel.descendants.filterIsInstance<Button>().single { it.text.toString() == text }.performClick()
                shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            val window = AccessibilityWindowInfo.obtain().also {
                shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                shadowOf(it).setTitle("阅读")
            }
            var round = 0
            val entry = node("书架").apply { isClickable = true }
            shadowOf(entry).setOnPerformActionListener { action, _ ->
                if (action != AccessibilityNodeInfo.ACTION_CLICK) false else {
                    round++
                    shadowOf(window).setRoot(library("养书", row("甲书", "第${round}章"), row("乙书", "第99章")))
                    true
                }
            }
            val home = node("", null, entry)
            shadowOf(window).setRoot(home)
            shadowOf(service).setWindowsOnDisplay(0, listOf(window))
            service.start("owner", source, "阅读", null, taskHandoff = true, subject = "甲书", latestChapter = true)
            click("记录路线…")
            click("从首页开始")
            click("选下一步")
            click("书架")
            click("到了，从这里继续")
            click("latest_chapter · 第1章")
            click("复验路线")
            click("养书")
            click("从起点验证")
            assertNull(service.taskEvidence)
            assertEquals(1, round)
            shadowOf(window).setRoot(home)
            click("从起点重试")
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
            val result = requireNotNull(service.taskEvidence)
            assertEquals("第2章", result.value)
            assertEquals(listOf("书架"), result.target?.route?.steps?.map { it.label })
            assertEquals(chapterId, result.target?.resourceId)
            assertEquals(true, result.target?.latestChapter)
        } finally {
            controller.destroy()
        }
    }

    @Test fun comparisonFreezesOneObjectAndNeverInheritsThePreviousMembersFields() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        try {
            fun panel(): ViewGroup = ReflectionHelpers.getField(service, "panel")
            fun click(text: String) = panel().descendants.filterIsInstance<Button>().single { it.text.toString() == text }.performClick()
            fun labels() = panel().descendants.filterIsInstance<TextView>().map { it.text.toString() }.toList()
            fun book(name: String, chapter: String, format: String) = node("", null,
                node(name), node(chapter, chapterId), node(format, "$source:id/format"))
            val window = AccessibilityWindowInfo.obtain().also {
                shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                shadowOf(it).setTitle("阅读")
                shadowOf(it).setRoot(library("养书", book("甲书", "第29章", "电子版"), book("乙书", "第39章", "典藏本")))
            }
            shadowOf(service).setWindowsOnDisplay(0, listOf(window))
            fun begin(name: String) = service.start("owner", source, "阅读", null, taskHandoff = true, subject = name,
                compareFields = listOf("版本", "最新章", "售价"))
            begin("甲书续")
            click("到了，从这里继续")
            assertTrue(labels().any { "没有看到「甲书续」" in it })
            assertFalse("甲书" in labels() || "本页没有" in labels())
            assertNull(service.comparisonResult)
            begin("甲书")
            assertNull(service.comparisonResult)
            click("到了，从这里继续")
            assertFalse(labels().any { "第39章" in it })
            click("format · 电子版")
            click("latest_chapter · 第29章")
            click("本页没有")
            assertNull(service.comparisonResult)
            click("带回结果")
            val data = requireNotNull(service.comparisonResult).readings
            assertEquals(listOf("版本", "最新章"), data.map { it.field })
            assertEquals(listOf("电子版", "第29章"), data.map { it.value })
            assertTrue(data.all { it.objectLabel == "甲书" && it.packageName == source && it.observedAt == data.first().observedAt })
            begin("乙书")
            assertNull(service.comparisonResult)
            click("到了，从这里继续")
            assertFalse(labels().any { "第29章" in it || "电子版" in it })
            click("取消")
            assertNull(service.comparisonResult)
            begin("乙书")
            click("到了，从这里继续")
            repeat(3) { click("本页没有") }
            assertNull(service.comparisonResult)
            shadowOf(window).setRoot(library("养书", row("甲书", "第30章")))
            click("确认本页无读数")
            assertNull(service.comparisonResult)
            shadowOf(window).setRoot(library("养书", row("乙书", "第40章")))
            click("到了，从这里继续")
            repeat(3) { click("本页没有") }
            click("确认本页无读数")
            assertEquals(PageComparison(source, "乙书", emptyList()), service.comparisonResult)
        } finally {
            controller.destroy()
        }
    }

    @Test fun handoffWaitsForUserThenReturnsOnlyTheirBooksActualValue() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        try {
            fun panel(): ViewGroup = ReflectionHelpers.getField(service, "panel")
            fun click(text: String) = panel().descendants.filterIsInstance<Button>().single { it.text.toString() == text }.performClick()
            fun labels() = panel().descendants.filterIsInstance<TextView>().map { it.text.toString() }.toList()
            val window = AccessibilityWindowInfo.obtain().also {
                shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                shadowOf(it).setTitle("阅读")
                shadowOf(it).setRoot(library("养书", row("甲书", "第29章"), row("乙书", "第39章")))
            }
            shadowOf(service).setWindowsOnDisplay(0, listOf(window))
            service.start("owner", source, "阅读", null, taskHandoff = true, subject = "甲书", latestChapter = true)
            assertFalse(labels().any { "章" in it })
            assertTrue(service.readVisibleField(target, "key") is DeviceResponse.NeedsUser)
            click("到了，从这里继续")
            assertFalse(labels().any { "第39章" in it })
            click("latest_chapter · 第29章")
            assertNull(service.taskEvidence)
            assertFalse("复验路线" in labels())
            click("带回本次结果")
            val result = requireNotNull(service.taskEvidence)
            assertEquals("甲书", result.objectLabel)
            assertEquals("第29章", result.value)
            assertNull(result.target)
            shadowOf(window).setRoot(library("养书", row("甲书", "第30章")))
            val refreshed = service.readVisibleField(target, "key") as DeviceResponse.Ready
            assertEquals("第30章", refreshed.snapshot.fields["value"])
            shadowOf(window).setRoot(library("养书", row("乙书", "第123章")))
            assertTrue(service.readVisibleField(target, "key") is DeviceResponse.NeedsUser)
        } finally {
            controller.destroy()
        }
    }

    @Suppress("DEPRECATION")
    @Test fun handoffIgnoresSourceAppNameAsPageSubjectButStillEnforcesConcreteObject() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        try {
            fun panel(): ViewGroup = ReflectionHelpers.getField(service, "panel")
            fun click(text: String) {
                panel().descendants.filterIsInstance<Button>().single { it.text.toString() == text }.performClick()
                shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            fun labels() = panel().descendants.filterIsInstance<TextView>().map { it.text.toString() }.toList()
            val cainiao = "com.cainiao.wireless"
            fun cainiaoNode(label: String = "", vararg children: AccessibilityNodeInfo) =
                AccessibilityNodeInfo.obtain(View(RuntimeEnvironment.getApplication())).apply {
                    packageName = cainiao
                    isVisibleToUser = true
                    isEnabled = true
                    text = label
                    for (child in children) shadowOf(this).addChild(child)
                }
            val window = AccessibilityWindowInfo.obtain().also {
                shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                shadowOf(it).setTitle("菜鸟")
                shadowOf(it).setRoot(cainiaoNode("", cainiaoNode("取包裹"), cainiaoNode("暂无待取包裹")))
            }
            shadowOf(service).setWindowsOnDisplay(0, listOf(window))
            // 英文需求中模型误将来源应用名 Cainiao 填入 subject 时，不应要求页面出现 Cainiao。
            service.start("owner", cainiao, "菜鸟", null, taskHandoff = true, subject = "Cainiao", latestChapter = false)
            click("到了，从这里继续")
            assertFalse(labels().any { "没有看到「Cainiao」" in it })
            assertTrue(labels().any { "取包裹" in it || "暂无待取包裹" in it })
            // 选中一段普通文字不能证明整页的归属。出现明确页标题后才可选取同页读数。
            click("取包裹")
            assertTrue(labels().any { "无法确认" in it })
            assertNull(service.taskEvidence)
            shadowOf(window).setRoot(cainiaoNode("", cainiaoNode("取包裹").apply { isHeading = true }, cainiaoNode("暂无待取包裹")))
            click("到了，从这里继续")
            click("取包裹")
            click("本次读取 · 暂无待取包裹")
            assertNull(service.taskEvidence)
            click("带回本次结果")
            assertEquals("取包裹", service.taskEvidence?.objectLabel)
            assertEquals("暂无待取包裹", service.taskEvidence?.value)
            assertNull(service.taskEvidence?.target)

            // 指定具体非应用名对象且当前页不存在时，仍必须拦截且对非书籍任务不提示“书目”。
            service.start("owner", cainiao, "菜鸟", null, taskHandoff = true, subject = "快递单A", latestChapter = false)
            click("到了，从这里继续")
            assertTrue(labels().any { "没有看到「快递单A」" in it && "书目" !in it })
            service.start("owner", cainiao, "菜鸟", null, taskHandoff = true, subject = "Cainiao", compareFields = listOf("状态"))
            click("到了，从这里继续")
            assertTrue(labels().any { "没有看到「Cainiao」" in it })
            assertNull(service.comparisonResult)
        } finally {
            controller.destroy()
        }
    }
}
