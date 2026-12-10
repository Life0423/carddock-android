package com.life0423.carddock.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.TaskEvidenceKind
import com.life0423.carddock.core.model.GuidedComparison
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.routes.TaskPageEvidence
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.serialization.json.Json
import java.text.DateFormat
import java.util.Date

@Composable
private fun CreationHeader(title: String, back: () -> Unit, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = DockColors.Text)
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
internal fun TaskCreationHistory(chats: AssistantConversations, open: (String) -> Unit, create: () -> Unit, back: () -> Unit) {
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding()) {
        CreationHeader("建卡会话", back, "新建", create)
        val recent = chats.creations.values.sortedByDescending { it.messages.lastOrNull()?.time }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (recent.isEmpty()) item { Text("发送第一个任务后，可以在这里接着聊。", color = DockColors.Muted) }
            items(recent, key = { it.id }) { thread ->
                Surface(shape = RoundedCornerShape(16.dp), color = DockColors.Surface) {
                    Column(Modifier.fillMaxWidth().clickable { open(thread.id) }.padding(16.dp)) {
                        Text(thread.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(when {
                            thread.cardId != null -> "已建卡"
                            thread.evidence != null -> "已带回页面结果"
                            thread.trialId != null -> "查看试查进度"
                            else -> "继续对话"
                        }, color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TaskCreationChat(id: String, chats: AssistantConversations, actions: PrototypeActions, onBack: () -> Unit,
    onHistory: () -> Unit, onSettings: () -> Unit, onCard: (String) -> Unit, onFork: (String) -> Unit) {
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
    if (saved != null && selected != null) {
        TaskCoverCrop(android.net.Uri.parse(selected), onCancel = { cropUri = null }) { image ->
            cropUri = null
            chats.runCreation(id) {
                if (actions.saveTaskCover(saved, image)) {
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
    val source = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val payload = result.data?.getStringExtra(PageRouteActivity.TASK_EVIDENCE)
            val received = payload?.let { runCatching { Json.decodeFromString<TaskPageEvidence>(it) }.getOrNull() }
            if (received == null) chats.creationErrors[id] = "没有收到完整的页面结果，请再试一次。"
            else {
                chats.creationErrors.remove(id)
                val field = if (plan?.evidenceKind == TaskEvidenceKind.LATEST_CHAPTER) "最新章节"
                    else plan?.fieldName ?: received.fieldId.substringAfterLast('/')
                chats.store(thread.reply("${received.appName} · ${received.objectLabel}\n$field · ${received.value.removePrefix(field).trimStart(' ', '：', ':')}")
                    .copy(evidence = received, trialId = null, plan = if (plan?.pickSubjectOnPage == true)
                        plan.copy(subject = received.objectLabel, question = null, pickSubjectOnPage = false) else thread.plan))
            }
        }
    }
    LaunchedEffect(trial?.cardId) {
        val linked = trial?.cardId
        if (linked != null && saved == null) chats.store(thread.copy(cardId = linked))
    }
    LaunchedEffect(thread.messages.size, trial?.phase, error, busy) {
        if (thread.messages.isNotEmpty()) list.animateScrollToItem(
            if (saved == null && plan != null && evidence == null && thread.trialId == null && error == null) thread.messages.lastIndex else thread.messages.size)
    }
    Column(Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding().imePadding()) {
        CreationHeader("创建任务卡", onBack, "历史", onHistory)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (thread.messages.isEmpty()) item {
                Text("你想让任务卡帮你查什么？", style = MaterialTheme.typography.headlineSmall, color = DockColors.Text)
                Spacer(Modifier.height(10.dp))
                Text("说说在哪个应用、关注什么变化。我会先说出我的理解，你确认后再去查看。", color = DockColors.Muted)
            }
            items(thread.messages) { message ->
                Box(Modifier.fillMaxWidth(), contentAlignment = if (message.mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Surface(shape = RoundedCornerShape(16.dp), color = if (message.mine) DockColors.palette.accentSoft else DockColors.Surface) {
                        Text(message.text, Modifier.padding(14.dp), color = DockColors.Text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (saved != null) {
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
                            TextButton(onClick = { onFork(thread.title + "\n" + thread.plan?.criterion.orEmpty()) }) { Text("基于此任务新建") }
                        }
                    } else if (plan != null && (plan.question == null || plan.pickSubjectOnPage)) {
                        if (evidence != null) {
                            Text(if (evidence.target == null) "仅本次查看" else "已从入口复查同一字段", style = MaterialTheme.typography.titleMedium)
                            Text(DateFormat.getDateTimeInstance().format(Date(evidence.observedAt)), color = DockColors.Muted)
                            val compare = when (plan.evidenceKind) {
                                TaskEvidenceKind.LATEST_CHAPTER -> GuidedComparison.LATEST_CHAPTER
                                TaskEvidenceKind.FIELD_CHANGE -> GuidedComparison.FIELD_CHANGE
                                TaskEvidenceKind.OTHER -> null
                            }
                            val target = evidence.target
                            if (target != null && compare != null && thread.trialId == null) {
                                Text(if (compare == GuidedComparison.LATEST_CHAPTER) "请确认这是这本书的最新章节。首次读数将作为基准。"
                                    else "请确认要持续监测这个对象的这个字段。首次读数将作为基准。", color = DockColors.Muted)
                                Button(enabled = !busy, onClick = { chats.runCreation(id) {
                                    val card = saveGuidedField(actions, id, plan.goal, plan.goal + "\n" + plan.criterion,
                                        target, evidence.value, evidence.observedAt, compare)
                                    if (card == null) chats.creationErrors[id] = "当前读数无法建立有效基准，任务卡未保存。"
                                    else chats.store(thread.reply("已用这次核对的读数建立基准。").copy(cardId = card))
                                } }) { Text("确认字段并保存任务卡") }
                            } else if (thread.trialId == null) Text(if (target == null) "本次读数已保留。可以记录怎样到达这里，或让助手从入口寻找同一字段。"
                                else "单个字段无法回答这项任务。可以补充需求或让助手试查。", color = DockColors.Muted)
                        }
                        val route = thread.trialId
                        if (route != null) {
                            Text(trial?.phase ?: "没有找到这次试查记录，可以重新尝试。", style = MaterialTheme.typography.titleMedium)
                            trial?.evidence?.let { Text(it) }
                            trial?.issue?.let { Text(it, color = DockColors.Muted) }
                            if (trial != null) TextButton(onClick = { PhoneTools.receipt(context, route) }) { Text("查看试查详情") }
                            if (trial?.canVerify == true) Button(enabled = !busy, onClick = { chats.runCreation(id) {
                                AssistantTrial.verify(context, route, plan)
                            } }) { Text("确认范围并独立复查") }
                            if (trial?.canSave == true) Button(enabled = !busy, onClick = { chats.runCreation(id) {
                                chats.store(thread.reply("独立复查通过，已保存任务卡。").copy(cardId = AssistantTrial.save(context, route)))
                            } }) { Text("保存任务卡") }
                        }
                        Text(if (evidence == null && route == null) "确认这个理解后，选一种方式查看来源。" else "也可以重新选择来源页面。",
                            color = DockColors.Muted)
                        OutlinedButton(enabled = !busy && !sourceBusy, onClick = {
                            val intent = Intent(context, PageRouteActivity::class.java).putExtra(PageRouteActivity.TASK_HANDOFF, true)
                                .putExtra(PageRouteActivity.TASK_CHAPTER, plan.evidenceKind == TaskEvidenceKind.LATEST_CHAPTER)
                            plan.subject?.let { intent.putExtra(PageRouteActivity.TASK_SUBJECT, it) }
                            evidence?.let { intent.putExtra(Intent.EXTRA_PACKAGE_NAME, it.packageName).putExtra(Intent.EXTRA_TITLE, it.appName) }
                            source.launch(intent)
                        }) { Text("我来带路") }
                        Text("亲自到目标页面，再把选中的对象和字段交给卡坞。", color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                        if (plan.question == null && AssistantTrial.available && (trial == null || (!sourceBusy && !trial.canSave && !trial.canVerify))) {
                            OutlinedButton(enabled = !busy, onClick = { chats.runCreation(id) {
                                val routeId = AssistantTrial.start(context, plan, evidence)
                                chats.store(thread.copy(trialId = routeId))
                            } }) { Text(if (evidence == null) "让助手尝试" else "让助手用这条线索复查") }
                            Text("手机助手会查看来源应用，页面内容可能发给手机助手配置的模型。",
                                color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!AssistantTrial.available) Text("此版本仅支持亲自带路。", color = DockColors.Muted)
                    }
                    if (sourceBusy) Text("手机助手正在使用来源应用。可在试查详情中停止，再修改需求或亲自带路。", color = DockColors.Muted)
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (error != null) Text(error, color = DockColors.palette.error)
                    if (thread.pendingRequest != null && !busy) {
                        Row {
                            TextButton(onClick = { chats.planCreation(id, null) }) { Text("重新发送给模型") }
                            TextButton(onClick = onSettings) { Text("模型设置") }
                        }
                    }
                }
            }
        }
        if (saved == null) Surface(color = DockColors.Surface) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp)) {
                OutlinedTextField(input, { input = it; chats.drafts.edit().putString(draftKey, it).apply() }, Modifier.fillMaxWidth(),
                    placeholder = { Text(if (thread.messages.isEmpty()) "描述你想查的任务" else "补充信息或修正理解") }, maxLines = 3,
                    shape = RoundedCornerShape(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("仅将任务描述、修正及上一版理解发给已配置的模型。", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                    TextButton(enabled = !busy && !sourceBusy && input.isNotBlank(), onClick = {
                        focus.clearFocus()
                        chats.planCreation(id, input)
                        input = ""; chats.drafts.edit().remove(draftKey).apply()
                    }) { Text("发送给模型") }
                }
            }
        }
    }
}
