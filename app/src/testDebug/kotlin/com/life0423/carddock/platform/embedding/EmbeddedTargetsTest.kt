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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.ui.PageCardContent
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

    @Test fun unsupportedDeviceCannotSaveALaunchAsANativeWindow() {
        val target = install("Book") { flags = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING }
        assertTrue(compose.activity.canEmbedActivity(target))
        // Robolectric has no vendor window extension, even though the source itself permits embedding.
        var saved = false
        compose.setContent { PageCreator("", { _, _ -> saved = true; true }, {}) }
        compose.onNodeWithTag("page_native").performClick()
        compose.onNodeWithText("这台设备不支持在卡坞内显示其他应用的原生页面。").assertIsDisplayed()
        compose.onNodeWithTag("save_native_page").assertDoesNotExist()
        assertFalse(saved)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Test fun controlPickerSavesOnlyTheSystemDefaultWhenOnePackageHasTwoLaunchers() {
        val pm = compose.activity.packageManager
        val entries = listOf(install("Library") { nonLocalizedLabel = "阅读" }, install("Shop") { nonLocalizedLabel = "书城" })
        for (entry in entries) shadowOf(pm).addIntentFilterForActivity(entry, IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        })
        val default = requireNotNull(pm.getLaunchIntentForPackage(entries.first().packageName)?.component)
        val other = entries.single { it != default }
        var saved: PageTarget? = null
        compose.setContent { PageCreator("", { _, target -> saved = target; true }, {}) }
        compose.onNodeWithTag("page_control").performClick()
        val tag = "control_" + default.flattenToString()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("control_" + other.flattenToString()).assertDoesNotExist()
        compose.onNodeWithTag(tag).performClick()
        compose.onNodeWithTag("save_control_page").performClick()
        compose.runOnIdle { assertEquals(default.flattenToString(), saved?.controlActivity) }
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Test fun reopeningASavedNativeCardStartsOnlyThePrivateHost() {
        val target = install("Book") { flags = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING }
        val page = PageTarget(null, 1L, embeddedActivity = target.flattenToString())
        compose.setContent { PageCardContent("book", page) {} }
        compose.onNodeWithTag("open_native_activity").performClick()
        val intent = shadowOf(compose.activity).nextStartedActivity
        val host = ComponentName(compose.activity, CardActivityHost::class.java)
        assertEquals(host, intent.component)
        assertFalse(compose.activity.packageManager.getActivityInfo(host, 0).exported)
        assertEquals(target.flattenToString(), intent.getStringExtra("component"))
        assertEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertFalse(intent.hasExtra(AppWidgetManager.EXTRA_APPWIDGET_ID))
    }
}
