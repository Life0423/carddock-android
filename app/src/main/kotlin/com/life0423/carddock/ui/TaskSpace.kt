package com.life0423.carddock.ui

import android.content.SharedPreferences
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.core.model.CardRecord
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

private const val WORKFLOWS = "card-workflows-v1"
private fun SharedPreferences.workflows() = Json.decodeFromString<List<CardWorkflow>>(getString("items", "[]") ?: "[]")

/** 确认移除前说明哪些流程需要补卡，不自动缩短用户设定的步骤。 */
@Composable
internal fun workflowRemovalWarning(card: CardRecord): String {
    if (card.rule == null) return ""
    val prefs = rememberSpacePreferences(WORKFLOWS)
    val affected = remember(prefs, card.id) { prefs.workflows().filter { card.id in it.steps } }
    if (affected.isEmpty()) return ""
    val names = if (affected.size == 1) "流程「${affected.first().name}」" else "${affected.size} 个流程"
    return "${names}需要补齐步骤后才能继续运行。"
}

@Composable
internal fun TaskSpace(
    state: PrototypeState,
    actions: PrototypeActions,
    compare: Boolean,
    back: () -> Unit,
    openCard: (String) -> Unit,
    openGroup: (String) -> Unit,
    selector: (@Composable () -> Unit)? = null,
    onCreateTask: () -> Unit,
    onCreateCompare: () -> Unit = {},
    onCreateAppGroup: () -> Unit = {},
    onBrowseTemplates: () -> Unit = {},
    onChooseCards: () -> Unit = {},
    initialSteps: List<String> = emptyList(),
    onStepsLoaded: () -> Unit = {},
    priceBook: PriceBook? = null,
) {
    val prefs = rememberSpacePreferences(WORKFLOWS)
    var flows by remember(prefs) { mutableStateOf(prefs.workflows().map { flow ->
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
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var steps by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var active by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var removing by remember { mutableStateOf<CardWorkflow?>(null) }
    val scope = rememberCoroutineScope()
    val byId = state.cards.associateBy { it.id }
    val eligible = state.cards.filter { it.rule != null }
    // 叠放只预填执行顺序。保存和开始执行仍是两个独立的用户动作。
    LaunchedEffect(initialSteps, compare) {
        if (!compare && initialSteps.isNotEmpty()) {
            editingId = null
            name = ""
            steps = initialSteps
            creating = true
            onStepsLoaded()
        }
    }
    fun startFlow(first: String? = null, edit: CardWorkflow? = null) {
        editingId = edit?.id
        name = edit?.name.orEmpty()
        steps = edit?.steps ?: listOfNotNull(first)
        creating = true
    }
    val album = LocalAlbum.current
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
                    album?.used(id)
                    if (i + 1 == flow.steps.size) record(flow.copy(next = null, message = "全部 ${flow.steps.size} 张卡已核验"))
                }
            } finally { active = null }
        }
    }
    if (creating && !compare) {
        val original = flows.find { it.id == editingId }
        val missing = steps.indexOfFirst { byId[it]?.rule == null }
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
                Text(if (original == null) "新建流程" else "编辑流程", Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                Button(
                    onClick = {
                        // 保留分类所用的 ID。更名不打断暂停点，只有执行顺序变化才重置进度。
                        if (original == null) persist(flows + CardWorkflow(UUID.randomUUID().toString(), name.trim(), steps))
                        else if (steps == original.steps) record(original.copy(name = name.trim()))
                        else record(CardWorkflow(original.id, name.trim(), steps))
                        creating = false
                    },
                    enabled = steps.size >= 2 && missing < 0 && name.isNotBlank(),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 36.dp),
                ) { Text("保存流程", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                    Box(Modifier.padding(14.dp)) {
                        SettingsField("流程名称", name, { name = it.take(40) }, "workflow_name", KeyboardType.Text, true,
                            hint = "例如，午间安排")
                    }
                }
                Text(when {
                    missing >= 0 && eligible.none { it.id !in steps } -> "暂无其他任务卡，可移除空缺或先去创建任务卡"
                    missing >= 0 -> "选一张卡补到第 ${missing + 1} 步，或点 × 移除空缺"
                    original != null && steps != original.steps -> "步骤已变更，下次从第一步开始"
                    else -> "按执行顺序选卡，至少两张"
                }, Modifier.padding(start = 4.dp, top = 4.dp), color = DockColors.Muted,
                    style = MaterialTheme.typography.labelMedium)
                DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                    Column {
                        // 顶部按执行顺序排列已选卡，其余卡保留原顺序。
                        val ordered = steps + eligible.map { it.id }.filterNot { it in steps }
                        ordered.forEachIndexed { idx, id ->
                            if (idx > 0) HorizontalDivider(Modifier.padding(start = 62.dp, end = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            key(id) {
                                val index = steps.indexOf(id)
                                WorkflowStepRow(byId[id]?.takeIf { it.rule != null }, (index + 1).takeIf { index >= 0 }, choice = true) {
                                    steps = when {
                                        index >= 0 -> steps - id
                                        missing >= 0 -> steps.toMutableList().apply { set(missing, id) }
                                        else -> steps + id
                                    }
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
            inlineHeader = if (selector != null) {
                { manageButton -> SpaceCompactTopBar(selector, trailing = manageButton) }
            } else null,
        ) { visible ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (compare) {
                    val visibleGroups = state.groups.filter { visible == null || it.id in visible }
                    val canChooseCards = state.cards.size >= 2
                    if (state.groups.isEmpty()) {
                        SpaceIntroduction(
                            "把常用的放在一起",
                            if (canChooseCards) "在首页长按一张卡，拖到另一张卡上也能建组。"
                            else "选几个常用应用，左右滑动就能切换。",
                            PaperArt.Deck, "选择应用建组", onCreateAppGroup,
                        ) {
                            if (canChooseCards) OutlinedButton(onChooseCards, Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                shape = RoundedCornerShape(14.dp)) { Text("选择卡片对比") }
                            FilledTonalButton(onCreateCompare, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = DockColors.AccentSoft, contentColor = DockColors.Accent)) {
                                PaperPicture(PaperArt.Messenger, Modifier.size(30.dp))
                                Text("助手对比", Modifier.padding(start = 8.dp))
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PaperActionTile("新建卡组", PaperArt.Deck, Modifier.weight(1f).fillMaxHeight(), onClick = onCreateAppGroup)
                            PaperActionTile("助手对比", PaperArt.Messenger, Modifier.weight(1f).fillMaxHeight(), onClick = onCreateCompare)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("我的卡组", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = DockColors.Text)
                            TextButton(onChooseCards) { Text("选择卡片对比", color = DockColors.Accent) }
                        }
                    }
                    if (visibleGroups.isEmpty() && state.groups.isNotEmpty()) {
                        Text("此分类下还没有卡组", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                    }
                    if (visibleGroups.isNotEmpty()) {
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
                                        GroupPortrait(group, byId, Modifier.size(48.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(group.name, style = MaterialTheme.typography.titleMedium, color = DockColors.Text,
                                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text(groupSubtitle(group, byId, priceBook), style = MaterialTheme.typography.bodySmall,
                                                color = DockColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                                    }
                                }
                            }
                        }
                    }
                } else if (flows.isEmpty() && eligible.size < 2) {
                    SpaceIntroduction(
                        "创建第一个流程",
                        if (eligible.isEmpty()) "先查快递，再看外卖进度。添加两张任务卡，就能按顺序运行。"
                        else "已有「${eligible.first().title}」。再加一张任务卡，就能按顺序运行。",
                        PaperArt.Map, "从模板开始", onBrowseTemplates,
                    ) {
                        OutlinedButton(onCreateTask, Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(14.dp)) { Text("创建任务卡") }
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
                                    WorkflowStepRow(card, null) { startFlow(card.id) }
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
                                            DropdownMenuItem(text = { Text("编辑流程") }, onClick = { menu = false; startFlow(edit = flow) })
                                                DropdownMenuItem(text = { Text("移除流程", color = DockColors.Error) }, onClick = { menu = false; removing = flow })
                                            }
                                        }
                                    }
                                    val needsRepair = flow.steps.any { byId[it]?.rule == null }
                                    flow.steps.forEachIndexed { index, id ->
                                        val card = byId[id]?.takeIf { it.rule != null }
                                        WorkflowStepRow(card, index + 1,
                                            enabled = card != null && active == null) { openCard(id) }
                                    }
                                    val pending = flow.next
                                    val status = if (needsRepair) "流程缺少任务卡，补齐后可重新执行"
                                    else if (pending != null && (flow.message.isBlank() || active == flow.id)) {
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
                                    } else if (needsRepair && eligible.size >= 2) {
                                        Button(
                                            onClick = { startFlow(edit = flow) }, enabled = active == null,
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                            shape = RoundedCornerShape(12.dp),
                                        ) { Text("补齐步骤", fontWeight = FontWeight.SemiBold) }
                                    } else {
                                        Button(
                                            onClick = { runFlow(flow) },
                                            enabled = active == null && !needsRepair,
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
private fun WorkflowStepRow(card: CardRecord?, number: Int?, choice: Boolean = false,
    enabled: Boolean = true, onClick: () -> Unit) {
    val action = if (choice) {
        Modifier.toggleable(value = number != null, enabled = enabled, role = Role.Checkbox) { onClick() }
            .semantics { if (number != null) stateDescription = "已选，第 ${number} 步" }
    } else Modifier.clickable(enabled = enabled, onClick = onClick)
    Row(Modifier.fillMaxWidth().then(action)
        .heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            if (card != null) CardPortrait(card, rememberAppCover(card), Modifier.size(42.dp))
            if (number != null) Box(
                Modifier.align(if (card == null) Alignment.Center else Alignment.BottomEnd)
                    .clip(CircleShape).background(DockColors.Surface).padding(1.dp)
                    .clip(CircleShape).background(DockColors.Accent).sizeIn(minWidth = 18.dp, minHeight = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(number.toString(), color = DockColors.OnAccent, fontSize = 11.sp, lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(card?.title ?: "此卡已移除", style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium, color = if (enabled) DockColors.Text else DockColors.Muted)
            if (card?.rule?.sourceId?.startsWith("demo.") == true)
                Text("演示数据", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        }
        val icon = if (!choice) Icons.AutoMirrored.Rounded.KeyboardArrowRight
            else if (number == null) Icons.Rounded.Add else Icons.Rounded.Close
        if (enabled) Icon(icon, null, Modifier.size(18.dp), tint = DockColors.Muted)
    }
}
