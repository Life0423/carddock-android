package com.life0423.carddock.ai

import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.platform.fanqieShelf
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.LUNCH_EXAMPLE
import com.life0423.carddock.platform.LunchPreferences
import com.life0423.carddock.platform.lunchTemplate
import com.life0423.carddock.core.port.CompileResult
import com.life0423.carddock.core.port.RuleCompiler
import com.life0423.carddock.core.port.trimTaskPrompt
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** 模型只从已接入的模板里匹配需求。模板本身仍须通过原有试运行。 */
internal class TemplateRuleCompiler(
    private val templates: List<TemplateDefinition>,
    private val request: suspend (String, String) -> String,
) : RuleCompiler {
    override suspend fun compile(prompt: String): CompileResult {
        val demand = prompt.trimTaskPrompt()
        if (demand.isEmpty()) return CompileResult.Unsupported("请先描述要执行的任务。")
        // 真实查询不能暗中换成演示。仅明确要求演示时，才让模型考虑这类模板。
        if ("午餐" in demand && templates.any { it.rule.sourceId == LUNCH_SOURCE } && "演示" !in demand) {
            return LunchPreferences.fromDemand(demand)?.let { CompileResult.Success(lunchTemplate(it)) }
                ?: CompileResult.Unsupported("暂时只能按预算、一个口味和距离或价格排序。例如：$LUNCH_EXAMPLE。")
        }
        val available = candidates(demand)
        if (demand in setOf("从番茄书架找出已完结且我没读过的书", "从当前番茄书架找出已完结且我没读过的书")) {
            available.firstOrNull { it.id == fanqieShelf.id }?.let { return CompileResult.Success(it) }
        }
        available.firstOrNull { it.examplePrompt.trimTaskPrompt() == demand }?.let { return CompileResult.Success(it) }
        return if (available.isEmpty()) CompileResult.Unsupported("没有可用的应用模板，可先试试演示模板。")
            else CompileResult.NeedsModel
    }

    private fun candidates(demand: String) = templates.filter {
        it.rule.sourceId != LUNCH_SOURCE && (!it.rule.sourceId.startsWith("demo.") || "演示" in demand)
    }

    override suspend fun compileWithModel(prompt: String): CompileResult {
        val local = compile(prompt)
        if (local != CompileResult.NeedsModel) return local
        val demand = prompt.trim()
        val available = candidates(demand)
        val instruction = """
            只匹配一个完全符合需求的现有只读模板。不要省略限定条件。
            如果涉及修改、下单、支付，或目录没有满足需求的模板，返回 {"templateId":null}。
            其它情况只返回 {"templateId":"目录中的原样编号"}。目录：
            ${available.joinToString("\n") { "${it.id} | ${it.title} | ${it.description}" }}
        """.trimIndent()
        val answer = try {
            val reply = request(instruction, modelText(demand)).trim()
                .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            Json.decodeFromString<TemplateAnswer>(reply)
        } catch (failure: WorkspaceModelException) {
            return CompileResult.Unsupported(failure.message.orEmpty())
        } catch (_: SerializationException) {
            return CompileResult.Unsupported("模型未返回有效的模板选择。")
        }
        return available.firstOrNull { it.id == answer.templateId }?.let(CompileResult::Success)
            ?: CompileResult.Unsupported("当前模板无法执行该任务。")
    }
}

@Serializable
private data class TemplateAnswer(val templateId: String?)
