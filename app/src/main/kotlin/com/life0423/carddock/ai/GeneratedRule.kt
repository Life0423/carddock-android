package com.life0423.carddock.ai

import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.core.rule.RuleValidator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

@Serializable
private data class ChosenField(val index: Int, val label: String, val required: Boolean = false)
@Serializable
private data class RuleAnswer(val source: Int?, val fields: List<ChosenField> = emptyList())

/** 将目录中的字段编排成可解释的只读规则。模型不能伪造来源标识或可执行步骤。 */
internal suspend fun generateRule(
    demand: String, candidates: List<TemplateDefinition>, repairing: Boolean,
    available: TemplateDefinition? = null,
    request: suspend (String, String) -> String,
): TemplateDefinition {
    // 编辑时，规则身份、已有输出键和必填约束都取自草稿。目录只补充可重新选用的同来源字段。
    val fieldOptions = candidates.map { template ->
        val current = template.rule.steps.filterIsInstance<RuleStep.ReadField>()
        val extra = available?.takeIf { it.rule.sourceId == template.rule.sourceId && it.rule.targetKey == template.rule.targetKey }
            ?.rule?.steps.orEmpty().filterIsInstance<RuleStep.ReadField>().filter { candidate ->
                current.none { it.sourceField == candidate.sourceField || it.outputKey == candidate.outputKey }
            }
        current + extra
    }
    val input = buildJsonObject {
        put("demand", modelText(demand))
        put("repair", repairing)
        putJsonArray("sources") {
            candidates.forEachIndexed { i, template -> addJsonObject {
                put("index", i + 1)
                put("title", modelText(template.title))
                putJsonArray("fields") {
                    val required = template.rule.steps.filterIsInstance<RuleStep.RequireField>().map { it.outputKey }.toSet()
                    fieldOptions[i].forEachIndexed { j, step ->
                        addJsonObject {
                            put("index", j + 1)
                            put("label", modelText(step.label))
                            put("required", step.outputKey in required)
                            if (available != null) put("selected", step in template.rule.steps)
                        }
                    }
                }
            } }
        }
    }
    val reply = request("""按照需求选择一个来源，并编排需要读取的字段、显示名称、顺序和必填性。
        已选规则只改动本次要求的字段，沿用其他已选字段的标签、顺序和必填状态；未选字段按需补入。无法以所列字段满足需求则返回 {"source":null}。
        不得编造筛选、排序或写操作。只返回 JSON，如 {"source":1,"fields":[{"index":1,"label":"状态","required":true}]}。""".trimIndent(),
        input.toString())
    val answer = Json.decodeFromString<RuleAnswer>(reply.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
    val index = (answer.source ?: 0) - 1
    val base = requireNotNull(candidates.getOrNull(index)) { "现有来源无法满足这个需求" }
    val sourceFields = fieldOptions[index]
    val mandatory = base.rule.steps.filterIsInstance<RuleStep.RequireField>().map { it.outputKey }.toSet()
    require(answer.fields.isNotEmpty() && answer.fields.distinctBy { it.index }.size == answer.fields.size) { "模型没有给出有效的字段顺序" }
    val steps = buildList {
        add(RuleStep.AssertTarget(base.rule.targetKey))
        for (field in answer.fields) {
            val existing = requireNotNull(sourceFields.getOrNull(field.index - 1)) { "模型选择了来源没有提供的字段" }
            val label = field.label.trim()
            require(label.length in 1..80) { "模型给出的字段名称无效" }
            add(existing.copy(label = label))
            if (existing.outputKey in mandatory || field.required) add(RuleStep.RequireField(existing.outputKey))
        }
    }
    require(steps.filterIsInstance<RuleStep.ReadField>().map { it.outputKey }.containsAll(mandatory)) { "建议缺少来源的必填核验字段，请调整需求后重试" }
    val rule = base.rule.copy(steps = steps)
    RuleValidator.validate(rule)?.let { throw IllegalArgumentException(it.message) }
    return base.copy(rule = rule)
}
