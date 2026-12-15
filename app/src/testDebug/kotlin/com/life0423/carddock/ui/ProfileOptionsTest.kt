package com.life0423.carddock.ui

import com.life0423.carddock.platform.AccessibilityServiceState

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.life0423.carddock.ai.ModelConfig
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.ui.theme.CardDockTheme
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** 只检查能力入口、确认边界和表单行为，不写入设备模型，也不启动系统授权。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h640dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileOptionsTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Before fun resetCounts() {
        LocalSettingsShadow.clears = 0
        LocalSettingsShadow.failRead = false
    }

    @Test fun pageServicesShowIndependentConnectionStates() {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                CardDockTheme(darkTheme = true) {
                    CapabilitySheet(Capability.Pages, reading = AccessibilityServiceState.CONNECTED, navigation = AccessibilityServiceState.DISABLED,
                        onDismiss = {}, onContinue = {})
                }
            }
        }
        ui.onNodeWithText("已连接").assertExists()
        ui.onNodeWithText("未开启").assertExists()
        ui.onNodeWithText("暂不设置").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("accessibility_settings").assertIsDisplayed()
        ui.onNodeWithTag("phone_helper_continue").assertDoesNotExist()
    }

    @Test fun pageServicesShowStaleBindingState() {
        ui.setContent {
            CardDockTheme {
                CapabilitySheet(Capability.Pages, reading = AccessibilityServiceState.ENABLED_NOT_BOUND,
                    navigation = AccessibilityServiceState.DISABLED, onDismiss = {}, onContinue = {})
            }
        }
        ui.onNodeWithText("已开启，未连接").assertExists()
        ui.onNodeWithText("关闭后重新开启", substring = true).assertExists()
        ui.onNodeWithText("未开启").assertExists()
    }

    @Test
    @Config(shadows = [LocalSettingsShadow::class])
    fun cancelingAnEditAfterReadFailureKeepsTheWarningAndAllowsARetry() {
        LocalSettingsShadow.failRead = true
        ui.setContent { CardDockTheme { ModelSettingsScreen() } }
        val row = ui.onNodeWithTag("edit_model")
        row.performClick()
        ui.onNodeWithTag("model_name").performTextInput("新配置")
        ui.onNodeWithText("取消").performScrollTo().performClick()
        row.assertTextContains("读取失败")
        ui.onNodeWithText("未配置").assertDoesNotExist()
        ui.runOnIdle { LocalSettingsShadow.failRead = false }
        row.performClick()
        ui.onNodeWithText("重试读取").performScrollTo().performClick()
        ui.onNodeWithTag("model_name").assertTextContains("本地测试")
        ui.onNodeWithTag("model_key").assertTextEquals("")
        ui.onNodeWithText("取消").performScrollTo().performClick()
        row.assertTextContains("本地测试")
        assertEquals(0, LocalSettingsShadow.clears)
    }

    @Test
    @Config(shadows = [LocalSettingsShadow::class])
    fun savedKeyIsNeverPrefilledAndClearingItRequiresConfirmation() {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                CardDockTheme { ModelSettingsScreen() }
            }
        }
        ui.onNodeWithText("模型配置", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { read ->
                val layouts = mutableListOf<TextLayoutResult>()
                read(layouts)
                assertEquals(1, layouts.single().lineCount)
            }
        ui.onNodeWithTag("edit_model").performClick()
        ui.onNodeWithTag("model_name").assertTextContains("本地测试")
        ui.onNodeWithTag("model_key").assertTextEquals("")
        ui.onNodeWithTag("save_model").assertIsNotEnabled()
        ui.onNodeWithText("清除配置").performScrollTo().performClick()
        ui.onNodeWithText("保留").assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(0, LocalSettingsShadow.clears) }
        ui.onNodeWithTag("model_name").assertTextContains("本地测试")
        ui.onNodeWithText("清除配置").performScrollTo().performClick()
        ui.onNodeWithTag("clear_model_confirm").performClick()
        ui.onNodeWithTag("edit_model").assertTextContains("未配置")
        ui.runOnIdle { assertEquals(1, LocalSettingsShadow.clears) }
    }
}

@Implements(value = ModelSettings::class, isInAndroidSdk = false)
internal class LocalSettingsShadow {
    @Implementation protected suspend fun load(): ModelConfig {
        if (failRead) throw IOException()
        return ModelConfig("https://example.invalid", "本地测试", "test-only")
    }
    @Implementation protected suspend fun clear() { clears++ }

    companion object {
        var clears = 0
        var failRead = false
    }
}
