package com.life0423.carddock.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import com.life0423.carddock.ai.CompareField
import com.life0423.carddock.ai.CompareMember
import com.life0423.carddock.ai.ComparePlan
import com.life0423.carddock.core.model.CompareGroupField
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.data.LocalSpace
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CompareCreationChatTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val fields = listOf(CompareField("份量", true), CompareField("到手价"))
    private val members = listOf(CompareMember("甲平台午餐", "甲平台", "牛肉饭"), CompareMember("乙平台午餐", "乙平台", "牛肉饭"))
    private val plan = ComparePlan("午餐比较", "确定自取花费", "相同份量比较含费的到手价",
        listOf("查看甲平台", "查看乙平台", "核对份量"), fields, members)
    private val definition = fields.map { CompareGroupField(it.name, it.condition) }
    private fun read(app: String, price: String, size: String = "标准份") = listOf(
        CompareReading("份量", size, app, app, "牛肉饭", 10), CompareReading("到手价", price, app, app, "牛肉饭", 20))
    private fun session() = CompareDraft("lunch", prompts = listOf("对比两个平台的牛肉饭"), plan = plan).start()

    @Test fun restoresAtSecondMemberAndKeepsIndependentRealSource() {
        val store = CompareDrafts(ui.activity)
        val first = session().accept(0, read("a", "22元")).confirm(0)
        store.save(first)
        val restored = CompareDrafts(ui.activity).load(first.id)
        assertEquals(1, restored.cursor)
        val done = restored.accept(1, read("b", "19元")).confirm(1)
        assertNull(done.cursor)
        val cards = done.entries.map { it.card() }
        assertEquals(listOf("到手价相差 3 元"), compareNotes(definition, cards))
        assertEquals(listOf("a", "b"), cards.map { it.comparisonSourcePackage })
        val duplicated = done.replace(1, done.entries[1].copy(readings = read("a", "19元")))
        assertTrue(compareNotes(definition, duplicated.entries.map { it.card() }).any { it.contains("同一应用") })
        val anotherObject = done.replace(1, done.entries[1].copy(readings = read("b", "19元").map { it.copy(objectLabel = "鸡排饭") }))
        assertTrue(compareNotes(definition, anotherObject.entries.map { it.card() }).any { it.contains("计划对象") })
        assertFalse(compareNotes(definition, anotherObject.entries.map { it.card() }).any { it.contains("相差") })
        val wrong = runCatching { done.accept(1, read("c", "9元")) }.exceptionOrNull()
        assertTrue(wrong is IllegalArgumentException)
        val retried = done.replace(1, done.entries[1].copy(confirmed = false, readings = emptyList()))
            .accept(1, read("b", "23元", "大份"))
        assertEquals(done.entries[0], retried.entries[0])
        assertEquals(listOf("份量不同", "条件不齐，仅并排展示。"), compareNotes(definition, retried.entries.map { it.card() }))
        val noPrice = done.replace(1, done.entries[1].copy(readings = read("b", "19元").take(1)))
        assertEquals(listOf("到手价缺少读数", "条件不齐，仅并排展示。"), compareNotes(definition, noPrice.entries.map { it.card() }))
    }

    @Test fun laterObservationReplacesTheEntireBatchIncludingMissingPrices() {
        val old = session().accept(0, read("a", "20元")).confirm(0).accept(1, read("b", "17元"))
        val largePortion = read("b", "17元", "大份").first().copy(observedAt = 30)
        val next = old.accept(1, listOf(largePortion))
        assertEquals(listOf(largePortion), next.entries[1].readings)
        assertEquals(old.entries[0], next.entries[0])
        val notes = compareNotes(definition, next.entries.map { it.card() })
        assertTrue("到手价缺少读数" in notes)
        assertFalse(notes.any { it.contains("相差") })
        val empty = next.accept(1, emptyList())
        assertTrue(empty.entries[1].readings.isEmpty())
        assertFalse(empty.entries[1].confirmed)
        assertTrue(runCatching { empty.confirm(1) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun emptyEntryDoesNotPersistAndHistoryCanResumeExistingDraft() {
        val store = CompareDrafts(ui.activity)
        store.save(session().accept(0, read("a", "22元")).confirm(0))
        ui.setContent { CardDockTheme { CompareCreationChat("empty", UiFixture.actions(mutableListOf()), {}, {}) } }
        ui.onNodeWithText("你想比较什么？").assertExists()
        assertFalse(store.history().any { it.id == "empty" })
        ui.onNodeWithText("历史").performClick()
        ui.onNodeWithText("午餐比较").performClick()
        ui.onNodeWithText("第 2 / 2 张").assertExists()
        ui.onNodeWithText("乙平台午餐").assertExists()
    }

    @Test fun addsThirdCardWithoutChangingConfirmedCards() {
        val store = CompareDrafts(ui.activity)
        val two = session().accept(0, read("a", "22元")).confirm(0).accept(1, read("b", "19元")).confirm(1)
        store.save(two)
        ui.setContent { CardDockTheme { CompareCreationChat("lunch", UiFixture.actions(mutableListOf()), {}, {}) } }
        ui.onNodeWithText("再加一张").performScrollTo().performClick()
        ui.onNodeWithText("来源应用").performScrollTo().performTextInput("丙平台")
        ui.onNodeWithText("开始取证").performScrollTo().performClick()
        ui.onNodeWithText("第 3 / 3 张").assertExists()
        val three = store.load("lunch")
        assertEquals(two.entries, three.entries.take(2))
        assertTrue(three.entries.last().readings.isEmpty())
        assertEquals("丙平台", three.entries.last().member.appName)
        assertNull(three.groupId)
    }

    @Test fun draftsResumeOnlyFromTheSameSourceAndWorkspaceUntilSubmission() {
        val store = CompareDrafts(ui.activity)
        val draft = store.edit(CompareDraft("one"), "比一下配送时间", "group:lunch")
        val afterRestart = CompareDrafts(ui.activity)
        assertEquals("one", afterRestart.resume("fresh", "group:lunch"))
        assertEquals("fresh", afterRestart.resume("fresh", "groups"))
        assertEquals("fresh", CompareDrafts(ui.activity, LocalSpace.fresh()).resume("fresh", "group:lunch"))
        store.edit(draft, "", "group:lunch")
        assertTrue(store.history().isEmpty())
        store.edit(session(), "改为晚餐", "group:lunch")
        assertEquals("fresh", afterRestart.resume("fresh", "group:lunch"))
        assertEquals("改为晚餐", afterRestart.load("lunch").unsent)
    }

    @Test fun noModelKeepsUnsentComparisonAndOffersTheLocalRound() {
        val store = CompareDrafts(ui.activity)
        store.edit(CompareDraft("one"), "比较饮品", "group:coffee")
        var price = false
        ui.setContent { CardDockTheme {
            CompareCreationChat("fresh", UiFixture.actions(mutableListOf()), {}, {},
                inputOrigin = "group:coffee", initialInput = "对比甲乙", onPrices = { price = true })
        } }
        ui.onNodeWithTag("compare_prompt").assertTextContains("比较饮品")
        ui.onNodeWithContentDescription("配置模型").performClick()
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithTag("compare_prompt").assertTextContains("比较饮品")
        ui.onNodeWithText("随手比价").performScrollTo().performClick()
        assertTrue(price)
        assertTrue(store.history().single().prompts.isEmpty())
    }

    @Test fun modelSettingsReturnsToTheComparisonSelectedFromHistory() {
        val store = CompareDrafts(ui.activity)
        val first = store.edit(CompareDraft("first"), "比较午餐配送时间", "groups")
        val second = store.edit(CompareDraft("second"), "比较咖啡到手价", "group:coffee")
        ui.setContent { CardDockApp(UiFixture.state(emptyList()), UiFixture.actions(mutableListOf())) }
        ui.onNodeWithTag("space_switch").performClick()
        ui.onNodeWithTag("space_Groups").performClick()
        ui.onNodeWithText("助手对比").performClick()
        ui.onNodeWithTag("compare_prompt").assertTextContains(first.unsent)
        ui.onNodeWithText("历史").performClick()
        ui.onNodeWithText(second.unsent).performClick()
        ui.onNodeWithTag("compare_prompt").assertTextContains(second.unsent)
        ui.onNodeWithContentDescription("配置模型").performClick()
        ui.onNodeWithText("前往设置").performClick()
        ui.onNodeWithText("模型设置").assertExists()
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("compare_prompt").assertTextContains(second.unsent).performTextReplacement("比较大杯咖啡到手价")
        assertEquals(first.unsent, store.load(first.id).unsent)
        assertEquals("比较大杯咖啡到手价", store.load(second.id).unsent)
        assertEquals(second.inputOrigin, store.load(second.id).inputOrigin)
        ui.onNodeWithContentDescription("返回").performClick()
        ui.onNodeWithTag("space_switch").assertTextContains("卡组")
    }

    @Test fun removedGroupHasNoDeadOpenLink() {
        CompareDrafts(ui.activity).save(session().copy(groupId = "dissolved"))
        ui.setContent { CardDockTheme {
            CompareCreationChat("lunch", UiFixture.actions(mutableListOf()), {}, {}, existingGroups = emptySet())
        } }
        ui.onNodeWithText("原卡组已移除").assertExists()
        ui.onNodeWithText("打开对比组").assertDoesNotExist()
        ui.onNodeWithText("重新开始对比").performClick()
        ui.onNodeWithText("你想比较什么？").assertExists()
    }

    @Test fun lastConfirmationShowsPreviewAndCommitsOnlyAfterSave() {
        val store = CompareDrafts(ui.activity)
        val second = session().accept(0, read("a", "22元")).confirm(0).accept(1, read("b", "19元"))
        store.save(second)
        var commits = 0
        var opened: String? = null
        val actions = UiFixture.actions(mutableListOf()).copy(saveCompareGroup = { id, _, criterion, fs, ids, cards ->
            assertEquals("lunch", id)
            assertEquals(plan.criterion, criterion)
            assertEquals(definition, fs)
            assertEquals(second.entries.map { it.id }, ids)
            assertEquals(listOf("a", "b"), cards.map { it.comparisonSourcePackage })
            commits++
            "compare:lunch"
        })
        ui.setContent { CardDockTheme { CompareCreationChat("lunch", actions, {}, { opened = it }) } }
        ui.onNodeWithText("确认，查看对比").performScrollTo().performClick()
        ui.onNodeWithText("到手价相差 3 元").performScrollTo().assertExists()
        assertEquals(0, commits)
        ui.onNodeWithText("再加一张").performScrollTo().performClick()
        ui.onNodeWithText("取消").performScrollTo().performClick()
        ui.onNodeWithText("保存对比组").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(1, commits)
            assertEquals("compare:lunch", opened)
            assertEquals(opened, store.load("lunch").groupId)
        }
    }
}
