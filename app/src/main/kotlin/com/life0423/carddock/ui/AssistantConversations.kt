package com.life0423.carddock.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.life0423.carddock.ai.WorkspaceModelException
import com.life0423.carddock.ai.requestWorkspaceModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class CardMessage(val text: String, val mine: Boolean, val time: Long, val modelTurn: Boolean = false,
    val cardLinks: Map<String, String> = emptyMap())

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

    fun append(id: String?, text: String, mine: Boolean, modelTurn: Boolean = false, cardLinks: Map<String, String> = emptyMap()) {
        if (id != null && id !in cardIds) return
        val updated = messages(id) + CardMessage(text, mine, System.currentTimeMillis(), modelTurn, cardLinks)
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
