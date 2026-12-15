package com.life0423.carddock.ui

import android.content.Context
import com.life0423.carddock.platform.routes.TaskPageEvidence
import androidx.compose.runtime.Composable
import com.life0423.carddock.ai.TaskEvidenceKind
import com.life0423.carddock.ai.TaskUnderstanding
import com.wangzan101.mika.core.verify.DockFieldWatch
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockSourceHint
import com.wangzan101.mika.task.DockRoutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 只有用户在建卡会话确认理解并选择自动试查后，才向手机助手提交任务。 */
internal object AssistantTrial {
    const val available = true
    suspend fun start(context: Context, prefix: String, plan: TaskUnderstanding, source: TaskPageEvidence?,
                      linkTrial: (String) -> Unit): String = withContext(Dispatchers.IO) {
        require(plan.question == null) { "请先补充会影响判断的任务信息" }
        val watch = plan.fieldWatch(source)
        DockRoutes(context, prefix).trial(plan.goal + "\n" + plan.criterion, isolated = true, watch = watch,
            handoff = source?.sourceHint(), linkTrial = linkTrial)
    }

    @Composable fun status(id: String): AssistantTrialStatus? = rememberedRoutes().find { it.id == id }?.assistantTrialStatus()
    /** 历史列表只订阅一次路线状态，避免每个条目分别轮询。 */
    @Composable fun phases(): Map<String, String> = rememberedRoutes().associate { it.id to it.assistantTrialStatus().phase }

    suspend fun verify(context: Context, id: String, plan: TaskUnderstanding) = withContext(Dispatchers.IO) {
        DockRoutes(context).confirmScope(id, plan.goal + "\n" + plan.criterion)
    }

    suspend fun save(context: Context, id: String): String = withContext(Dispatchers.IO) {
        DockRoutes(context).saveCheckedCard(id)
    }
}

/** 首次试查可供核对，不能直接保存为通过复验的卡。失败时也不能拿上次试查充当本次结果。 */
internal fun DockRoute.assistantTrialStatus(): AssistantTrialStatus = AssistantTrialStatus(
    phase = when (phase) {
        DockRoute.Phase.Draft -> "待选择来源"
        DockRoute.Phase.Trial -> if (stopping) "正在停止" else "已交给助手 · 正在试查"
        DockRoute.Phase.Scope -> "待独立复查"
        DockRoute.Phase.Checking -> "正在从入口复查"
        DockRoute.Phase.Ready -> if (isCard) "已保存任务卡" else if (isTemplate) "已保存为路线模板" else "复查已通过"
        DockRoute.Phase.Running -> "正在运行"
        DockRoute.Phase.Failed -> "本次未完成"
        DockRoute.Phase.Stopped -> "已停止"
    },
    evidence = when (phase) {
        DockRoute.Phase.Scope -> sample.takeIf { sampleVerified && it.isNotBlank() }
        DockRoute.Phase.Ready -> result.takeIf { resultAt > 0 && it.isNotBlank() }
        else -> null
    },
    issue = issue.takeIf(String::isNotBlank),
    canVerify = phase == DockRoute.Phase.Scope && route != null,
    canSave = phase == DockRoute.Phase.Ready && !saved && route?.disabled == false && resultAt > 0 && resultTaskId == taskId && result.isNotBlank(),
    cardId = id.takeIf { isCard }, running = busy, sourcePackage = sourcePackage,
)

/** 没有稳定控件 ID 时，复查仍须命中相同对象和明确的字段名，不能用带回的旧读数顶替。 */
internal fun TaskUnderstanding.fieldWatch(source: TaskPageEvidence?): DockFieldWatch? {
    val target = if (source == null) subject else withHandoff(source).subject
    require(source == null || target == source.objectLabel) { "所选页面对象与任务不一致，请重新带路。" }
    val fieldId = source?.fieldId?.takeIf(String::isNotBlank)
    return when (evidenceKind) {
        TaskEvidenceKind.LATEST_CHAPTER -> DockFieldWatch(requireNotNull(target), "最新章节", true, fieldId)
        TaskEvidenceKind.FIELD_CHANGE -> DockFieldWatch(requireNotNull(target), requireNotNull(fieldName), false, fieldId)
        TaskEvidenceKind.OTHER -> null
    }
}

internal fun TaskPageEvidence.sourceHint() = DockSourceHint(packageName, appName, objectLabel, fieldId)
