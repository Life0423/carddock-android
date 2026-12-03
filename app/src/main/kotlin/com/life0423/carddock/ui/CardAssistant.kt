package com.life0423.carddock.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.WorkspaceModelException
import com.life0423.carddock.ai.modelText
import com.life0423.carddock.ai.requestWorkspaceModel
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class CardMessage(val text: String, val mine: Boolean, val time: Long, val modelTurn: Boolean = false)

@Composable
internal fun CardAssistant(cards: List<CardRecord>, actions: PrototypeActions, onOpenCard: (String) -> Unit,
    onWorkspace: () -> Unit, onSettings: () -> Unit, browsing: Boolean, onBrowse: (Boolean) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("card-conversations-v1", Context.MODE_PRIVATE) }
    val drafts = remember { context.getSharedPreferences("card-chat-drafts", Context.MODE_PRIVATE) }
    val history = remember { mutableStateMapOf<String, List<CardMessage>>().apply {
        cards.forEach { card -> prefs.getString(card.id, null)?.let { put(card.id, Json.decodeFromString(it)) } }
    } }
    val ids = cards.map { it.id }.toSet()
    LaunchedEffect(ids) {
        (drafts.all.keys - ids).forEach { drafts.edit().remove(it).apply() }
        (prefs.all.keys - ids).forEach { id -> prefs.edit().remove(id).apply(); history.remove(id) }
    }
    val mainPrefs = remember { context.getSharedPreferences("assistant-main-dialog", Context.MODE_PRIVATE) }
    var mainMessages by remember { mutableStateOf(Json.decodeFromString<List<CardMessage>>(mainPrefs.getString("history", "[]") ?: "[]")) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val directoryVisible by rememberUpdatedState(browsing)
    var unread by remember { mutableStateOf(mainPrefs.getStringSet("unread", emptySet()).orEmpty().toSet()) }
    fun markRead(id: String, read: Boolean) {
        unread = if (read) unread - id else unread + id
        mainPrefs.edit().putStringSet("unread", unread).apply()
    }
    fun append(id: String?, text: String, mine: Boolean, modelTurn: Boolean = false) {
        val entry = CardMessage(text, mine, System.currentTimeMillis(), modelTurn)
        if (id == null) {
            mainMessages = mainMessages + entry
            mainPrefs.edit().putString("history", Json.encodeToString(mainMessages)).apply()
            return
        }
        if (!mine && (directoryVisible || selected != id)) markRead(id, false)
        val messages = history[id].orEmpty() + entry
        history[id] = messages
        prefs.edit().putString(id, Json.encodeToString(messages)).apply()
    }
    val card = cards.firstOrNull { it.id == selected }
    val scope = rememberCoroutineScope()
    val waiting = remember { mutableStateMapOf<String?, Boolean>() }
    val directoryState = rememberSaveableStateHolder()
    if (browsing) {
        BackHandler { onBrowse(false); selected = null }
        directoryState.SaveableStateProvider("directory") {
            ConversationDirectory(
                cards = cards, selected = selected, unread = unread, onRead = ::markRead,
                previews = cards.associate { entry ->
                    val draft = drafts.getString(entry.id, null)
                    entry.id to (draft?.takeIf { it.isNotBlank() }?.let { "草稿 · $it" }
                        ?: history[entry.id]?.lastOrNull()?.text?.lineSequence()?.firstOrNull()
                        ?: entry.resultSource())
                },
                recentTimes = history.mapNotNull { (id, messages) -> messages.lastOrNull()?.let { id to it.time } }.toMap(),
                onSelect = { markRead(it, true); selected = it; onBrowse(false) },
                onRename = actions.renameCard,
                onMain = { selected = null; onBrowse(false) }, onWorkspace = onWorkspace, onSettings = onSettings,
            )
        }
        return
    }

    BackHandler(enabled = card != null) { onBrowse(true) }
    key(card?.id) {
        val id = card?.id
        val messages = if (id == null) mainMessages else history[id].orEmpty()
        val draftPrefs = if (card == null) mainPrefs else drafts
        val draftKey = id ?: "draft"
        var draft by remember { mutableStateOf(draftPrefs.getString(draftKey, "").orEmpty()) }
        fun updateDraft(value: String) {
            draft = value
            draftPrefs.edit().apply { if (value.isEmpty()) remove(draftKey) else putString(draftKey, value) }.apply()
        }
        var confirm by rememberSaveable { mutableStateOf(false) }
        var allowModel by remember { mutableStateOf(false) }
        var menu by remember { mutableStateOf(false) }
        val list = rememberLazyListState()
        val busy = waiting[id] == true
        LaunchedEffect(messages.size, busy) {
            val last = messages.size - 1 + if (busy) 1 else 0
            if (last >= 0) list.scrollToItem(last)
        }
        fun send(prompt: String) {
            val input = prompt.trim()
            if (input.isEmpty() || busy) return
            val command = input.trimEnd('？', '?', '。')
            val reply = if (card == null) {
                when {
                    command == "空间概览" -> "共 ${cards.size} 张卡片，其中 ${cards.count { it.rule != null || it.phoneRoute }} 张任务卡、${cards.count { it.pinOrder != null }} 张已置顶。"
                    command == "列出卡片" || (command.startsWith("查找") && command.length > 2) -> {
                        val matches = if (command == "列出卡片") cards else cards.filter { it.title.contains(command.removePrefix("查找").trim(), true) }
                        matches.joinToString("\n") { it.title }.ifBlank { "没有找到卡片。" }
                    }
                    else -> null
                }
            } else when (command) {
                "查看近况", "卡片近况", "查看状态" -> buildString {
                    val snapshot = card.snapshot
                    val page = card.page
                    if (snapshot != null) {
                        append("上次核验 · ${formatShortTimestamp(snapshot.fetchedAt)}")
                        snapshot.fields.forEach { append("\n${it.label} · ${it.value}") }
                        if (snapshot.sourceLabel.isNotBlank()) append("\n来源 · ${snapshot.sourceLabel}")
                        if (card.latestPhase() != RunPhase.SUCCEEDED) append("\n当前状态 · ${card.latestPhase().label()}")
                    } else if (page != null) append("已保存页面，上次确认于 ${formatShortTimestamp(page.verifiedAt)}。")
                    else append("当前状态 · ${card.latestPhase().label()}。尚无核验结果。")
                }
                "刷新", "刷新卡片" -> when {
                    card.page != null -> "这张页面卡可以在详情中重新打开。"
                    card.phoneRoute && !PhoneTools.available -> "此路线需在增强版中刷新。"
                    card.rule == null && !card.phoneRoute -> "这张旧版卡片保留了上次的结果，当前仅支持查看。"
                    else -> { actions.refreshCard(card.id); "已请求刷新，可在卡片详情查看运行进度。" }
                }
                "置顶", "置顶卡片", "取消置顶" -> {
                    val pin = command != "取消置顶"
                    if (pin == (card.pinOrder != null)) "这张卡已经${if (pin) "置顶" else "取消置顶"}。" else {
                        actions.togglePin(card.id); "已请求${if (pin) "置顶" else "取消置顶"}。"
                    }
                }
                else -> null
            }
            if (reply != null) {
                append(id, input, true)
                append(id, reply, false)
                if (prompt == draft) updateDraft("")
                return
            }
            if (!allowModel) { confirm = true; return }
            val threadContext = messages.filter { it.modelTurn }.takeLast(12).joinToString("\n") {
                (if (it.mine) "用户：" else "助手：") + modelText(it.text)
            }
            append(id, input, true, true)
            updateDraft("")
            waiting[id] = true
            scope.launch {
                try {
                    val contextTitle = if (card == null) {
                        "空间中的卡片：" + cards.joinToString("、") { if (it.phoneRoute) "手机路线卡" else modelText(it.title) }
                    } else if (card.phoneRoute) "卡片：手机路线卡" else "卡片：${modelText(card.title)}"
                    val answer = requestWorkspaceModel(context,
                        "你是卡坞助手，用中文回答。根据当前对话提供帮助，不编造卡片内容或声称执行操作。",
                        "$contextTitle\n$threadContext\n用户：${modelText(input)}")
                    append(id, answer, false, true)
                } catch (e: WorkspaceModelException) {
                    append(id, e.message ?: "模型连接失败，请重试。", false)
                } catch (e: CancellationException) {
                    append(id, "此次模型请求已中断。", false)
                    throw e
                } finally {
                    waiting.remove(id)
                }
            }
        }
        val title = card?.title ?: "主对话"
        var showingProfile by rememberSaveable { mutableStateOf(false) }
        var quickOpen by remember { mutableStateOf(false) }
        var searching by rememberSaveable { mutableStateOf(false) }
        var query by rememberSaveable { mutableStateOf("") }
        val visibleMessages = if (searching && query.isNotBlank()) messages.filter { it.text.contains(query.trim(), true) } else messages
        BackHandler(enabled = searching) { searching = false; query = "" }
        AnimatedContent(showingProfile, transitionSpec = {
            val direction = if (targetState) 1 else -1
            (fadeIn(tween(150)) + slideInHorizontally(tween(180)) { direction * it / 12 }) togetherWith
                (fadeOut(tween(100)) + slideOutHorizontally(tween(140)) { -direction * it / 18 })
        }, label = "角色资料") { profile ->
            if (profile) {
                AssistantProfile(card, onBack = { showingProfile = false },
                    onOpen = { if (card == null) onWorkspace() else onOpenCard(card.id) },
                    onSettings = onSettings, onRename = actions.renameCard)
            } else Column(Modifier.fillMaxSize().imePadding()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (visibleMessages.isEmpty()) Column(Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        if (searching) Text("未找到消息", color = DockColors.Muted)
                        else {
                            BotAvatar(id ?: "carddock:main", Modifier.size(84.dp), active = true, working = busy)
                            Spacer(Modifier.height(12.dp))
                            Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                            val field = card?.snapshot?.fields?.firstOrNull()
                            val summary = field?.let { "${it.label} · ${it.value}" } ?: card?.page?.route?.windowTitle
                            if (!summary.isNullOrBlank() && summary != title)
                                Text(summary, Modifier.padding(top = 8.dp), color = DockColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } else BoxWithConstraints(Modifier.fillMaxSize()) {
                        val bubbleWidth = maxWidth * .80f
                        LazyColumn(Modifier.fillMaxSize().testTag("card_chat_history"), state = list,
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 78.dp, bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(visibleMessages) { index, msg ->
                                Column(Modifier.fillMaxWidth()) {
                                    if (index == 0 || msg.time - visibleMessages[index - 1].time >= 5 * 60_000L)
                                        Text(formatShortTimestamp(msg.time), Modifier.align(Alignment.CenterHorizontally).padding(vertical = 9.dp),
                                            color = DockColors.Muted, fontSize = 13.sp)
                                    Surface(Modifier.align(if (msg.mine) Alignment.End else Alignment.Start).widthIn(max = bubbleWidth),
                                        shape = RoundedCornerShape(20.dp), color = if (msg.mine) DockColors.Raised else Color(0xFFF0EFED)) {
                                        Text(msg.text, Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                                            fontSize = 18.sp, lineHeight = 26.sp, color = DockColors.Text)
                                    }
                                }
                            }
                            if (busy) item { Text("正在回复…", color = DockColors.Muted) }
                        }
                    }
                    Spacer(Modifier.fillMaxWidth().height(69.dp).background(Brush.verticalGradient(
                        listOf(DockColors.Background, DockColors.Background.copy(alpha = .92f), Color.Transparent))))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(onClick = { if (searching) { searching = false; query = "" } else onBrowse(true) },
                            modifier = Modifier.size(48.dp), shape = CircleShape, color = DockColors.Surface, shadowElevation = 1.dp) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(if (card != null || searching) Icons.AutoMirrored.Rounded.ArrowBack else DockIcons.Conversation,
                                    if (searching) "退出查找" else if (card == null) "卡片会话" else "返回会话")
                            }
                        }
                        if (searching) {
                            val focus = remember { FocusRequester() }
                            LaunchedEffect(Unit) { focus.requestFocus() }
                            Surface(Modifier.weight(1f), shape = CircleShape, color = DockColors.Surface) {
                                BasicTextField(query, { query = it }, Modifier.focusRequester(focus).padding(14.dp), singleLine = true,
                                    decorationBox = { inner -> Box { if (query.isEmpty()) Text("在聊天中查找", color = DockColors.Muted); inner() } })
                            }
                        } else Box(Modifier.weight(1f)) {
                            Surface(onClick = { showingProfile = true },
                                shape = CircleShape, color = DockColors.Surface, shadowElevation = 1.dp) {
                                Row(Modifier.heightIn(min = 46.dp).padding(start = 8.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    BotAvatar(id ?: "carddock:main", Modifier.size(34.dp), active = true, working = busy)
                                    Text(title, Modifier.padding(start = 6.dp), fontSize = 18.sp, fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Box {
                            Surface(onClick = { menu = true }, modifier = Modifier.size(48.dp), shape = CircleShape, color = DockColors.Surface, shadowElevation = 1.dp) {
                                Box(contentAlignment = Alignment.Center) { Icon(DockIcons.MoreHoriz, "会话选项") }
                            }
                            DropdownMenu(menu, { menu = false }, modifier = Modifier.widthIn(min = 218.dp), shape = RoundedCornerShape(20.dp), containerColor = DockColors.Surface) {
                                DropdownMenuItem({ Text("查看资料", fontSize = 17.sp) }, { menu = false; showingProfile = true },
                                    leadingIcon = { Icon(DockIcons.PersonOutline, null) })
                                DropdownMenuItem({ Text("在聊天中查找", fontSize = 17.sp) }, { menu = false; searching = true },
                                    leadingIcon = { Icon(Icons.Rounded.Search, null) })
                                DropdownMenuItem({ Text("模型设置", fontSize = 17.sp) }, { menu = false; onSettings() },
                                    leadingIcon = { Icon(Icons.Rounded.Settings, null) })
                            }
                        }
                    }
                }
                if (!searching) Surface(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 9.dp),
                    color = DockColors.Surface, shape = RoundedCornerShape(27.dp), shadowElevation = 2.dp,
                    border = BorderStroke(1.dp, DockColors.Outline.copy(alpha = .6f))) {
                    Row(Modifier.padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            IconButton({ quickOpen = true }) { Icon(Icons.Rounded.Add, "快捷操作") }
                            DropdownMenu(quickOpen, { quickOpen = false }, shape = RoundedCornerShape(18.dp), containerColor = DockColors.Surface) {
                                if (card?.phoneRoute == true && PhoneTools.available) DropdownMenuItem({ Text("路线回执与接管") }, {
                                    quickOpen = false
                                    com.life0423.carddock.openPhoneCardReceipt(context, card.id)
                                })
                                if (card == null && PhoneTools.available) DropdownMenuItem({ Text("自由操作") }, { quickOpen = false; PhoneTools.tasks(context) })
                                if (card == null) DropdownMenuItem({ Text("跨卡整理") }, { quickOpen = false; onWorkspace() }, modifier = Modifier.testTag("assistant_workspace"))
                                val quick = if (card == null) listOf("空间概览", "列出卡片") else listOfNotNull("查看近况", "刷新卡片".takeIf { card.rule != null || card.phoneRoute && PhoneTools.available }, if (card.pinOrder == null) "置顶卡片" else "取消置顶")
                                quick.forEach { label -> DropdownMenuItem({ Text(label) }, { quickOpen = false; send(label) }, enabled = !busy) }
                            }
                        }
                        BasicTextField(draft, ::updateDraft, Modifier.weight(1f).testTag("card_chat_draft"),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, color = DockColors.Text), maxLines = 4,
                            cursorBrush = SolidColor(DockColors.Mint), decorationBox = { inner ->
                                Box { if (draft.isEmpty()) Text("向${card?.title ?: "助手"}提问", color = DockColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis); inner() }
                            })
                        IconButton({ send(draft) }, enabled = draft.isNotBlank() && !busy, modifier = Modifier.size(46.dp)) {
                            Box(Modifier.size(34.dp).background(if (draft.isNotBlank() && !busy) DockColors.Mint else DockColors.Background, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.KeyboardArrowUp, "发送", tint = if (draft.isNotBlank() && !busy) DockColors.Surface else DockColors.Muted)
                            }
                        }
                    }
                }
            }
        }
        if (confirm) AlertDialog(onDismissRequest = { confirm = false }, containerColor = DockColors.Surface, title = { Text("使用已配置的模型？") },
            text = { Text(if (card == null) "将发送空间中的卡名、你的问题和主对话最近的模型聊天记录。" else "将发送卡名、你的问题和这张卡最近的模型对话。卡片读数仅在本机查看。") },
            confirmButton = { TextButton({ confirm = false; allowModel = true; send(draft) }) { Text("发送给模型") } },
            dismissButton = { TextButton({ confirm = false }) { Text("取消") } })
    }
}
