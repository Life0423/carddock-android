package com.life0423.carddock.platform

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardRefreshSchedule
import com.life0423.carddock.platform.routes.NavigationServiceShadow
import com.life0423.carddock.platform.routes.PageRouteService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** 系统勾选不代表绑定成功。模拟系统状态，服务实例使用真实的绑定和解绑回调。 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PageServiceConnectionTest {
    @Config(sdk = [35], shadows = [NavigationServiceShadow::class])
    @Suppress("DEPRECATION")
    @Test fun pendingReaderListensForInPlaceNavigationOnlyAtTheSelectedSource() {
        val controller = Robolectric.buildService(CardDockAccessibilityService::class.java).create()
        val service = controller.get()
        val due = CardRecord("c", "查快递", rule = cainiaoSummaryTemplate.rule, refreshDeferred = true,
            refreshPendingAt = 1L, refreshSchedule = CardRefreshSchedule(8, 0))
        try {
            service.watchPending(listOf(due))
            assertEquals(listOf(CAINIAO_PACKAGE), service.serviceInfo.packageNames.toList())
            assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                service.serviceInfo.eventTypes)
            val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
            event.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT
            assertFalse(event.pageChanged())
            event.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
            assertTrue(event.pageChanged())
            service.watchPending(listOf(due.copy(refreshDeferred = false)))
            assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, service.serviceInfo.eventTypes)
            assertEquals(setOf(CAINIAO_PACKAGE, FANQIE_PACKAGE, MEITUAN_PACKAGE), service.serviceInfo.packageNames.toSet())
        } finally { controller.destroy() }
    }

    @Test fun componentNamesMustMatchTheInstalledVariantAndService() {
        val context = RuntimeEnvironment.getApplication()
        val reader = ComponentName(context, CardDockAccessibilityService::class.java)
        val other = ComponentName("old.dock", reader.className)
        val resolver = context.contentResolver
        Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, other.flattenToString())
        assertEquals(pageReadingRequired, pageReadingPrompt(context))
        Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "${other.flattenToString()}:${reader.flattenToShortString()}")
        assertTrue(pageReadingPrompt(context).message.contains("关闭后重新开启"))
        assertEquals(AccessibilityServiceState.DISABLED,
            accessibilityServiceState(context, PageRouteService::class.java, false))
        assertTrue(navigationRequired(context).requiresPageReading)
        assertTrue(navigationRequired(context).message.contains("页面导航"))
        assertEquals(AccessibilityServiceState.CONNECTED,
            accessibilityServiceState(context, CardDockAccessibilityService::class.java, true))
    }

    @Test fun unbindingReleasesNavigationAndLateDestructionDoesNotDropNewConnection() {
        val first = Robolectric.buildService(PageRouteService::class.java).create()
        val second = Robolectric.buildService(PageRouteService::class.java).create()
        try {
            ReflectionHelpers.callInstanceMethod<Unit>(first.get(), "onServiceConnected")
            first.get().onInterrupt()
            assertSame(first.get(), PageRouteService.instance)
            first.get().onUnbind(Intent())
            assertNull(PageRouteService.instance)
            ReflectionHelpers.callInstanceMethod<Unit>(second.get(), "onServiceConnected")
            first.destroy()
            assertSame(second.get(), PageRouteService.instance)
        } finally {
            second.destroy()
        }
        assertNull(PageRouteService.instance)
    }
}
