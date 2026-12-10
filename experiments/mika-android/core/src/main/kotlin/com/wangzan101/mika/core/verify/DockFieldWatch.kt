package com.wangzan101.mika.core.verify

import com.wangzan101.mika.core.record.RunEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

/** 仅助手建卡显式选择的比较任务携带此约定。上次实测值只用于本机比较。 */
@Serializable
data class DockFieldWatch(val subject: String, val field: String, val chapter: Boolean, val fieldId: String? = null) {
    val instruction get() = "本轮只读取当前数据。固定对象「$subject」，字段「$field」。" +
        "请在来源应用用 phone_query " + (fieldId?.let { "按 resourceId「$it」" } ?: "按字段文字") +
        "查询目标控件，核实同一行或其所属对象，并报告原文。" +
        (if (chapter) "只查作者最新发表章节，未读数量、阅读位置不能作为最新章。" else "") +
        "卡坞自己做两次结果的比较，无需推测上次的值。"

    /** 只从本次真实 phone_query 的同一控件或其直属父标签取值；同屏其他条目不构成归属证明。 */
    fun read(events: List<RunEvent>, pkg: String?): String? {
        if (pkg.isNullOrBlank()) return null
        val event = events.filterIsInstance<RunEvent.ToolResult>().lastOrNull { it.tool == "phone_query" } ?: return null
        val page = try { Json.parseToJsonElement(event.resultJson) as? JsonObject }
            catch (_: SerializationException) { null } ?: return null
        if (page["ok"] != JsonPrimitive(true) || page["currentApp"] != JsonPrimitive(pkg) || page["truncated"] != JsonPrimitive(false)) return null
        val nodes = page["matches"] as? JsonArray ?: return null
        val title = Regex.escape(subject)
        val objectPrefix = Regex("""^(?:《${title}》|$title)(?:[\s，,、|·：:]+)""")
        val fieldPrefix = if (chapter) """(?:最新章节|最新章|更新至|更新到)""" else Regex.escape(field)
        val valuePattern = if (chapter) """(?:第\s*)?([0-9]+)\s*章(?:$|[\s：:、·-].*$)""" else """(.+)"""
        val separator = if (chapter) """[：:\s]*""" else """[：:\s]+"""
        val labeled = Regex("""^${fieldPrefix}${separator}${valuePattern}$""")
        val values = nodes.filterIsInstance<JsonObject>().mapNotNull { node ->
            if (node["windowPackage"] != JsonPrimitive(pkg)) return@mapNotNull null
            val text = (node["name"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return@mapNotNull null
            val parent = (node["parents"] as? JsonArray)?.lastOrNull() as? JsonPrimitive
            val local = when {
                objectPrefix.containsMatchIn(text) -> text.replaceFirst(objectPrefix, "")
                parent?.content in setOf(subject, "《$subject》") -> text
                else -> return@mapNotNull null
            }
            val matchesId = fieldId != null && node["resourceId"] == JsonPrimitive(fieldId)
            if (fieldId != null && !matchesId) return@mapNotNull null
            val current = labeled.matchEntire(local)?.groupValues?.get(1) ?: when {
                !matchesId -> null
                !chapter -> local
                Regex("""(?:latest|newest|updated)[_a-z]*(?:chapter|episode)""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(fieldId.orEmpty().substringAfterLast('/')) -> Regex(valuePattern).matchEntire(local)?.groupValues?.get(1)
                else -> null
            }
            current?.trim()?.takeIf { it.isNotBlank() }?.let {
                if (chapter) it.toLongOrNull()?.toString() else it
            }
        }
        return values.singleOrNull()
    }

    fun describe(value: String, prior: String?): String {
        val current = if (chapter) "第${value}章" else value
        val result = when {
            prior == null -> "首次建立基准"
            prior == value -> if (chapter) "未发现新增章节" else "字段未变化"
            chapter -> "有新增章节，上次为第${prior}章"
            else -> "字段有变化，上次为「$prior」"
        }
        return "$subject · $field · $current\n$result"
    }
}
