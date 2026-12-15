package com.life0423.carddock.core.session

import com.life0423.carddock.core.engine.RuleEngine
import com.life0423.carddock.core.model.GuidedComparison
import com.life0423.carddock.core.port.DeviceGateway
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardRefreshSchedule
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.RunInfo
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.model.WidgetPage
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.core.testing.FixedCompiler
import com.life0423.carddock.core.testing.MemoryCardStore
import com.life0423.carddock.core.testing.ObservedDevice
import com.life0423.carddock.core.port.PhoneCardSource
import com.life0423.carddock.core.port.PhoneDispatch
import com.life0423.carddock.core.port.PhoneCardAction
import com.life0423.carddock.core.port.CompileResult
import com.life0423.carddock.core.port.RuleCompiler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PrototypeControllerTest {
    @Test fun `an app shortcut replaces only the chosen cards verified destination`() = runTest {
        val page = PageTarget(null, 0L, controlActivity = "books.app/.Main")
        val book = CardRecord("app", "常读", page = page, pinOrder = 1, category = "阅读")
        val route = PageRoute("books.app", "阅读器", emptyList(), "书架")
        val web = CardRecord("web", "网页", page = PageTarget("https://example.org", 10))
        val other = book.copy(id = "other")
        val legacy = book.copy(id = "route", page = PageTarget(null, 1, route))
        val fixture = fixture(listOf(book, web, other, legacy))
        fixture.initialize()

        assertFalse(fixture.actions.setAppCardRoute(web.id, route))
        assertFalse(fixture.actions.setAppCardRoute(book.id, route.copy(packageName = "maps.app")))
        assertEquals(0, fixture.store.writes)
        advanceTimeBy(10)
        assertTrue(fixture.actions.setAppCardRoute(book.id, route))
        val next = route.copy(targetLabel = "收藏")
        advanceTimeBy(30)
        assertTrue(fixture.actions.setAppCardRoute(book.id, next))
        val updated = fixture.store.disk!!.first()
        assertEquals(book.copy(page = page.copy(route = next, verifiedAt = testScheduler.currentTime)), updated)
        assertEquals(listOf(web, other, legacy), fixture.store.disk!!.drop(1))
        assertFalse(fixture.actions.setAppCardRoute(legacy.id, next.copy(packageName = "other.app")))
        assertTrue(fixture.actions.setAppCardRoute(legacy.id, next))
        assertEquals(next, fixture.store.disk!!.last().page?.route)
    }

    @Test fun `widget pages keep separate identities names and providers across relaunch`() = runTest {
        val legacy = Json.decodeFromString<CardRecord>(
            """{"id":"web","title":"网页","page":{"url":"https://example.org","verifiedAt":10}}"""
        )
        assertEquals(PageTarget("https://example.org", 10), legacy.page)
        val initial = fixture(listOf(legacy))
        initial.initialize()
        val novel = PageTarget(null, 20, widget = WidgetPage("test.novel", "test.novel.Shelf", "小说"))
        val reader = PageTarget(null, 30, widget = WidgetPage("test.reader", "test.reader.Shelf", "阅读器"))
        val first = requireNotNull(initial.actions.saveWidgetPage("书架", novel))
        val second = requireNotNull(initial.actions.saveWidgetPage("书架", reader))
        assertNotEquals(first, second)
        initial.actions.renameCard(first, "睡前书架")
        runCurrent()

        val saved = Json.encodeToString(requireNotNull(initial.store.disk))
        val relaunched = fixture(Json.decodeFromString<List<CardRecord>>(saved))
        relaunched.initialize()
        assertEquals(listOf(legacy, CardRecord(first, "睡前书架", page = novel),
            CardRecord(second, "书架", page = reader)), relaunched.state.cards)
    }

    @Test fun `widget cards retain catalog rules and leave an active trial alone`() = runTest {
        val fixture = fixture(emptyList())
        fixture.initialize()
        fixture.actions.openCreator(templates.last())
        fixture.actions.trialDraft()
        runCurrent()
        val draft = fixture.state.draft
        assertEquals(RunPhase.RUNNING, draft?.phase)

        val template = templates.first()
        val first = requireNotNull(fixture.actions.saveWidgetCard(template.id))
        val second = requireNotNull(fixture.actions.saveWidgetCard(template.id))
        runCurrent()
        assertNotEquals(first, second)
        val expected = listOf(first, second).map { id ->
            CardRecord(id, template.title, template.kind, template.rule, originalPrompt = template.examplePrompt)
        }
        assertEquals(expected, fixture.store.disk)
        assertEquals(expected, fixture.state.cards)
        assertEquals(draft, fixture.state.draft)
        finishOperations()
        assertEquals(RunPhase.SUCCEEDED, fixture.state.draft?.phase)
        assertEquals(1, fixture.device.calls)
    }

    @Test fun `widget creation returns an id only for a confirmed catalog card`() = runTest {
        val fixture = fixture(emptyList())
        fixture.initialize()
        val templateId = templates.first().id
        assertNull(fixture.actions.saveWidgetCard("unknown"))
        assertEquals(0, fixture.store.writes)
        fixture.store.failWrite = true
        assertNull(fixture.actions.saveWidgetCard(templateId))
        assertTrue(fixture.store.disk!!.isEmpty())
        fixture.store.failWrite = false
        fixture.store.failAfterCommit = true
        val committed = requireNotNull(fixture.actions.saveWidgetCard(templateId))
        assertEquals(committed, fixture.store.disk!!.single().id)
        fixture.store.failAfterCommit = false

        fixture.actions.resetDemo { assertEquals(setOf(committed), it) }
        assertNull(fixture.actions.saveWidgetCard(templateId))
        runCurrent()
        assertEquals(templates.map { "starter-${it.id}" }, fixture.state.cards.map { it.id })
    }

    @Test fun `verified cloud updates reuse the local card record`() = runTest {
        val fixture = fixture()
        fixture.initialize()
        val key = CloudCardKey("test-space", "remote")
        val count = fixture.state.cards.size
        fixture.actions.openCloudRule(templates.first(), key, null, "日常")
        fixture.actions.trialDraft()
        finishOperations()
        fixture.actions.saveDraft()
        finishOperations()
        val imported = fixture.state.cards.single { it.cloud == key }
        fixture.actions.openCloudRule(templates.first().copy(title = "重命名"), key, imported.id, "共享")
        fixture.actions.trialDraft()
        finishOperations()
        fixture.actions.saveDraft()
        finishOperations()
        assertEquals(count + 1, fixture.state.cards.size)
        val restored = fixture.state.cards.single { it.cloud == key }
        assertEquals(imported.id, restored.id)
        assertEquals("重命名", restored.title)
        assertEquals("共享", restored.category)
    }

    @Test fun `workflow steps await fresh evidence and stop on failure`() = runTest {
        val fixture = fixture()
        fixture.initialize()
        val ids = fixture.state.cards.map { it.id }
        assertTrue(fixture.actions.runWorkflowStep(ids.first()))
        fixture.actions.changeScenario(DemoScenario.READ_FAILURE)
        val completed = ids.takeWhile { fixture.actions.runWorkflowStep(it) }
        assertTrue(completed.isEmpty())
        assertEquals(2, fixture.device.calls)
        assertNotNull(fixture.state.cards.first().snapshot)
    }

    @Test fun `first launch and an intentionally empty collection both start without demos`() = runTest {
        val first = fixture(null)
        first.initialize()
        assertTrue(first.state.cards.isEmpty())
        assertNotNull(first.store.disk)
        val empty = fixture(emptyList())
        empty.initialize()
        assertTrue(empty.state.cards.isEmpty())
    }

    @Test fun `relaunch interrupts active runs without dropping verified data`() = runTest {
        val template = templates.first()
        val stored = listOf(RunPhase.QUEUED, RunPhase.RUNNING, RunPhase.NEEDS_USER).mapIndexed { i, phase ->
            CardRecord("card-$i", "旧卡片", template.kind, template.rule, oldSnapshot,
                RunInfo("run-$i", phase))
        }
        val fixture = fixture(stored)
        fixture.initialize()
        fixture.state.cards.forEach {
            assertEquals(RunPhase.INTERRUPTED, it.run?.phase)
            assertEquals(oldSnapshot, it.snapshot)
        }
        assertEquals(fixture.state.cards, fixture.store.disk)
    }

    @Test fun `refresh failure and takeover preserve last successful snapshot and timestamp`() = runTest {
        val fixture = fixture()
        fixture.initialize()
        val id = fixture.state.cards.first().id
        fixture.actions.refreshCard(id)
        finishOperations()
        val previous = fixture.state.cards.first().snapshot
        assertNotNull(previous)
        for (scenario in listOf(DemoScenario.READ_FAILURE, DemoScenario.NEEDS_USER, DemoScenario.WRONG_TARGET)) {
            fixture.actions.changeScenario(scenario)
            fixture.actions.refreshCard(id)
            finishOperations()
            val card = fixture.state.cards.first()
            assertEquals(previous, card.snapshot)
            assertEquals(if (scenario == DemoScenario.NEEDS_USER) RunPhase.NEEDS_USER else RunPhase.FAILED,
                card.run?.phase)
        }
    }

    @Test fun `duplicate refresh starts one operation and all cards share one device lane`() = runTest {
        val fixture = fixture()
        fixture.initialize()
        val ids = fixture.state.cards.map { it.id }
        fixture.actions.refreshCard(ids[0])
        fixture.actions.refreshCard(ids[0])
        fixture.actions.refreshCard(ids[1])
        fixture.actions.openCreator(templates.first())
        fixture.actions.trialDraft()
        finishOperations(4_000)
        assertEquals(3, fixture.device.calls)
        assertEquals(1, fixture.device.maxConcurrentCalls)
        assertTrue(fixture.state.cards.all { it.run?.phase == RunPhase.SUCCEEDED })
        assertEquals(RunPhase.SUCCEEDED, fixture.state.draft?.phase)
    }

    @Test fun `cancel stops an active read and preserves the previous valid result`() = runTest {
        val fixture = fixture(listOf(savedCard()))
        fixture.initialize()
        fixture.actions.refreshCard("saved")
        runCurrent()
        assertEquals(RunPhase.RUNNING, fixture.state.cards.single().run?.phase)
        fixture.actions.cancelCard("saved")
        runCurrent()
        val card = fixture.state.cards.single()
        assertEquals(RunPhase.CANCELLED, card.run?.phase)
        assertEquals(oldSnapshot, card.snapshot)
        assertEquals(1, fixture.device.cancelledCalls)
    }

    @Test fun `queued cancellation never reaches the device`() = runTest {
        val fixture = fixture()
        fixture.initialize()
        val ids = fixture.state.cards.map { it.id }
        fixture.actions.refreshCard(ids[0])
        fixture.actions.refreshCard(ids[1])
        runCurrent()
        fixture.actions.cancelCard(ids[1])
        finishOperations()
        assertEquals(1, fixture.device.calls)
        assertEquals(RunPhase.CANCELLED, fixture.state.cards[1].run?.phase)
    }

    @Test fun `only a page service block carries a recoverable connection prompt`() = runTest {
        val task = savedCard()
        var response = DeviceResponse.NeedsUser("服务未连接", requiresPageReading = true)
        val reader = RuleEngine(object : DeviceGateway {
            override suspend fun inspect(sourceId: String, targetKey: String) = response
        })
        val controller = PrototypeController(MemoryCardStore(listOf(task)), FixedCompiler(templates.first()),
            reader, templates, backgroundScope)
        controller.initialize()
        controller.actions.refreshCard(task.id)
        finishOperations()
        assertTrue(controller.state.value.cards.single().run!!.requiresPageService)
        response = DeviceResponse.NeedsUser("请登录")
        controller.actions.resumeCard(task.id)
        finishOperations()
        val card = controller.state.value.cards.single()
        assertEquals("请登录", card.run?.message)
        assertFalse(card.run!!.requiresPageService)
        assertEquals(oldSnapshot, card.snapshot)
    }

    @Test fun `cancelling a user handoff also works after the device job has ended`() = runTest {
        val fixture = fixture(listOf(savedCard()))
        fixture.initialize()
        fixture.actions.changeScenario(DemoScenario.NEEDS_USER)
        fixture.actions.refreshCard("saved")
        finishOperations()
        assertEquals(RunPhase.NEEDS_USER, fixture.state.cards.single().run?.phase)
        fixture.actions.cancelCard("saved")
        runCurrent()
        assertEquals(RunPhase.CANCELLED, fixture.state.cards.single().run?.phase)
        assertEquals(oldSnapshot, fixture.state.cards.single().snapshot)
        assertEquals(1, fixture.device.calls)
    }

    @Test fun `model approval is bound to exact text and never approves the device trial`() = runTest {
        val sent = mutableListOf<String>()
        val fixture = fixture(emptyList(), compiler = object : RuleCompiler {
            override suspend fun compile(prompt: String) = CompileResult.NeedsModel
            override suspend fun compileWithModel(prompt: String): CompileResult {
                sent += prompt
                return CompileResult.Success(templates.first())
            }
        })
        fixture.initialize()
        with(fixture.actions) {
            val old = templates.last()
            openCreator(old)
            changePrompt(old.examplePrompt + "。")
            runCurrent()
            assertEquals(old, fixture.state.draft?.template)
            changePrompt("快递")
            trialDraft()
            finishOperations()
            assertTrue(fixture.state.draft!!.needsModelApproval)
            changePrompt("快递取件")
            confirmTemplateMatch("快递")
            confirmTemplateMatch("快递取件")
            trialDraft()
            finishOperations()
            assertTrue(sent.isEmpty())
            confirmTemplateMatch("快递取件")
            finishOperations()
            assertEquals(listOf("快递取件"), sent)
            assertEquals(templates.first().title, fixture.state.draft?.title)
            assertEquals(0, fixture.device.calls)
            assertNull(fixture.state.draft?.preview)
            confirmTemplateMatch("快递取件")
            trialDraft()
            finishOperations()
            assertNotNull(fixture.state.draft?.preview)
            assertEquals(1, sent.size)
        }
    }

    @Test fun `default title follows the rule while a chosen title survives edits`() = runTest {
        val fixture = fixture(emptyList())
        fixture.initialize()
        with(fixture.actions) {
            openCreator(templates.last())
            changePrompt(templates.first().examplePrompt)
            trialDraft()
            finishOperations()
            assertEquals(templates.first().title, fixture.state.draft?.title)
            changeTitle("我的订单")
            selectTemplate(templates.last())
            trialDraft()
            finishOperations()
            assertEquals("我的订单", fixture.state.draft?.title)
        }
    }

    @Test fun `only a successful unchanged trial can be saved and repeated save is deduplicated`() = runTest {
        val fixture = fixture(emptyList())
        fixture.initialize()
        fixture.actions.openCreator(templates.first())
        fixture.actions.saveDraft()
        runCurrent()
        assertTrue(fixture.state.cards.isEmpty())
        fixture.actions.trialDraft()
        finishOperations()
        assertEquals(RunPhase.SUCCEEDED, fixture.state.draft?.phase)
        fixture.actions.changePrompt("修改后的快递需求")
        fixture.actions.saveDraft()
        runCurrent()
        assertNull(fixture.state.draft?.preview)
        assertTrue(fixture.state.cards.isEmpty())
        fixture.actions.trialDraft()
        finishOperations()
        fixture.actions.changeTitle("  我的取件  ")
        fixture.actions.saveDraft()
        fixture.actions.saveDraft()
        runCurrent()
        assertEquals("我的取件", fixture.state.cards.single().title)
        assertNotNull(fixture.state.cards.single().snapshot)
        assertNull(fixture.state.draft)
    }

    @Test fun `edited rule must pass before replacing the same card and failed trials preserve disk`() = runTest {
        val old = savedCard().copy(pinOrder = 7, coverUri = "file:cover")
        val fixture = fixture(listOf(old))
        fixture.initialize()
        fixture.actions.editRule(old.id)
        fixture.actions.changeRuleFieldLabel("status", "")
        fixture.actions.trialDraft()
        finishOperations()
        assertEquals(RunPhase.FAILED, fixture.state.draft?.phase)
        fixture.actions.saveDraft()
        runCurrent()
        assertEquals(old, fixture.store.disk!!.single())

        fixture.actions.changeRuleFieldLabel("status", "最新状态")
        fixture.actions.trialDraft()
        finishOperations()
        assertEquals("最新状态", fixture.state.draft?.preview?.fields?.single()?.label)
        assertEquals(old, fixture.state.cards.single())
        fixture.actions.changeTitle("修改后的卡片")
        fixture.actions.saveDraft()
        runCurrent()
        val updated = fixture.store.disk!!.single()
        assertEquals(old.id, updated.id)
        assertEquals(old.pinOrder, updated.pinOrder)
        assertEquals(old.coverUri, updated.coverUri)
        assertEquals("修改后的卡片", updated.title)
        assertEquals("最新状态", updated.snapshot!!.fields.single().label)
        assertEquals("最新状态", updated.rule!!.steps.filterIsInstance<RuleStep.ReadField>().single().label)
    }

    @Test fun `imported candidate keeps its own rule and never overwrites an existing card`() = runTest {
        val old = savedCard()
        val fixture = fixture(listOf(old))
        fixture.initialize()
        val imported = templates.last().copy(title = "来自文件")
        fixture.actions.openCreator(imported)
        fixture.actions.saveDraft()
        runCurrent()
        assertEquals(listOf(old), fixture.store.disk)
        fixture.actions.trialDraft()
        finishOperations()
        fixture.actions.saveDraft()
        runCurrent()
        assertEquals(old, fixture.store.disk!!.first())
        assertEquals(imported.rule, fixture.store.disk!!.last().rule)
        assertNotEquals(old.id, fixture.store.disk!!.last().id)
    }

    @Test fun `closing a trial cancels work and a reopened creator has no stale result`() = runTest {
        val fixture = fixture()
        fixture.initialize()
        fixture.actions.openCreator(templates.first())
        fixture.actions.trialDraft()
        runCurrent()
        fixture.actions.closeCreator()
        fixture.actions.openCreator(templates.last())
        finishOperations()
        assertEquals(templates.last().examplePrompt, fixture.state.draft?.prompt)
        assertEquals(RunPhase.IDLE, fixture.state.draft?.phase)
        assertNull(fixture.state.draft?.preview)
        assertEquals(1, fixture.device.cancelledCalls)
    }

    @Test fun `simulated takeover starts a fresh verified observation`() = runTest {
        val fixture = fixture()
        fixture.initialize()
        fixture.actions.changeScenario(DemoScenario.NEEDS_USER)
        fixture.actions.openCreator(templates.first())
        fixture.actions.trialDraft()
        finishOperations()
        assertEquals(RunPhase.NEEDS_USER, fixture.state.draft?.phase)
        fixture.actions.trialDraft()
        finishOperations()
        assertEquals(DemoScenario.NORMAL, fixture.state.scenario)
        assertEquals(RunPhase.SUCCEEDED, fixture.state.draft?.phase)
        assertEquals(2, fixture.device.calls)
    }

    @Test fun `failed final persistence never exposes an uncommitted new snapshot`() = runTest {
        val fixture = fixture(listOf(savedCard()))
        fixture.initialize()
        fixture.actions.refreshCard("saved")
        runCurrent()
        fixture.store.failWrite = true
        finishOperations()
        val card = fixture.state.cards.single()
        assertEquals(oldSnapshot, card.snapshot)
        assertEquals(RunPhase.FAILED, card.run?.phase)
        assertEquals(oldSnapshot, fixture.store.disk!!.single().snapshot)
        assertNotNull(fixture.state.notice)
    }

    @Test fun `unreadable data is preserved until the user explicitly resets`() = runTest {
        val fixture = fixture(null)
        fixture.store.failRead = true
        fixture.initialize()
        assertTrue(fixture.state.cards.isEmpty())
        assertTrue(fixture.state.collectionLoadFailed)
        assertNull(fixture.store.disk)
        fixture.actions.openCreator(templates.first())
        fixture.actions.trialDraft()
        finishOperations()
        fixture.actions.saveDraft()
        runCurrent()
        assertNull(fixture.store.disk)
        fixture.actions.resetDemo { assertTrue(it.isEmpty()) }
        runCurrent()
        assertEquals(2, fixture.state.cards.size)
        assertFalse(fixture.state.collectionLoadFailed)
        assertNotNull(fixture.store.disk)
    }

    @Test fun `reset only releases replaced card history after a successful write`() = runTest {
        val original = savedCard()
        val phone = CardRecord("phone", "手机路线", phoneRoute = true)
        val fixture = fixture(listOf(original, phone))
        fixture.initialize()
        val removed = mutableListOf<Set<String>>()
        fixture.store.failWrite = true
        fixture.actions.resetDemo { removed += it }
        runCurrent()
        assertTrue(removed.isEmpty())
        assertEquals(listOf(original, phone), fixture.state.cards)
        fixture.store.failWrite = false
        fixture.actions.resetDemo { removed += it }
        runCurrent()
        assertEquals(listOf(setOf(original.id)), removed)
        assertTrue(fixture.state.cards.contains(phone))
    }

    @Test fun `deleting a running card cannot resurrect it when the read completes`() = runTest {
        val fixture = fixture()
        fixture.initialize()
        val id = fixture.state.cards.first().id
        fixture.actions.refreshCard(id)
        runCurrent()
        fixture.actions.deleteCard(id)
        finishOperations()
        assertFalse(fixture.state.cards.any { it.id == id })
        assertFalse(fixture.store.disk!!.any { it.id == id })
    }

    @Test fun `scheduled refresh only runs the saved schedule and persists a verified result`() = runTest {
        val f = fixture(listOf(savedCard()))
        f.initialize()
        val daily = CardRefreshSchedule(8, 30)
        val weekly = daily.copy(days = setOf(1, 5))
        f.actions.setRefreshSchedule("saved", weekly)
        runCurrent()
        assertEquals(weekly, f.store.disk!!.single().refreshSchedule)
        f.controller.scheduledRefresh("saved", daily)
        assertEquals(0, f.device.calls)
        f.controller.scheduledRefresh("saved", weekly)
        runCurrent()
        val refreshed = f.store.disk!!.single()
        assertEquals(1, f.device.calls)
        assertEquals(RunPhase.SUCCEEDED, refreshed.run?.phase)
        assertNotEquals(oldSnapshot, refreshed.snapshot)
        assertNull(refreshed.refreshPendingAt)
        f.actions.setRefreshSchedule("saved", null)
        runCurrent()
        f.controller.scheduledRefresh("saved", weekly)
        assertEquals(1, f.device.calls)
        assertNull(f.store.disk!!.single().refreshSchedule)
    }

    @Test fun `a deferred source resumes after restart once and only verified changes become unread`() = runTest {
        val daily = CardRefreshSchedule(8, 30)
        val task = savedCard().copy(refreshSchedule = daily)
        val locked = fixture(listOf(task), available = { false })
        locked.initialize()
        locked.controller.scheduledRefresh(task.id, daily)
        val blocked = locked.store.disk!!.single()
        assertTrue(blocked.refreshDeferred)
        assertFalse(blocked.unreadResult)
        val restored = fixture(listOf(blocked))
        restored.initialize()
        restored.controller.retryPendingScheduledRefresh("other")
        assertEquals(0, restored.device.calls)
        repeat(2) { restored.controller.retryPendingScheduledRefresh() }
        assertEquals(1, restored.device.calls)
        val refreshed = restored.store.disk!!.single()
        assertFalse(refreshed.refreshDeferred)
        assertTrue(refreshed.unreadResult)
        assertNull(refreshed.refreshPendingAt)
        restored.actions.markResultSeen(task.id)
        runCurrent()
        assertFalse(restored.store.disk!!.single().unreadResult)
        restored.controller.scheduledRefresh(task.id, daily)
        assertFalse(restored.store.disk!!.single().unreadResult)
    }

    @Test fun `a scheduled attempt is not repeated after a failure cancellation or schedule change`() = runTest {
        val daily = CardRefreshSchedule(8, 30)
        var ready = false
        val f = fixture(listOf(savedCard().copy(refreshSchedule = daily)), available = { ready })
        f.initialize()
        f.controller.scheduledRefresh("saved", daily)
        f.actions.cancelCard("saved")
        runCurrent()
        ready = true
        f.controller.retryPendingScheduledRefresh()
        assertEquals(0, f.device.calls)
        advanceTimeBy(1000)
        f.actions.changeScenario(DemoScenario.READ_FAILURE)
        f.controller.scheduledRefresh("saved", daily)
        f.controller.retryPendingScheduledRefresh()
        assertEquals(1, f.device.calls)
        assertFalse(f.store.disk!!.single().unreadResult)
        ready = false
        f.controller.scheduledRefresh("saved", daily)
        f.actions.setRefreshSchedule("saved", daily.copy(hour = 12))
        runCurrent()
        ready = true
        f.controller.retryPendingScheduledRefresh()
        assertEquals(1, f.device.calls)
        assertNull(f.store.disk!!.single().refreshPendingAt)
    }

    @Test fun `only a missing page defers a scheduled read and cancel revokes it`() = runTest {
        val schedule = CardRefreshSchedule(9, 20)
        val task = savedCard().copy(refreshSchedule = schedule)
        val store = MemoryCardStore(listOf(task))
        var calls = 0
        val reader = RuleEngine(object : DeviceGateway {
            override suspend fun inspect(sourceId: String, targetKey: String): DeviceResponse {
                calls++
                return DeviceResponse.NeedsUser("等待目标页", waitingForPage = true)
            }
        })
        val controller = PrototypeController(store, FixedCompiler(templates.first()), reader, templates,
            backgroundScope, canReadInBackground = { true })
        controller.initialize()
        controller.scheduledRefresh(task.id, schedule)
        assertTrue(store.disk!!.single().refreshDeferred)
        controller.retryPendingScheduledRefresh(task.rule!!.sourceId)
        assertEquals(2, calls)
        controller.actions.cancelCard(task.id)
        runCurrent()
        controller.retryPendingScheduledRefresh()
        assertEquals(2, calls)
        assertEquals(RunPhase.CANCELLED, store.disk!!.single().run?.phase)
        assertEquals(oldSnapshot, store.disk!!.single().snapshot)
    }

    @Test fun `foreground-only tasks keep the old result until a successful manual check`() = runTest {
        val daily = CardRefreshSchedule(20, 0)
        val task = savedCard().copy(rule = templates.last().rule, refreshSchedule = daily)
        val f = fixture(listOf(task))
        f.initialize()
        f.controller.scheduledRefresh(task.id, daily)
        assertEquals(0, f.device.calls)
        val pending = f.store.disk!!.single()
        assertNotNull(pending.refreshPendingAt)
        assertEquals(task.snapshot, pending.snapshot)
        assertEquals(task.run, pending.run)
        f.actions.changeScenario(DemoScenario.READ_FAILURE)
        f.actions.refreshCard(task.id)
        finishOperations()
        assertNotNull(f.store.disk!!.single().refreshPendingAt)
        assertEquals(task.snapshot, f.store.disk!!.single().snapshot)
        f.actions.changeScenario(DemoScenario.NORMAL)
        f.actions.refreshCard(task.id)
        finishOperations()
        assertNull(f.store.disk!!.single().refreshPendingAt)
        assertEquals(RunPhase.SUCCEEDED, f.store.disk!!.single().run?.phase)
    }

    @Test fun `phone schedule waits for a new verified receipt and preserves the former result`() = runTest {
        val schedule = CardRefreshSchedule(9, 0)
        val phone = CardRecord("phone", "我的书架", phoneRoute = true, snapshot = oldSnapshot,
            run = RunInfo("old", RunPhase.SUCCEEDED))
        val receipts = MutableStateFlow(listOf(phone))
        val requested = mutableListOf<String>()
        val source = object : PhoneCardSource {
            override val cards = receipts
            override suspend fun perform(id: String, action: PhoneCardAction, taskId: String?) = error("定时不走手动入口")
            override suspend fun refreshInBackground(id: String): PhoneDispatch {
                requested += id
                return PhoneDispatch.STARTED
            }
        }
        val f = fixture(emptyList(), source)
        f.initialize()
        f.actions.setRefreshSchedule(phone.id, schedule)
        runCurrent()
        f.controller.scheduledRefresh(phone.id, schedule)
        assertEquals(listOf(phone.id), requested)
        receipts.value = listOf(phone.copy(title = "改名"))
        runCurrent()
        assertNotNull(f.store.disk!!.single().refreshPendingAt)
        receipts.value = listOf(phone.copy(run = RunInfo("new", RunPhase.FAILED)))
        runCurrent()
        assertEquals(oldSnapshot, f.store.disk!!.single().snapshot)
        assertNotNull(f.store.disk!!.single().refreshPendingAt)
        val latest = oldSnapshot.copy(fetchedAt = 200)
        receipts.value = listOf(phone.copy(run = RunInfo("newer", RunPhase.SUCCEEDED), snapshot = latest))
        runCurrent()
        val result = f.store.disk!!.single()
        assertEquals(schedule, result.refreshSchedule)
        assertNull(result.refreshPendingAt)
        assertEquals(latest, result.snapshot)
    }

    @Test fun `a delayed assistant connection dispatches only one attempt and waits for a receipt`() = runTest {
        val schedule = CardRefreshSchedule(7, 15)
        val card = CardRecord("phone", "时钟", phoneRoute = true, snapshot = oldSnapshot,
            run = RunInfo("base", RunPhase.SUCCEEDED))
        val requests = mutableListOf<String>()
        val source = object : PhoneCardSource {
            var connected = false
            override val cards = MutableStateFlow(listOf(card))
            override fun backgroundAvailable() = connected
            override suspend fun refreshInBackground(id: String): PhoneDispatch {
                requests += id
                return PhoneDispatch.STARTED
            }
            override suspend fun perform(id: String, action: PhoneCardAction, taskId: String?) = error("不可走前台")
        }
        val f = fixture(emptyList(), source)
        f.initialize()
        f.actions.setRefreshSchedule(card.id, schedule)
        runCurrent()
        f.controller.scheduledRefresh(card.id, schedule)
        f.controller.retryPendingScheduledRefresh()
        assertTrue(requests.isEmpty())
        source.connected = true
        repeat(3) { f.controller.retryPendingScheduledRefresh() }
        assertEquals(listOf(card.id), requests)
        assertNotNull(f.store.disk!!.single().refreshPendingAt)
        source.cards.value = listOf(card.copy(run = RunInfo("new", RunPhase.CANCELLED)))
        runCurrent()
        f.controller.retryPendingScheduledRefresh()
        assertEquals(1, requests.size)
        assertFalse(f.store.disk!!.single().unreadResult)
    }

    @Test fun `disconnect during dispatch defers once but manual routes and stopped attempts are not retried`() = runTest {
        val schedule = CardRefreshSchedule(9, 15)
        val phone = CardRecord("phone", "时钟", phoneRoute = true, run = RunInfo("base", RunPhase.SUCCEEDED))
        val source = object : PhoneCardSource {
            override val cards = MutableStateFlow(listOf(phone))
            var answer = PhoneDispatch.WAITING
            var attempts = 0
            override suspend fun refreshInBackground(id: String): PhoneDispatch {
                attempts++
                return answer
            }
            override suspend fun perform(id: String, action: PhoneCardAction, taskId: String?) { assertEquals(PhoneCardAction.CANCEL, action) }
        }
        val f = fixture(emptyList(), source)
        f.initialize()
        f.actions.setRefreshSchedule(phone.id, schedule)
        runCurrent()
        f.controller.scheduledRefresh(phone.id, schedule)
        assertTrue(f.store.disk!!.single().refreshDeferred)
        source.answer = PhoneDispatch.STARTED
        repeat(2) { f.controller.retryPendingScheduledRefresh() }
        assertEquals(2, source.attempts)
        assertFalse(f.store.disk!!.single().refreshDeferred)
        source.cards.value = listOf(phone.copy(run = RunInfo("started", RunPhase.FAILED)))
        runCurrent()
        f.controller.retryPendingScheduledRefresh()
        assertEquals(2, source.attempts)
        source.answer = PhoneDispatch.SKIPPED
        f.controller.scheduledRefresh(phone.id, schedule)
        f.controller.retryPendingScheduledRefresh()
        assertEquals(3, source.attempts)
        source.answer = PhoneDispatch.WAITING
        f.controller.scheduledRefresh(phone.id, schedule)
        f.actions.cancelCard(phone.id)
        runCurrent()
        f.controller.retryPendingScheduledRefresh()
        assertEquals(4, source.attempts)
        assertFalse(f.store.disk!!.single().refreshDeferred)
    }

    @Test fun `only the watched reading changes the dot when assistant wording varies`() {
        fun chapter(n: String?, note: String, target: String = "长夜") = CardSnapshot(listOf(
            FieldValue("result", "核验结果", "$target · 第${n}章\n$note"), FieldValue("target", "查询对象", target)
        ), 20, "书架", observedValue = n)
        val initial = CardRecord("book", "更新", phoneRoute = true, snapshot = chapter("9", "首次建立基准"))
        assertFalse(initial.unreadAfter(chapter("9", "未发现新增章节")))
        assertTrue(initial.unreadAfter(chapter("10", "有新增章节")))
        assertFalse(initial.copy(snapshot = chapter("10", "有新增章节")).unreadAfter(chapter("10", "未发现新增章节")))
        assertFalse(initial.copy(unreadResult = true).unreadAfter(chapter("11", "首次建立基准", "远山")))
        assertFalse(initial.copy(snapshot = chapter(null, "旧版")).unreadAfter(chapter("9", "未发现新增章节")))
    }

    @Test fun `guided book is saved once and only a verified later reading advances it`() = runTest {
        val store = MemoryCardStore(emptyList())
        var visibleChapter: String? = null
        var activeCalls = 0
        val rule = RuleSpec(id = "latest", sourceId = "source", targetKey = "book", steps = listOf(
            RuleStep.AssertTarget("book"), RuleStep.ReadField("value", "value", "最新章"), RuleStep.RequireField("value")))
        fun reader(read: () -> String?) = RuleEngine(object : DeviceGateway {
            override suspend fun inspect(sourceId: String, targetKey: String) = read()?.let {
                DeviceResponse.Ready(DeviceSnapshot(sourceId, targetKey, mapOf("value" to it), "测试书架"))
            } ?: DeviceResponse.NeedsUser("打开养书分组后重试")
        }) { testScheduler.currentTime }
        val controller = PrototypeController(store, FixedCompiler(templates.first()),
            reader { activeCalls++; "第130章" }, templates, backgroundScope, {}, now = { testScheduler.currentTime },
            scheduledEngine = reader { visibleChapter }, canReadInBackground = { it.rule?.sourceId == "source" })
        controller.initialize()
        val actions = controller.actions
        suspend fun save(value: String) = actions.saveGuidedTask("chat-1", "远山", "检查新章", rule,
            CardSnapshot(listOf(FieldValue("value", "最新章", value)), 100L), GuidedComparison.LATEST_CHAPTER)
        assertNull(save("已读至第128章"))
        val id = save("第128章")!!
        assertEquals(id, save("第129章"))
        val baseline = store.disk!!.single().snapshot
        assertEquals("第128章", baseline!!.fields.last().value)
        assertNull(store.disk!!.single().refreshSchedule)
        val daily = CardRefreshSchedule(8, 30)
        actions.setRefreshSchedule(id, daily)
        runCurrent()
        controller.scheduledRefresh(id, daily)
        assertEquals(baseline, store.disk!!.single().snapshot)
        assertNotNull(store.disk!!.single().refreshPendingAt)
        advanceTimeBy(86_400_000)
        visibleChapter = "第3章"
        controller.scheduledRefresh(id, daily)
        assertEquals(baseline, store.disk!!.single().snapshot)
        advanceTimeBy(86_400_000)
        visibleChapter = "第129章"
        controller.scheduledRefresh(id, daily)
        assertEquals(store.disk!!.single().run.toString(), "有新增章节 · 第128章 → 第129章", store.disk!!.single().snapshot!!.fields.first().value)
        assertNull(store.disk!!.single().refreshPendingAt)
        assertEquals(0, activeCalls)
        actions.refreshCard(id)
        runCurrent()
        assertEquals(1, activeCalls)
        assertEquals("有新增章节 · 第129章 → 第130章", store.disk!!.single().snapshot!!.fields.first().value)
    }

    @Test fun `older card json has no schedule or pending occurrence`() {
        val card = Json.decodeFromString<CardRecord>("""{"id":"old","title":"原卡片"}""")
        assertNull(card.refreshSchedule)
        assertNull(card.refreshPendingAt)
    }

    private fun TestScope.fixture(stored: List<CardRecord>? = templates.map { CardRecord(it.id, it.title, it.kind, it.rule) },
                                  phoneCards: PhoneCardSource? = null, compiler: RuleCompiler = FixedCompiler(templates.first()),
                                  available: (String) -> Boolean = { it == templates.first().rule.sourceId }): Fixture {
        val store = MemoryCardStore(stored)
        val device = ObservedDevice(templates.associate { it.rule.sourceId to it.rule.targetKey })
        var id = 0
        // 控制器挂在 backgroundScope 上，用例结束会取消它。设备和 now 都用虚拟时钟，避免两套时间。
        val controller = PrototypeController(
            store, compiler, RuleEngine(device) { testScheduler.currentTime }, templates,
            backgroundScope, device::setScenario, now = { testScheduler.currentTime }, newId = { "id-${++id}" },
            canReadInBackground = { it.rule?.sourceId?.let(available) == true }, phoneCards = phoneCards,
        )
        return Fixture(controller, store, device, this)
    }

    private fun TestScope.finishOperations(time: Long = 2_000) { advanceTimeBy(time); runCurrent() }

    private data class Fixture(
        val controller: PrototypeController,
        val store: MemoryCardStore,
        val device: ObservedDevice,
        val test: TestScope,
    ) {
        val state get() = controller.state.value
        val actions get() = controller.actions
        suspend fun initialize() { controller.initialize(); test.runCurrent() }
    }

    private companion object {
        val oldSnapshot = CardSnapshot(listOf(FieldValue("status", "状态", "旧结果")), 100)
        val templates = listOf(TemplateKind.EXPRESS, TemplateKind.DELIVERY).map { kind ->
            val sourceId = "demo.${kind.name}"
            TemplateDefinition(kind.name, "示例${kind.name}", "演示", kind, "示例需求${kind.name}",
                RuleSpec(id = kind.name, sourceId = sourceId, targetKey = kind.name, steps = listOf(
                    RuleStep.AssertTarget(kind.name), RuleStep.ReadField("status", "status", "状态"),
                    RuleStep.RequireField("status"),
                )))
        }
        fun savedCard() = templates.first().let {
            CardRecord("saved", "已有卡片", it.kind, it.rule, oldSnapshot, RunInfo("old", RunPhase.SUCCEEDED))
        }
    }
}
