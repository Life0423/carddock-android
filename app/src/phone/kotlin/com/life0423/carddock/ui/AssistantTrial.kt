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
    suspend fun start(context: Context, plan: TaskUnderstanding, source: TaskPageEvidence? = null): String = withContext(Dispatchers.IO) {
        require(plan.question == null) { "请先补充会影响判断的任务信息" }
        val watch = when (plan.evidenceKind) {
            TaskEvidenceKind.LATEST_CHAPTER -> DockFieldWatch(requireNotNull(plan.subject), "最新章节", true, source?.fieldId)
            TaskEvidenceKind.FIELD_CHANGE -> DockFieldWatch(requireNotNull(plan.subject), requireNotNull(plan.fieldName), false, source?.fieldId)
            TaskEvidenceKind.OTHER -> null
        }
        DockRoutes(context).trial(plan.goal + "\n" + plan.criterion, isolated = true, watch = watch, handoff = source?.sourceHint())
    }

    @Composable fun status(id: String): AssistantTrialStatus? = rememberedRoutes().find { it.id == id }?.assistantTrialStatus()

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
        DockRoute.Phase.Trial -> "正在试查"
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

internal fun TaskPageEvidence.sourceHint() = DockSourceHint(packageName, appName, objectLabel, fieldId)
