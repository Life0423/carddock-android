package com.life0423.carddock.platform.routes

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import java.time.Duration
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import org.robolectric.Shadows.shadowOf
import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAccessibilityService
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [NavigationServiceShadow::class])
class PageRouteActivityTest {
    /** 仅手动淘宝直达需要保留图标里的点击层。普通读取和交接任务仍使用精简层级。 */
    @Test fun expandedShortcutTreeIsScopedToTaobaoNavigation() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        val base = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        val detailed = base or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        val shop = "com.taobao.taobao"
        try {
            service.serviceInfo = AccessibilityServiceInfo().apply { flags = base }
            ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
            service.start("first", shop, "淘宝", null)
            assertEquals(detailed, service.serviceInfo.flags)
            assertEquals(listOf(shop), service.serviceInfo.packageNames.toList())
            service.endNavigation("first")
            assertEquals(base, service.serviceInfo.flags)
            val route = PageRoute(shop, "淘宝", listOf(PageNavigationStep("菜鸟驿站")), "待取件", secondLabel = "追踪中")
            service.start("replay", shop, "淘宝", route)
            assertEquals(detailed, service.serviceInfo.flags)
            service.start("switch", "example.reader", "阅读", null)
            assertEquals(base, service.serviceInfo.flags)
            service.start("field", shop, "淘宝", null, pickField = true)
            assertEquals(base, service.serviceInfo.flags)
            service.start("task", shop, "淘宝", null, taskHandoff = true)
            assertEquals(base, service.serviceInfo.flags)
            service.endNavigation("task")
            service.beginControls(shop)
            assertEquals(base, service.serviceInfo.flags)
            service.endControls(shop)
            assertEquals(base, service.serviceInfo.flags)
        } finally {
            controller.destroy()
        }
    }

    @Test fun recordingFromACardStartsOnlyTheSelectedApp() {
        val connection = Robolectric.buildService(PageRouteService::class.java).create()
        try {
            val service = connection.get()
            ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
            val component = ComponentName("example.reader", "example.reader.Main")
            val pm = shadowOf(service.packageManager)
            pm.addActivityIfNotPresent(component)
            pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            val intent = Intent(service, PageRouteActivity::class.java)
                .putExtra(Intent.EXTRA_PACKAGE_NAME, component.packageName)
                .putExtra(Intent.EXTRA_TITLE, "阅读")
            val screen = Robolectric.buildActivity(PageRouteActivity::class.java, intent).create().start().resume()
            assertEquals(component, shadowOf(screen.get()).nextStartedActivity.component)
            screen.get().finish()
            screen.pause().stop().destroy()
        } finally {
            connection.destroy()
        }
    }

    /** 回退到原应用后必须看到两个目标标记，未抵达时不应向卡片返回成功。 */
    @Suppress("DEPRECATION")
    @Test fun replayReturnsTheSavedDestinationOnlyOnceBothLabelsAreVisible() {
        val connection = Robolectric.buildService(PageRouteService::class.java).create()
        try {
            val service = connection.get()
            val base = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            service.serviceInfo = AccessibilityServiceInfo().apply { flags = base }
            ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
            val component = ComponentName("com.taobao.taobao", "com.taobao.taobao.Main")
            val pm = shadowOf(service.packageManager)
            pm.addActivityIfNotPresent(component)
            pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            val route = PageRoute(component.packageName, "淘宝", listOf(PageNavigationStep("菜鸟驿站")), "待取件", secondLabel = "追踪中")
            val window = AccessibilityWindowInfo.obtain()
            val root = AccessibilityNodeInfo.obtain(View(service)).apply {
                packageName = component.packageName
                isVisibleToUser = true
                text = "待取件"
            }
            shadowOf(window).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
            shadowOf(window).setRoot(root)
            shadowOf(service).setWindowsOnDisplay(0, listOf(window))
            val encoded = Json.encodeToString(route)
            val intent = Intent(service, PageRouteActivity::class.java).putExtra(PageRouteActivity.ROUTE, encoded)
            val screen = Robolectric.buildActivity(PageRouteActivity::class.java, intent).create().start().resume()
            assertEquals(component, shadowOf(screen.get()).nextStartedActivity.component)
            screen.pause()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350))
            assertNull(service.verified)
            assertEquals(Activity.RESULT_CANCELED, shadowOf(screen.get()).resultCode)
            assertEquals(base or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS, service.serviceInfo.flags)
            root.contentDescription = "追踪中"
            shadowOf(window).setRoot(root)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350))
            assertEquals(route, service.verified)
            // 即使用户尚未收起成功工具条，也已恢复原订阅。
            assertEquals(base, service.serviceInfo.flags)
            screen.resume()
            assertEquals(Activity.RESULT_OK, shadowOf(screen.get()).resultCode)
            assertEquals(encoded, shadowOf(screen.get()).resultIntent.getStringExtra(PageRouteActivity.ROUTE))
            screen.pause().stop().destroy()
        } finally {
            connection.destroy()
        }
    }

    @Test fun interruptedRouteCannotReopenItsSourceOnResumeOrRecreation() {
        val connection = Robolectric.buildService(PageRouteService::class.java).create()
        try {
            val service = connection.get()
            ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
            val component = ComponentName("example.reader", "example.reader.Main")
            val pm = shadowOf(service.packageManager)
            pm.addActivityIfNotPresent(component)
            pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            val route = PageRoute(component.packageName, "阅读", listOf(PageNavigationStep("书架")), "正在读", secondLabel = "收藏")
            val intent = Intent(service, PageRouteActivity::class.java).putExtra(PageRouteActivity.ROUTE, Json.encodeToString(route))
            val screen = Robolectric.buildActivity(PageRouteActivity::class.java, intent).create().start().resume()
            assertEquals(component, shadowOf(screen.get()).nextStartedActivity.component)
            screen.pause()
            service.endNavigation(requireNotNull(service.navigationOwner))
            screen.resume()
            assertNull(shadowOf(screen.get()).nextStartedActivity)
            screen.pause().resume()
            assertNull(shadowOf(screen.get()).nextStartedActivity)
            screen.recreate()
            assertNull(shadowOf(screen.get()).nextStartedActivity)
            assertNull(service.navigationOwner)
            screen.get().finish()
            screen.pause().stop().destroy()
        } finally {
            connection.destroy()
        }
    }

    @Test fun finishingCleansOnlyTheOwnedSessionAndRecreationKeepsIt() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
        service.start("original", "com.android.settings", "设置", null)
        fun screen(id: String) = Robolectric.buildActivity(PageRouteActivity::class.java)
            .create(Bundle().apply { putString(PageRouteActivity.NAVIGATION_ID, id) }).start().resume()
        val original = screen("original")
        original.pause().stop().destroy()
        assertEquals("original", service.navigationOwner)
        val restored = screen("original")
        restored.get().finish()
        restored.pause().stop().destroy()
        assertNull(service.navigationOwner)

        service.start("newer", "com.android.settings", "设置", null)
        val stale = screen("original")
        stale.get().finish()
        stale.pause().stop().destroy()
        assertEquals("newer", service.navigationOwner)
        controller.destroy()
    }
}

@Implements(AccessibilityService::class)
class NavigationServiceShadow : ShadowAccessibilityService() {
    private var subscribed = AccessibilityServiceInfo()
    var visibleRoot: AccessibilityNodeInfo? = null

    @Implementation
    fun getRootInActiveWindow(): AccessibilityNodeInfo? = visibleRoot

    @Implementation
    fun setServiceInfo(info: AccessibilityServiceInfo) { subscribed = info }

    @Implementation
    fun getServiceInfo(): AccessibilityServiceInfo = subscribed
}
