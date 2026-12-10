package com.life0423.carddock.ai

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
internal data class CompareField(val name: String, val condition: Boolean = false)
@Serializable
internal data class CompareMember(val title: String, val appName: String, val subject: String)
@Serializable
internal data class ComparePlan(val goal: String, val problem: String, val criterion: String, val steps: List<String>,
                               val fields: List<CompareField>, val members: List<CompareMember>, val question: String? = null)

/** 规划阶段只发送本轮需求与上次展示的方案。任何卡片数据都必须在用户确认方案后另行取得。 */
internal suspend fun understandComparison(context: Context, request: String, previous: ComparePlan? = null): ComparePlan {
    val input = buildJsonObject {
        put("本轮需求", modelText(request))
        previous?.let { put("上一版计划", modelText(Json.encodeToString(it))) }
    }
    return decodeComparePlan(requestWorkspaceModel(context, """
        你帮助用户分次建立真实来源的对比卡。此轮不操作手机，不返回价格或任何样本值。
        分别用自己的话说明想获得什么、想解决什么问题。先列按用户希望的顺序制作哪些卡，再列共同口径。
        按此 JSON 输出 {"goal":"简明对比组名或目标","problem":"用户要解决的问题","criterion":"如何判定可比，缺项怎么办","steps":["制作第一张卡","制作第二张卡","核对条件并比较"],"fields":[{"name":"规格","condition":true},{"name":"到手价","condition":false}],"members":[{"title":"成员卡名称","appName":"来源应用名称","subject":"要检查对象的页面名称"}],"question":null}。
        输出贴合任务的共享字段。condition 只标记必须一致才可直接比较的条件，例如门店、数量、规格。价格等指标按实际单位读原文。不要用日期时间充当对比条件，观察时间会自动保存。
        应用或对象尚未确定且会改变取证时，只问一个重要问题，允许 fields、members 暂为空。不要编造用户没提供或同意的对象和应用。不同成员可以来自同一应用。
        收到补充后只修改相应部分，不丢失已有标准。不要代用户提交交易、下单、支付或修改来源。内容一致的同一条目不重复建卡。
    """.trimIndent(), input.toString()))
}

internal fun decodeComparePlan(reply: String): ComparePlan {
    val plan = try {
        Json.decodeFromString<ComparePlan>(reply.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
    } catch (_: SerializationException) {
        throw WorkspaceModelException("模型没有返回完整的对比方案，请重试或补充描述。")
    }
    val question = plan.question?.trim()?.takeIf(String::isNotBlank)
    val fields = plan.fields.map { it.copy(name = it.name.trim()) }
    val members = plan.members.map { CompareMember(it.title.trim(), it.appName.trim(), it.subject.trim()) }
    if (plan.goal.isBlank() || plan.problem.isBlank() || fields.map { it.name }.distinct().size != fields.size ||
        fields.any { it.name.isBlank() } || members.any { it.title.isBlank() } ||
        (question == null && (members.size < 2 || members.distinct().size != members.size ||
            members.any { it.appName.isBlank() || it.subject.isBlank() } || fields.isEmpty() ||
            plan.steps.isEmpty() || plan.steps.any(String::isBlank) || plan.criterion.isBlank()))) {
        throw WorkspaceModelException("方案缺少可分别取证的成员、共同字段或判断标准，请修改后重试。")
    }
    return plan.copy(fields = fields, members = members, question = question)
}
