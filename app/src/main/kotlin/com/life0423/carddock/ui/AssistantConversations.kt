package com.life0423.carddock.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.life0423.carddock.ai.TaskUnderstanding
import com.life0423.carddock.ai.understandTask
import com.life0423.carddock.platform.routes.TaskPageEvidence
import com.life0423.carddock.ai.WorkspaceModelException
import com.life0423.carddock.ai.requestWorkspaceModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class CardStatusField(val label: String, val value: String)

@Serializable
internal data class CardStatusSnapshot(
    val cardId: String,
    val source: String,
    val fetchedAt: Long? = null,
    val statusLabel: String = "已更新",
    val primaryLabel: String,
    val primaryValue: String,
    val details: List<CardStatusField> = emptyList(),
)

@Serializable
internal data class CardMessage(
    val text: String,
    val mine: Boolean,
    val time: Long,
    val modelTurn: Boolean = false,
    val cardLinks: Map<String, String> = emptyMap(),
    val cardSnapshot: CardStatusSnapshot? = null,
)

@Serializable
internal data class TaskCreationThread(
    val id: String,
    val messages: List<CardMessage> = emptyList(),
    val plan: TaskUnderstanding? = null,
    val currentPlan: Boolean = false,
    val pendingRequest: String? = null,
    val evidence: TaskPageEvidence? = null,
    val trialId: String? = null,
    val cardId: String? = null,
    val coverStepDone: Boolean = false,
) {
    val title get() = plan?.goal ?: messages.firstOrNull { it.mine }?.text.orEmpty()
    fun reply(text: String) = copy(messages = messages + CardMessage(text, false, System.currentTimeMillis()))
}

internal class AssistantConversations(
    application: Application,
    private val requestModel: suspend (Context, String, String) -> String = ::requestWorkspaceModel,
) : AndroidViewModel(application) {
    private val cardPrefs = application.getSharedPreferences("card-conversations-v1", Context.MODE_PRIVATE)
    val mainPrefs = application.getSharedPreferences("assistant-main-dialog", Context.MODE_PRIVATE)
    val drafts = application.getSharedPreferences("card-chat-drafts", Context.MODE_PRIVATE)
    private val history = mutableStateMapOf<String?, List<CardMessage>>()
    val waiting = mutableStateMapOf<String?, Boolean>()
    var unread by mutableStateOf(mainPrefs.getStringSet("unread", emptySet()).orEmpty().toSet())
        private set
    var visibleCard: String? = null
    private var cardIds: Set<String> = emptySet()

    private val creationPrefs = application.getSharedPreferences("task-creation-chats-v1", Context.MODE_PRIVATE)
    val creations = mutableStateMapOf<String, TaskCreationThread>().apply {
        creationPrefs.all.forEach { (id, value) -> put(id, Json.decodeFromString<TaskCreationThread>(value as String)) }
    }
    val creationBusy = mutableStateMapOf<String, Boolean>()
    val creationErrors = mutableStateMapOf<String, String>()

    fun store(thread: TaskCreationThread) {
        creations[thread.id] = thread
        creationPrefs.edit().putString(thread.id, Json.encodeToString(thread)).apply()
    }

    fun runCreation(id: String, operation: suspend () -> Unit) {
        if (creationBusy.put(id, true) != null) return
        creationErrors.remove(id)
        viewModelScope.launch {
            try {
                operation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                creationErrors[id] = e.localizedMessage ?: "本次操作未完成，可以重试。"
            } finally {
                creationBusy.remove(id)
            }
        }
    }

    fun planCreation(id: String, correction: String?, planner: suspend (Context, String, TaskUnderstanding?) -> TaskUnderstanding = ::understandTask) {
        if (creationBusy.containsKey(id)) return
        val old = creations[id] ?: TaskCreationThread(id)
        val text = correction?.trim()?.takeIf { it.isNotEmpty() }
        val request = listOfNotNull(old.pendingRequest, text).joinToString("\n").ifBlank { return }
        val next = old.copy(currentPlan = false, pendingRequest = request, evidence = null, trialId = null,
            messages = if (text == null) old.messages else old.messages + CardMessage(text, true, System.currentTimeMillis()))
        store(next)
        runCreation(id) {
            val plan = planner(getApplication(), request, old.plan)
            val reply = listOf("我理解的目标\n${plan.goal}", "要解决的问题\n${plan.problem}",
                "执行流程\n${plan.steps.joinToString(" -> ")}", "判断标准\n${plan.criterion}", plan.question).filterNotNull().joinToString("\n\n")
            store(next.reply(reply).copy(plan = plan, currentPlan = true, pendingRequest = null))
        }
    }

    fun updateCards(ids: Set<String>) {
        for (removed in cardIds - ids) {
            cardPrefs.edit().remove(removed).apply()
            drafts.edit().remove(removed).apply()
            history.remove(removed)
            if (removed in unread) markRead(removed, true)
        }
        cardIds = ids
    }

    fun messages(id: String?): List<CardMessage> = history.getOrPut(id) {
        val stored = if (id == null) mainPrefs.getString("history", null) else cardPrefs.getString(id, null)
        stored?.let { Json.decodeFromString<List<CardMessage>>(it) }.orEmpty()
    }

    fun markRead(id: String, read: Boolean) {
        unread = if (read) unread - id else unread + id
        mainPrefs.edit().putStringSet("unread", unread).apply()
    }

    fun append(
        id: String?,
        text: String,
        mine: Boolean,
        modelTurn: Boolean = false,
        cardLinks: Map<String, String> = emptyMap(),
        cardSnapshot: CardStatusSnapshot? = null,
    ) {
        if (id != null && id !in cardIds) return
        val updated = messages(id) + CardMessage(text, mine, System.currentTimeMillis(), modelTurn, cardLinks, cardSnapshot)
        history[id] = updated
        val prefs = if (id == null) mainPrefs else cardPrefs
        prefs.edit().putString(id ?: "history", Json.encodeToString(updated)).apply()
        if (!mine && id != null && id != visibleCard) markRead(id, false)
    }

    fun ask(id: String?, question: String, prompt: String) {
        if (waiting.put(id, true) != null) return
        append(id, question, mine = true, modelTurn = true)
        viewModelScope.launch {
            try {
                val reply = requestModel(getApplication(),
                    "你是卡坞助手，用中文回答。根据当前对话提供帮助，不编造卡片内容或声称执行操作。", prompt)
                append(id, reply, mine = false, modelTurn = true)
            } catch (e: WorkspaceModelException) {
                append(id, e.message ?: "模型连接失败，请重试。", mine = false)
            } catch (e: CancellationException) {
                append(id, "此次模型请求已中断。", mine = false)
                throw e
            } finally {
                waiting.remove(id)
            }
        }
    }
}
