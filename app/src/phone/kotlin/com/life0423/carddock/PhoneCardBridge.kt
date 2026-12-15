package com.life0423.carddock

import android.content.Context
import android.content.SharedPreferences
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.RunInfo
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.ui.openRoutes
import com.life0423.carddock.core.port.PhoneCardAction
import com.life0423.carddock.core.port.PhoneCardSource
import com.life0423.carddock.core.port.PhoneDispatch
import com.life0423.carddock.data.LocalSpace
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** 手机助手保存原始路线，空间只订阅独立卡片的任务状态和成功结果。 */
internal fun phoneCardSource(context: Context, space: LocalSpace = LocalSpace.Original): PhoneCardSource = object : PhoneCardSource {
    private val routes by lazy { DockRoutes(context, space.prefix) }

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

    override fun backgroundAvailable(): Boolean {
        val app = context.applicationContext as CardDockApplication
        return app.assistantReady(space) && app.getSystemService(android.os.PowerManager::class.java).isInteractive &&
            !app.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked &&
            app.phone.hub.shell.value != null
    }

    override suspend fun refreshInBackground(id: String): PhoneDispatch =
        withContext(Dispatchers.IO) {
            // 只有独立复验通过、不要求每次填参或打开前台的路线可以后台执行。
            when {
                !routes.attached || !backgroundAvailable() -> PhoneDispatch.WAITING
                routes.execute(id, cardSchedule = true) != null -> PhoneDispatch.STARTED
                else -> PhoneDispatch.SKIPPED
            }
        }

    override suspend fun perform(id: String, action: PhoneCardAction, taskId: String?): Unit =
        withContext(Dispatchers.IO) {
            when (action) {
                PhoneCardAction.REFRESH -> {
                    val card = requireNotNull(routes.get(id))
                    if (card.requiresParameters) {
                        withContext(Dispatchers.Main) { context.openRoutes(id, askParameters = true) }
                    } else routes.execute(id)
                }
                PhoneCardAction.CANCEL -> routes.stop(id, expectedTaskId = taskId)
                PhoneCardAction.DELETE -> routes.stop(id, delete = true, expectedTaskId = taskId)
            }
        }
}

/** 失败或取消时仍展示这张卡自己的上一次成功快照。 */
internal fun DockRoute.spaceCard(): CardRecord {
    val snapshot = if (resultAt > 0 && result.isNotBlank()) CardSnapshot(
        fields = listOf(FieldValue("result", "核验结果", result), FieldValue("target", "查询对象", resultGoal)),
        fetchedAt = resultAt,
        sourceLabel = sourcePackage ?: "手机助手",
        observedValue = observedValue,
    ) else null
    val status = when (phase) {
        DockRoute.Phase.Ready -> if (snapshot == null) RunPhase.IDLE else RunPhase.SUCCEEDED
        DockRoute.Phase.Trial, DockRoute.Phase.Checking, DockRoute.Phase.Running -> RunPhase.RUNNING
        DockRoute.Phase.Failed -> RunPhase.FAILED
        DockRoute.Phase.Stopped -> RunPhase.CANCELLED
        DockRoute.Phase.Draft, DockRoute.Phase.Scope -> RunPhase.IDLE
    }
    val title = demand(defaultsAfterRun ?: slots).ifBlank { "个人路线" }.take(40)
    return CardRecord(id = id, title = title, phoneRoute = true, phoneDefaultTitle = title,
        snapshot = snapshot, run = RunInfo(taskId, status, issue,
            endedAt = snapshot?.fetchedAt?.takeIf { status == RunPhase.SUCCEEDED }))
}
