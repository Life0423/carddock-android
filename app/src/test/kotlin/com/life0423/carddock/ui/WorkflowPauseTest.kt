package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.core.port.PhoneStepResult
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
    @get:Rule val compose = dockComposeRule()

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
            if (shown.value) TaskSpace(PrototypeState(cards = cards), actions, false, { shown.value = false }, {}, {})
        }
        fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
        fun visible(text: String) = compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        click("执行流程")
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
        click("取消流程")
        visible("流程已取消")
        assertEquals(listOf(attempts.last().first), stopped)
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
            if (shown.value) TaskSpace(PrototypeState(cards = cards), actions, false, { shown.value = false }, {}, {})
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
