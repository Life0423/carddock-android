package com.life0423.carddock.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import com.life0423.carddock.core.session.DemoScenario
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.phone.PhoneSettingsActivity
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 手机变体用实际设置入口。仅核对系统收到的启动请求，不执行配对或授权。 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35], qualifiers = "zh-rCN-w320dp-h640dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSettingsEntryTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun cancelKeepsTheProfileAndOnlyContinuingLaunchesSettings() {
        Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val actions = UiFixture.actions(mutableListOf())
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                    CardDockTheme(darkTheme = true) { ProfileScreen(DemoScenario.NORMAL, actions) }
                }
            }
            val step = ui.onNodeWithTag("phone_helper_continue")
            val row = ui.onNodeWithTag("phone_helper")
            ui.onNodeWithTag("profile_list").performScrollToNode(hasTestTag("phone_helper"))
            row.performClick()
            ui.onNodeWithText("暂不设置").assertIsDisplayed().performClick()
            step.assertDoesNotExist()
            row.assertIsDisplayed().performClick()
            step.assertIsDisplayed()
            assertNull(shadowOf(activity).nextStartedActivity)
            step.performClick()
            step.assertDoesNotExist()
            assertEquals(PhoneSettingsActivity::class.java.name,
                shadowOf(activity).nextStartedActivity.component?.className)
        }
    }
}
