package com.life0423.carddock.data

import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.LunchPreferences
import com.life0423.carddock.platform.lunchTemplate
import com.life0423.carddock.core.rule.RuleValidator
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream

/** v1 只交换规则和卡名。运行结果、存储身份、凭证和原始需求留在本机。 */
@Serializable
internal data class SkillFile(val format: String, val version: Int, val title: String, val rule: RuleSpec) {
    companion object {
        private const val MAX_BYTES = 64 * 1024
        private val json = Json { prettyPrint = true; encodeDefaults = true }

        fun export(title: String, rule: RuleSpec): String =
            json.encodeToString(SkillFile("carddock.skill", 1, title, rule))

        fun portableTemplate(rule: RuleSpec, catalog: List<TemplateDefinition>): TemplateDefinition? =
            if (rule.sourceId == LUNCH_SOURCE && catalog.any { it.rule.sourceId == LUNCH_SOURCE })
                LunchPreferences.fromKey(rule.targetKey)?.let(::lunchTemplate)
            else if (rule.sourceId == com.life0423.carddock.platform.APPLE_STORE &&
                com.life0423.carddock.platform.displayPartNumber.matches(rule.targetKey) && catalog.any { it.id == com.life0423.carddock.displayRankTemplate.id }) {
                com.life0423.carddock.displayRankTemplate.copy(id = "apple-watch-" + rule.targetKey.substringBefore('/'),
                    title = "官网配置价格跟踪", rule = com.life0423.carddock.watchRule(rule.targetKey))
            } else catalog.firstOrNull { it.rule.sourceId == rule.sourceId && it.rule.targetKey == rule.targetKey }
                ?: com.life0423.carddock.phone.business.portableMonitorTemplate(rule.sourceId, rule.targetKey, catalog)

        /** 从系统选择器读取有界数据。导入的规则只能读取已适配来源的字段，进入草稿后再试运行。 */
        fun import(input: InputStream, catalog: List<TemplateDefinition>): TemplateDefinition {
            val buffer = ByteArray(MAX_BYTES + 1)
            var size = 0
            while (size < buffer.size) {
                val count = input.read(buffer, size, buffer.size - size)
                if (count < 0) break
                size += count
            }
            require(size <= MAX_BYTES) { "规则文件超过 64 KB" }
            val file = try {
                json.decodeFromString<SkillFile>(buffer.decodeToString(0, size, throwOnInvalidSequence = true))
            } catch (_: SerializationException) {
                throw IllegalArgumentException("文件不是可读取的卡坞规则，或含有未知步骤")
            } catch (_: java.nio.charset.CharacterCodingException) {
                throw IllegalArgumentException("规则文件需要使用 UTF-8 编码")
            }
            require(file.format == "carddock.skill" && file.version == 1) { "不支持此规则文件格式或版本" }
            val title = file.title.trim()
            require(title.length in 1..40) { "卡片名称需为 1～40 个字符" }
            RuleValidator.validate(file.rule)?.let { throw IllegalArgumentException(it.message) }
            val supported = portableTemplate(file.rule, catalog)
            requireNotNull(supported) { "当前应用不支持导入这个来源或目标" }
            val fields = supported.rule.steps.filterIsInstance<RuleStep.ReadField>().map { it.sourceField }
            require(file.rule.steps.filterIsInstance<RuleStep.ReadField>().all { it.sourceField in fields }) {
                "这份规则包含来源未支持的字段"
            }
            return supported.copy(title = title, examplePrompt = title, rule = file.rule)
        }
    }
}
