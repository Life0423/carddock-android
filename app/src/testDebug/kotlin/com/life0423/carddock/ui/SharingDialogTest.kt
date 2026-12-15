package com.life0423.carddock.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.life0423.carddock.data.CloudMember
import com.life0423.carddock.data.SquareHttpException
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.demo.TemplateCatalog
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 在横屏和大字号下，长名称不能将授权或取消挤出屏幕。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w720dp-h320dp-land-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SharingDialogTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    /** 旧版收到版本冲突就关闭表单，重填后仍可能再遇到冲突。这里只模拟边界响应。 */
    @Test
    @Config(qualifiers = "zh-rCN-w360dp-h780dp-port-xxhdpi")
    fun failedPublicationCanBeCorrectedWithoutRetypingAfterRotation() {
        val catalog = TemplateCatalog.templates
        val card = UiFixture.card.copy(rule = catalog.first { it.id == "express-pickup" }.rule)
        val sent = mutableListOf<Pair<String, Int>>()
        val restoration = StateRestorationTester(ui)
        restoration.setContent {
            CardDockTheme {
                SquarePublish(listOf(card), catalog, { error("未主动关闭") }, { error("已有卡片") }) { _, _, title, _, version ->
                    sent += title to version
                    if (version == 1) throw SquareHttpException(409, "conflict")
                }
            }
        }
        ui.onNodeWithText(card.title).performClick()
        ui.onNodeWithText("公开名称").performTextReplacement("站点提醒")
        ui.onNodeWithText("确认发布").performClick()
        ui.onNodeWithText("已有相同或更新版本，请提高版本号").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("站点提醒").assertIsDisplayed()
        ui.onNodeWithText("发布版本").performTextReplacement("2")
        ui.onNodeWithText("确认发布").performClick()
        ui.runOnIdle { assertEquals(listOf("站点提醒" to 1, "站点提醒" to 2), sent) }
    }

    @Test fun longMemberNoticeLeavesBothChoicesVisible() {
        var confirmed = 0
        var cancelled = 0
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.4f)) {
                CardDockTheme {
                    MemberPermissionDialog("朋友们的周末出行安排".repeat(5),
                        CloudMember("x".repeat(32), "editor"), { cancelled++ }, { confirmed++ })
                }
            }
        }
        ui.onNodeWithText("取消").assertIsDisplayed().performClick()
        ui.runOnIdle {
            assertEquals(1, cancelled)
            assertEquals(0, confirmed)
        }
        ui.onNodeWithText("确认授权").assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(1, confirmed) }
        val cancel = ui.onNodeWithText("取消").getUnclippedBoundsInRoot()
        val allow = ui.onNodeWithText("确认授权").getUnclippedBoundsInRoot()
        check(allow.right - cancel.left <= 380.dp) { "授权框超过最大宽度" }
    }
}
