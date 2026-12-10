package com.life0423.carddock.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
private data class CardWorkflow(val id: String, val name: String, val steps: List<String>, val next: Int? = null, val message: String = "")

@Composable
internal fun TaskSpace(
    state: PrototypeState,
    actions: PrototypeActions,
    compare: Boolean,
    back: () -> Unit,
    openCard: (String) -> Unit,
    openGroup: (String) -> Unit,
    currentSpace: SpacePage? = null,
    onSelectSpace: ((SpacePage) -> Unit)? = null,
    onCreateTask: () -> Unit,
    onCreateCompare: () -> Unit = {},
) {
    val prefs = LocalContext.current.getSharedPreferences("card-workflows-v1", Context.MODE_PRIVATE)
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
    val eligible = state.cards.filter { it.rule != null }
    fun startFlow(first: String? = null) {
        name = ""
        steps = listOfNotNull(first)
        creating = true
    }
    fun runFlow(flow: CardWorkflow) {
        active = flow.id
        job = scope.launch {
            try {
                for (i in (flow.next ?: 0) until flow.steps.size) {
                    val id = flow.steps[i]
                    val title = byId[id]?.title ?: "已移除的卡"
                    record(flow.copy(next = i, message = ""))
                    if (!actions.runWorkflowStep(id)) {
                        record(flow.copy(next = i, message = "停在「$title」，请查看此卡的执行状态。"))
                        return@launch
                    }
                    if (i + 1 == flow.steps.size) record(flow.copy(next = null, message = "全部 ${flow.steps.size} 张卡已核验"))
                }
            } finally { active = null }
        }
    }
    if (creating && !compare) {
        BackHandler { creating = false }
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = { creating = false },
                    modifier = Modifier.size(36.dp),
                    shape = CircleShape,
                    color = DockColors.Surface,
                    border = BorderStroke(0.6.dp, DockColors.Outline),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回流程", Modifier.size(18.dp), tint = DockColors.Text)
                    }
                }
                Text("新建流程", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                Button(
                    onClick = {
                        persist(flows + CardWorkflow(UUID.randomUUID().toString(), name.trim(), steps))
                        creating = false
                    },
                    enabled = steps.size >= 2 && name.isNotBlank(),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 36.dp),
                ) { Text("保存流程", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                    Box(Modifier.padding(14.dp)) {
                        SettingsField("流程名称", name, { name = it.take(40) }, "workflow_name", KeyboardType.Text, true)
                    }
                }
                Text("按执行顺序选卡，至少两张", Modifier.padding(start = 4.dp, top = 4.dp), color = DockColors.Muted,
                    style = MaterialTheme.typography.labelMedium)
                DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                    Column {
                        // 顶部按执行顺序排列已选卡，其余卡保留原顺序。
                        val ordered = steps.mapNotNull(byId::get) + eligible.filterNot { it.id in steps }
                        ordered.forEachIndexed { idx, card ->
                            if (idx > 0) HorizontalDivider(Modifier.padding(start = 62.dp, end = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            key(card.id) {
                                val index = steps.indexOf(card.id)
                                WorkflowStepRow(card.title, card.kind, (index + 1).takeIf { index >= 0 }, choice = true) {
                                    steps = if (index >= 0) steps - card.id else steps + card.id
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }
    BackHandler(onBack = back)
    val items = if (compare) state.groups.associate { it.id to it.name } else flows.associate { it.id to it.name }
    Column(Modifier.fillMaxSize()) {
        SpaceCategories(
            scope = if (compare) "compare" else "tasks",
            items = items,
            inlineHeader = if (currentSpace != null && onSelectSpace != null) {
                { manageButton ->
                    SpaceCompactTopBar(
                        currentSpace = currentSpace,
                        onSelectSpace = onSelectSpace,
                        trailing = manageButton,
                    )
                }
            } else null,
        ) { visible ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (compare) {
                    val visibleGroups = state.groups.filter { visible == null || it.id in visible }
                    Button(onClick = onCreateCompare, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = RoundedCornerShape(12.dp)) { Text("创建对比组") }
                    OutlinedButton(
                        onClick = { creating = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("选择卡片对比", fontWeight = FontWeight.SemiBold) }
                    if (visibleGroups.isEmpty()) {
                        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(DockColors.SurfaceSubtle),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(DockIcons.AutoAwesomeMosaic, null, Modifier.size(20.dp), tint = DockColors.Muted)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("还没有对比组", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                    Text("把多张相关卡片放在一起并排查看", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                }
                            }
                        }
                    } else {
                        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                            Column {
                                visibleGroups.forEachIndexed { index, group ->
                                    if (index > 0) HorizontalDivider(Modifier.padding(start = 62.dp, end = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(role = Role.Button) { openGroup(group.id) }
                                            .heightIn(min = 58.dp)
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(DockColors.AccentSoft),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(DockIcons.AutoAwesomeMosaic, null, Modifier.size(18.dp), tint = DockColors.Mint)
                                        }
                                        Text("${group.name} · ${group.memberCardIds.size} 张卡", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = DockColors.Text)
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val hasFlows = flows.isNotEmpty()
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (hasFlows) "我的流程" else "创建第一个流程", Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                        if (hasFlows && eligible.size >= 2) {
                            Surface(
                                onClick = { startFlow() },
                                enabled = active == null,
                                shape = CircleShape,
                                color = DockColors.Surface,
                                border = BorderStroke(0.7.dp, DockColors.OutlineStrong),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, null, Modifier.size(16.dp), tint = DockColors.Text)
                                    Text("新建", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, color = DockColors.Text)
                                }
                            }
                        }
                    }
                    if (eligible.size < 2) {
                        DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("组合流程需要至少两张任务卡。", color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                                Button(
                                    onClick = onCreateTask,
                                    enabled = active == null,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) { Text("创建任务卡", fontWeight = FontWeight.SemiBold) }
                            }
                        }
                    } else if (!hasFlows) {
                        Text("按顺序核验多张卡。选择第一步", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                            Column {
                                eligible.forEachIndexed { idx, card ->
                                    if (idx > 0) HorizontalDivider(Modifier.padding(start = 62.dp, end = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                    WorkflowStepRow(card.title, card.kind, null) { startFlow(card.id) }
                                }
                            }
                        }
                    }
                    val shown = flows.filter { visible == null || it.id in visible }
                    if (hasFlows && shown.isEmpty()) Text("此分类暂无流程", color = DockColors.Muted)
                    shown.forEach { flow ->
                        key(flow.id) {
                            DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(flow.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.SemiBold)
                                        var menu by remember { mutableStateOf(false) }
                                        Box {
                                            IconButton({ menu = true }, enabled = active == null) { Icon(DockIcons.MoreHoriz, "管理${flow.name}") }
                                            DropdownMenu(menu, { menu = false }, containerColor = DockColors.Surface) {
                                                DropdownMenuItem(text = { Text("移除流程", color = DockColors.Error) }, onClick = { menu = false; removing = flow })
                                            }
                                        }
                                    }
                                    flow.steps.forEachIndexed { index, id ->
                                        val card = byId[id]
                                        WorkflowStepRow(card?.title ?: "此卡已移除", card?.kind, index + 1,
                                            enabled = card != null && active == null) { openCard(id) }
                                    }
                                    val pending = flow.next
                                    val status = if (pending != null && (flow.message.isBlank() || active == flow.id)) {
                                        val title = byId[flow.steps[pending]]?.title ?: "此卡已移除"
                                        if (active == flow.id) "正在核验第 ${pending + 1} 步 · $title" else "已暂停在第 ${pending + 1} 步 · $title"
                                    } else flow.message
                                    if (status.isNotBlank()) Text(status, Modifier.padding(vertical = 8.dp), color = DockColors.Muted,
                                        style = MaterialTheme.typography.bodyMedium)
                                    if (active == flow.id) {
                                        OutlinedButton(
                                            onClick = { job?.cancel() },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                                        ) { Text("暂停流程", color = DockColors.Text) }
                                    } else {
                                        Button(
                                            onClick = { runFlow(flow) },
                                            enabled = active == null && flow.steps.all { it in byId },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                            shape = RoundedCornerShape(12.dp),
                                        ) { Text(if (pending != null) "继续执行" else "执行流程", fontWeight = FontWeight.SemiBold) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (creating && compare) {
        GroupEditor(state, state.cards, actions) { creating = false }
    }
    removing?.let { flow ->
        DockDialog(
            onDismissRequest = { removing = null },
            title = "移除流程？",
            message = "移除「${flow.name}」的执行顺序？成员卡保留。",
            confirmText = "移除",
            confirmDestructive = true,
            onConfirm = { persist(flows.filterNot { it.id == flow.id }); removing = null },
        )
    }
}

/** 同一行用于挑选卡片和打开流程成员。已选卡以执行序号反馈先后顺序。 */
@Composable
private fun WorkflowStepRow(title: String, kind: TemplateKind?, number: Int?, choice: Boolean = false,
    enabled: Boolean = true, onClick: () -> Unit) {
    val action = if (choice) {
        Modifier.toggleable(value = number != null, enabled = enabled, role = Role.Checkbox) { onClick() }
            .semantics { if (number != null) stateDescription = "已选，第 ${number} 步" }
    } else Modifier.clickable(enabled = enabled, onClick = onClick)
    Row(Modifier.fillMaxWidth().then(action)
        .heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (number == null) KindIcon(kind) else Box(
            modifier = Modifier.size(38.dp).clip(CircleShape).background(DockColors.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString(), color = DockColors.Mint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
            color = if (enabled) DockColors.Text else DockColors.Muted)
        val icon = if (!choice) Icons.AutoMirrored.Rounded.KeyboardArrowRight
            else if (number == null) Icons.Rounded.Add else Icons.Rounded.Close
        Icon(icon, null, Modifier.size(18.dp), tint = DockColors.Muted)
    }
}
