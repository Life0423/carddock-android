package com.life0423.carddock.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.ai.TaskEvidenceKind
import com.life0423.carddock.core.model.GuidedComparison
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.routes.TaskPageEvidence
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.ui.theme.dockPressable
import kotlinx.serialization.json.Json
import java.text.DateFormat
import java.util.Date

/** 只在准备发给模型时检查配置。未配置时保留原文，允许用户直接打开设置。 */
internal class CreationModel(val configured: Boolean?, private val setup: () -> Unit) {
    val sendLabel get() = if (configured == true) "发送给模型" else "配置模型"
    fun readyToSend(): Boolean {
        if (configured == false) setup()
        return configured == true
    }
    fun submit(send: () -> Unit) {
        if (readyToSend()) send()
    }
}

@Composable
internal fun creationModel(onSettings: () -> Unit, explanation: String): CreationModel {
    val context = LocalContext.current
    var configured by remember { mutableStateOf<Boolean?>(null) }
    var modelError by remember { mutableStateOf<String?>(null) }
    var showSetup by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        modelError = updateModelSettings { configured = ModelSettings(context).load() != null }
        if (modelError != null) configured = false
    }
    if (showSetup) DockDialog(
        onDismissRequest = { showSetup = false },
        title = "配置模型",
        message = modelError ?: explanation,
        confirmText = "前往设置",
        onConfirm = { showSetup = false; onSettings() },
    )
    return CreationModel(configured) { showSetup = true }
}

/** 建卡和对比共用的固定顶栏，历史页可省略右侧操作。 */
@Composable
internal fun CreationHeader(
    title: String, back: () -> Unit, action: String = "历史", onAction: (() -> Unit)? = null, enabled: Boolean = true,
) {
    if (compactChatInput()) return
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = DockColors.Text) }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = DockColors.Text)
        if (onAction != null) {
            val press = remember { MutableInteractionSource() }
            TextButton(onClick = onAction, enabled = enabled, interactionSource = press,
                modifier = Modifier.dockPressable(press), shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = DockColors.Accent)) { Text(action) }
        }
    }
}

/** 示例只印在引导卡上，不接入输入框、草稿或发送回调。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreationIntro(art: PaperArt, question: String, guide: String, example: String) {
    DockCardFrame(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column {
            Column(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(DockColors.Surface, DockColors.AccentSoft)))
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!WindowInsets.isImeVisible) {
                    PaperPicture(art, Modifier.size(if (LocalDensity.current.fontScale > 1.25f) 76.dp else 104.dp))
                }
                Text(question, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
                    color = DockColors.Text, textAlign = TextAlign.Center)
                Text(guide, style = MaterialTheme.typography.bodyLarge, color = DockColors.Muted, textAlign = TextAlign.Center)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("示例", Modifier.alignByBaseline(), style = MaterialTheme.typography.labelLarge, color = DockColors.Accent)
                Text(example, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** 提问靠右，助手的长回复和结构化方案可用整行纸面。 */
@Composable
internal fun CreationMessage(mine: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(start = if (mine) 28.dp else 0.dp),
        contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(
            shape = if (mine) RoundedCornerShape(18.dp, 14.dp, 18.dp, 18.dp) else RoundedCornerShape(14.dp, 18.dp, 18.dp, 18.dp),
            color = if (mine) DockColors.AccentSoft else DockColors.Surface,
            contentColor = DockColors.Text,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content()
            }
        }
    }
}

/** 两种历史列表沿用各自的空态提示。 */
@Composable
internal fun EmptyCreationHistory(text: String) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaperPicture(PaperArt.Messenger, Modifier.size(84.dp))
        Text(text, color = DockColors.Muted, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun TaskCreationHistory(chats: AssistantConversations, open: (String) -> Unit, create: () -> Unit, back: () -> Unit) {
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().spaceBackdrop().safeDrawingPadding()) {
        CreationHeader("建卡会话", back, "新建", create)
        val drafts = remember(chats) { chats.creationDrafts() }
        val recent = (chats.creations.keys + drafts.keys).map { chats.creations[it] ?: TaskCreationThread(it) }
            .sortedByDescending { maxOf(it.messages.lastOrNull()?.time ?: 0, chats.drafts.getLong("task-edited:${it.id}", 0)) }
        val phases = if (recent.any { it.trialId != null }) AssistantTrial.phases() else emptyMap()
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (recent.isEmpty()) item { EmptyCreationHistory("发送第一个任务后，可以在这里接着聊。") }
            items(recent, key = { it.id }) { thread ->
                val press = remember { MutableInteractionSource() }
                val draft = drafts[thread.id].takeIf { thread.cardId == null }
                // 试查状态属于已提交的目标。输入框里尚未发送的修改单独提示，保留原文供继续编辑。
                val unsentEdit = draft != null && (thread.trialId != null || thread.pendingRequest != null ||
                    chats.creationBusy[thread.id] == true || chats.creationErrors[thread.id] != null)
                DockCardFrame(Modifier.fillMaxWidth().dockPressable(press)) {
                    Column(Modifier.fillMaxWidth().clickable(press, LocalIndication.current, role = Role.Button) {
                        open(thread.id)
                    }.padding(16.dp)) {
                        val title = if (unsentEdit) thread.pendingRequest ?: thread.title else draft?.trim() ?: thread.title
                        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        val status = when {
                            chats.cardRemoved(thread) -> "原卡已移除"
                            thread.cardId != null -> "已建卡"
                            chats.creationBusy[thread.id] == true -> "正在处理"
                            chats.creationErrors[thread.id] != null -> "本次未完成 · 可重试"
                            thread.trialId != null -> phases[thread.trialId] ?: "未找到试查记录 · 可重试"
                            thread.pendingRequest != null -> "需求已保留 · 待重新发送"
                            draft != null -> "草稿"
                            thread.evidence != null -> "已带回页面结果"
                            else -> "继续对话"
                        }
                        Text(if (unsentEdit) "$status · 有未发送草稿" else status,
                            color = if (draft == null) DockColors.Muted else DockColors.Accent,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskCreationChat(id: String, chats: AssistantConversations, actions: PrototypeActions, onBack: () -> Unit,
    onHistory: () -> Unit, onSettings: () -> Unit, onCard: (String) -> Unit, onFork: (String) -> Unit,
    onBrowseTemplates: () -> Unit = {}, onFieldThread: (String) -> Unit = {}) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val thread = chats.creations[id] ?: TaskCreationThread(id)
    val busy = chats.creationBusy[id] == true
    val error = chats.creationErrors[id]
    val plan = thread.plan?.takeIf { thread.currentPlan }
    val evidence = thread.evidence
    val trial = thread.trialId?.let { AssistantTrial.status(it) }
    val sourceBusy = trial?.running == true
    val saved = thread.cardId
    var cropUri by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> cropUri = uri?.toString() }
    val selected = cropUri
    if (saved != null && !chats.cardRemoved(thread) && selected != null) {
        TaskCoverCrop(android.net.Uri.parse(selected), onCancel = { cropUri = null }) { image ->
            cropUri = null
            chats.runCreation(id) {
                if (actions.saveCover(saved, image)) {
                    chats.store(thread.copy(coverStepDone = true).reply("已将选中的区域设为卡片封面。"))
                } else {
                    android.net.Uri.parse(image).path?.let { java.io.File(it).delete() }
                    chats.creationErrors[id] = "封面未能保存。请确认卡片仍在，再选择截图重试。"
                }
            }
        }
        return
    }
    val list = rememberLazyListState()
    val draftKey = "task:$id"
    var input by rememberSaveable(id) { mutableStateOf(chats.drafts.getString(draftKey, "").orEmpty()) }
    val model = creationModel(onSettings, "这段话已留在草稿中。让助手理解文字需要先配置模型。选用模板和亲自选取页面都可以直接开始。")
    val source = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val payload = result.data?.getStringExtra(PageRouteActivity.TASK_EVIDENCE)
            val received = payload?.let { runCatching { Json.decodeFromString<TaskPageEvidence>(it) }.getOrNull() }
            if (received == null) chats.creationErrors[id] = "没有收到完整的页面结果，请再试一次。"
            else if (plan == null) {
                chats.creationErrors.remove(id)
                // 原卡移除后，重选成功才另建会话，避免把新读数追加到仍关联旧卡的记录。
                val fieldThreadId = if (saved == null) id else java.util.UUID.randomUUID().toString()
                onFieldThread(chats.recordField(fieldThreadId, received))
            } else {
                chats.creationErrors.remove(id)
                val field = if (plan.evidenceKind == TaskEvidenceKind.LATEST_CHAPTER) "最新章节"
                    else plan.fieldName ?: received.fieldId.substringAfterLast('/').ifBlank { "所选内容" }
                chats.store(thread.reply("${received.appName} · ${received.objectLabel}\n$field · ${received.value.removePrefix(field).trimStart(' ', '：', ':')}")
                    .copy(evidence = received, trialId = null, plan = plan.withHandoff(received)))
            }
        }
    }
    fun pickField() {
        focus.clearFocus()
        val intent = Intent(context, PageRouteActivity::class.java).putExtra(PageRouteActivity.TASK_HANDOFF, true)
            .putExtra(PageRouteActivity.TASK_CHAPTER, plan?.evidenceKind == TaskEvidenceKind.LATEST_CHAPTER)
        plan?.subject?.let { intent.putExtra(PageRouteActivity.TASK_SUBJECT, it) }
        evidence?.let { intent.putExtra(Intent.EXTRA_PACKAGE_NAME, it.packageName).putExtra(Intent.EXTRA_TITLE, it.appName) }
        source.launch(intent)
    }
    LaunchedEffect(trial?.cardId) {
        val linked = trial?.cardId
        if (linked != null && saved == null) chats.store(thread.copy(cardId = linked))
    }
    LaunchedEffect(thread.messages.size, trial?.phase, error, busy) {
        if (thread.messages.isNotEmpty()) list.animateScrollToItem(
            if (saved == null && plan != null && evidence == null && thread.trialId == null && error == null) thread.messages.lastIndex else thread.messages.size)
    }
    Column(Modifier.fillMaxSize().spaceBackdrop().safeDrawingPadding().imePadding()) {
        CreationHeader("创建任务卡", onBack, onAction = onHistory)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (thread.messages.isEmpty()) item {
                CreationIntro(
                    art = PaperArt.Checklist,
                    question = "你想让任务卡帮你查什么？",
                    guide = if (model.configured == true) "告诉我在哪个应用、关注什么变化。你确认后再去查看。"
                        else "可以先选模板，也可以到应用里点选你想跟踪的内容。",
                    example = "番茄小说里的《星海》更新了吗？",
                )
            }
            if (thread.messages.isEmpty()) item {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PaperActionTile("选用模板", PaperArt.Files, Modifier.weight(1f).fillMaxHeight(), "从现成任务开始", onBrowseTemplates)
                    PaperActionTile("选取页面", PaperArt.Map, Modifier.weight(1f).fillMaxHeight(), "跟踪一项变化", ::pickField)
                }
            }
            items(thread.messages) { message ->
                CreationMessage(message.mine) {
                    Text(message.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (chats.cardRemoved(thread)) {
                        Text("原卡已移除", style = MaterialTheme.typography.titleMedium)
                        if (thread.localField) {
                            TextButton(onClick = ::pickField) { Text("重新选取字段建卡") }
                        } else {
                            TextButton(onClick = { onFork(thread.title + "\n" + thread.plan?.criterion.orEmpty()) }) { Text("基于此任务新建") }
                        }
                    } else if (saved != null) {
                        Text("任务卡已保存", style = MaterialTheme.typography.titleMedium)
                        if (!thread.coverStepDone) {
                            Text("最后，给卡片选个封面", style = MaterialTheme.typography.titleMedium)
                            Text("在来源页用手机截屏，回来选中截图，框出想在卡片上显示的区域。卡坞只保存裁好的封面，不会发给模型。", color = DockColors.Muted)
                            val pkg = evidence?.packageName ?: trial?.sourcePackage
                            val launch = remember(pkg) { pkg?.let(context.packageManager::getLaunchIntentForPackage) }
                            if (launch != null) TextButton(onClick = { context.startActivity(launch) }) { Text("打开来源应用截图") }
                            Button(enabled = !busy, onClick = { picker.launch(androidx.activity.result.PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("选择截图并框选") }
                            TextButton(enabled = !busy, onClick = { chats.store(thread.copy(coverStepDone = true)) }) { Text("跳过封面") }
                        } else {
                            Button(onClick = { onCard(saved) }) { Text("查看任务卡") }
                            TextButton(onClick = { chats.store(thread.copy(coverStepDone = false)) }) { Text("重新选择封面") }
                            if (!thread.localField) TextButton(onClick = { onFork(thread.title + "\n" + thread.plan?.criterion.orEmpty()) }) { Text("基于此任务新建") }
                        }
                    } else if (thread.localField || (plan != null && (plan.question == null || plan.pickSubjectOnPage))) {
                        if (evidence != null) {
                            Text(if (evidence.target == null) "仅本次查看" else "已从入口复查同一字段", style = MaterialTheme.typography.titleMedium)
                            Text(DateFormat.getDateTimeInstance().format(Date(evidence.observedAt)), color = DockColors.Muted)
                            val compare = when (plan?.evidenceKind) {
                                TaskEvidenceKind.LATEST_CHAPTER -> GuidedComparison.LATEST_CHAPTER
                                TaskEvidenceKind.FIELD_CHANGE, null -> GuidedComparison.FIELD_CHANGE
                                TaskEvidenceKind.OTHER -> null
                            }
                            val target = evidence.target
                            if (target != null && compare != null && thread.trialId == null) {
                                Text(if (compare == GuidedComparison.LATEST_CHAPTER) "请确认这是这本书的最新章节。首次读数将作为基准。"
                                    else "请确认要持续监测这个对象的这个字段。首次读数将作为基准。", color = DockColors.Muted)
                                Button(enabled = !busy, onClick = { chats.runCreation(id) {
                                    val card = saveGuidedField(actions, id, thread.title, thread.title + "\n" + (plan?.criterion ?: "与上次选取的内容比较"),
                                        target, evidence.value, evidence.observedAt, compare)
                                    if (card == null) chats.creationErrors[id] = "当前读数无法建立有效基准，任务卡未保存。"
                                    else chats.store(thread.reply("已用这次核对的读数建立基准。").copy(cardId = card))
                                } }) { Text("确认字段并保存任务卡") }
                            } else if (thread.trialId == null) Text(if (thread.localField) "已保留这次读数。要做成可刷新的卡，请从应用首页点「记录路线」，用「选下一步」带路，选好内容后点「复验路线」。"
                                else if (target == null) "本次读数已保留。可以记录怎样到达这里，或让助手从入口寻找同一字段。"
                                else "单个字段无法回答这项任务。可以补充需求或让助手试查。", color = DockColors.Muted)
                        }
                        val route = thread.trialId
                        if (route != null && plan != null) {
                            Text(trial?.phase ?: "没有找到这次试查记录，可以重新尝试。", style = MaterialTheme.typography.titleMedium)
                            trial?.evidence?.let { Text(it) }
                            trial?.issue?.let { Text(it, color = DockColors.Muted) }
                            if (trial?.issue != null && model.configured == false && !sourceBusy) {
                                TextButton(onClick = onSettings) { Text("模型设置") }
                            }
                            if (trial != null) TextButton(onClick = { PhoneTools.receipt(context, route) }) { Text("查看试查详情") }
                            if (trial?.canVerify == true) Button(enabled = !busy, onClick = { chats.runCreation(id) {
                                AssistantTrial.verify(context, route, plan)
                            } }) { Text("确认范围并独立复查") }
                            if (trial?.canSave == true) Button(enabled = !busy, onClick = { chats.runCreation(id) {
                                chats.store(thread.reply("独立复查通过，已保存任务卡。").copy(cardId = AssistantTrial.save(context, route)))
                            } }) { Text("保存任务卡") }
                        }
                        if (!thread.localField) Text(if (evidence == null && route == null) "确认这个理解后，选一种方式查看来源。" else "也可以重新选择来源页面。",
                            color = DockColors.Muted)
                        FilledTonalButton(enabled = !busy && !sourceBusy, shape = RoundedCornerShape(14.dp), onClick = ::pickField) {
                            Text(if (thread.localField) "重新选取" else "我来带路")
                        }
                        if (!thread.localField) Text("亲自到目标页面，再把选中的对象和字段交给卡坞。", color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                        if (plan != null && plan.question == null && AssistantTrial.available && (trial == null || (!sourceBusy && !trial.canSave && !trial.canVerify))) {
                            FilledTonalButton(enabled = !busy, shape = RoundedCornerShape(14.dp), onClick = { chats.submitTrial(thread) }) {
                                Text(when {
                                    busy -> "正在提交…"
                                    route != null -> "重新试查"
                                    evidence == null -> "让助手尝试"
                                    else -> "让助手用这条线索复查"
                                })
                            }
                            Text("手机助手会查看来源应用，页面内容可能发给手机助手配置的模型。",
                                color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!thread.localField && !AssistantTrial.available) Text("此版本仅支持亲自带路。", color = DockColors.Muted)
                    }
                    if (sourceBusy) Text("返回后可在「助手 → 建卡会话」查看进度，或在试查详情里停止。", color = DockColors.Muted)
                    if (busy && saved != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (error != null) Text(error, color = DockColors.palette.error)
                    if (thread.pendingRequest != null && !busy) {
                        if (error == null) Text("上次请求未完成，需求已保留。尚未开始试查。", color = DockColors.Muted)
                        FlowRow {
                            TextButton(onClick = { model.submit { chats.planCreation(id, null) } }) { Text("重新发送给模型") }
                            TextButton(onClick = onSettings) { Text("模型设置") }
                        }
                    }
                }
            }
        }
        if (saved == null && !thread.localField) AssistantComposer(
            value = input,
            onValueChange = { input = it; chats.editCreation(id, it) },
            fieldModifier = Modifier.testTag("task_creation_draft"),
            hint = if (thread.messages.isEmpty()) "描述你想查的任务" else "补充信息或修正理解",
            busy = busy || sourceBusy || model.configured == null,
            sendLabel = model.sendLabel,
            onSend = {
                focus.clearFocus()
                model.submit {
                    chats.planCreation(id, input)
                    input = ""
                }
            },
            disclosure = if (model.configured == true) "仅将任务描述、修正及上一版理解发给已配置的模型。"
                else "文字建卡需配置模型，模板和页面选取可直接使用。",
        )
    }
}
