package com.life0423.carddock.platform.routes

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [NavigationServiceShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageRouteSearchTest {
    @get:Rule val compose = createAndroidComposeRule<PageRouteActivity>()

    @Test fun filterClearAndLaunchMatchingSource() {
        val connection = Robolectric.buildService(PageRouteService::class.java).create()
        try {
            ReflectionHelpers.callInstanceMethod<Unit>(connection.get(), "onServiceConnected")
            val manager = shadowOf(compose.activity.packageManager)
            for ((pkg, label) in listOf("test.one" to "Reader", "test.two" to "Reader Plus", "test.other" to "日历")) {
                val component = ComponentName(pkg, "$pkg.Main")
                val info = manager.addActivityIfNotPresent(component)
                info.nonLocalizedLabel = label
                manager.addOrUpdateActivity(info)
                manager.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            }
            compose.activityRule.scenario.recreate()
            val search = compose.onNodeWithContentDescription("搜索应用名称")
            search.performTextInput("read")
            compose.onNodeWithText("Reader").assertIsDisplayed()
            compose.onNodeWithText("Reader Plus").assertIsDisplayed()
            compose.onNodeWithText("日历").assertDoesNotExist()
            search.performTextReplacement("无匹配")
            compose.onNodeWithText("没有找到匹配的应用").assertIsDisplayed()
            compose.onNodeWithContentDescription("清空搜索").performClick()
            compose.onNodeWithText("日历").assertIsDisplayed()
            search.performTextInput("PLUS")
            compose.onNodeWithText("Reader Plus").performClick()
            assertEquals("test.two", shadowOf(compose.activity).nextStartedActivity.component?.packageName)
        } finally {
            connection.destroy()
        }
    }
}
