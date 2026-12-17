package com.life0423.carddock.platform.embedding

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.util.Consumer
import androidx.test.core.app.ActivityScenario
import androidx.window.WindowSdkExtensions
import androidx.window.WindowSdkExtensionsDecorator
import androidx.window.embedding.ActivityStack
import androidx.window.embedding.EmbeddingBackend
import androidx.window.embedding.EmbeddingBackendDecorator
import androidx.window.embedding.RuleController
import androidx.window.embedding.SplitAttributes
import androidx.window.embedding.SplitController
import androidx.window.embedding.SplitInfo
import androidx.window.embedding.SplitPairRule
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.AppControlActivity
import com.life0423.carddock.platform.routes.NavigationServiceShadow
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.routes.PageRouteService
import com.life0423.carddock.ui.CardMaterialsActivity
import com.life0423.carddock.ui.PageEntry
import com.life0423.carddock.ui.PageCreator
import com.life0423.carddock.ui.theme.CardDockTheme
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetHost
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EmbeddedTargetsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** Robolectric 不产生厂商分区回调。只替换该边界，使用宿主注册的真实规则和启动请求。 */
    @SuppressLint("RestrictedApi")
    private class WindowEvents(version: Int = 3) : EmbeddingBackendDecorator {
        private lateinit var listener: Consumer<List<SplitInfo>>
        val updates = mutableListOf<SplitAttributes>()

        init {
            WindowSdkExtensions.overrideDecorator(object : WindowSdkExtensionsDecorator {
                override fun decorate(windowSdkExtensions: WindowSdkExtensions) = object : WindowSdkExtensions() {
                    override val extensionVersion = version
                }
            })
            EmbeddingBackend.overrideDecorator(this)
        }

        override fun decorate(embeddingBackend: EmbeddingBackend) = object : EmbeddingBackend by embeddingBackend {
            override val splitSupportStatus = SplitController.SplitSupportStatus.SPLIT_AVAILABLE
            override fun addSplitListenerForActivity(activity: Activity, executor: Executor, callback: Consumer<List<SplitInfo>>) {
                listener = callback
            }
            override fun updateSplitAttributes(splitInfo: SplitInfo, splitAttributes: SplitAttributes) {
                updates.add(splitAttributes)
            }
        }

        fun publish(host: CardActivityHost, empty: Boolean = false) {
            val rule = RuleController.getInstance(host).getRules().filterIsInstance<SplitPairRule>().single()
            // 跨进程的来源栈不公开 Activity 实例，是否为空由系统另行报告。
            listener.accept(listOf(SplitInfo(ActivityStack(listOf(host), false),
                ActivityStack(emptyList(), empty), rule.defaultSplitAttributes)))
        }
    }

    @SuppressLint("RestrictedApi")
    @After fun resetWindowEvents() {
        EmbeddingBackend.reset()
        WindowSdkExtensions.reset()
    }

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

    @Config(application = CardDockApplication::class)
    @Test fun supportedAppLaunchesOnceAndOnlyANonEmptySplitCounts() {
        val events = WindowEvents()
        val target = install("Book") { flags = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING }
        val intent = CardActivityHost.openIntent(compose.activity, target, "阅读", cardId = "book")
        ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
            compose.onNodeWithText("选择这次的打开方式").assertDoesNotExist()
            scenario.onActivity { host ->
                val source = shadowOf(host).nextStartedActivity
                assertEquals(target, source.component)
                assertTrue(source.hasCategory(Intent.CATEGORY_LAUNCHER))
                assertEquals(0, source.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
                events.publish(host, empty = true)
            }
            compose.waitForIdle()
            scenario.onActivity { host ->
                assertEquals(Activity.RESULT_CANCELED, shadowOf(host).resultCode)
                events.publish(host)
            }
            val close = compose.onNodeWithContentDescription("关闭窗口")
            val collapsed = close.getUnclippedBoundsInRoot().top
            compose.onNodeWithContentDescription("展开窗口").performClick()
            val expanded = close.getUnclippedBoundsInRoot().top
            assertTrue("收起 $collapsed，展开 $expanded", collapsed - expanded >= 64.dp)
            compose.onNodeWithContentDescription("收起窗口").performClick()
            compose.waitForIdle()
            assertEquals(2, events.updates.size)
            assertTrue(events.updates[0].splitType != events.updates[1].splitType)
            compose.onNodeWithContentDescription("卡片设置").performClick()
            compose.onNodeWithText("设置直达页面").assertIsDisplayed()
            compose.onNodeWithText("封面与资料").assertIsDisplayed()
            compose.onNodeWithText("置顶").performClick()
            scenario.recreate()
            scenario.onActivity { host ->
                assertNull(shadowOf(host).nextStartedActivity)
                events.publish(host)
            }
            compose.onNodeWithContentDescription("展开窗口").assertIsDisplayed()
            scenario.onActivity { assertEquals(Activity.RESULT_OK, shadowOf(it).resultCode) }
            compose.onNodeWithContentDescription("分屏操控").assertIsDisplayed()
            compose.onNodeWithContentDescription("在原应用中打开").performClick()
            val outside = shadowOf(compose.activity).nextStartedActivity
            assertEquals(target, outside.component)
            assertTrue(outside.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        }
    }

    @Config(application = CardDockApplication::class)
    @Test fun olderExtensionAllowsSettingsAndSplitWithoutTryingToResize() {
        val events = WindowEvents(version = 2)
        val target = install("Book") { flags = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING }
        val intent = CardActivityHost.openIntent(compose.activity, target, "阅读", cardId = "book")
        ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
            scenario.onActivity { events.publish(it) }
            compose.onNodeWithContentDescription("展开窗口").assertDoesNotExist()
            compose.onNodeWithContentDescription("卡片设置").performClick()
            compose.onNodeWithText("置顶").performClick()
            compose.onNodeWithContentDescription("分屏操控").performClick()
            val split = shadowOf(compose.activity).nextStartedActivity
            assertEquals(AppControlActivity::class.java.name, split.component?.className)
            assertEquals(target.flattenToString(), split.getStringExtra("component"))
            assertTrue(events.updates.isEmpty())
        }
    }

    @Config(application = CardDockApplication::class)
    @Test fun fallbackExposesDestinationSetupWithoutOpeningTheSource() {
        val intent = CardActivityHost.openIntent(compose.activity, install("Book"), "阅读", cardId = "book")
        ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
            lateinit var host: CardActivityHost
            scenario.onActivity { host = it }
            compose.onNodeWithText("设置直达").assertIsDisplayed().performClick()
            assertEquals(CardActivityHost.RESULT_RECORD_ROUTE, shadowOf(host).resultCode)
            assertTrue(host.isFinishing)
            assertNull(shadowOf(host).nextStartedActivity)
        }
    }

    @Config(application = CardDockApplication::class)
    @Test fun fallbackForwardsTheResultAndPlainSplitNeedsNoNavigationService() {
        val target = install("Book")
        val intent = CardActivityHost.openIntent(compose.activity, target, "阅读", cardId = "book")
        ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
            lateinit var host: CardActivityHost
            scenario.onActivity { host = it }
            compose.onNodeWithText("分屏操控").performClick()
            val next = shadowOf(host).nextStartedActivity
            assertTrue(host.isFinishing)
            assertEquals(AppControlActivity::class.java.name, next.component?.className)
            assertTrue(next.flags and Intent.FLAG_ACTIVITY_FORWARD_RESULT != 0)
            assertEquals(Activity.RESULT_CANCELED, shadowOf(host).resultCode)
        }
        ActivityScenario.launch<AppControlActivity>(AppControlActivity.intent(compose.activity, target, "阅读")).use { scenario ->
            lateinit var panel: AppControlActivity
            scenario.onActivity { panel = it }
            compose.onNodeWithText("与卡坞并排").assertIsDisplayed().performClick()
            val opened = shadowOf(panel).nextStartedActivity
            assertEquals(target, opened.component)
            assertTrue(opened.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT != 0)
            assertTrue(opened.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            assertEquals(0, opened.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            assertTrue(panel.isFinishing)
            assertEquals(Activity.RESULT_CANCELED, shadowOf(panel).resultCode)
        }
    }

    @Config(application = CardDockApplication::class)
    @Test fun settingUpARouteExplainsTheNextStepAndCanBeSkippedWithoutAnyPermission() {
        val next = Intent(compose.activity, PageRouteActivity::class.java)
            .putExtra(Intent.EXTRA_PACKAGE_NAME, "example.reader").putExtra(Intent.EXTRA_TITLE, "阅读")
        ActivityScenario.launch<PageRouteActivity>(next).use { scenario ->
            lateinit var guide: PageRouteActivity
            scenario.onActivity { guide = it }
            compose.onNodeWithText("选导航", substring = true).assertIsDisplayed()
            compose.onNodeWithText("暂不设置").performClick()
            assertTrue(guide.isFinishing)
            assertEquals(Activity.RESULT_CANCELED, shadowOf(guide).resultCode)
            assertNull(shadowOf(guide).nextStartedActivity)
        }
    }

    @Config(application = CardDockApplication::class)
    @Test fun disabledNavigationExplainsTheSavedDestinationWithoutStartingAnything() {
        val target = install("Book")
        val route = PageRoute(target.packageName, "阅读", listOf(PageNavigationStep("书架")), "正在读")
        val next = Intent(compose.activity, PageRouteActivity::class.java)
            .putExtra(PageRouteActivity.ROUTE, Json.encodeToString(PageRoute.serializer(), route))
        ActivityScenario.launch<PageRouteActivity>(next).use { scenario ->
            compose.onNodeWithText("前往「正在读」", substring = true).assertIsDisplayed()
            compose.onNodeWithText("选择应用", substring = true).assertDoesNotExist()
            scenario.onActivity {
                assertEquals(Activity.RESULT_CANCELED, shadowOf(it).resultCode)
                assertNull(shadowOf(it).nextStartedActivity)
            }
        }
    }

    @Config(application = CardDockApplication::class)
    @Test fun unsupportedAppShowsAnExplicitFallbackAndKeepsSettingsInTheToolbar() {
        val target = install("Book")
        shadowOf(compose.activity.packageManager).addIntentFilterForActivity(target,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        val intent = CardActivityHost.openIntent(compose.activity, target, "阅读", cardId = "book")
        ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
            compose.onNodeWithContentDescription("关闭窗口").assertIsDisplayed()
            compose.onNodeWithText("当前设备不支持卡内窗口").assertIsDisplayed()
            compose.onNodeWithText("分屏操控").assertIsDisplayed()
            scenario.onActivity {
                assertNull(shadowOf(it).nextStartedActivity)
                assertEquals(Activity.RESULT_CANCELED, shadowOf(it).resultCode)
            }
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

    @Config(application = CardDockApplication::class, shadows = [NavigationServiceShadow::class])
    @Suppress("DEPRECATION")
    @Test fun embeddedRouteOnlySucceedsAfterBothPageLabelsMatch() {
        val events = WindowEvents()
        val target = install("Book") { flags = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING }
        val route = PageRoute(target.packageName, "阅读", listOf(PageNavigationStep("书架")), "正在读", secondLabel = "收藏")
        val intent = CardActivityHost.openIntent(compose.activity, target, "我的书", cardId = "book", route = route)
        val connection = Robolectric.buildService(PageRouteService::class.java).create()
        try {
            val service = connection.get()
            ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
            val window = AccessibilityWindowInfo.obtain()
            val root = AccessibilityNodeInfo.obtain(View(service)).apply {
                packageName = target.packageName
                isVisibleToUser = true
                text = "正在读"
            }
            shadowOf(window).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
            shadowOf(window).setRoot(root)
            shadowOf(service).setWindowsOnDisplay(0, listOf(window))
            ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
                scenario.onActivity { events.publish(it) }
                compose.onNodeWithText("正在前往 · 正在读").assertIsDisplayed()
                compose.onNodeWithContentDescription("分屏操控").assertDoesNotExist()
                scenario.onActivity { assertEquals(Activity.RESULT_CANCELED, shadowOf(it).resultCode) }
                root.contentDescription = "收藏"
                shadowOf(window).setRoot(root)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350))
                compose.onNodeWithText("我的书 · 正在读").assertIsDisplayed()
                scenario.onActivity { assertEquals(Activity.RESULT_OK, shadowOf(it).resultCode) }
                compose.onNodeWithContentDescription("在原应用中打开 · 正在读").performClick()
                val outside = shadowOf(compose.activity).nextStartedActivity
                assertEquals(PageRouteActivity::class.java.name, outside.component?.className)
                assertEquals(route, Json.decodeFromString<PageRoute>(requireNotNull(outside.getStringExtra(PageRouteActivity.ROUTE))))
            }
        } finally {
            connection.destroy()
        }
    }

    @Config(application = CardDockApplication::class)
    @Test fun routeWithoutNavigationDoesNotEvenLaunchAnEmbeddableHomePage() {
        WindowEvents()
        val target = install("Book") { flags = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING }
        val route = PageRoute(target.packageName, "阅读", listOf(PageNavigationStep("书架")), "正在读")
        val intent = CardActivityHost.openIntent(compose.activity, target, "我的书", cardId = "book", route = route)
        ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
            compose.onNodeWithText("未到达目标页，请先开启页面导航").assertIsDisplayed()
            compose.onNodeWithText("在原应用中打开 · 正在读").assertIsDisplayed()
            compose.onNodeWithText("分屏操控").assertDoesNotExist()
            scenario.onActivity {
                assertNull(shadowOf(it).nextStartedActivity)
                assertEquals(Activity.RESULT_CANCELED, shadowOf(it).resultCode)
            }
        }
    }

    @Config(application = CardDockApplication::class)
    @Test fun unsupportedSavedDestinationRoutesToTheRecordedPageWithoutAnAppOnlyShortcut() {
        val target = install("Book")
        val route = PageRoute(target.packageName, "阅读", listOf(PageNavigationStep("书架")), "正在读", secondLabel = "收藏")
        val intent = CardActivityHost.openIntent(compose.activity, target, "我的书", cardId = "book", route = route)
        ActivityScenario.launch<CardActivityHost>(intent).use {
            compose.onNodeWithText("分屏操控").assertDoesNotExist()
            compose.onNodeWithText("在原应用中打开").assertDoesNotExist()
            compose.onNodeWithText("更改直达").assertIsDisplayed()
            compose.onNodeWithText("在原应用中打开 · 正在读").assertIsDisplayed().performClick()
            val launch = shadowOf(compose.activity).nextStartedActivity
            assertEquals(PageRouteActivity::class.java.name, launch.component?.className)
            assertEquals(route, Json.decodeFromString<PageRoute>(requireNotNull(launch.getStringExtra(PageRouteActivity.ROUTE))))
            assertTrue(launch.flags and Intent.FLAG_ACTIVITY_FORWARD_RESULT != 0)
        }
    }

    @Config(application = com.life0423.carddock.CardDockApplication::class)
    @Test fun closingMaterialsLeavesTheSameHostRunningWithoutLaunchingTheAppAgain() {
        val intent = CardActivityHost.openIntent(compose.activity, install("Book"), "阅读", cardId = "book")
        ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
            for ((label, deletion) in listOf("删除卡片" to true, "封面与资料" to false)) {
                compose.onNodeWithContentDescription("卡片设置").performClick()
                compose.onNodeWithText(label).performClick()
                scenario.onActivity { host ->
                    val launch = shadowOf(host).nextStartedActivityForResult
                    assertEquals(CardMaterialsActivity::class.java.name, launch.intent.component?.className)
                    assertEquals("book", launch.intent.getStringExtra(CardActivityHost.CARD_ID))
                    assertEquals(deletion, launch.intent.getBooleanExtra(CardMaterialsActivity.CONFIRM_DELETE, false))
                    assertFalse(host.isFinishing)
                    assertEquals(launch.intent, shadowOf(host).nextStartedActivity)
                    host.activityResultRegistry.dispatchResult(launch.requestCode, Activity.RESULT_CANCELED, null)
                    assertFalse(host.isFinishing)
                    assertNull(shadowOf(host).nextStartedActivity)
                }
                compose.onNodeWithContentDescription("卡片设置").assertIsDisplayed()
            }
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
            "更改直达页面" to CardActivityHost.RESULT_RECORD_ROUTE, "封面与资料" to CardActivityHost.EDIT_MATERIALS,
            "删除卡片" to CardActivityHost.DELETE_CARD)) {
            compose.onNodeWithContentDescription("卡片设置").performClick()
            compose.onNodeWithText(label).performScrollTo().performClick()
            compose.onNodeWithText("阅读").assertIsDisplayed()
            assertEquals(action, selected)
        }
    }

    @Test fun largeDarkToolbarKeepsSeparateTouchTargets() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.8f)) {
                CardDockTheme(darkTheme = true) {
                    Box(Modifier.width(320.dp)) {
                        SourceToolbar("一张自定义长标题的阅读卡", null, appCard = true, expanded = false, canResize = true,
                            onClose = {}, onResize = {}, fallbackMenu = false, pinned = false, hasRoute = false,
                            onSelect = {}, onSettings = {}, onOutside = {}, onSplit = {})
                    }
                }
            }
        }
        var edge = 0.dp
        for (label in listOf("关闭窗口", "在原应用中打开", "分屏操控", "展开窗口", "卡片设置")) {
            val bounds = compose.onNodeWithContentDescription(label).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$label $bounds", bounds.right - bounds.left >= 48.dp &&
                bounds.bottom - bounds.top >= 48.dp && bounds.left >= edge)
            edge = bounds.right
        }
        assertTrue(edge <= 320.dp)
    }

    @Config(shadows = [WidgetEditorHostShadow::class])
    @Test fun widgetEditorUsesTheBoundConfigurationAndNeverShowsAppActions() {
        val events = WindowEvents()
        val target = install("SelectBook") { flags = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING }
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addBoundWidget(42, AppWidgetProviderInfo().apply {
            provider = ComponentName(target.packageName, "example.reader.ShelfWidget")
            configure = target
            widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        })
        val intent = CardActivityHost.openIntent(compose.activity, target, "阅读", widgetId = 42)
        ActivityScenario.launch<CardActivityHost>(intent).use { scenario ->
            scenario.onActivity { host ->
                val source = shadowOf(host).nextStartedActivity
                assertEquals(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE, source.action)
                assertEquals(target, source.component)
                assertEquals(42, source.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
                events.publish(host)
            }
            compose.onNodeWithContentDescription("返回卡坞").assertIsDisplayed()
            compose.onNodeWithContentDescription("卡片设置").assertDoesNotExist()
            compose.onNodeWithContentDescription("展开窗口").assertDoesNotExist()
            compose.onNodeWithText("原应用").assertDoesNotExist()
            compose.onNodeWithText("分屏").assertDoesNotExist()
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

/** 系统组件宿主仅持有测试绑定的这个实例。 */
@Implements(AppWidgetHost::class)
class WidgetEditorHostShadow : ShadowAppWidgetHost() {
    @Implementation fun getAppWidgetIds(): IntArray = intArrayOf(42)
}
