package com.life0423.carddock.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.CompareMember
import com.life0423.carddock.ai.ComparePlan
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.ai.understandComparison
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.CompareGroupField
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** 从零建立成员卡。组保存前，所有成员都只存在于本会话的草稿中。 */
@Composable
internal fun CompareCreationChat(
    id: String, actions: PrototypeActions, onBack: () -> Unit, onSaved: (String) -> Unit,
    onChooseExisting: (() -> Unit)? = null, onModelSettings: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val store = remember { CompareDrafts(context) }
    var currentId by rememberSaveable(id) { mutableStateOf(id) }
    var history by rememberSaveable { mutableStateOf(false) }
    key(currentId) {
        var draft by remember { mutableStateOf(store.load(currentId)) }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        var input by rememberSaveable { mutableStateOf("") }
        var addMember by rememberSaveable { mutableStateOf(false) }
        var discard by remember { mutableStateOf<CompareDraft?>(null) }
        var cropEntry by rememberSaveable { mutableStateOf<String?>(null) }
        var cropUri by rememberSaveable { mutableStateOf<String?>(null) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            cropUri = uri?.toString()
            if (uri == null) cropEntry = null
        }
        val scope = rememberCoroutineScope()
        val focus = LocalFocusManager.current
        fun set(next: CompareDraft) { store.save(next); draft = next; error = null }
        fun send(text: String, retry: Boolean = false) {
            focus.clearFocus()
            input = ""
            val sent = draft.copy(prompts = if (retry) draft.prompts else draft.prompts + text, pending = true)
            set(sent)
            busy = true
            scope.launch {
                try {
                    val request = sent.prompts.drop(sent.plannedThrough).joinToString("\n")
                    set(sent.copy(plan = understandComparison(context, request, sent.plan), plannedThrough = sent.prompts.size, pending = false))
                }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.localizedMessage ?: "没有收到完整方案，请重试。" }
                finally { busy = false }
            }
        }
        val active = draft.cursor
        val plan = draft.plan
        val acquiring = draft.entries.any { it.trialId != null }
        val goBack = { if (history) history = false else onBack() }
        BackHandler(onBack = goBack)

        val crop = cropUri
        if (crop != null) TaskCoverCrop(Uri.parse(crop), onCancel = { cropUri = null; cropEntry = null }) { result ->
            val index = draft.entries.indexOfFirst { it.id == cropEntry }
            if (index >= 0) {
                val old = draft.entries[index]
                set(draft.replace(index, old.copy(cover = result)))
                store.release(old.cover)
            } else store.release(result)
            cropUri = null; cropEntry = null
        }

        Column(Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                    Surface(
                        onClick = goBack,
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        color = DockColors.Surface,
                        border = BorderStroke(0.6.dp, DockColors.Outline),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(18.dp), tint = DockColors.Text)
                        }
                    }
                    Text(
                        text = if (history) "对比记录" else "从零建卡对比",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = DockColors.Text,
                    )
                    if (!history) {
                        TextButton(enabled = !busy && !acquiring, onClick = { history = true }) {
                            Text("记录", color = DockColors.Accent, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            if (history) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val records = store.history()
                    if (records.isEmpty()) Text("发送第一个比较目标后，可以在这里继续。", color = DockColors.Muted)
                    records.forEach { record ->
                        Surface(shape = RoundedCornerShape(16.dp), color = DockColors.Surface) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(modifier = Modifier.weight(1f), onClick = {
                                    currentId = record.id; draft = record; history = false
                                }) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(record.name.ifBlank { record.plan?.goal ?: record.prompts.firstOrNull().orEmpty() })
                                        Text(if (record.groupId != null) "已保存" else if (record.entries.isEmpty()) "等待确认方案"
                                            else "已确认 ${record.entries.count { it.confirmed }} / ${record.entries.size} 张",
                                            color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                if (record.groupId == null && record.entries.none { it.trialId != null })
                                    TextButton(onClick = { discard = record }) { Text("删除") }
                            }
                        }
                    }
                }
            } else {
                val scroll = rememberScrollState()
                LaunchedEffect(active, draft.entries.size, draft.groupId) { scroll.scrollTo(0) }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when {
                        draft.groupId != null -> {
                            Text(draft.name, style = MaterialTheme.typography.headlineSmall)
                            Text("对比组已保存")
                            Button(onClick = { onSaved(requireNotNull(draft.groupId)) }) { Text("打开对比组") }
                        }
                        draft.entries.isEmpty() -> {
                            if (draft.prompts.isEmpty()) {
                                Spacer(Modifier.height(24.dp))
                                DockCardFrame(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 26.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(DockColors.AccentSoft),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(DockIcons.AutoAwesomeMosaic, null, Modifier.size(24.dp), tint = DockColors.Accent)
                                        }
                                        Text("想对比什么？", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                        Surface(
                                            onClick = { input = "对比两家店的午餐价格" },
                                            shape = RoundedCornerShape(999.dp),
                                            color = DockColors.AccentSoft,
                                        ) {
                                            Text(
                                                text = "对比两家店的午餐价格",
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = DockColors.Accent,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(draft.prompts.joinToString("\n"), color = DockColors.Muted)
                                if (!draft.pending && plan != null) {
                                    Text("我理解的目标", color = DockColors.Muted, style = MaterialTheme.typography.labelLarge)
                                    Text(plan.goal, style = MaterialTheme.typography.titleLarge)
                                    Text("要解决的问题\n${plan.problem}")
                                    Text("执行流程\n${plan.steps.joinToString(" -> ")}")
                                    Text("比较口径\n${plan.criterion}")
                                    if (plan.members.isNotEmpty()) Text(plan.members.joinToString("\n") { "• ${it.title}" })
                                    if (plan.fields.isNotEmpty()) Text("共同字段 · " + plan.fields.joinToString("、") { it.name }, color = DockColors.Muted)
                                    if (plan.question != null) Text(plan.question, color = DockColors.Mint)
                                    else Button(onClick = { focus.clearFocus(); set(draft.start()) }, Modifier.fillMaxWidth()) {
                                        Text("确认方案，开始第 1 张")
                                    }
                                } else if (!busy) {
                                    var modelMissing by remember(error) { mutableStateOf(false) }
                                    LaunchedEffect(error) {
                                        val readError = updateModelSettings { modelMissing = ModelSettings(context).load() == null }
                                        if (readError != null) modelMissing = true
                                    }
                                    TextButton(onClick = { send(draft.prompts.last(), true) }) { Text("重新获取方案") }
                                    if (onModelSettings != null && modelMissing) {
                                        TextButton(onClick = onModelSettings) { Text("前往配置模型", color = DockColors.Accent) }
                                    }
                                }
                            }
                        }
                        active != null && plan != null -> {
                            val entry = draft.entries[active]
                            Text("第 ${active + 1} / ${draft.entries.size} 张", color = DockColors.Muted)
                            Text(entry.member.title, style = MaterialTheme.typography.headlineSmall)
                            Text(plan.criterion)
                            val reference = draft.entries.take(active).lastOrNull { it.confirmed }
                            if (reference != null) {
                                val terms = plan.fields.filter { it.condition }.mapNotNull { f ->
                                    reference.readings.find { it.field == f.name }?.let { "${f.name} · ${it.value}" }
                                }
                                if (terms.isNotEmpty()) Text("上一张已核对\n" + terms.joinToString("　"), color = DockColors.Muted)
                            }
                            key(entry.id) {
                                CompareMemberEvidence(plan, entry.member, entry.readings, { batch ->
                                    try { set(draft.accept(active, batch)) } catch (e: IllegalArgumentException) { error = e.message }
                                }, entry.trialId, { runId -> set(draft.replace(active, draft.entries[active].copy(trialId = runId))) })
                            }
                            if (entry.readings.isNotEmpty()) {
                                val source = entry.readings.first()
                                Text("实际来源　${source.appName} · ${source.objectLabel}", style = MaterialTheme.typography.titleSmall)
                                if (!entry.member.subject.trim().equals(source.objectLabel.trim(), ignoreCase = true)) {
                                    TextButton(enabled = !acquiring, onClick = {
                                        val member = CompareMember("${source.appName} · ${source.objectLabel}", source.appName, source.objectLabel)
                                        set(draft.replace(active, entry.copy(member = member, confirmed = false)).copy(
                                            plan = plan.copy(members = plan.members.mapIndexed { index, old -> if (index == active) member else old })))
                                    }) { Text("改为实际对象") }
                                }
                                plan.fields.forEach { field ->
                                    val read = entry.readings.find { it.field == field.name }
                                    Text("${field.name}　${read?.value ?: "待核对"}")
                                }
                                val fields = plan.fields.map { CompareGroupField(it.name, it.condition) }
                                val warnings = compareWarnings(fields, draft.entries.filterIndexed { index, other ->
                                    index == active || other.confirmed
                                }.map { it.card() })
                                if (warnings.isNotEmpty()) Text(warnings.joinToString("；") + "。保留后仅并排展示。", color = DockColors.Muted)
                                val next = draft.entries.indices.firstOrNull { it != active && !draft.entries[it].confirmed }
                                Button(enabled = !acquiring, onClick = { set(draft.confirm(active)) }, modifier = Modifier.fillMaxWidth()) {
                                    val verb = if (warnings.isEmpty()) "确认" else "保留差异"
                                    Text(if (next == null) "$verb，查看对比" else "$verb，继续第 ${next + 1} 张")
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(enabled = !acquiring, onClick = {
                                        cropEntry = entry.id
                                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }) { Text(if (entry.cover == null) "截图选封面" else "更换封面") }
                                    TextButton(enabled = !acquiring, onClick = {
                                        set(draft.replace(active, entry.copy(readings = emptyList(), confirmed = false, cover = null)))
                                        store.release(entry.cover)
                                    }) { Text("重新取这张") }
                                }
                            }
                            draft.entries.forEachIndexed { index, other ->
                                if (index != active) {
                                    if (other.confirmed) TextButton(enabled = !acquiring, onClick = { set(draft.copy(cursor = index)) }) {
                                        Text("已确认 · ${other.member.title}　查看")
                                    } else Text("待确认 · ${other.member.title}", color = DockColors.Muted)
                                }
                            }
                        }
                        plan != null -> {
                            val fields = plan.fields.map { CompareGroupField(it.name, it.condition) }
                            Text("对比预览", style = MaterialTheme.typography.headlineSmall)
                            Text(plan.criterion, color = DockColors.Muted)
                            CompareEvidenceTable(fields, draft.entries.map { it.card() })
                            draft.entries.forEachIndexed { index, entry ->
                                TextButton(enabled = !busy, onClick = { set(draft.copy(cursor = index)) }) { Text("重看第 ${index + 1} 张 · ${entry.member.title}") }
                            }
                            if (!addMember) OutlinedButton(enabled = !busy, onClick = { addMember = true }) { Text("再加一张") }
                            else {
                                var app by rememberSaveable { mutableStateOf("") }
                                var subject by rememberSaveable { mutableStateOf(draft.entries.last().member.subject) }
                                Text("增加一个比较对象", style = MaterialTheme.typography.titleMedium)
                                OutlinedTextField(app, { app = it }, Modifier.fillMaxWidth(), label = { Text("来源应用") }, singleLine = true)
                                OutlinedTextField(subject, { subject = it }, Modifier.fillMaxWidth(), label = { Text("对象名称") }, singleLine = true)
                                Row {
                                    TextButton(enabled = app.isNotBlank() && subject.isNotBlank(), onClick = {
                                        val member = CompareMember("${app.trim()} · ${subject.trim()}", app.trim(), subject.trim())
                                        set(draft.copy(plan = plan.copy(members = plan.members + member), entries = draft.entries + CompareEntry(member),
                                            cursor = draft.entries.size))
                                        focus.clearFocus(); addMember = false
                                    }) { Text("开始取证") }
                                    TextButton(onClick = { focus.clearFocus(); addMember = false }) { Text("取消") }
                                }
                            }
                            OutlinedTextField(draft.name, { set(draft.copy(name = it.take(30))) }, Modifier.fillMaxWidth(),
                                label = { Text("对比组名称") }, singleLine = true)
                            Button(enabled = !busy && !addMember && draft.name.isNotBlank(), onClick = {
                                focus.clearFocus()
                                busy = true
                                scope.launch {
                                    try {
                                        val cards = draft.entries.map { it.card() }
                                        val groupId = actions.saveCompareGroup(draft.id, draft.name.trim(), plan.criterion,
                                            fields, cards.map { it.id }, cards)
                                        if (groupId == null) error = "没有保存成功，成员仍保留在草稿中。"
                                        else { set(draft.copy(groupId = groupId)); onSaved(groupId) }
                                    } finally { busy = false }
                                }
                            }, modifier = Modifier.fillMaxWidth().testTag("save_compare_session")) { Text("保存对比组") }
                        }
                    }
                    error?.let { Text(it, color = DockColors.Error) }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (draft.entries.isEmpty()) Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    val canSend = !busy && input.isNotBlank()
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = DockColors.Surface,
                        border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicTextField(
                                value = input,
                                onValueChange = { input = it },
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { contentDescription = if (draft.prompts.isEmpty()) "描述你的需求" else "补充信息或修改比较标准" }
                                    .padding(vertical = 8.dp),
                                maxLines = 3,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = DockColors.Text),
                                cursorBrush = SolidColor(DockColors.Accent),
                                decorationBox = { inner ->
                                    Box {
                                        if (input.isEmpty()) {
                                            Text(
                                                text = if (draft.prompts.isEmpty()) "描述你的需求" else "补充信息或修改比较标准",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = DockColors.Muted,
                                            )
                                        }
                                        inner()
                                    }
                                },
                            )
                            Surface(
                                onClick = { if (canSend) send(input.trim()) },
                                enabled = canSend,
                                modifier = Modifier.size(34.dp),
                                shape = CircleShape,
                                color = if (canSend) DockColors.Text else DockColors.SurfaceSubtle,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowUp,
                                        "发送",
                                        Modifier.size(18.dp),
                                        tint = if (canSend) DockColors.Background else DockColors.Muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        discard?.let { record ->
            AlertDialog(onDismissRequest = { discard = null }, title = { Text("删除这个对比草稿？") },
                text = { Text("尚未保存的成员读数和裁剪封面会一并删除。") },
                confirmButton = { TextButton(onClick = {
                    store.discard(record); discard = null
                    if (draft.id == record.id) draft = CompareDraft(currentId)
                }) { Text("删除草稿") } },
                dismissButton = { TextButton(onClick = { discard = null }) { Text("取消") } })
        }
    }
}

/** 已保存的会话组和创建预览使用同一份字段、来源和差异判断。 */
@Composable
internal fun SavedCompareTable(group: CompareGroup, members: List<CardRecord>) {
    if (group.fields.isNotEmpty()) {
        Text(group.criterion, color = DockColors.Muted)
        CompareEvidenceTable(group.fields, members)
    }
}

@Composable
internal fun CompareEvidenceTable(fields: List<CompareGroupField>, cards: List<CardRecord>) {
    val context = LocalContext.current
    var detail by remember { mutableStateOf<CompareReading?>(null) }
    Surface(shape = RoundedCornerShape(14.dp), color = DockColors.Surface) {
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp)) {
            Row {
                Text("项目", Modifier.width(85.dp), style = MaterialTheme.typography.labelLarge)
                cards.forEach { Text(it.title, Modifier.width(150.dp).padding(end = 8.dp), style = MaterialTheme.typography.titleSmall) }
            }
            fields.forEach { f ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Row {
                    Text(f.name, Modifier.width(85.dp))
                    cards.forEach { card ->
                        val reading = card.comparisonReadings.find { it.field == f.name }
                        Text(reading?.value ?: "未核对", Modifier.width(150.dp)
                            .clickable(enabled = reading != null) { detail = reading }.padding(end = 8.dp))
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row {
                Text("来源", Modifier.width(85.dp))
                cards.forEach { card ->
                    val reading = card.comparisonReadings.firstOrNull()
                    Column(Modifier.width(150.dp).padding(end = 8.dp)) {
                        Text(reading?.let { "${it.appName} · ${it.objectLabel}" }.orEmpty(), style = MaterialTheme.typography.bodySmall)
                        card.snapshot?.fetchedAt?.let { Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)),
                            style = MaterialTheme.typography.labelSmall, color = DockColors.Muted) }
                        val open = remember(reading?.packageName) { reading?.packageName?.let(context.packageManager::getLaunchIntentForPackage) }
                        if (open != null) TextButton(onClick = { context.startActivity(open) }) { Text("打开来源") }
                    }
                }
            }
        }
    }
    compareNotes(fields, cards).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    detail?.let { reading ->
        val open = remember(reading.packageName) { context.packageManager.getLaunchIntentForPackage(reading.packageName) }
        AlertDialog(onDismissRequest = { detail = null }, title = { Text(reading.field) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(reading.value, style = MaterialTheme.typography.titleLarge)
                Text("${reading.appName} · ${reading.objectLabel}")
                Text(DateFormat.getDateTimeInstance().format(Date(reading.observedAt)), color = DockColors.Muted)
            }
        }, confirmButton = { TextButton(onClick = { detail = null }) { Text("完成") } },
            dismissButton = { if (open != null) TextButton(onClick = { context.startActivity(open) }) { Text("打开来源应用") } })
    }
}
