package com.wangzan101.mika.core.verify

import com.wangzan101.mika.core.record.RunEvent
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class DockFieldWatchTest {
    private val chapter = DockFieldWatch("长夜", "最新章节", true)
    private fun read(vararg names: String, parent: String = "", pkg: String = "books", windowPkg: String? = pkg, resourceId: String? = null): RunEvent.ToolResult {
        val json = buildJsonObject {
            put("ok", true); put("currentApp", pkg); put("truncated", false)
            putJsonArray("matches") { names.forEach { name -> addJsonObject {
                windowPkg?.let { put("windowPackage", it) }; resourceId?.let { put("resourceId", it) }; put("name", name); putJsonArray("parents") { add(parent) }
            } } }
        }
        return RunEvent.ToolResult(1, 1, "phone_query", json.toString(), null, null)
    }

    @Test fun explicitLatestChapterBindsToOneBookOnThisRun() {
        assertEquals("103", chapter.read(listOf(read("《长夜》 最新章节：第103章 远行")), "books"))
        assertEquals("103", chapter.read(listOf(read("更新至第103章", parent = "长夜")), "books"))
        assertNull(chapter.read(listOf(read("《长夜》 阅读进度：第103章")), "books"))
        assertNull(chapter.read(listOf(read("《长夜未央》 最新章节：第103章")), "books"))
        assertNull(chapter.read(listOf(read("长夜", "最新章节：第103章")), "books"))
        assertNull(chapter.read(listOf(read("最新章节：第103章", parent = "长夜", pkg = "other")), "books"))
        assertNull(chapter.read(listOf(read("更新至第103章", "更新至第104章", parent = "长夜")), "books"))
        assertNull(chapter.read(listOf(read("更新至第103章", parent = "长夜", windowPkg = "other")), "books"))
        assertNull(chapter.read(listOf(read("更新至第103章", parent = "长夜", windowPkg = null)), "books"))
        assertNull(chapter.read(listOf(read("更新至第103章", "更新至第103章", parent = "长夜")), "books"))
        assertNull(chapter.read(listOf(read("更新至第二章", parent = "长夜")), "books"))
    }

    @Test fun genericFieldUsesExactLabelAndLastQuery() {
        val field = DockFieldWatch("传感器A", "湿度", false)
        val sample = read("湿度：35%", parent = "传感器A")
        assertEquals("35%", field.read(listOf(sample), "books"))
        assertNull(field.read(listOf(sample, read("湿度报警：35%", parent = "传感器A")), "books"))
        assertNull(field.read(listOf(sample.copy(tool = "model_reply")), "books"))
        assertNull(field.read(listOf(sample.copy(resultJson = "incomplete")), "books"))
    }

    @Test fun userChosenFieldIdStillRequiresObjectAndLatestChapterSemantics() {
        val bound = chapter.copy(fieldId = "books:id/latest_chapter")
        assertEquals("103", bound.read(listOf(read("第103章", parent = "长夜", resourceId = bound.fieldId)), "books"))
        assertNull(bound.read(listOf(read("第103章", parent = "另一本", resourceId = bound.fieldId)), "books"))
        assertNull(bound.read(listOf(read("最新章节：第103章", parent = "长夜", resourceId = "books:id/other")), "books"))
        val progress = chapter.copy(fieldId = "books:id/read_progress")
        assertNull(progress.read(listOf(read("第103章", parent = "长夜", resourceId = progress.fieldId)), "books"))
    }

    @Test fun localComparisonDistinguishesBaselineUnchangedAndIncrement() {
        assertTrue(chapter.describe("103", null).contains("首次建立基准"))
        assertTrue(chapter.describe("103", "103").contains("未发现新增章节"))
        assertTrue(chapter.describe("105", "103").contains("有新增章节"))
        assertFalse(chapter.instruction.contains("103"))
    }
}
