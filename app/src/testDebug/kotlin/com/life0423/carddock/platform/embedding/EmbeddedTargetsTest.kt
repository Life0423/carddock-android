package com.life0423.carddock.platform.embedding

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import com.life0423.carddock.core.model.PageTarget
import androidx.test.core.app.ActivityScenario
import com.life0423.carddock.ui.PageEntry
import com.life0423.carddock.ui.PageCreator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EmbeddedTargetsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun install(name: String, configure: ActivityInfo.() -> Unit = {}): ComponentName {
        val component = ComponentName("example.reader", "example.reader.$name")
        val pm = shadowOf(compose.activity.packageManager)
        val info = pm.addActivityIfNotPresent(component).apply {
            exported = true
            enabled = true
            applicationInfo.enabled = true
            configure()
        }
        pm.addOrUpdateActivity(info)
        return component
    }

    @Test fun onlyPublicTargetsThatOptInCanBeOpened() {
        val allowed = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING
        val host = compose.activity
        assertTrue(host.canEmbedActivity(install("Book") { flags = allowed }))
        assertFalse(host.canEmbedActivity(install("Default")))
        assertFalse(host.canEmbedActivity(install("NotExported") { flags = allowed; exported = false }))
        assertFalse(host.canEmbedActivity(install("Protected") {
            flags = allowed
            permission = "example.reader.permission.INTERNAL"
        }))
        assertFalse(host.canEmbedActivity(ComponentName("missing.app", "missing.app.Book")))
    }

    @Test fun explicitOptInDoesNotOverrideSeparateTaskLaunchModes() {
        val allowed = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING
        for (mode in listOf(ActivityInfo.LAUNCH_SINGLE_TASK, ActivityInfo.LAUNCH_SINGLE_INSTANCE,
            ActivityInfo.LAUNCH_SINGLE_INSTANCE_PER_TASK)) {
            assertFalse(compose.activity.canEmbedActivity(install("Task$mode") { flags = allowed; launchMode = mode }))
        }
        for (mode in listOf(ActivityInfo.DOCUMENT_LAUNCH_ALWAYS, ActivityInfo.DOCUMENT_LAUNCH_INTO_EXISTING)) {
            assertFalse(compose.activity.canEmbedActivity(install("Doc$mode") { flags = allowed; documentLaunchMode = mode }))
        }
        assertTrue(compose.activity.canEmbedActivity(install("Top") {
            flags = allowed
            launchMode = ActivityInfo.LAUNCH_SINGLE_TOP
        }))
    }

    @Test fun aliasUsesTheDestinationPolicyAndItsOwnExportBoundary() {
        val allowed = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING
        val open = install("Open") { flags = allowed }
        val closed = install("Closed")
        assertTrue(compose.activity.canEmbedActivity(install("AliasOpen") { targetActivity = open.className }))
        assertFalse(compose.activity.canEmbedActivity(install("AliasClosed") { targetActivity = closed.className; flags = allowed }))
        assertFalse(compose.activity.canEmbedActivity(install("HiddenAlias") { targetActivity = open.className; exported = false }))
    }

    @Test fun selectingAnAppCanBeChangedWithoutOpeningOrSavingIt() {
        val target = install("Book")
        val pm = compose.activity.packageManager
        shadowOf(pm).addIntentFilterForActivity(target, IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        })
        var saved = false
        compose.setContent { PageCreator("", { _, _ -> saved = true; true }, {}, entry = PageEntry.Application) }
        val tag = "control_" + target.flattenToString()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(tag).performClick()
        compose.onNodeWithTag("save_control_page").assertIsDisplayed()
        compose.onNodeWithText("重选").performClick()
        compose.onNodeWithTag("control_app_search").assertIsDisplayed()
        compose.onNodeWithTag("save_control_page").assertDoesNotExist()
        assertFalse(saved)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Test fun appPickerSavesOnlyTheSystemDefaultWhenOnePackageHasTwoLaunchers() {
        val pm = compose.activity.packageManager
        val entries = listOf(install("Library") { nonLocalizedLabel = "阅读" }, install("Shop") { nonLocalizedLabel = "书城" })
        for (entry in entries) shadowOf(pm).addIntentFilterForActivity(entry, IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        })
        val default = requireNotNull(pm.getLaunchIntentForPackage(entries.first().packageName)?.component)
        val other = entries.single { it != default }
        var saved: PageTarget? = null
        compose.setContent { PageCreator("", { _, target -> saved = target; true }, {}, entry = PageEntry.Application) }
        val tag = "control_" + default.flattenToString()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("control_" + other.flattenToString()).assertDoesNotExist()
        compose.onNodeWithTag(tag).performClick()
        compose.onNodeWithTag("save_control_page").performClick()
        compose.runOnIdle { assertEquals(PageTarget(null, 0L, controlActivity = default.flattenToString()), saved) }
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Config(application = com.life0423.carddock.CardDockApplication::class)
    @Test fun unsupportedAppShowsAnExplicitFallbackAndKeepsSettingsInTheToolbar() {
        val target = install("Book")
        shadowOf(compose.activity.packageManager).addIntentFilterForActivity(target,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        val intent = CardActivityHost.openIntent(compose.activity, target, "阅读", cardId = "book")
        ActivityScenario.launch<CardActivityHost>(intent).use {
            compose.onNodeWithContentDescription("关闭窗口").assertIsDisplayed()
            compose.onNodeWithText("在原应用中打开").assertIsDisplayed()
            compose.onNodeWithContentDescription("卡片设置").performClick()
            compose.onNodeWithText("设置直达页面").assertIsDisplayed()
            compose.onNodeWithText("封面与资料").assertIsDisplayed()
            compose.onNodeWithText("分屏打开").assertDoesNotExist()
            compose.onNodeWithText("打开原应用").assertDoesNotExist()
            compose.onNodeWithText("置顶").performClick()
            compose.onNodeWithText("设置直达页面").assertDoesNotExist()
            compose.onNodeWithText("在原应用中打开").performClick()
            assertEquals(target, shadowOf(compose.activity).nextStartedActivity.component)
        }
    }

    @Config(application = com.life0423.carddock.CardDockApplication::class)
    @Test fun closingMaterialsLeavesTheSameHostRunningWithoutLaunchingTheAppAgain() {
        val intent = CardActivityHost.openIntent(compose.activity, install("Book"), "阅读", cardId = "book")
        ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
            compose.onNodeWithContentDescription("卡片设置").performClick()
            compose.onNodeWithText("封面与资料").performClick()
            scenario.onActivity { host ->
                val launch = shadowOf(host).nextStartedActivityForResult
                assertEquals(com.life0423.carddock.ui.CardMaterialsActivity::class.java.name, launch.intent.component?.className)
                assertEquals("book", launch.intent.getStringExtra(CardActivityHost.CARD_ID))
                assertFalse(host.isFinishing)
                assertEquals(launch.intent, shadowOf(host).nextStartedActivity)
                host.activityResultRegistry.dispatchResult(launch.requestCode, android.app.Activity.RESULT_CANCELED, null)
                assertFalse(host.isFinishing)
                assertNull(shadowOf(host).nextStartedActivity)
            }
            compose.onNodeWithContentDescription("卡片设置").assertIsDisplayed()
        }
    }

    @Test fun fixedHeightSplitKeepsAllSettingsActionsInTheToolbar() {
        var selected = 0
        compose.setContent {
            SourceToolbar("阅读", null, appCard = true, expanded = false, canResize = false,
                onClose = {}, onResize = {}, fallbackMenu = false, pinned = true, hasRoute = true,
                onSelect = { selected = it }, onSettings = { error("旧设备不支持调整分区") })
        }
        for ((label, action) in listOf("取消置顶" to CardActivityHost.TOGGLE_PIN,
            "更改直达页面" to CardActivityHost.RESULT_RECORD_ROUTE, "封面与资料" to CardActivityHost.EDIT_MATERIALS)) {
            compose.onNodeWithContentDescription("卡片设置").performClick()
            compose.onNodeWithText(label).performScrollTo().performClick()
            compose.onNodeWithText("阅读").assertIsDisplayed()
            assertEquals(action, selected)
        }
    }

    @Test fun nativeWindowIntentTargetsOnlyThePrivateHost() {
        val target = install("Book") { flags = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING }
        val intent = CardActivityHost.openIntent(compose.activity, target, "阅读")
        val host = ComponentName(compose.activity, CardActivityHost::class.java)
        assertEquals(host, intent.component)
        assertFalse(compose.activity.packageManager.getActivityInfo(host, 0).exported)
        assertEquals(target.flattenToString(), intent.getStringExtra("component"))
        assertEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertFalse(intent.hasExtra(AppWidgetManager.EXTRA_APPWIDGET_ID))
    }
}
