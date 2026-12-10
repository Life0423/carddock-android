package com.life0423.carddock.platform.routes

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.descendants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [NavigationServiceShadow::class])
class PageRouteOverlayTest {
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
