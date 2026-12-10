package com.life0423.carddock.ui

import android.app.TimePickerDialog
import android.content.DialogInterface
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.life0423.carddock.core.model.CardRefreshSchedule
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TaskRefreshSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun userCanChooseTimeAndDaysSwitchToDailyAndDisable() {
        val card = mutableStateOf(UiFixture.card)
        val saved = mutableListOf<CardRefreshSchedule?>()
        val actions = UiFixture.actions(mutableListOf()).copy(setRefreshSchedule = { id, schedule ->
            assertEquals(card.value.id, id)
            saved += schedule
            card.value = card.value.copy(refreshSchedule = schedule)
        })
        compose.setContent { CardDockTheme { TaskRefreshSettings(card.value, actions) } }

        fun openEditor(status: String) {
            compose.onNodeWithContentDescription("任务卡设置").performClick()
            compose.onNodeWithText(status).assertIsDisplayed()
            compose.onNodeWithText("自动刷新").performClick()
        }
        openEditor("关闭")
        compose.onNodeWithText("每周").performClick()
        compose.onNodeWithText("保存").assertIsNotEnabled()
        compose.onNodeWithText("周一").performClick()
        compose.onNodeWithText("周日").performClick()
        compose.onNodeWithText("刷新时间").performClick()
        compose.runOnIdle {
            val picker = ShadowDialog.getLatestDialog() as TimePickerDialog
            picker.updateTime(21, 7)
            picker.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        }
        compose.onNodeWithText("21:07").assertIsDisplayed()
        compose.onNodeWithText("保存").performClick()
        openEditor("每周一、日 21:07")
        compose.onNodeWithText("每天").performClick()
        compose.onNodeWithText("保存").performClick()
        openEditor("每天 21:07")
        compose.onNodeWithText("关闭").performClick()
        compose.onNodeWithText("保存").performClick()
        assertEquals(listOf(CardRefreshSchedule(21, 7, setOf(1, 7)), CardRefreshSchedule(21, 7), null), saved)
    }

    @Test fun cancellingKeepsThePreviousScheduleAndPendingStatusVisible() {
        val existing = CardRefreshSchedule(7, 25)
        val card = UiFixture.card.copy(refreshSchedule = existing, refreshPendingAt = 42L)
        val actions = UiFixture.actions(mutableListOf()).copy(setRefreshSchedule = { _, _ -> error("取消不应保存") })
        compose.setContent { CardDockTheme { TaskRefreshSettings(card, actions) } }
        compose.onNodeWithText("本次待检查").assertIsDisplayed()
        compose.onNodeWithContentDescription("任务卡设置").performClick()
        compose.onNodeWithText("自动刷新").performClick()
        compose.onNodeWithText("每周").performClick()
        compose.onNodeWithText("周五").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithContentDescription("任务卡设置").performClick()
        compose.onNodeWithText("每天 07:25").assertIsDisplayed()
    }
}
