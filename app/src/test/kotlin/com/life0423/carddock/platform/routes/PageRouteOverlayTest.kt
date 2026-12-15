package com.life0423.carddock.platform.routes

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.descendants
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [NavigationServiceShadow::class])
class PageRouteOverlayTest {
    /** 交替出现的外部窗口和开屏广告共用等待上限，遮挡期间既不能点击也不能确认到达。 */
    @Suppress("DEPRECATION")
    @Test fun foreignWindowAndAdShareOneTimeoutAndResumeOnlyAfterUserContinues() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        try {
            val pkg = "example.reader"
            val route = PageRoute(pkg, "阅读", listOf(PageNavigationStep("书架")), "养书", secondLabel = "收藏")
            val window = AccessibilityWindowInfo.obtain().also { shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION) }
            val clock = shadowOf(Looper.getMainLooper())
            var clicks = 0
            fun node(label: String, owner: String = pkg) = AccessibilityNodeInfo.obtain(View(service)).apply {
                packageName = owner
                isVisibleToUser = true
                isEnabled = true
                isClickable = true
                text = label
                shadowOf(this).setOnPerformActionListener { _, _ -> clicks++; true }
            }
            fun panel() = ReflectionHelpers.getField<ViewGroup>(service, "panel")
            fun shows(message: String) = panel().descendants.filterIsInstance<TextView>().any { message in it.text }
            val foreign = node("书架", "example.other")
            shadowOf(window).setRoot(foreign)
            shadowOf(service).setWindowsOnDisplay(0, listOf(window))
            service.start("owner", pkg, "阅读", route)
            clock.idle()
            assertTrue(shows("回到前台"))
            clock.idleFor(Duration.ofSeconds(7))
            val covered = node("书架")
            shadowOf(covered).addChild(node("跳过广告"))
            shadowOf(window).setRoot(covered)
            clock.idleFor(Duration.ofSeconds(3))
            assertTrue(shows("正在等广告结束"))
            assertNull(service.verified)
            assertEquals(0, clicks)
            val target = node("养书").apply { contentDescription = "收藏" }
            val countdown = node("广告 5秒").apply { isClickable = false }
            shadowOf(countdown).addChild(target)
            shadowOf(window).setRoot(countdown)
            clock.idleFor(Duration.ofSeconds(15))
            assertTrue(shows("等待广告结束超时"))
            assertNull(service.verified)
            shadowOf(window).setRoot(target)
            clock.idleFor(Duration.ofSeconds(1))
            assertNull(service.verified)
            panel().descendants.filterIsInstance<Button>().single { it.text == "继续" }.performClick()
            clock.idle()
            assertEquals(route, service.verified)
            assertEquals(0, clicks)
        } finally {
            controller.destroy()
        }
    }

    @Suppress("DEPRECATION")
    @Test fun aForeignTransitionCannotStandInForTheDisappearanceOfARepeatedEntry() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        try {
            val pkg = "example.reader"
            val steps = List(2) { PageNavigationStep("下一页") }
            val route = PageRoute(pkg, "阅读", steps, "养书", secondLabel = "收藏")
            val window = AccessibilityWindowInfo.obtain().also { shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION) }
            val clock = shadowOf(Looper.getMainLooper())
            fun page(label: String, owner: String = pkg) = AccessibilityNodeInfo.obtain(View(service)).apply {
                packageName = owner
                isVisibleToUser = true
                isEnabled = true
                text = label
            }
            val entry = page("下一页").apply { isClickable = true }
            val other = page("养书", "example.other").apply { contentDescription = "收藏" }
            val target = page("养书").apply { contentDescription = "收藏" }
            var clicks = 0
            shadowOf(entry).setOnPerformActionListener { _, _ ->
                shadowOf(window).setRoot(if (++clicks == 1) other else target)
                true
            }
            shadowOf(window).setRoot(entry)
            shadowOf(service).setWindowsOnDisplay(0, listOf(window))
            service.start("owner", pkg, "阅读", route)
            // 冷启动 + 临时跳转实际可跨过 15 秒，来源恢复后仍要重新核对下一步。
            clock.idleFor(Duration.ofSeconds(16))
            assertNull(service.verified)
            shadowOf(window).setRoot(entry)
            clock.idleFor(Duration.ofSeconds(1))
            assertEquals(1, clicks)
            shadowOf(window).setRoot(page("正在加载"))
            clock.idleFor(Duration.ofMillis(350))
            shadowOf(window).setRoot(entry)
            clock.idleFor(Duration.ofSeconds(1))
            assertEquals(2, clicks)
            assertEquals(route, service.verified)
        } finally {
            controller.destroy()
        }
    }

    @Test fun tabsAndOtherSearchUseOnlySelectedVisibleEntries() {
        val controller = Robolectric.buildService(PageRouteService::class.java).create()
        val service = controller.get()
        try {
            val labels = listOf("书城", "短剧", "赚钱", "书架", "我的")
            var selected: String? = null
            fun panel(): ViewGroup? = ReflectionHelpers.getField(service, "panel")
            // 验证服务真正挂载的窗口，确保过滤、点击和窗口焦点遵循同一套交互。
            fun render(tabs: List<String>, choices: List<String>, searchable: Boolean, commands: List<Pair<String, () -> Unit>>) {
                val pick: (String) -> Unit = { selected = it }
                service.javaClass.declaredMethods.single { it.name == "show" }.apply { isAccessible = true }
                    .invoke(service, "要打开哪个页面？", commands, choices, tabs, searchable, pick)
            }
            val other = "其他入口…" to {
                render(emptyList(), listOf("签到", "阅读历史", "History"), true, listOf("返回" to {}))
            }
            render(labels, emptyList(), false, listOf(other))
            val first = requireNotNull(panel())
            val tabs = first.descendants.filterIsInstance<Button>().toList()
            assertEquals(labels + other.first, tabs.map { it.text.toString() })
            assertFalse(first.descendants.any { it is EditText })
            assertTrue((first.layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
            tabs.first { it.text == "书架" }.performClick()
            assertEquals("书架", selected)

            tabs.last().performClick()
            val search = requireNotNull(panel())
            assertEquals(0, (search.layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            val input = search.descendants.filterIsInstance<EditText>().single()
            fun shown() = search.descendants.filterIsInstance<Button>().filter { it.visibility == View.VISIBLE }.toList()
            input.setText("不存在")
            assertEquals(listOf("返回"), shown().map { it.text.toString() })
            assertTrue(search.descendants.filterIsInstance<TextView>().any { it.text == "没有找到匹配的入口" && it.visibility == View.VISIBLE })
            assertEquals("书架", selected)
            input.setText("hist")
            assertEquals(listOf("History", "返回"), shown().map { it.text.toString() })
            input.setText("历史")
            shown().first().performClick()
            assertEquals("阅读历史", selected)
            assertNull(panel())
        } finally {
            controller.destroy()
        }
    }
}
