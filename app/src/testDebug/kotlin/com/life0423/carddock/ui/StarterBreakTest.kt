package com.life0423.carddock.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.life0423.carddock.core.testing.UiFixture
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 用可控的 Compose 时钟打断碎卡，重进时创建新的卡册实例读取本地状态。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class StarterBreakTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun openSavedSuggestion() {
        val activity = ui.activity
        val visible = mutableStateOf(true)
        val space = UiFixture.state(emptyList())
        CardAlbum(activity).unseal()
        ui.setContent {
            if (visible.value) {
                StarterPack(remember { CardAlbum(activity) }, Starter.Meal, space,
                    onActivate = {}, onOpen = { _, _ -> }, onTrial = null, onAlbum = {},
                    onClose = { visible.value = false })
            } else {
                TextButton({ visible.value = true }, Modifier.testTag("reopen_pack")) { Text("重进卡包") }
            }
        }
        ui.onNodeWithTag("save_pick").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(PickState.Saved, CardAlbum(activity).pick(Starter.Meal).state)
    }

    @Test fun backBeforeFirstFrameStillAllowsRecoveryOfSavedPick() {
        openSavedSuggestion()
        val activity = ui.activity
        ui.mainClock.autoAdvance = false
        try {
            ui.onNodeWithTag("shatter_pick").performClick()
            // 在第一帧前返回，旧实现的协程尚未执行到写入就会被取消。
            ui.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
            ui.mainClock.advanceTimeBy(64)
            ui.onNodeWithTag("starter_pack").assertDoesNotExist()
            assertEquals(PickState.Broken, CardAlbum(activity).pick(Starter.Meal).state)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.onNodeWithTag("reopen_pack").performClick()
        ui.onNodeWithTag("recover_picks").performClick()
        ui.onNodeWithTag("recover_Meal").performClick()
        ui.onNodeWithTag("suggestion_Meal").assertExists()
        assertEquals(PickState.Saved, CardAlbum(activity).pick(Starter.Meal).state)
    }

    @Test fun undoDuringTearCancelsOnlyTheVisualExit() {
        openSavedSuggestion()
        ui.mainClock.autoAdvance = false
        try {
            ui.onNodeWithTag("shatter_pick").performClick()
            ui.mainClock.advanceTimeBy(240)
            ui.onNodeWithTag("undo_shatter").performClick()
            ui.mainClock.advanceTimeBy(1200)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.onNodeWithTag("suggestion_Meal").assertExists()
        ui.onNodeWithTag("recover_picks").assertDoesNotExist()
        assertEquals(PickState.Saved, CardAlbum(ui.activity).pick(Starter.Meal).state)
    }
}
