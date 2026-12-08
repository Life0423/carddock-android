package com.life0423.carddock.platform

import android.app.Application
import android.view.accessibility.AccessibilityNodeInfo
import com.life0423.carddock.ai.TemplateRuleCompiler
import com.life0423.carddock.core.engine.EngineResult
import com.life0423.carddock.core.engine.RuleEngine
import com.life0423.carddock.core.port.CompileResult
import com.life0423.carddock.core.port.DeviceGateway
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.data.SkillFile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowAccessibilityNodeInfo

class FanqieShelfTest {
    @Test fun requiresBothLabelsOnOneBookAndDescribesVisibleScope() {
        val rows = listOf(ShelfRow("A", "完结", "已读过"), ShelfRow("B", "连载", "未读过"),
            ShelfRow("C", "完结", "未读过"), ShelfRow("D", null, "未读过"))
        val result = (checkedShelf(rows) as DeviceResponse.Ready).snapshot
        assertEquals("C", result.fields["books"])
        assertEquals("当前可见书架核验 3 本，匹配 1 本。另有 1 行字段不完整。", result.fields["scope"])
        assertTrue((checkedShelf(rows.take(2)) as DeviceResponse.Ready).snapshot.fields.getValue("books").contains("没有"))
        assertNull(checkedShelf(listOf(rows[0], rows[3])))
        assertNull(checkedShelf(emptyList()))
    }

    @Test fun compilesRunsAndExportsRuleWithoutBookData() = runTest {
        val compiler = TemplateRuleCompiler(listOf(fanqieShelf)) { _, _ -> error("该明确指令无需模型") }
        val rule = (compiler.compile("从当前番茄书架找出已完结且我没读过的书") as CompileResult.Success).template.rule
        val exported = SkillFile.export("我的规则", rule)
        val imported = SkillFile.import(exported.byteInputStream(), listOf(fanqieShelf))
        assertEquals(rule, imported.rule)
        val engine = RuleEngine(object : DeviceGateway {
            override suspend fun inspect(sourceId: String, targetKey: String) = checkedShelf(listOf(ShelfRow("测试书名", "完结", "未读过")))!!
        }, now = { 91L })
        val snapshot = (engine.execute(rule) as EngineResult.Success).snapshot
        assertEquals("测试书名", snapshot.fields.first().value)
        assertEquals("番茄免费小说 · 当前可见书架", snapshot.sourceLabel)
        assertEquals(91L, snapshot.fetchedAt)
        assertFalse(exported.contains("测试书名"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [ShelfNodeSearch::class])
class FanqieShelfPageTest {
    @Test fun requiresTheSelectedShelfAndBothVisibleMarkersInTheEmptyPanel() {
        fun node(id: String, label: String = "") = AccessibilityNodeInfo().apply {
            packageName = FANQIE_PACKAGE
            viewIdResourceName = "$FANQIE_PACKAGE:id/$id"
            className = if (label.isEmpty()) "android.widget.LinearLayout" else "android.widget.TextView"
            isVisibleToUser = true
            text = label
        }
        val root = node("root")
        val tab = node("gev", "书架")
        val panel = node("hr9")
        val message = node("dga", "书架暂无书籍")
        val action = node("azu", "去书城找书")
        shadowOf(root).addChild(tab)
        shadowOf(root).addChild(panel)
        shadowOf(panel).addChild(message)
        tab.isSelected = true
        shadowOf(root).addChild(node("azu", "去书城找书"))
        assertNull(readShelf(root))
        shadowOf(panel).addChild(action)
        val snapshot = (readShelf(root) as DeviceResponse.Ready).snapshot
        assertEquals("书架暂无书籍", snapshot.fields["books"])
        assertEquals("当前可见书架 · 0 本", snapshot.fields["scope"])
        tab.isSelected = false
        assertNull(readShelf(root))
        tab.isSelected = true
        message.text = "暂无收藏"
        assertNull(readShelf(root))
        message.text = "书架暂无书籍"
        action.isVisibleToUser = false
        assertNull(readShelf(root))
    }
}

/** Robolectric 的节点没有系统无障碍连接，仅替换按资源 ID 查询的系统调用。 */
@Implements(AccessibilityNodeInfo::class)
class ShelfNodeSearch : ShadowAccessibilityNodeInfo() {
    @RealObject private lateinit var node: AccessibilityNodeInfo

    @Implementation
    protected fun findAccessibilityNodeInfosByViewId(id: String): List<AccessibilityNodeInfo> = buildList {
        fun visit(current: AccessibilityNodeInfo) {
            if (current.viewIdResourceName == id) add(current)
            for (i in 0 until current.childCount) current.getChild(i)?.let(::visit)
        }
        visit(node)
    }
}
