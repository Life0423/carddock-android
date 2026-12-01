package com.life0423.carddock.platform

import android.app.Application
import android.view.accessibility.AccessibilityNodeInfo
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.platform.routes.RouteWindow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PageFieldTest {
    @Suppress("DEPRECATION")
    @Test fun selectedUniqueFieldReadsItsNewValueAndKeepsTheSampleOutOfTheRule() {
        val pkg = "com.example.transit"
        fun node(id: String, value: String) = AccessibilityNodeInfo.obtain().apply {
            packageName = pkg
            viewIdResourceName = "$pkg:id/$id"
            isVisibleToUser = true
            text = value
        }
        val root = node("station", "云台路")
        fun add(id: String, value: String) = node(id, value).also { shadowOf(root).addChild(it) }
        val minutes = add("minutes", "7 分钟")
        add("direction", "向北")
        add("direction", "向南")
        add("summary", "3 个站台").viewIdResourceName = "android:id/summary"
        add("input", "输入内容").isEditable = true
        val target = PageFieldTarget(PageRoute(pkg, "交通", emptyList(), "云台路", "站点"), "$pkg:id/minutes")
        assertFalse(target.template().rule.targetKey.contains("7 分钟"))
        val available = RouteWindow.fromRoot(root, "站点", pkg, "")!!.fields
        assertEquals("7 分钟", available[target.resourceId])
        assertEquals("3 个站台", available["android:id/summary"])
        assertFalse("$pkg:id/input" in available)
        assertFalse("$pkg:id/direction" in available)
        minutes.text = "3 分钟"
        assertEquals(mapOf(target.resourceId to "3 分钟"), RouteWindow.fromRoot(root, "站点", pkg, target.resourceId)!!.fields)
        assertTrue(RouteWindow.fromRoot(root, "站点", pkg)!!.fields.isEmpty())
        add("pin", "").isPassword = true
        assertNull(RouteWindow.fromRoot(root, "站点", pkg, target.resourceId))
    }

    @Test fun plainSkipRequiresAnAdControl() {
        assertTrue(RouteWindow.isAdSkip("跳过 3s", "p:id/splash_skip"))
        assertTrue(RouteWindow.isAdSkip("跳过广告", ""))
        assertFalse(RouteWindow.isAdSkip("跳过", "p:id/onboarding_skip"))
        assertFalse(RouteWindow.isAdSkip("打开广告", "p:id/splash"))
    }
}
