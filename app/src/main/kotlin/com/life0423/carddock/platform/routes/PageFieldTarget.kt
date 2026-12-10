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

/** 本机规则保存页面标识和字段名，字段值由每次执行时的前台来源提供。 */
@Serializable
internal data class PageFieldTarget(val route: PageRoute, val resourceId: String, val objectLabel: String? = null,
                                   val inListRow: Boolean = false, val latestChapter: Boolean = false) {
    internal fun valueOn(window: RouteWindow): String? {
        if (!route.matches(window.title, window.labels, window.headings, window.tabs)) return null
        if (objectLabel != null && (!window.objectFound || window.objectInListRow != inListRow)) return null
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
internal fun isLatestChapter(id: String, text: String): Boolean =
    chapterNumber(text) != null && listOf("已读", "读到", "阅读进度", "上次阅读", "上次读").none { it in text } &&
        (latestChapterId.containsMatchIn(id.substringAfterLast('/')) ||
            Regex("""(?:最新(?:更新|章节|一章)?|更新至|更新到|连载至)[：:\s·]*第""").containsMatchIn(text))

/** 交接仅返回用户确认的一个对象和一个现场值。没有通过独立复查时不交付可重放目标。 */
@Serializable
internal data class TaskPageEvidence(
    val packageName: String, val appName: String, val objectLabel: String,
    val fieldId: String, val value: String, val observedAt: Long, val target: PageFieldTarget? = null,
)
