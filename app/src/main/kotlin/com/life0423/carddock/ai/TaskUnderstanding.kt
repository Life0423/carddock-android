package com.life0423.carddock.ai

import android.content.Context
import com.life0423.carddock.platform.routes.TaskPageEvidence
import com.life0423.carddock.platform.routes.matchesSourceApp
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
internal enum class TaskEvidenceKind { LATEST_CHAPTER, FIELD_CHANGE, OTHER }

/** 会话只保存已向用户展示的理解。执行依据是用户最后确认的版本。 */
@Serializable
internal data class TaskUnderstanding(
    val goal: String,
    val problem: String,
    val steps: List<String>,
    val criterion: String,
    val evidenceKind: TaskEvidenceKind,
    val question: String? = null,
    val subject: String? = null,
    val fieldName: String? = null,
    val pickSubjectOnPage: Boolean = false,
) {
    /** 沿用用户带回的明确对象。旧会话中误填的应用名可以替换，书名或已指定的具体对象不能替换。 */
    fun withHandoff(source: TaskPageEvidence): TaskUnderstanding {
        if (source.objectLabel.isBlank()) return this
        if (subject != null && (evidenceKind == TaskEvidenceKind.LATEST_CHAPTER ||
                !matchesSourceApp(source.packageName, subject))) return this
        return copy(subject = source.objectLabel, question = if (pickSubjectOnPage) null else question, pickSubjectOnPage = false)
    }
}

private const val TASK_INSTRUCTION = """你是卡坞的建卡助手。当前阶段只理解用户需要的只读任务，不操作应用，不创建卡片，不声称已观察到任何页面或结果。
请用自己的话分别说明用户想得到什么和要解决的问题，不复述为两个相同的句子，不编造动机、书名、应用、时间或操作权限。
输入包含本次描述/修正和可能存在的上一版理解。保持未被修改的应用、对象、范围、频率和口径；只覆盖用户修正的部分。
输出一个 JSON 对象，结构为 {"goal":"任务目标","problem":"要解决的问题","steps":["用户看得懂的一步","下一步"],"criterion":"实际用什么证据判断","evidenceKind":"OTHER","question":null,"subject":null,"fieldName":null,"pickSubjectOnPage":false}。使用中文，steps 由界面用 -> 连接，依次明确来源、目标、观察方式、判断和缺少证据时怎么办。不要把截图、数据或页面当成已读。
evidenceKind 只能是 LATEST_CHAPTER、FIELD_CHANGE 或 OTHER。LATEST_CHAPTER 仅代表核对指定书籍的新发表章节，与个人未读进度不同；FIELD_CHANGE 用于同一对象的同一字段值与上次成功基准比较；其他情况包括需组合多个字段判断、当前未读状态或操作展示，使用 OTHER。判断标准必须明确对象、所需字段，首次对比建基准，查不到不等于没有变化。
subject 只填写用户在需求中明确点名的具体对象原文名称（如书名、商品名、订单号，书名号除外），不要填写来源应用名称（如菜鸟、Cainiao、美团、番茄小说），不可猜测；未点名则为 null。若用户要求追踪指定对象却未提供可区分的名称，追问名称。FIELD_CHANGE 的 fieldName 要填写该对象被追踪的一个字段名称，无法确定则追问。
仅当唯一待补充项是来源页面上的具体对象名称且其余范围、字段和判断口径明确时，pickSubjectOnPage 为 true；其他问题或无需追问时必须为 false。
如果尚缺会改变任务结论的必要信息，question 写一个简短问题；无需补充则为 null。不要把无法核实的表述变成肯定的执行承诺。不要给出需要自行发送消息、支付或修改第三方数据的操作步骤，只说明本产品支持只读核验。"""

/** UI 在用户明确选择发送后调用，只把这段建卡需求、修正和上一版理解交给已配置的模型。 */
internal suspend fun understandTask(context: Context, request: String, previous: TaskUnderstanding? = null): TaskUnderstanding {
    val input = buildJsonObject {
        put("本次需求", modelText(request.trim()))
        if (previous != null) put("上一版理解", Json.encodeToJsonElement(previous.copy(
            goal = modelText(previous.goal), problem = modelText(previous.problem), steps = previous.steps.map(::modelText),
            criterion = modelText(previous.criterion), question = previous.question?.let(::modelText),
            subject = previous.subject?.let(::modelText), fieldName = previous.fieldName?.let(::modelText),
        )))
    }.toString()
    return decodeTaskUnderstanding(requestWorkspaceModel(context, TASK_INSTRUCTION, input), request, previous?.subject)
}

/** 在模型输出边界校验，错误不转成默认计划，也不发起试查。 */
internal fun decodeTaskUnderstanding(reply: String, request: String, priorSubject: String? = null): TaskUnderstanding {
    val plan = try {
        Json.decodeFromString<TaskUnderstanding>(reply.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
    } catch (_: SerializationException) {
        throw WorkspaceModelException("模型没有返回完整的任务理解，请重试或修改描述。")
    }
    if (plan.goal.isBlank() || plan.problem.isBlank() || plan.criterion.isBlank() ||
        plan.steps.isEmpty() || plan.steps.any(String::isBlank) ||
        plan.goal.length + plan.criterion.length + 1 > 800) {
        throw WorkspaceModelException("模型给出的任务目标、步骤或判断标准不完整，或超出试查支持的长度，请重试。")
    }
    val question = plan.question?.trim()?.takeIf(String::isNotEmpty)
    val fieldName = plan.fieldName?.trim()?.takeIf(String::isNotEmpty)
    val subject = plan.subject?.trim()?.takeIf { it.isNotBlank() && (it in request || it == priorSubject) }
    val needsSubject = plan.evidenceKind != TaskEvidenceKind.OTHER && subject == null
    val hasField = plan.evidenceKind != TaskEvidenceKind.FIELD_CHANGE || fieldName != null
    return plan.copy(subject = subject, fieldName = fieldName,
        pickSubjectOnPage = needsSubject && hasField && (question == null || plan.pickSubjectOnPage),
        question = question ?: when {
            needsSubject -> "你具体想跟踪哪个对象？请告诉我它在应用中的名称。"
            !hasField -> "你希望比较这个对象的哪个字段？"
            else -> null
        })
}
