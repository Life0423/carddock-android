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
private data class CardWorkflow(val id: String, val name: String, val steps: List<String>, val next: Int? = null,
    val message: String = "", val receipt: String? = null)

@Composable
internal fun TaskSpace(state: PrototypeState, actions: PrototypeActions, compare: Boolean, back: () -> Unit,
    openCard: (String) -> Unit, openGroup: (String) -> Unit) {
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
    var removing by remember { mutableStateOf<CardWorkflow?>(null) }
    val scope = rememberCoroutineScope()
    val byId = state.cards.associateBy { it.id }
    if (creating && !compare) {
        BackHandler { creating = false }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("组合任务卡", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("流程名称") }, singleLine = true)
            Text("依次点选任务卡，序号就是执行顺序。")
            state.cards.filter { it.rule != null || PhoneTools.available && it.phoneWorkflowAllowed }.forEach { card ->
                val index = steps.indexOf(card.id)
                FilterChip(index >= 0, { steps = if (index >= 0) steps - card.id else steps + card.id },
                    label = { Text((if (index >= 0) "${index + 1}. " else "") + card.title) })
            }
            Row {
                Button({
                    persist(flows + CardWorkflow(UUID.randomUUID().toString(), name.trim(), steps))
                    creating = false
                }, enabled = steps.size >= 2 && name.isNotBlank()) { Text("保存流程") }
                TextButton({ creating = false }) { Text("取消") }
            }
        }
        return
    }
    BackHandler(onBack = back)
    val items = if (compare) state.groups.associate { it.id to it.name } else flows.associate { it.id to it.name }
    Column(Modifier.fillMaxSize()) {
        SpaceCategories(if (compare) "compare" else "tasks", items) { visible ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (compare) {
                    Button({ creating = true }) { Text("选择卡片对比") }
                    state.groups.filter { visible == null || it.id in visible }.forEach { group ->
                        OutlinedButton({ openGroup(group.id) }) { Text("${group.name} · ${group.memberCardIds.size} 张卡") }
                    }
                } else {
                    if (PhoneTools.available) OutlinedButton({ PhoneTools.tasks(context) }) { Text("手机任务与回执") }
                    Button({ name = ""; steps = emptyList(); creating = true }, enabled = active == null) { Text("组合任务卡") }
                    flows.filter { visible == null || it.id in visible }.forEach { flow ->
                        HorizontalDivider()
                        Text(flow.name, style = MaterialTheme.typography.titleMedium)
                        flow.steps.forEachIndexed { index, id ->
                            val card = byId[id]
                            TextButton({ openCard(id) }, enabled = card != null && active == null) {
                                Text("${index + 1}. ${card?.title ?: "此卡已移除"}")
                            }
                        }
                        val pending = flow.next
                        val status = if (pending != null && (flow.message.isBlank() || active == flow.id)) {
                            val title = byId[flow.steps[pending]]?.title ?: "此卡已移除"
                            if (active == flow.id) "正在核验第 ${pending + 1} 步 · $title" else "已暂停在第 ${pending + 1} 步 · $title"
                        } else flow.message
                        if (status.isNotBlank()) Text(status)
                        if (active == flow.id) OutlinedButton({ job?.cancel() }) { Text("暂停流程") }
                        else Row {
                            Button({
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
                            }, enabled = active == null && flow.steps.all { it in byId }) { Text(if (pending != null) "继续执行" else "执行流程") }
                            if (pending != null) TextButton({
                                scope.launch {
                                    try {
                                        flow.receipt?.let { actions.stopPhoneWorkflowStep(flow.steps[pending], it) }
                                        record(flow.copy(next = null, receipt = null, message = "流程已取消"))
                                    } catch (cancelled: CancellationException) { throw cancelled }
                                    catch (error: Exception) { record(flow.copy(message = error.localizedMessage ?: "未收到停止回执")) }
                                }
                            }, enabled = active == null) { Text("取消流程") }
                            else TextButton({ removing = flow }, enabled = active == null) { Text("移除流程") }
                        }
                    }
                }
            }
        }
    }
    if (creating && compare) {
        val grouped = state.groups.flatMap { it.memberCardIds }.toSet()
        GroupEditor(state, state.cards.filter { it.id !in grouped }, actions) { creating = false }
    }
    removing?.let { flow -> AlertDialog(onDismissRequest = { removing = null }, text = { Text("移除「${flow.name}」的执行顺序？成员卡保留。") },
        confirmButton = { TextButton({ persist(flows.filterNot { it.id == flow.id }); removing = null }) { Text("移除") } },
        dismissButton = { TextButton({ removing = null }) { Text("取消") } }) }
}
