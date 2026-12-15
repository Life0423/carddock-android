package com.life0423.carddock.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.core.testing.UiFixture
import kotlinx.coroutines.awaitCancellation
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
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun repairFillsTheMissingStepAndKeepsOrderAndCategoryIdentity() {
        val cards = listOf("a" to "快递", "b" to "外卖", "c" to "出行").map { (id, title) ->
            UiFixture.card.copy(id = id, title = title)
        }
        val prefs = compose.activity.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE)
        val prior = """[{"id":"keep","name":"早间","steps":["a","removed","c"],"message":"全部 3 张卡已核验"}]"""
        prefs.edit().putString("items", prior).commit()
        val visits = mutableListOf<String>()
        val actions = UiFixture.actions(mutableListOf()).copy(runWorkflowStep = { visits += it; true })
        compose.setContent {
            TaskSpace(PrototypeState(cards = cards), actions, false, {}, {}, {}, onCreateTask = {})
        }
        fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
        compose.onNodeWithText("全部 3 张卡已核验").assertDoesNotExist()
        click("补齐步骤")
        compose.onNodeWithText("保存流程").assertIsNotEnabled()
        click("外卖")
        compose.onNodeWithContentDescription("返回流程").performClick()
        assertEquals(prior, prefs.getString("items", null))
        click("补齐步骤")
        click("外卖")
        compose.onNodeWithText("保存流程").performClick()
        assertEquals("""[{"id":"keep","name":"早间","steps":["a","b","c"]}]""", prefs.getString("items", null))
        assertEquals(emptyList<String>(), visits)
        click("执行流程")
        compose.waitForIdle()
        assertEquals(listOf("a", "b", "c"), visits)
    }

    @Test fun renamingKeepsThePausePointWhileChangingOrderRestartsAtOne() {
        val cards = listOf(UiFixture.card.copy(id = "a", title = "快递"), UiFixture.card.copy(id = "b", title = "外卖"))
        val prefs = compose.activity.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE)
        prefs.edit().putString("items", """[{"id":"keep","name":"早间","steps":["a","b"],"next":1}]""").commit()
        compose.setContent {
            TaskSpace(PrototypeState(cards = cards), UiFixture.actions(mutableListOf()), false, {}, {}, {}, onCreateTask = {})
        }
        fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
        compose.onNodeWithContentDescription("管理早间").performClick()
        click("编辑流程")
        compose.onNodeWithTag("workflow_name").performTextReplacement("晚间")
        compose.onNodeWithText("保存流程").performClick()
        compose.onNodeWithText("已暂停在第 2 步 · 外卖").assertIsDisplayed()
        compose.onNodeWithContentDescription("管理晚间").performClick()
        click("编辑流程")
        click("快递")
        click("快递")
        compose.onNodeWithText("保存流程").performClick()
        compose.onNodeWithText("执行流程").assertIsDisplayed()
        assertEquals("""[{"id":"keep","name":"晚间","steps":["b","a"]}]""", prefs.getString("items", null))
    }

    @Test fun whenAllRemainingCardsAreInUseTheEditorShowsHowToRemoveAnEmptySlot() {
        val cards = listOf("a", "b").map { UiFixture.card.copy(id = it, title = it) }
        val prefs = compose.activity.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE)
        prefs.edit().putString("items", """[{"id":"keep","name":"早间","steps":["a","removed","b"]}]""").commit()
        compose.setContent {
            TaskSpace(PrototypeState(cards = cards), UiFixture.actions(mutableListOf()), false, {}, {}, {}, onCreateTask = {})
        }
        compose.onNodeWithText("补齐步骤").performScrollTo().performClick()
        compose.onNodeWithText("暂无其他任务卡，可移除空缺或先去创建任务卡").assertIsDisplayed()
        compose.onNodeWithText("此卡已移除").performScrollTo().performClick()
        compose.onNodeWithText("保存流程").performClick()
        compose.waitForIdle()
        assertEquals("""[{"id":"keep","name":"早间","steps":["a","b"]}]""", prefs.getString("items", null))
    }

    @Test fun canCreateAnotherTaskCardWhenASavedWorkflowLosesAMember() {
        val card = UiFixture.card.copy(id = "a", title = "快递")
        compose.activity.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE).edit()
            .putString("items", """[{"id":"w","name":"早间","steps":["a","removed"]}]""").commit()
        val events = mutableListOf<String>()
        compose.setContent {
            androidx.compose.foundation.layout.Column {
                androidx.compose.material3.Text(cardRemovalMessage(card))
                TaskSpace(PrototypeState(cards = listOf(card)), UiFixture.actions(events), false, {}, {}, {}, onCreateTask = { events += "start-chat" })
            }
        }
        compose.onNodeWithText("流程「早间」需要补齐步骤", substring = true).assertIsDisplayed()
        compose.onNodeWithText("此卡已移除").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("执行流程").assertIsNotEnabled()
        compose.onNodeWithText("创建任务卡").performScrollTo().performClick()
        assertEquals(listOf("start-chat"), events)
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
            if (shown.value) TaskSpace(PrototypeState(cards = cards), actions, false, { shown.value = false }, {}, {}, onCreateTask = {})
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
        click("继续执行")
        visible("全部 2 张卡已核验")
        visible("执行流程")
        assertEquals(listOf("a", "a", "b", "b"), visits)
    }
}
