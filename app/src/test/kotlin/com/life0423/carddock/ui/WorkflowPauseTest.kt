package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.core.port.PhoneStepResult
import com.life0423.carddock.core.testing.UiFixture
import kotlinx.coroutines.awaitCancellation
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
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
class WorkflowPauseTest {
    @get:Rule val compose = dockComposeRule()

    /** 分类中直接移除和撤销应同步影响列表与持久化顺序；重新进入后不会复活。 */
    @Test fun removeAndUndoKeepOrderMembershipAndCards() {
        val prefs = compose.activity.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE)
        val original = listOf("甲", "乙", "丙").map { CardWorkflow(it, it, listOf("a", "b"), message = "已完成记录") }
        prefs.edit().putString("items", Json.encodeToString(original)).commit()
        val categories = compose.activity.getSharedPreferences("space-categories", Context.MODE_PRIVATE)
        categories.edit().putString("tasks", """{"日常":["乙"]}""").commit()
        val cards = listOf(UiFixture.card.copy(id = "a"), UiFixture.card.copy(id = "b"))
        val shown = mutableStateOf(true)
        compose.setContent {
            if (shown.value) TaskSpace(PrototypeState(cards = cards), UiFixture.actions(mutableListOf()), {}, {}, {})
        }
        fun stored() = Json.decodeFromString<List<CardWorkflow>>(prefs.getString("items", "[]")!!)
        fun remove() {
            compose.onNodeWithContentDescription("乙的更多操作").performScrollTo().performClick()
            compose.onNodeWithText("仅移除组合，保留任务卡").assertIsDisplayed()
            compose.onNodeWithText("移除流程").performClick()
            compose.onNodeWithText("乙").assertDoesNotExist()
        }
        compose.onNodeWithText("全部分类").performClick()
        compose.onNodeWithText("日常").performClick()
        remove()
        compose.onNodeWithText("此分类还没有流程").assertIsDisplayed()
        assertEquals(listOf(original.first(), original.last()), stored())
        compose.onNodeWithText("撤销").performClick()
        compose.onNodeWithText("乙").assertIsDisplayed()
        compose.onNodeWithText("甲").assertDoesNotExist()
        assertEquals(original, stored())
        remove()
        compose.runOnIdle { shown.value = false }
        compose.runOnIdle { shown.value = true }
        compose.onNodeWithText("乙").assertDoesNotExist()
        assertEquals(listOf(original.first(), original.last()), stored())
        compose.onNodeWithText("创建流程").performClick()
        compose.onNodeWithText("选择任务卡").assertIsDisplayed()
    }

    /** 重选会重新编号，保存使用点选顺序，取消草稿不会产生额外流程。 */
    @Test fun editorSavesTapOrderAndDiscardsCancelledDraft() {
        val cards = listOf("甲", "乙", "丙").map { UiFixture.card.copy(id = it, title = it) }
        val prefs = compose.activity.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE)
        compose.setContent { TaskSpace(PrototypeState(cards = cards), UiFixture.actions(mutableListOf()), {}, {}, {}) }
        fun tap(text: String) = compose.onNodeWithText(text).performClick()
        tap("创建流程")
        tap("乙")
        tap("甲")
        compose.onNodeWithText("保存流程").assertIsNotEnabled()
        compose.onNodeWithText("流程名称").performTextInput("顺序")
        tap("乙")
        compose.onNodeWithText("保存流程").assertIsNotEnabled()
        tap("丙")
        tap("乙")
        tap("保存流程")
        tap("创建流程")
        compose.onNodeWithText("流程名称").performTextInput("取消此草稿")
        tap("取消")
        val flow = Json.decodeFromString<List<CardWorkflow>>(prefs.getString("items", "[]")!!).single()
        assertEquals("顺序", flow.name)
        assertEquals(listOf("甲", "丙", "乙"), flow.steps)
    }

    /** 不足两张任务卡时从模板补卡，具备条件后再进入组合表单。 */
    @Test fun emptyWorkflowOffersTheNextAvailableAction() {
        val state = mutableStateOf(PrototypeState())
        var selected = false
        compose.setContent { TaskSpace(state.value, UiFixture.actions(mutableListOf()), {}, {}, { selected = true }) }
        compose.onNodeWithText("示例").assertIsDisplayed()
        compose.onNodeWithText("去选任务卡").performClick()
        compose.runOnIdle {
            assertEquals(true, selected)
            state.value = PrototypeState(cards = listOf(UiFixture.card, UiFixture.card.copy(id = "second")))
        }
        compose.onNodeWithText("创建流程").performClick()
        compose.onNodeWithText("流程名称").assertIsDisplayed()
    }

    /** 第二步接管后离开再返回，继续等待同一回执；取消组合也只使用该回执。 */
    @Test fun resumesPhoneReceiptAfterHandoffAndCancelsOnlyItsStep() {
        val cards = listOf(UiFixture.card.copy(id = "local", title = "快递"),
            UiFixture.card.copy(id = "phone", title = "天气", rule = null, phoneRoute = true, phoneWorkflowAllowed = true))
        compose.activity.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE).edit().putString("items",
            """[{"id":"workflow","name":"早间","steps":["local","phone"]}]""").commit()
        var firstRuns = 0
        val attempts = mutableListOf<Pair<String, Boolean>>()
        val stopped = mutableListOf<String>()
        val actions = UiFixture.actions(mutableListOf()).copy(
            runWorkflowStep = { firstRuns++; true },
            runPhoneWorkflowStep = { _, receipt, resume ->
                attempts.add(receipt to resume)
                if (resume) PhoneStepResult.VERIFIED else PhoneStepResult.NEEDS_USER
            },
            stopPhoneWorkflowStep = { _, receipt -> stopped.add(receipt) })
        val shown = mutableStateOf(true)
        compose.setContent {
            if (shown.value) TaskSpace(PrototypeState(cards = cards), actions, { shown.value = false }, {}, {})
        }
        fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
        fun visible(text: String) = compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        click("执行流程")
        visible("待接管")
        visible("请打开「天气」的路线回执接管，处理后继续执行。")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle { shown.value = true }
        click("继续执行")
        visible("全部 2 张卡已核验")
        assertEquals(1, firstRuns)
        assertEquals(listOf(false, true), attempts.map { it.second })
        assertEquals(attempts[0].first, attempts[1].first)
        click("执行流程")
        visible("请打开「天气」的路线回执接管，处理后继续执行。")
        compose.onNodeWithContentDescription("早间的更多操作").performScrollTo().performClick()
        compose.onNodeWithText("取消流程").performClick()
        visible("流程已取消")
        assertEquals(listOf(attempts.last().first), stopped)
    }

    /** 系统回收后可能只留下已分配的回执，不能据此判断用户需要接管。 */
    @Test fun restoredReceiptWithoutHandoffShowsPaused() {
        compose.activity.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE).edit().putString("items",
            """[{"id":"w","name":"检查","steps":["a","b"],"next":1,"receipt":"pending-receipt"}]""").commit()
        val cards = listOf(UiFixture.card.copy(id = "a"), UiFixture.card.copy(id = "b", title = "天气"))
        compose.setContent { TaskSpace(PrototypeState(cards = cards), UiFixture.actions(mutableListOf()), {}, {}, {}) }
        compose.onNodeWithText("已暂停").assertIsDisplayed()
        compose.onNodeWithText("待接管").assertDoesNotExist()
        compose.onNodeWithText("已暂停在第 2 步 · 天气").performScrollTo().assertIsDisplayed()
    }

    @Test fun resumesFirstStepAfterPauseAndSecondAfterLeaving() {
        val cards = listOf(UiFixture.card.copy(id = "a", title = "快递"), UiFixture.card.copy(id = "b", title = "外卖"))
        val preferences = compose.activity.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE)
        preferences.edit().putString("items",
            """[{"id":"w","name":"早间","steps":["a","b"],"message":"当前步骤 · 快递"}]""").commit()
        val visits = mutableListOf<String>()
        val actions = UiFixture.actions(mutableListOf()).copy(runWorkflowStep = { id ->
            visits.add(id)
            if (visits.count { it == id } == 1) awaitCancellation()
            true
        })
        val shown = mutableStateOf(true)
        compose.setContent {
            if (shown.value) TaskSpace(PrototypeState(cards = cards), actions, { shown.value = false }, {}, {})
        }

        fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
        fun visible(text: String) = compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        visible("已暂停在第 1 步 · 快递")
        click("继续执行")
        visible("正在核验第 1 步 · 快递")
        click("暂停流程")
        visible("已暂停在第 1 步 · 快递")
        click("继续执行")
        visible("正在核验第 2 步 · 外卖")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle { shown.value = true }
        visible("已暂停在第 2 步 · 外卖")
        compose.captureScreen("task-workflow-paused")
        click("继续执行")
        visible("全部 2 张卡已核验")
        visible("执行流程")
        assertEquals(listOf("a", "a", "b", "b"), visits)
    }
}
