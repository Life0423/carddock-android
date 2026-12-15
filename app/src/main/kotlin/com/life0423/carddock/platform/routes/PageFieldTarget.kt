package com.life0423.carddock.platform.routes

import com.life0423.carddock.core.model.chapterNumber
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal const val PAGE_FIELD_SOURCE = "carddock.page.field"

/** 应用展示名可能来自用户卡片，只有包名和完整别名相符才允许用户重选对象。 */
internal fun matchesSourceApp(source: String, expected: String): Boolean {
    val lower = expected.lowercase()
    return when (source) {
        "com.cainiao.wireless" -> lower in setOf("cainiao", "菜鸟", "菜鸟裹裹")
        "com.sankuai.meituan" -> lower in setOf("meituan", "美团", "美团外卖")
        "com.dragon.read" -> lower in setOf("fanqie", "番茄", "番茄小说", "番茄免费小说")
        else -> false
    }
}

/** 导入或旧版的字段规则可能已无法还原。卡面与来源订阅都不能据此猜测应用。 */
internal fun RuleSpec.savedFieldTarget(): PageFieldTarget? {
    if (sourceId != PAGE_FIELD_SOURCE) return null
    return try { Json.decodeFromString<PageFieldTarget>(targetKey) }
    catch (_: kotlinx.serialization.SerializationException) { null }
}

/** 本机规则保存页面标识和字段名，字段值由每次执行时的前台来源提供。 */
@Serializable
internal data class PageFieldTarget(val route: PageRoute, val resourceId: String, val objectLabel: String? = null,
                                   val inListRow: Boolean = false, val latestChapter: Boolean = false) {
    internal fun valueOn(window: RouteWindow): String? {
        if (!window.matches(route, objectLabel)) return null
        if (objectLabel != null && window.objectInListRow != inListRow) return null
        return window.fields[resourceId]?.takeIf { !latestChapter || isLatestChapter(resourceId, it) }
    }

    fun template(): TemplateDefinition {
        val key = Json.encodeToString(this)
        val title = "${route.targetLabel} · 页面读数".take(40)
        return TemplateDefinition("page-field", title, "重走已示范的页面并读取所选字段。", TemplateKind.PAGE,
            "读取${route.appName}「${route.targetLabel}」的页面字段", RuleSpec(
                id = "page-field-v1", sourceId = PAGE_FIELD_SOURCE, targetKey = key, steps = listOf(
                    RuleStep.AssertTarget(key), RuleStep.ReadField("value", "value", resourceId.substringAfterLast('/')),
                    RuleStep.RequireField("value"))))
    }
}

private val latestChapterId = Regex("""(?:latest|newest|updated)[_a-z]*(?:chapter|episode)""", RegexOption.IGNORE_CASE)
private val latestChapterLabel = Regex("""(?:最新(?:更新|章节|一章|章)?|更新至|更新到|连载至)[：:\s·]*第""")
internal fun isLatestChapter(id: String, text: String): Boolean =
    chapterNumber(text) != null && listOf("已读", "读到", "阅读进度", "上次阅读", "上次读").none { it in text } &&
        (latestChapterId.containsMatchIn(id.substringAfterLast('/')) ||
            latestChapterLabel.containsMatchIn(text))

private val namePrefix = Regex("""^(?:书名|名称|商品名称|标题)\s*[：:]\s*""")
private val bookAndChapter = Regex("""(.+?)(?:[\s，,、|·：:]+|(?<=》))(${latestChapterLabel.pattern}.+)""")

internal data class DisplayedObject(val name: String, val chapter: String?)

/** 仅拆解完整的名称标签、成对书名号及明确标出的最新章。保留名称内部的空格、标点、数字和版本。 */
internal fun displayedObject(text: String): DisplayedObject {
    val label = text.trim().replaceFirst(namePrefix, "")
    val book = bookAndChapter.matchEntire(label)?.takeIf { isLatestChapter("", it.groupValues[2]) }
    val name = (book?.groupValues?.get(1) ?: label).trim().removeSurrounding("《", "》").trim()
    return DisplayedObject(name, book?.groupValues?.get(2))
}

/** 交接仅返回用户确认的一个对象和一个现场值。没有通过独立复查时不交付可重放目标。 */
@Serializable
internal data class TaskPageEvidence(
    val packageName: String, val appName: String, val objectLabel: String,
    val fieldId: String, val value: String, val observedAt: Long, val target: PageFieldTarget? = null,
)
