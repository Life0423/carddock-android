package com.life0423.carddock.data

import com.life0423.carddock.core.model.TemplateDefinition
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File

/** 已发布定义和未发布编辑副本可以同时存在。旧文件只读，建卡继续走主应用现有的试运行入口。 */
internal data class LegacyTemplateView(
    val title: String, val description: String, val version: String,
    val prompt: String?, val runnable: TemplateDefinition?,
)

@Serializable
private data class SavedTemplate(val id: String, val published: Definition? = null, val edit: Edit? = null)

@Serializable
private data class Edit(val title: String, val description: String, val candidate: Definition? = null, val prompt: String? = null)

@Serializable
private data class Definition(
    val title: String, val description: String, val rule: JsonObject, val revision: Int = 1,
    val requiresOrderNumber: Boolean = false, val opensPickupList: Boolean = false, val pickupEntry: String? = null,
) {
    fun runnable(catalog: List<TemplateDefinition>): TemplateDefinition? =
        if (requiresOrderNumber || opensPickupList || pickupEntry != null) null
        else supportedLegacyTemplate(Json, rule, catalog)?.copy(title = title, description = description, examplePrompt = title)
}

private val legacyJson = Json { ignoreUnknownKeys = true }

/** 与原 AtomicFile 相同地优先读取已提交备份，查看期间不改名、不删除任何旧文件。 */
internal fun readLegacyTemplates(directory: File, catalog: List<TemplateDefinition>): List<LegacyTemplateView> {
    val base = File(directory, "personal-templates-v1.json")
    val file = File(directory, base.name + ".bak").takeIf { it.exists() } ?: base
    if (!file.exists()) return emptyList()
    return legacyJson.decodeFromString<List<SavedTemplate>>(file.readText()).flatMap { entry ->
        listOfNotNull(
            entry.published?.let { LegacyTemplateView(it.title, it.description, "已发布 · 第 ${it.revision} 版", null, it.runnable(catalog)) },
            entry.edit?.let { LegacyTemplateView(it.title, it.description, "草稿", it.prompt,
                it.candidate?.runnable(catalog)?.copy(title = it.title, description = it.description)) },
        )
    }
}
