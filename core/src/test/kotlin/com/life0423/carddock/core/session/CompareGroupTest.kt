package com.life0423.carddock.core.session

import com.life0423.carddock.core.engine.RuleEngine
import com.life0423.carddock.core.model.CompareGroupField
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.ComparisonFieldReading
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.testing.FixedCompiler
import com.life0423.carddock.core.testing.MemoryCardStore
import com.life0423.carddock.core.testing.ObservedDevice
import com.life0423.carddock.core.testing.UiFixture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** 验证真实控制器的组引用、顺序、原子失败与再次启动行为，不另写业务算法。 */
@OptIn(ExperimentalCoroutinesApi::class)
class CompareGroupTest {
    private val originals = (1..5).map { UiFixture.card.copy(id = "card-$it", title = "卡片 $it") }
    private val template = TemplateDefinition("test", "卡片", "测试", requireNotNull(originals.first().kind), "读取", requireNotNull(originals.first().rule))

    @Test fun `create rename remove dissolve and restart preserve every skill`() = runTest {
        val store = MemoryCardStore(originals)
        val controller = controller(store)
        controller.initialize()
        runCurrent()
        controller.actions.createGroup(" 对比 ", listOf("card-4", "card-2", "card-5"))
        runCurrent()
        val group = controller.state.value.groups.single()
        assertEquals("对比", group.name)
        assertEquals(listOf("card-1", "card-4", "card-2", "card-5", "card-3"), store.disk!!.map { it.id })
        assertEquals(originals.associateBy { it.id }, store.disk!!.associateBy { it.id })

        controller.actions.renameGroup(group.id, "修改后的名称")
        runCurrent()
        assertEquals("修改后的名称", store.groups.single().name)
        controller.actions.removeGroupMember(group.id, "card-4")
        runCurrent()
        assertEquals(listOf("card-2", "card-5"), store.groups.single().memberCardIds)
        assertEquals(listOf("card-1", "card-2", "card-5", "card-4", "card-3"), store.disk!!.map { it.id })

        val restarted = controller(store)
        restarted.initialize()
        runCurrent()
        assertEquals(controller.state.value.groups, restarted.state.value.groups)
        assertEquals(controller.state.value.cards, restarted.state.value.cards)
        restarted.actions.dissolveGroup(group.id)
        runCurrent()
        assertTrue(store.groups.isEmpty())
        assertEquals(originals.associateBy { it.id }, store.disk!!.associateBy { it.id })
    }

    @Test fun `app stack reuses only plain entries and commits once in tap order`() = runTest {
        val clock = AppShortcut("clock/clock.Main", "时钟")
        val maps = AppShortcut("maps/maps.Main", "地图")
        val local = CardRecord("saved", "出门", page = PageTarget(
            null, 0L, controlActivity = maps.activity), pinOrder = 1)
        val store = MemoryCardStore(originals + local)
        val first = controller(store)
        first.initialize()
        runCurrent()
        val writes = store.writes
        val groupId = first.actions.saveAppGroup("  上班路上  ", listOf(clock, maps))
        assertNotNull(groupId)
        assertEquals(writes + 1, store.writes)
        val reopened = controller(store)
        reopened.initialize()
        runCurrent()
        val space = reopened.state.value
        assertEquals(originals + local, space.cards.dropLast(1))
        assertEquals(clock.activity, space.cards.last().page?.controlActivity)
        val group = space.groups.single()
        assertEquals(groupId, group.id)
        assertEquals("上班路上", group.name)
        assertEquals(listOf(space.cards.last().id, local.id), group.memberCardIds)
        reopened.actions.dissolveGroup(group.id)
        runCurrent()
        assertEquals(space.cards, reopened.state.value.cards)
        assertTrue(reopened.state.value.groups.isEmpty())
    }

    @Test fun `adding apps and sorting keep identity other groups routes and pinning across restart`() = runTest {
        val shelf = AppShortcut("books/books.Main", "小说")
        val reader = CardRecord("reader", "睡前读", page = PageTarget(null, 0L, controlActivity = shelf.activity),
            pinOrder = 1, coverUri = "content://covers/reader")
        val chat = AppShortcut("chat/chat.Main", "聊天")
        val messages = CardRecord("chat", "未读", page = PageTarget(null, 1,
            PageRoute("chat", "聊天", emptyList(), "未读"), controlActivity = chat.activity))
        val clock = CardRecord("clock", "时钟", page = PageTarget(null, 1, controlActivity = "clock/clock.Main"))
        val originalCards = listOf(reader, messages, clock)
        val group = CompareGroup("night", "夜间", listOf(messages.id, clock.id))
        val other = CompareGroup("other", "阅读", listOf(reader.id, clock.id))
        val store = MemoryCardStore(originalCards).apply { groups = listOf(group, other) }
        val c = controller(store)
        c.initialize()
        runCurrent()
        val writes = store.writes
        assertEquals(group.id, c.actions.addGroupApps(group.id, listOf(chat, shelf)))
        assertEquals(writes + 1, store.writes)
        assertEquals(originalCards, store.disk!!.dropLast(1))
        val added = store.disk!!.last()
        assertEquals(chat.activity, added.page?.controlActivity)
        assertNull(added.page?.route)
        val ids = listOf(messages.id, clock.id, added.id, reader.id)
        assertEquals(listOf(group.copy(memberCardIds = ids), other), store.groups)
        val order = listOf(reader.id, added.id, messages.id, clock.id)
        assertTrue(c.actions.reorderGroup(group.id, order))
        assertEquals(writes + 2, store.writes)
        val reopened = controller(store)
        reopened.initialize()
        runCurrent()
        assertEquals(listOf(group.copy(memberCardIds = order), other), reopened.state.value.groups)
        assertEquals(originalCards + added, reopened.state.value.cards)
    }

    @Test fun `short stored component reuses the same activity while a second entrance stays separate`() = runTest {
        val clock = CardRecord("clock", "计时", page = PageTarget(null, 0L, controlActivity = "clock/.Main"))
        val store = MemoryCardStore(listOf(clock))
        val c = controller(store)
        c.initialize()
        runCurrent()
        val main = AppShortcut("clock/clock.Main", "时钟")
        val alarm = AppShortcut("clock/clock.Alarm", "闹铃")
        val id = requireNotNull(c.actions.saveAppGroup("早上", listOf(main, alarm)))
        assertEquals(2, store.disk!!.size)
        assertEquals(clock, store.disk!!.first())
        assertEquals(alarm.activity, store.disk!!.last().page?.controlActivity)
        assertEquals(clock.id, store.groups.single().memberCardIds.first())
        assertNull(c.actions.addGroupApps(id, listOf(main)))
    }

    @Test fun `membership edits never drop members duplicate entries or change a verified comparison`() = runTest {
        val clock = AppShortcut("clock/clock.Main", "时钟")
        val maps = AppShortcut("maps/maps.Main", "地图")
        val mail = AppShortcut("mail/mail.Main", "邮件")
        val local = listOf(clock, maps).map { CardRecord(it.label, it.label, page = PageTarget(null, 0L, controlActivity = it.activity)) }
        val group = CompareGroup("daily", "日常", local.map { it.id })
        val verified = group.copy(id = "compare:1", criterion = "上班", fields = listOf(CompareGroupField("耗时")))
        val store = MemoryCardStore(local).apply { groups = listOf(group, verified) }
        val c = controller(store)
        c.initialize()
        runCurrent()
        val writes = store.writes
        val append = c.actions.addGroupApps
        val order = c.actions.reorderGroup
        assertNull(append("missing", listOf(mail)))
        assertNull(append(group.id, emptyList()))
        assertNull(append(group.id, listOf(mail, mail)))
        assertNull(append(group.id, listOf(mail, clock)))
        assertNull(append(verified.id, listOf(mail)))
        assertFalse(order(verified.id, group.memberCardIds.reversed()))
        assertFalse(order(group.id, listOf("时钟", "时钟")))
        assertFalse(order(group.id, listOf("时钟")))
        assertFalse(order(group.id, listOf("地图", "邮件")))
        assertEquals(writes, store.writes)
        store.failWrite = true
        assertNull(append(group.id, listOf(mail)))
        assertFalse(order(group.id, group.memberCardIds.reversed()))
        runCurrent()
        assertEquals(local, c.state.value.cards)
        assertEquals(listOf(group, verified), c.state.value.groups)
        assertEquals(local, store.disk)
        assertEquals(c.state.value.groups, store.groups)
    }

    @Test fun `adding an app does not reuse or change its saved destination`() = runTest {
        val chat = AppShortcut("chat/chat.Main", "聊天")
        val route = PageRoute("chat", "聊天", listOf(PageNavigationStep("运动")), "今日步数")
        val existing = CardRecord("sports", "运动", page = PageTarget(null, 1L, route, controlActivity = chat.activity))
        val store = MemoryCardStore(listOf(existing))
        val c = controller(store)
        c.initialize()
        runCurrent()
        assertNotNull(c.actions.saveAppGroup("日常", listOf(chat, AppShortcut("mail/mail.Main", "邮件"))))
        runCurrent()
        val state = c.state.value
        assertEquals(existing, state.cards.first { it.id == existing.id })
        val members = state.groups.single().memberCardIds
        assertFalse(existing.id in members)
        val first = state.cards.first { it.id == members.first() }
        assertEquals(chat.activity, first.page?.controlActivity)
        assertNull(first.page?.route)
    }

    @Test fun `the first card guide keeps the exact card and never substitutes another shortcut`() = runTest {
        val chat = AppShortcut("chat/chat.Main", "聊天", cardId = "sports")
        val mail = AppShortcut("mail/mail.Main", "邮件")
        val route = PageRoute("chat", "聊天", listOf(PageNavigationStep("运动")), "今日步数")
        val existing = CardRecord("sports", "运动", page = PageTarget(null, 1L, route, controlActivity = chat.activity),
            coverUri = "content://example/cover")
        val store = MemoryCardStore(listOf(existing))
        val c = controller(store)
        c.initialize()
        runCurrent()
        val save = c.actions.saveAppGroup
        assertNull(save("错误", listOf(chat.copy(cardId = "gone"), mail)))
        assertNull(save("错误", listOf(chat.copy(activity = "other/other.Main"), mail)))
        assertEquals(listOf(existing), store.disk)
        assertTrue(store.groups.isEmpty())
        assertNotNull(save("日常", listOf(chat, mail)))
        runCurrent()
        val members = c.state.value.groups.single().memberCardIds
        assertEquals(2, c.state.value.cards.size)
        assertEquals(existing.id, members.first())
        assertEquals(existing, c.state.value.cards.first { it.id == members.first() })
        assertEquals(mail.activity, c.state.value.cards.first { it.id == members.last() }.page?.controlActivity)
    }

    @Test fun `a failed or invalid app stack never leaves stray cards`() = runTest {
        val store = MemoryCardStore(originals)
        val controller = controller(store)
        controller.initialize()
        runCurrent()
        val clock = AppShortcut("clock/clock.Main", "时钟")
        val maps = AppShortcut("maps/maps.Main", "地图")
        val save = controller.actions.saveAppGroup
        assertNull(save("空", listOf(clock)))
        assertNull(save("重复", listOf(clock, clock)))
        assertNull(save(" ", listOf(clock, maps)))
        store.failWrite = true
        assertNull(save("出发", listOf(clock, maps)))
        assertEquals(originals, store.disk)
        assertTrue(store.groups.isEmpty())
    }

    @Test fun `invalid groups never partially change the space`() = runTest {
        val store = MemoryCardStore(originals)
        val controller = controller(store)
        controller.initialize()
        runCurrent()
        val invalidMembers = listOf(emptyList(), listOf("card-1"), listOf("card-1", "card-1"), listOf("card-1", "missing"))
        invalidMembers.forEach { members ->
            controller.actions.createGroup("组", members)
            runCurrent()
            assertTrue(store.groups.isEmpty())
            assertEquals(originals, store.disk)
        }
        controller.actions.createGroup("  ", listOf("card-1", "card-2"))
        runCurrent()
        assertTrue(store.groups.isEmpty())
        controller.actions.createGroup("组", listOf("card-1", "card-2"))
        runCurrent()
        val saved = store.groups
        controller.actions.renameGroup(saved.single().id, " ")
        runCurrent()
        assertEquals(saved, store.groups)
    }

    @Test fun `saved group and new members commit once together and shared references survive removal`() = runTest {
        val store = MemoryCardStore(originals)
        val c = controller(store)
        c.initialize()
        runCurrent()
        c.actions.createGroup("午餐", listOf("card-1", "card-2"))
        runCurrent()
        val first = store.groups.single()
        val read = ComparisonFieldReading("价格", "17元", "food.b", "B", "牛肉饭", 123)
        val second = CardRecord("draft-a", "午餐 B", snapshot = CardSnapshot(listOf(FieldValue("价格", "价格", "17元")), 123, "B"),
            coverUri = "file:///local/crop.png", comparisonReadings = listOf(read))
        val fields = listOf(CompareGroupField("门店", true), CompareGroupField("价格"))
        val memberIds = listOf(second.id, "card-2")
        suspend fun save() = c.actions.saveCompareGroup("thread", "工作餐", "同店同份数", fields, memberIds, listOf(second))
        store.failWrite = true
        assertNull(save())
        assertFalse(store.disk!!.any { it.id == second.id })
        assertEquals(listOf(first), store.groups)
        store.failWrite = false
        val writes = store.writes
        val group = requireNotNull(save())
        assertEquals(group, save())
        assertEquals(writes + 1, store.writes)
        assertEquals(second, store.disk!!.last())
        val added = store.groups.last()
        assertEquals(fields, added.fields)
        assertEquals("同店同份数", added.criterion)
        assertEquals(memberIds, added.memberCardIds)
        assertEquals(first, store.groups.first())
        c.actions.removeGroupMember(group, "card-2")
        runCurrent()
        assertEquals(listOf(first), store.groups)
        assertEquals(second, store.disk!!.single { it.id == second.id })
        c.actions.createGroup("再对比", listOf("card-1", second.id))
        runCurrent()
        assertEquals(2, store.groups.size)
        c.actions.deleteCard("card-1")
        runCurrent()
        assertTrue(store.groups.isEmpty())
        assertTrue(store.disk!!.any { it.id == second.id })
    }

    @Test fun `new group cannot steal a card id or commit an unobserved draft`() = runTest {
        val store = MemoryCardStore(originals)
        val c = controller(store)
        c.initialize()
        runCurrent()
        val fields = listOf(CompareGroupField("价格"))
        assertNull(c.actions.saveCompareGroup("t", "试用", "", fields, listOf("card-1", "unknown"), emptyList()))
        assertNull(c.actions.saveCompareGroup("t", "试用", "", fields, listOf("card-1", "card-2"), listOf(originals.first())))
        assertNull(c.actions.saveCompareGroup("t", "试用", "", fields, listOf("card-1", "unseen"), listOf(CardRecord("unseen", "未读取"))))
        assertTrue(store.groups.isEmpty())
        assertEquals(originals, store.disk)
    }

    @Test fun `two member removal dissolves and card deletion cleans references`() = runTest {
        val store = MemoryCardStore(originals)
        val controller = controller(store)
        controller.initialize()
        runCurrent()
        controller.actions.createGroup("组", listOf("card-1", "card-2"))
        runCurrent()
        controller.actions.removeGroupMember(store.groups.single().id, "card-1")
        runCurrent()
        assertTrue(store.groups.isEmpty())
        assertEquals(originals.associateBy { it.id }, store.disk!!.associateBy { it.id })
        controller.actions.createGroup("组", listOf("card-1", "card-2", "card-3"))
        runCurrent()
        controller.actions.deleteCard("card-2")
        runCurrent()
        assertEquals(listOf("card-1", "card-3"), store.groups.single().memberCardIds)
        controller.actions.deleteCard("card-3")
        runCurrent()
        assertTrue(store.groups.isEmpty())
        assertEquals(setOf("card-1", "card-4", "card-5"), store.disk!!.map { it.id }.toSet())
    }

    @Test fun `failed commit preserves the whole space and postcommit readback reconciles it`() = runTest {
        val store = MemoryCardStore(originals)
        val controller = controller(store)
        controller.initialize()
        runCurrent()
        store.failWrite = true
        controller.actions.createGroup("失败", listOf("card-2", "card-4"))
        runCurrent()
        assertEquals(originals, controller.state.value.cards)
        assertTrue(controller.state.value.groups.isEmpty())
        store.failWrite = false
        store.failAfterCommit = true
        controller.actions.createGroup("已提交", listOf("card-2", "card-4"))
        runCurrent()
        assertEquals(store.groups, controller.state.value.groups)
        assertEquals(store.disk, controller.state.value.cards)
        assertEquals("已提交", store.groups.single().name)
    }

    @Test fun `card refresh keeps group and resetting explicitly clears it`() = runTest {
        val store = MemoryCardStore(originals)
        val controller = controller(store)
        controller.initialize()
        runCurrent()
        controller.actions.togglePin("card-1")
        controller.actions.togglePin("card-3")
        runCurrent()
        val pinned = store.disk!!.filter { it.pinOrder != null }.sortedBy { it.pinOrder }.map { it.id }
        controller.actions.createGroup("保留", listOf("card-2", "card-1"))
        runCurrent()
        val groups = store.groups
        controller.actions.refreshCard("card-1")
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(groups, store.groups)
        val beforeRename = store.disk!!.single { it.id == "card-1" }
        controller.actions.renameCard("card-1", "  新卡名  ")
        runCurrent()
        controller.actions.renameCard("card-1", "  ")
        runCurrent()
        val reopened = controller(store)
        reopened.initialize()
        runCurrent()
        val cards = reopened.state.value.cards
        assertEquals(pinned, cards.filter { it.pinOrder != null }.sortedBy { it.pinOrder }.map { it.id })
        val memberId = reopened.state.value.groups.single().memberCardIds.last()
        val updated = cards.single { it.id == memberId }
        assertEquals("card-1", memberId)
        assertEquals(beforeRename.copy(title = "新卡名"), updated)
        assertEquals(store.disk!!.single { it.id == "card-1" }.snapshot, updated.snapshot)
        assertEquals(com.life0423.carddock.core.model.RunPhase.SUCCEEDED, updated.run?.phase)
        controller.actions.resetDemo { }
        runCurrent()
        assertTrue(store.groups.isEmpty())
    }

    @Test fun `release a shared cover when its last card is removed`() = runTest {
        val cover = "content://pictures/shared"
        val store = MemoryCardStore(originals.take(2).map { it.copy(coverUri = cover) })
        val released = mutableListOf<String>()
        val controller = controller(store) { released.add(it) }
        controller.initialize()
        assertTrue(controller.actions.saveCover("card-1", null))
        runCurrent()
        assertTrue(released.isEmpty())
        controller.actions.deleteCard("card-2")
        runCurrent()
        assertEquals(listOf(cover), released)
    }

    @Test fun `attachment keeps shared cover grant until last reference disappears`() = runTest {
        val uri = "content://documents/sample"
        val store = MemoryCardStore(originals.take(2))
        val released = mutableListOf<String>()
        val controller = controller(store) { released.add(it) }
        controller.initialize()
        controller.actions.addAttachment("card-1", com.life0423.carddock.core.model.CardAttachment(uri, "示例", "text/plain", 1))
        assertTrue(controller.actions.saveCover("card-2", uri))
        controller.actions.setCategory("card-1", "  阅读 ")
        runCurrent()
        val saved = store.disk!!.single { it.id == "card-1" }
        assertEquals("阅读", saved.category)
        assertEquals(uri, saved.attachments.single().uri)
        assertTrue(controller.actions.saveCover("card-2", null))
        runCurrent()
        assertTrue(released.isEmpty())
        controller.actions.removeAttachment("card-1", uri)
        runCurrent()
        assertEquals(listOf(uri), released)
    }

    private fun TestScope.controller(store: MemoryCardStore, releaseCover: suspend (String) -> Unit = {}): PrototypeController {
        val rule = template.rule
        return PrototypeController(store, FixedCompiler(template),
            RuleEngine(ObservedDevice(mapOf(rule.sourceId to rule.targetKey))), listOf(template), backgroundScope,
            releaseCover = releaseCover)
    }
}
