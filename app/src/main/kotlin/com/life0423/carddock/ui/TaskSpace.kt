package com.life0423.carddock.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.core.port.PhoneStepResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
internal data class CardWorkflow(val id: String, val name: String, val steps: List<String>, val next: Int? = null,
    val message: String = "", val receipt: String? = null)

@Composable
internal fun TaskSpace(state: PrototypeState, actions: PrototypeActions, back: () -> Unit,
    openCard: (String) -> Unit, selectTaskCards: () -> Unit) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE)
    var flows by remember { mutableStateOf(Json.decodeFromString<List<CardWorkflow>>(prefs.getString("items", "[]") ?: "[]").map { flow ->
        // 旧版在第一步时省略默认值 0，只留下了执行或接管提示。
        when {
            flow.message.startsWith("当前步骤 · ") -> flow.copy(next = flow.next ?: 0, message = "")
            flow.message.startsWith("停在「") && flow.next == null -> flow.copy(next = 0)
            else -> flow
        }
    }) }
    fun persist(next: List<CardWorkflow>) {
        flows = next
        prefs.edit().putString("items", Json.encodeToString(next)).apply()
    }
    fun record(flow: CardWorkflow) = persist(flows.map { if (it.id == flow.id) flow else it })
    var creating by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var steps by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var active by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var removed by remember { mutableStateOf<IndexedValue<CardWorkflow>?>(null) }
    val scope = rememberCoroutineScope()
    val byId = state.cards.associateBy { it.id }
    val eligibleCards = state.cards.filter { it.rule != null || PhoneTools.available && it.phoneWorkflowAllowed }
    if (creating) {
        BackHandler { creating = false }
        val selected = steps.filter { id -> eligibleCards.any { it.id == id } }
        WorkflowEditor(name, { name = it.take(40) }, eligibleCards, selected,
            onToggle = { id -> steps = if (id in selected) selected - id else selected + id },
            onCancel = { creating = false }, onSave = {
                persist(flows + CardWorkflow(UUID.randomUUID().toString(), name.trim(), selected))
                creating = false
            })
        return
    }
    BackHandler(onBack = back)
    fun run(flow: CardWorkflow) {
        val pending = flow.next
        active = flow.id
        job = scope.launch {
            try {
                for (i in (pending ?: 0) until flow.steps.size) {
                    val id = flow.steps[i]
                    val title = byId[id]?.title ?: "已移除的卡"
                    val saved = flow.receipt.takeIf { i == pending }
                    val receipt = if (byId[id]?.phoneRoute == true) saved ?: UUID.randomUUID().toString() else null
                    val current = flow.copy(next = i, message = "", receipt = receipt)
                    record(current)
                    val result = try {
                        if (receipt != null) actions.runPhoneWorkflowStep(id, receipt, saved != null)
                        else if (actions.runWorkflowStep(id)) PhoneStepResult.VERIFIED else PhoneStepResult.FAILED
                    } catch (cancelled: CancellationException) {
                        record(current.copy(receipt = null))
                        throw cancelled
                    }
                    if (result != PhoneStepResult.VERIFIED) {
                        val needsUser = result == PhoneStepResult.NEEDS_USER
                        record(current.copy(receipt = receipt.takeIf { needsUser },
                            message = if (needsUser) "请打开「$title」的路线回执接管，处理后继续执行。"
                                else "停在「$title」，请查看此卡的执行状态。"))
                        return@launch
                    }
                    if (i + 1 == flow.steps.size) record(flow.copy(next = null, receipt = null, message = "全部 ${flow.steps.size} 张卡已核验"))
                    else record(flow.copy(next = i + 1, receipt = null, message = ""))
                }
            } finally { active = null }
        }
    }

    fun cancel(flow: CardWorkflow) {
        val pending = flow.next ?: return
        scope.launch {
            try {
                flow.receipt?.let { actions.stopPhoneWorkflowStep(flow.steps[pending], it) }
                record(flow.copy(next = null, receipt = null, message = "流程已取消"))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { record(flow.copy(message = error.localizedMessage ?: "未收到停止回执")) }
        }
    }

    val canCreate = eligibleCards.size >= 2
    val create = {
        if (canCreate) {
            name = ""
            steps = emptyList()
            creating = true
        } else selectTaskCards()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkflowHeading(canCreate, active == null, create)
            if (PhoneTools.available) PhoneReceiptEntry { PhoneTools.tasks(context) }
            SpaceCategories("tasks", flows.associate { it.id to it.name }, retainedItemId = removed?.value?.id,
                categoryToolbar = { menu -> if (flows.isNotEmpty()) menu() }) { visible ->
                val filtered = flows.filter { visible == null || it.id in visible }
                if (flows.isEmpty()) WorkflowExample(canCreate)
                else if (filtered.isEmpty()) Text("此分类还没有流程", style = MaterialTheme.typography.bodyMedium)
                filtered.forEach { flow ->
                    key(flow.id) {
                        WorkflowCard(flow, byId, active, openCard, onRun = { run(flow) },
                            onPause = { job?.cancel() }, onCancel = { cancel(flow) }, onRemove = {
                                removed = IndexedValue(flows.indexOf(flow), flow)
                                persist(flows.filterNot { it.id == flow.id })
                            })
                    }
                }
            }
        }
        removed?.let { entry ->
            Snackbar(Modifier.padding(bottom = 8.dp), action = {
                WorkflowButton("撤销", {
                    persist(flows.toMutableList().apply { add(entry.index, entry.value) })
                    removed = null
                })
            }) { Text("已移除「${entry.value.name}」") }
        }
    }
}
