package com.life0423.carddock

import android.content.Context
import android.content.SharedPreferences
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.RunInfo
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.port.PhoneCardAction
import com.life0423.carddock.core.port.PhoneCardSource
import com.life0423.carddock.core.port.PhoneStepResult
import com.life0423.carddock.ui.openRoutes
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import com.wangzan101.mika.core.agent.TaskState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal fun openPhoneCardReceipt(context: Context, id: String) = context.openRoutes(id = id)

/** 监听原库的保存、执行与删除。仅将已保存卡的显示字段投影到主空间，不复制路线脚本、参数或试查样本。 */
internal fun phoneCardSource(context: Context): PhoneCardSource = object : PhoneCardSource {
    private val routes by lazy { DockRoutes(context) }

    override val cards = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        routes.prefs.registerOnSharedPreferenceChangeListener(listener)
        try {
            routes.reconcileBusy()
            trySend(Unit)
            awaitClose()
        } finally {
            routes.prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }.conflate().map { routes.all().filter { it.isCard }.map { it.spaceCard() } }.flowOn(Dispatchers.IO)

    override suspend fun perform(id: String, action: PhoneCardAction, taskId: String?): Unit = withContext(Dispatchers.IO) {
        when (action) {
            PhoneCardAction.REFRESH -> {
                routes.execute(id)
            }
            PhoneCardAction.CANCEL -> routes.stop(id, expectedTaskId = taskId)
            PhoneCardAction.CANCEL_WORKFLOW -> routes.stopWorkflow(id, requireNotNull(taskId))
            PhoneCardAction.DELETE -> routes.stop(id, delete = true, expectedTaskId = taskId)
        }
    }

    /** 轮询组合自己的回执；需要人工处理时留给详情页，暂停等待时只停止本次任务。 */
    override suspend fun workflowStep(id: String, receipt: String, resume: Boolean): PhoneStepResult = withContext(Dispatchers.IO) {
        if (!resume && routes.execute(id, workflowReceipt = receipt) == null) return@withContext PhoneStepResult.FAILED
        try {
            var row = routes.get(id)
            while (row?.taskId == receipt && row.busy) {
                when (routes.reconcile(receipt)?.state) {
                    is TaskState.WaitingInput, is TaskState.WaitingTakeover, is TaskState.WaitingConfirmation, is TaskState.Held ->
                        return@withContext PhoneStepResult.NEEDS_USER
                    else -> Unit
                }
                row = routes.get(id)
                if (row?.taskId == receipt && row.busy) delay(500)
            }
            if (row?.taskId == receipt && row.phase == DockRoute.Phase.Ready && row.resultTaskId == receipt)
                PhoneStepResult.VERIFIED else PhoneStepResult.FAILED
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                routes.stopWorkflow(id, receipt)
            }
            throw cancelled
        }
    }
}

/** resultAt 是独立核验通过的时间。失败、取消和正在运行时原库仍保留同一份成功读数。 */
internal fun DockRoute.spaceCard(): CardRecord {
    val snapshot = if (resultAt > 0 && result.isNotBlank()) CardSnapshot(
        fields = buildList {
            price?.let { quote ->
                add(FieldValue("price", "价格", quote.display))
                add(FieldValue("product", "商品", quote.key.product))
                add(FieldValue("variant", "规格", quote.key.variant))
                add(FieldValue("priceLabel", "价格口径", quote.key.label))
            }
            add(FieldValue("result", "核验结果", result))
            if (resultGoal.isNotBlank()) add(FieldValue("target", "核验对象", resultGoal))
        }.sortedBy { field -> fieldOrder.indexOf(field.key).takeIf { it >= 0 } ?: Int.MAX_VALUE },
        fetchedAt = resultAt,
        sourceLabel = sourcePackage ?: "手机路线回执",
    ) else null
    val status = when (phase) {
        DockRoute.Phase.Ready -> if (snapshot == null) RunPhase.IDLE else RunPhase.SUCCEEDED
        DockRoute.Phase.Trial, DockRoute.Phase.Checking, DockRoute.Phase.Running -> RunPhase.RUNNING
        DockRoute.Phase.Failed -> RunPhase.FAILED
        DockRoute.Phase.Stopped -> RunPhase.CANCELLED
        DockRoute.Phase.Draft, DockRoute.Phase.Scope -> RunPhase.IDLE
    }
    val title = demand(defaultsAfterRun ?: slots).ifBlank { "手机路线" }.take(40)
    return CardRecord(id = id, title = title, phoneDefaultTitle = title, phoneRoute = true,
        phoneWorkflowAllowed = workflowAllowed, phoneTone = tone,
        snapshot = snapshot, run = RunInfo(taskId, status, if (stopping) "正在等待停止回执" else issue,
            endedAt = snapshot?.fetchedAt?.takeIf { status == RunPhase.SUCCEEDED }))
}
