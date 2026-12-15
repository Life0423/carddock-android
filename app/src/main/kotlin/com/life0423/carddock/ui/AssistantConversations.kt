package com.life0423.carddock.ui

import android.app.Application
import android.content.Context
import com.life0423.carddock.data.LocalSpace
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

/** 本机查询按 ID 保存链接。旧消息没有卡组字段，卡组解散后仍能显示当时的名字。 */
@Serializable
internal data class CardMessage(val text: String, val mine: Boolean, val time: Long, val modelTurn: Boolean = false,
    val cardLinks: Map<String, String> = emptyMap(), val groupLinks: Map<String, String> = emptyMap())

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
    // 亲自选取页面时不构造模型对话。读数留在这条本机记录，不参与任务理解。
    val localField get() = plan == null && evidence != null
    val title get() = plan?.goal ?: evidence?.let { "${it.appName} · ${it.objectLabel}" }
        ?: messages.firstOrNull { it.mine }?.text.orEmpty()
    fun reply(text: String) = copy(messages = messages + CardMessage(text, false, System.currentTimeMillis()))
}

internal class AssistantConversations(
    application: Application,
    space: LocalSpace = LocalSpace.Original,
    private val requestModel: suspend (Context, String, String) -> String = ::requestWorkspaceModel,
) : AndroidViewModel(application) {
    private val cardPrefs = space.preferences(application, "card-conversations-v1")
    val mainPrefs = space.preferences(application, "assistant-main-dialog")
    val drafts = space.preferences(application, "card-chat-drafts")
    private val history = mutableStateMapOf<String?, List<CardMessage>>()
    val waiting = mutableStateMapOf<String?, Boolean>()
    var unread by mutableStateOf(mainPrefs.getStringSet("unread", emptySet()).orEmpty().toSet())
        private set
    var visibleCard: String? = null
    private var cardIds by mutableStateOf<Set<String>?>(null)

    private val prefix = space.prefix
    private val creationPrefs = space.preferences(application, "task-creation-chats-v1")
    val creations = mutableStateMapOf<String, TaskCreationThread>().apply {
        creationPrefs.all.forEach { (id, value) -> put(id, Json.decodeFromString<TaskCreationThread>(value as String)) }
    }
    val creationBusy = mutableStateMapOf<String, Boolean>()
    val creationErrors = mutableStateMapOf<String, String>()

    /** 未发送的首条输入也能从历史找回。沿用原键，兼容旧版只写了草稿却没建会话的情况。 */
    fun editCreation(id: String, text: String) {
        val editor = drafts.edit()
        if (text.isBlank()) editor.remove("task:$id").remove("task-edited:$id")
        else editor.putString("task:$id", text).putLong("task-edited:$id", System.currentTimeMillis())
        editor.apply()
    }

    /** 历史页只读取本空间建卡输入，卡片对话草稿不在这里展示。 */
    fun creationDrafts(): Map<String, String> = drafts.all.mapNotNull { (key, value) ->
        if (key.startsWith("task:") && value is String && value.isNotBlank()) key.removePrefix("task:") to value
        else null
    }.toMap()

    /** 加载尚未完成时不把旧链接判为已移除。 */
    fun cardRemoved(thread: TaskCreationThread): Boolean {
        val ids = cardIds ?: return false
        return thread.cardId != null && thread.cardId !in ids
    }

    fun store(thread: TaskCreationThread) {
        creations[thread.id] = thread
        creationPrefs.edit().putString(thread.id, Json.encodeToString(thread)).apply()
    }

    fun recordField(id: String, evidence: TaskPageEvidence): String {
        // 用户可能先写了需求才改用页面选取。单独保留这条草稿，不用现场读数覆盖。
        val entry = if (drafts.getString("task:$id", null).isNullOrBlank()) id else java.util.UUID.randomUUID().toString()
        val thread = creations[entry] ?: TaskCreationThread(entry)
        store(thread.reply("${evidence.appName} · ${evidence.objectLabel}\n${evidence.value}").copy(evidence = evidence))
        return entry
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

    /** 在执行器启动之前落盘。只有路线保存并返回后，当前界面才显示对应回执。 */
    fun submitTrial(thread: TaskCreationThread) = runCreation(thread.id) {
        val id = AssistantTrial.start(getApplication(), prefix, requireNotNull(thread.plan), thread.evidence) { reserved ->
            val linked = thread.copy(trialId = reserved)
            check(creationPrefs.edit().putString(thread.id, Json.encodeToString(linked)).commit()) {
                "建卡会话保存失败，任务未提交。请检查本机空间后重试。"
            }
        }
        creations[thread.id] = thread.copy(trialId = id)
    }

    fun planCreation(id: String, correction: String?, planner: suspend (Context, String, TaskUnderstanding?) -> TaskUnderstanding = ::understandTask) {
        if (creationBusy.containsKey(id)) return
        val old = creations[id] ?: TaskCreationThread(id)
        val text = correction?.trim()?.takeIf { it.isNotEmpty() }
        val request = listOfNotNull(old.pendingRequest, text).joinToString("\n").ifBlank { return }
        val next = old.copy(currentPlan = false, pendingRequest = request, evidence = null, trialId = null,
            messages = if (text == null) old.messages else old.messages + CardMessage(text, true, System.currentTimeMillis()))
        store(next)
        if (text != null) editCreation(id, "")
        runCreation(id) {
            val plan = planner(getApplication(), request, old.plan)
            val reply = listOf("我理解的目标\n${plan.goal}", "要解决的问题\n${plan.problem}",
                "执行流程\n${plan.steps.joinToString(" -> ")}", "判断标准\n${plan.criterion}", plan.question).filterNotNull().joinToString("\n\n")
            store(next.reply(reply).copy(plan = plan, currentPlan = true, pendingRequest = null))
        }
    }

    fun updateCards(ids: Set<String>) {
        forgetCardChats(cardIds.orEmpty() - ids)
        cardIds = ids
    }

    /** 重置写盘成功后才清理被重置卡片的建卡会话，保留未建卡草稿和个人路线。 */
    fun cardsReset(ids: Set<String>) {
        forgetCardChats(ids)
        val removed = creations.values.filter { it.cardId in ids }
        for (thread in removed) {
            creations.remove(thread.id)
            creationPrefs.edit().remove(thread.id).apply()
            creationErrors.remove(thread.id)
            editCreation(thread.id, "")
        }
    }

    private fun forgetCardChats(ids: Set<String>) {
        for (removed in ids) {
            cardPrefs.edit().remove(removed).apply()
            drafts.edit().remove(removed).apply()
            history.remove(removed)
            if (removed in unread) markRead(removed, true)
        }
    }

    fun messages(id: String?): List<CardMessage> = history.getOrPut(id) {
        val stored = if (id == null) mainPrefs.getString("history", null) else cardPrefs.getString(id, null)
        stored?.let { Json.decodeFromString<List<CardMessage>>(it) }.orEmpty()
    }

    fun markRead(id: String, read: Boolean) {
        unread = if (read) unread - id else unread + id
        mainPrefs.edit().putStringSet("unread", unread).apply()
    }

    fun append(id: String?, text: String, mine: Boolean, modelTurn: Boolean = false,
        cardLinks: Map<String, String> = emptyMap(), groupLinks: Map<String, String> = emptyMap()) {
        if (id != null && id !in cardIds.orEmpty()) return
        val updated = messages(id) + CardMessage(text, mine, System.currentTimeMillis(), modelTurn, cardLinks, groupLinks)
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
