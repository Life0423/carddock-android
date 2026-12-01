package com.life0423.carddock.platform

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
