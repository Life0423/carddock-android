package com.life0423.carddock.platform.routes

import android.app.Application
import android.graphics.Rect
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 用来源窗口暴露的节点和屏幕边界走真实的提取逻辑；不依赖应用包名和固定屏幕坐标。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RouteTabsTest {
    private val source = "example.reader"

    @Suppress("DEPRECATION")
    private fun node(name: String = "", id: String? = null, bounds: Rect = Rect(0, 0, 1000, 2000),
        clickable: Boolean = false, selected: Boolean = false) = AccessibilityNodeInfo.obtain(View(RuntimeEnvironment.getApplication())).apply {
        packageName = source
        text = name
        viewIdResourceName = id?.let { "$source:id/$it" }
        isVisibleToUser = true
        isEnabled = true
        isClickable = clickable
        isSelected = selected
        setBoundsInScreen(bounds)
    }

    private fun AccessibilityNodeInfo.child(item: AccessibilityNodeInfo) = shadowOf(this).addChild(item)
    private fun window(root: AccessibilityNodeInfo) = RouteWindow.fromRoot(root, "阅读", source)!!

    @Test fun customBottomTabsFollowScreenOrderAndIgnoreSignInBadge() {
        val root = node()
        val names = listOf("书城", "短剧", "赚钱", "书架", "我的")
        for (i in names.indices.reversed()) {
            val wrapper = node(clickable = i != 3)
            wrapper.child(node(names[i], "tab_caption", Rect(i * 200 + 40, 1840, i * 200 + 160, 1900), selected = i == 3))
            if (i == 2) wrapper.child(node("签到", "corner", Rect(500, 1810, 590, 1850)))
            root.child(wrapper)
        }
        val screen = window(root)
        assertEquals(names, screen.tabs.keys.toList())
        assertEquals(setOf("书架"), screen.tabs.filterValues { it }.keys)
        assertTrue("书架" !in screen.actions)
        assertFalse("签到" in screen.tabs)
    }

    @Test fun plainButtonsAndScrollableRecommendationsAreNeverPromoted() {
        val root = node()
        for (i in 0..3) root.child(node("按钮$i", "action", Rect(40+i*240, 1820, 160+i*240, 1870), clickable = true))
        val list = node().apply { isScrollable = true }
        for (i in 0..3) list.child(node("推荐$i", "caption", Rect(40+i*240, 1900, 160+i*240, 1950),
            clickable = true, selected = i == 1))
        root.child(list)
        assertTrue(window(root).tabs.isEmpty())
    }

    @Test fun bottomSiblingButtonsMayUseDifferentIdsForEveryTab() {
        val root = node()
        val bar = node()
        for (i in 0..3) {
            val button = node(id = "menu_$i", bounds = Rect(i*250, 1780, (i+1)*250, 1970),
                clickable = i != 1, selected = i == 1).apply { contentDescription = "标签$i" }
            button.child(node("标签$i", if (i == 1) "large" else "small",
                Rect(i*250+55, 1910, i*250+150, 1960)))
            bar.child(button)
        }
        root.child(bar)
        assertEquals(mapOf("标签0" to false, "标签1" to true, "标签2" to false, "标签3" to false), window(root).tabs)
    }

    @Test fun semanticTabsKeepSelectionWithoutGuessingFromLabels() {
        val root = node()
        val bar = node().apply { className = "android.widget.TabWidget" }
        for (i in 0..2) bar.child(node("栏目$i", bounds = Rect(400+i*150, 120, 500+i*150, 180),
            clickable = true).apply { isCheckable = true; isChecked = i == 2 })
        root.child(bar)
        assertEquals(mapOf("栏目0" to false, "栏目1" to false, "栏目2" to true), window(root).tabs)
    }

    @Test fun nestedSemanticLabelsPreferVisibleTextOverParentDescription() {
        val root = node()
        val bar = node().apply { className = "com.google.android.material.tabs.TabLayout" }
        for (i in 0..2) {
            val bounds = Rect(i * 150, 130, (i + 1) * 150, 190)
            val tab = node(bounds = bounds, clickable = true, selected = i == 0).apply {
                contentDescription = "栏目$i 标签"
            }
            tab.child(node("栏目$i", bounds = bounds))
            bar.child(tab)
        }
        root.child(bar)
        assertEquals(listOf("栏目0", "栏目1", "栏目2"), window(root).tabs.keys.toList())
    }

    @Test fun ambiguousActionIsNotOfferedAsANavigationTab() {
        val root = node()
        for (i in 0..2) root.child(node("栏目$i","caption", Rect(30+i*370, 1840, 160+i*370, 1900),
            clickable = true, selected = i == 0))
        root.child(node("栏目1", "item", Rect(150, 620, 260, 710), clickable = true))
        val screen = window(root)
        assertEquals(mapOf("栏目0" to true, "栏目2" to false), screen.tabs)
        assertFalse("栏目1" in screen.actions)
    }
}
