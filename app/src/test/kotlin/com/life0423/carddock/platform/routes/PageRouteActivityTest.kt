package com.life0423.carddock.platform.routes

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Application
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
