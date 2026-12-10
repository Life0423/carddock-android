package com.life0423.carddock.platform.routes

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Application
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
    @Implementation
    fun getServiceInfo(): AccessibilityServiceInfo = AccessibilityServiceInfo()
}
