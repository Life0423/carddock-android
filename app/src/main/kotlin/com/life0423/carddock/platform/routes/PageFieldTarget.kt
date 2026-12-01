package com.life0423.carddock.platform.routes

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
internal data class PageFieldTarget(val route: PageRoute, val resourceId: String) {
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
