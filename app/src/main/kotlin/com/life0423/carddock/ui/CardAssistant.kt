package com.life0423.carddock.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.ai.modelText
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog

@Composable
private fun CardReplyLinks(message: CardMessage, cards: Map<String, CardRecord>, filter: String, modifier: Modifier, open: (String) -> Unit) {
    var expanded by rememberSaveable(message.time) { mutableStateOf(false) }
    val titles = message.cardLinks.mapValues { (id, saved) -> cards[id]?.title ?: saved }
    val matching = if (filter.isEmpty()) emptyMap() else titles.filterValues { it.contains(filter, true) }
    val entries = matching.ifEmpty { titles }.entries
    val nameCounts = titles.values.groupingBy { it }.eachCount()
    Column(modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        val summary = if (matching.isEmpty()) message.text else "匹配 ${matching.size} 张卡片"
        Text(summary, Modifier.padding(vertical = 4.dp), color = DockColors.Muted, style = MaterialTheme.typography.labelLarge)
        (if (expanded || matching.isNotEmpty()) entries else entries.take(3)).forEach { (id, title) ->
            val card = cards[id]
            Row(Modifier.fillMaxWidth().clickable(enabled = card != null) { open(id) }
                .testTag("reply_card_$id").heightIn(min = 52.dp).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotAvatar(id, Modifier.size(30.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium,
                        color = if (card == null) DockColors.Muted else DockColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val detail = if (card == null) "已移除" else if (nameCounts[title] != 1) card.cardMetaSubtitle() else ""
                    if (detail.isNotBlank()) Text(detail, color = DockColors.Muted, style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (card != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
            }
        }
        if (matching.isEmpty() && entries.size > 3) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "收起" else "展开其余 ${entries.size - 3} 张")
        }
    }
}

@Composable
private fun CardStatusBubble(
    snapshot: CardStatusSnapshot,
    modifier: Modifier,
    onOpenCard: (() -> Unit)?,
) {
    Column(modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = snapshot.source.removePrefix("模拟设备 · ").ifBlank { "任务卡" },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = DockColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            snapshot.fetchedAt?.let { at ->
                Text(
                    text = "${formatShortTimestamp(at)} 核验",
                    style = MaterialTheme.typography.labelSmall,
                    color = DockColors.Muted,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(snapshot.primaryLabel, style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                Text(
                    text = snapshot.primaryValue,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = DockColors.Text,
                )
            }
            if (snapshot.statusLabel.isNotBlank()) {
                val statusTint = when {
                    snapshot.statusLabel.contains("失败") -> DockColors.Error
                    snapshot.statusLabel.contains("接管") || snapshot.statusLabel.contains("中断") || snapshot.statusLabel.contains("暂停") -> DockColors.Amber
                    else -> DockColors.Success
                }
                Surface(
                    color = statusTint.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(statusTint))
                        Text(
                            text = snapshot.statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusTint,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
        if (snapshot.details.isNotEmpty()) {
            HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                snapshot.details.forEach { detail ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text(detail.label, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted, modifier = Modifier.widthIn(min = 64.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(detail.value, style = MaterialTheme.typography.bodySmall, color = DockColors.Text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        if (onOpenCard != null) {
            HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onOpenCard)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("卡片详情", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = DockColors.Accent, fontWeight = FontWeight.Medium)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Accent)
            }
        }
    }
}

@Composable
internal fun CardAssistant(cards: List<CardRecord>, actions: PrototypeActions, card: CardRecord?, browsing: Boolean,
    conversations: AssistantConversations, keyboardVisible: Boolean, onBrowse: () -> Unit, onSelect: (String?) -> Unit, onOpenCard: (String) -> Unit,
    onWorkspace: () -> Unit, onSettings: () -> Unit, onBrowseTemplates: () -> Unit,
    onCreationHistory: (() -> Unit)? = null,
    onCreateTask: (() -> Unit)? = null) {
    val context = LocalContext.current
    val selected = card?.id
    DisposableEffect(conversations, selected, browsing) {
        conversations.visibleCard = selected.takeUnless { browsing }
        onDispose { conversations.visibleCard = null }
    }
    val threadState = rememberSaveableStateHolder()
    var openedFromReply by rememberSaveable { mutableStateOf(false) }
    var jumpToMessage by rememberSaveable { mutableStateOf<Int?>(null) }
    fun openConversation(id: String, messageIndex: Int? = null, fromReply: Boolean = false) {
        threadState.removeState("card:$id")
        openedFromReply = fromReply
        jumpToMessage = messageIndex
        conversations.markRead(id, true)
        onSelect(id)
    }
    val leaveCard = { if (openedFromReply) { openedFromReply = false; onSelect(null) } else onBrowse() }
    if (browsing) {
        BackHandler { onSelect(null) }
        threadState.SaveableStateProvider("directory") {
            ConversationDirectory(
                cards = cards, selected = selected, unread = conversations.unread, onRead = conversations::markRead,
                previews = cards.associate { entry ->
                    val draft = conversations.drafts.getString(entry.id, null)
                    val source = entry.resultSource().ifBlank { null }
                    val latestValue = entry.snapshot?.fields?.firstOrNull {
                        it.value.isNotBlank() && !it.value.startsWith("data:") && !it.value.startsWith("content:")
                    }?.value
                    val previewText = draft?.takeIf { it.isNotBlank() }?.let { "草稿 · $it" }
                        ?: when {
                            source != null && latestValue != null -> "$source · $latestValue"
                            latestValue != null -> latestValue
                            source != null && entry.rule != null -> "$source · 未核验"
                            source != null -> source
                            else -> "未核验"
                        }
                    entry.id to previewText
                },
                recentTimes = cards.mapNotNull { entry -> entry.snapshot?.fetchedAt?.let { entry.id to it } }.toMap(),
                historyFor = conversations::messages,
                onHistoryMatch = { id, index -> openConversation(id, index) },
                onSelect = { openConversation(it) },
                onRename = actions.renameCard,
                onMain = { onSelect(null) }, onWorkspace = onWorkspace, onSettings = onSettings,
                onCreationHistory = onCreationHistory,
            )
        }
        return
    }

    BackHandler(enabled = card != null, onBack = leaveCard)
    threadState.SaveableStateProvider(card?.let { "card:${it.id}" } ?: "main") {
        val id = card?.id
        val messages = conversations.messages(id)
        val draftPrefs = if (card == null) conversations.mainPrefs else conversations.drafts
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
        val busy = id in conversations.waiting
        val itemCount = messages.size + if (busy) 1 else 0
        var shownCount by rememberSaveable { mutableIntStateOf(0) }
        var highlightedMessage by remember { mutableStateOf<Int?>(null) }
        fun send(prompt: String) {
            val input = prompt.trim()
            if (input.isEmpty() || busy) return
            val command = input.trimEnd('？', '?', '。')
            var cardLinks = emptyMap<String, String>()
            var cardSnapshot: CardStatusSnapshot? = null
            val reply = if (card == null) {
                when {
                    command == "空间概览" -> "共 ${cards.size} 张卡片，其中 ${cards.count { it.rule != null || it.phoneRoute }} 张任务卡、${cards.count { it.pinOrder != null }} 张已置顶。"
                    command == "列出卡片" || (command.startsWith("查找") && command.length > 2) -> {
                        val matches = if (command == "列出卡片") cards else cards.filter { it.title.contains(command.removePrefix("查找").trim(), true) }
                        cardLinks = matches.associate { it.id to it.title }
                        if (matches.isEmpty()) "没有找到卡片。" else "找到 ${matches.size} 张卡片"
                    }
                    else -> null
                }
            } else when (command) {
                "查看近况", "卡片近况", "查看状态" -> buildString {
                    val snapshot = card.snapshot
                    val page = card.page
                    if (snapshot != null) {
                        val readableFields = snapshot.fields.filter {
                            it.value.isNotBlank() && !it.value.startsWith("data:") && !it.value.startsWith("content:")
                        }
                        val source = card.resultSource()
                        val primary = readableFields.firstOrNull()
                        if (primary != null) {
                            val statusField = readableFields.firstOrNull { it.key == "status" || it.label.contains("状态") }
                            val statusLabel = statusField?.value
                                ?: if (card.latestPhase() == RunPhase.SUCCEEDED) "已更新" else card.latestPhase().label()
                            val details = readableFields.drop(1)
                                .filterNot { it == statusField }
                                .map { CardStatusField(it.label, it.value) }
                            cardSnapshot = CardStatusSnapshot(
                                cardId = card.id,
                                source = source,
                                fetchedAt = snapshot.fetchedAt,
                                statusLabel = statusLabel,
                                primaryLabel = primary.label,
                                primaryValue = primary.value,
                                details = details,
                            )
                        }
                        append("上次核验 · ${formatShortTimestamp(snapshot.fetchedAt)}")
                        readableFields.forEach { append("\n${it.label} · ${it.value}") }
                        if (source.isNotBlank()) append("\n来源 · $source")
                        if (card.latestPhase() != RunPhase.SUCCEEDED) append("\n当前状态 · ${card.latestPhase().label()}")
                    } else if ((page?.controlActivity ?: page?.embeddedActivity) != null) append("已保存应用入口。")
                    else if (page != null) append("已保存页面，上次确认于 ${formatShortTimestamp(page.verifiedAt)}。")
                    else append("当前状态 · ${card.latestPhase().label()}。尚无核验结果。")
                }
                "刷新", "刷新卡片" -> if (card.rule == null && !card.phoneRoute) "这张页面卡可以在详情中重新打开。" else {
                    actions.refreshCard(card.id); "已请求刷新，可在卡片详情查看运行进度。"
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
                conversations.append(id, input, true)
                conversations.append(id, reply, false, cardLinks = cardLinks, cardSnapshot = cardSnapshot)
                if (prompt == draft) updateDraft("")
                return
            }
            if (!allowModel) { confirm = true; return }
            val threadContext = messages.filter { it.modelTurn }.takeLast(12).joinToString("\n") {
                (if (it.mine) "用户：" else "助手：") + modelText(it.text)
            }
            val contextTitle = if (card == null) {
                "空间中的卡片：" + cards.joinToString("、") { modelText(it.title) }
            } else "卡片：${modelText(card.title)}"
            conversations.ask(id, input, "$contextTitle\n$threadContext\n用户：${modelText(input)}")
            updateDraft("")
        }
        val title = card?.title ?: "主对话"
        var showingProfile by rememberSaveable { mutableStateOf(false) }
        var quickOpen by remember { mutableStateOf(false) }
        var searching by rememberSaveable { mutableStateOf(false) }
        var query by rememberSaveable { mutableStateOf("") }
        val filter = query.trim()
        val cardsById = remember(cards) { cards.associateBy { it.id } }
        val matches = remember(searching, filter, messages, cardsById) {
            if (!searching || filter.isEmpty()) null else messages.indices.filter { index ->
                val msg = messages[index]
                msg.text.contains(filter, true) || msg.cardLinks.any { (id, saved) -> (cardsById[id]?.title ?: saved).contains(filter, true) }
            }
        }
        val focus = LocalFocusManager.current
        fun showContext(index: Int) {
            focus.clearFocus()
            searching = false
            query = ""
            jumpToMessage = index
        }
        LaunchedEffect(itemCount, jumpToMessage, searching) {
            if (!searching) {
                val match = jumpToMessage
                if (match != null) {
                    list.scrollToItem(match)
                    highlightedMessage = match
                    jumpToMessage = null
                } else if (itemCount > 0 && itemCount != shownCount) list.scrollToItem(itemCount - 1)
            }
            shownCount = itemCount
        }
        BackHandler(enabled = searching) { searching = false; query = "" }
        AnimatedContent(showingProfile,
            // 单卡会话隐藏底栏，由会话容器接管导航栏内边距。输入区再处理剩余的键盘内边距。
            modifier = if (card != null) Modifier.navigationBarsPadding() else Modifier,
            transitionSpec = {
            val direction = if (targetState) 1 else -1
            (fadeIn(tween(150)) + slideInHorizontally(tween(180)) { direction * it / 12 }) togetherWith
                (fadeOut(tween(100)) + slideOutHorizontally(tween(140)) { -direction * it / 18 })
        }, label = "角色资料") { profile ->
            if (profile) {
                AssistantProfile(card, onBack = { showingProfile = false },
                    onOpen = { if (card == null) onWorkspace() else onOpenCard(card.id) },
                    onSettings = onSettings, onRename = actions.renameCard)
            } else Column(Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding().imePadding()) {
                // 集成式顶部栏：取代漂浮的白圈按钮，视觉干净利落
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        onClick = { if (searching) { searching = false; query = "" } else if (card != null) leaveCard() else onBrowse() },
                        modifier = Modifier.size(38.dp),
                        shape = CircleShape,
                        color = DockColors.Surface,
                        border = BorderStroke(0.6.dp, DockColors.Outline),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (card != null || searching) Icons.AutoMirrored.Rounded.ArrowBack else DockIcons.Conversation,
                                contentDescription = if (searching) "退出查找" else if (card == null) "卡片会话" else if (openedFromReply) "返回主对话" else "返回会话",
                                modifier = Modifier.size(18.dp),
                                tint = DockColors.Text,
                            )
                        }
                    }
                    if (searching) {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = DockColors.Surface,
                            border = BorderStroke(0.7.dp, DockColors.OutlineStrong),
                        ) {
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier
                                    .focusRequester(focus)
                                    .semantics { contentDescription = "查找聊天记录" }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = DockColors.Text),
                                cursorBrush = SolidColor(DockColors.Text),
                                decorationBox = { inner -> Box { if (query.isEmpty()) Text("在聊天中查找", color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium); inner() } },
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clickable(role = Role.Button) { showingProfile = true }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BotAvatar(id ?: "carddock:main", Modifier.size(28.dp), active = true, working = busy)
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = DockColors.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Box {
                        Surface(
                            onClick = { menu = true },
                            modifier = Modifier.size(38.dp),
                            shape = CircleShape,
                            color = DockColors.Surface,
                            border = BorderStroke(0.6.dp, DockColors.Outline),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(DockIcons.MoreHoriz, "会话选项", Modifier.size(18.dp), tint = DockColors.Text)
                            }
                        }
                        DropdownMenu(
                            expanded = menu,
                            onDismissRequest = { menu = false },
                            modifier = Modifier.widthIn(min = 190.dp),
                            shape = RoundedCornerShape(16.dp),
                            containerColor = DockColors.Surface,
                        ) {
                            DropdownMenuItem(
                                text = { Text("会话资料", style = MaterialTheme.typography.bodyMedium) },
                                onClick = { menu = false; showingProfile = true },
                                leadingIcon = { Icon(DockIcons.PersonOutline, null, Modifier.size(18.dp)) },
                            )
                            DropdownMenuItem(
                                text = { Text("查找聊天记录", style = MaterialTheme.typography.bodyMedium) },
                                onClick = { menu = false; searching = true },
                                leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) },
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline.copy(alpha = 0.45f))

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (messages.isEmpty() || matches?.isEmpty() == true) {
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (searching) {
                                Text("未找到消息", color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                            } else {
                                BotAvatar(id ?: "carddock:main", Modifier.size(72.dp), active = true, working = busy)
                                Text(
                                    text = if (card == null) "卡坞助手" else title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DockColors.Text,
                                )
                                val field = card?.snapshot?.fields?.firstOrNull()
                                val summary = field?.let { "${it.label} · ${it.value}" } ?: card?.page?.route?.windowTitle
                                if (card == null) {
                                    Text(
                                        text = "查卡片、做对比，或直接问我",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DockColors.Muted,
                                    )
                                } else if (!summary.isNullOrBlank() && summary != title) {
                                    Text(
                                        text = summary,
                                        color = DockColors.Muted,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (card == null && draft.isEmpty() && !keyboardVisible) {
                                    Spacer(Modifier.height(6.dp))
                                    val label = if (cards.isEmpty()) "从模板建卡" else "空间概览"
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(
                                            onClick = { if (cards.isEmpty()) onBrowseTemplates() else send(label) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = DockColors.Surface,
                                            border = BorderStroke(0.7.dp, DockColors.OutlineStrong),
                                        ) {
                                            Row(
                                                modifier = Modifier.heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, color = DockColors.Text)
                                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = DockColors.Muted)
                                            }
                                        }
                                        if (cards.isNotEmpty()) {
                                            Surface(
                                                onClick = { send("列出卡片") },
                                                shape = RoundedCornerShape(12.dp),
                                                color = DockColors.Surface,
                                                border = BorderStroke(0.7.dp, DockColors.Outline),
                                            ) {
                                                Box(
                                                    modifier = Modifier.heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text("列出卡片", style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else BoxWithConstraints(Modifier.fillMaxSize()) {
                        val bubbleWidth = maxWidth * .82f
                        val readingList = if (searching) key(filter) {
                            val start = remember {
                                if (filter.isEmpty()) list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset else 0 to 0
                            }
                            rememberLazyListState(start.first, start.second)
                        } else list
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().testTag("card_chat_history"),
                            state = readingList,
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(matches?.size ?: messages.size) { index ->
                                val sourceIndex = matches?.get(index) ?: index
                                val msg = messages[sourceIndex]
                                Column(Modifier.fillMaxWidth()) {
                                    if (index == 0 || msg.time - messages[matches?.get(index - 1) ?: (index - 1)].time >= 5 * 60_000L)
                                        Text(
                                            text = formatShortTimestamp(msg.time),
                                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp),
                                            color = DockColors.Muted,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    val openResult = if (matches == null) Modifier else Modifier.clickable(
                                        role = Role.Button, onClickLabel = "查看消息上下文",
                                    ) { showContext(sourceIndex) }
                                    Surface(
                                        modifier = Modifier.align(if (msg.mine) Alignment.End else Alignment.Start).widthIn(max = bubbleWidth),
                                        border = if (!searching && sourceIndex == highlightedMessage) {
                                            BorderStroke(1.2.dp, DockColors.Accent)
                                        } else if (!msg.mine) {
                                            BorderStroke(0.6.dp, DockColors.Outline)
                                        } else null,
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (msg.mine) DockColors.Text else DockColors.Surface,
                                    ) {
                                        Row(openResult, verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.weight(1f, fill = false)) {
                                                if (msg.cardLinks.isNotEmpty()) {
                                                    CardReplyLinks(msg, cardsById, filter, Modifier.width(bubbleWidth)) {
                                                        openConversation(it, fromReply = true)
                                                    }
                                                } else if (msg.cardSnapshot != null) {
                                                    CardStatusBubble(
                                                        snapshot = msg.cardSnapshot,
                                                        modifier = Modifier.width(bubbleWidth),
                                                        onOpenCard = if (msg.cardSnapshot.cardId in cardsById) ({ onOpenCard(msg.cardSnapshot.cardId) }) else null,
                                                    )
                                                } else {
                                                    val displayText = remember(msg.text) { msg.text.replace("模拟设备 · ", "") }
                                                    Text(
                                                        text = displayText,
                                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = if (msg.mine) DockColors.OnAccent else DockColors.Text,
                                                    )
                                                }
                                            }
                                            if (matches != null) Icon(
                                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                "查看消息上下文",
                                                Modifier.padding(end = 10.dp).size(18.dp),
                                                tint = if (msg.mine) DockColors.OnAccent.copy(alpha = 0.7f) else DockColors.Muted,
                                            )
                                        }
                                    }
                                }
                            }
                            if (busy && !searching) item {
                                Text("正在回复…", color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (!searching) Surface(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
                    color = DockColors.Surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(0.7.dp, DockColors.OutlineStrong),
                ) {
                    Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            IconButton({ quickOpen = true }, Modifier.size(40.dp)) {
                                Icon(Icons.Rounded.Add, "快捷操作", Modifier.size(20.dp), tint = DockColors.Muted)
                            }
                            DropdownMenu(quickOpen, { quickOpen = false }, shape = RoundedCornerShape(16.dp), containerColor = DockColors.Surface) {
                                if (card == null) {
                                    if (onCreateTask != null) {
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp), tint = DockColors.Text) },
                                            text = { Text("新建任务卡") },
                                            onClick = { quickOpen = false; onCreateTask() },
                                        )
                                    }
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(DockIcons.AutoAwesomeMosaic, null, Modifier.size(18.dp), tint = DockColors.Text) },
                                        text = { Text("跨卡整理") },
                                        onClick = { quickOpen = false; onWorkspace() },
                                        modifier = Modifier.testTag("assistant_workspace"),
                                    )
                                    HorizontalDivider(Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(DockIcons.Layers, null, Modifier.size(18.dp), tint = DockColors.Text) },
                                        text = { Text("空间概览") },
                                        onClick = { quickOpen = false; send("空间概览") },
                                        enabled = !busy,
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.List, null, Modifier.size(18.dp), tint = DockColors.Text) },
                                        text = { Text("列出卡片") },
                                        onClick = { quickOpen = false; send("列出卡片") },
                                        enabled = !busy,
                                    )
                                } else {
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(DockIcons.AccessibilityEye, null, Modifier.size(18.dp), tint = DockColors.Text) },
                                        text = { Text("查看近况") },
                                        onClick = { quickOpen = false; send("查看近况") },
                                        enabled = !busy,
                                    )
                                    if (card.rule != null || card.phoneRoute) {
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp), tint = DockColors.Text) },
                                            text = { Text("刷新卡片") },
                                            onClick = { quickOpen = false; send("刷新卡片") },
                                            enabled = !busy,
                                        )
                                    }
                                    val pinLabel = if (card.pinOrder == null) "置顶卡片" else "取消置顶"
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(18.dp), tint = DockColors.Text) },
                                        text = { Text(pinLabel) },
                                        onClick = { quickOpen = false; send(pinLabel) },
                                        enabled = !busy,
                                    )
                                }
                            }
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = ::updateDraft,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                                .semantics { contentDescription = "向${card?.title ?: "助手"}提问" }
                                .testTag("card_chat_draft"),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, color = DockColors.Text),
                            maxLines = 4,
                            cursorBrush = SolidColor(DockColors.Text),
                            decorationBox = { inner ->
                                Box {
                                    if (draft.isEmpty()) Text(
                                        "向${card?.title ?: "助手"}提问",
                                        color = DockColors.Muted,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    inner()
                                }
                            },
                        )
                        val canSend = draft.isNotBlank() && !busy
                        IconButton({ send(draft) }, enabled = canSend, modifier = Modifier.size(40.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .background(if (canSend) DockColors.Text else DockColors.SurfaceSubtle, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.KeyboardArrowUp,
                                    "发送",
                                    Modifier.size(18.dp),
                                    tint = if (canSend) DockColors.OnAccent else DockColors.Muted,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (confirm) {
            var hasModel by remember { mutableStateOf<Boolean?>(null) }
            var readError by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(context) {
                readError = updateModelSettings { hasModel = ModelSettings(context).load() != null }
                if (readError != null) hasModel = false
            }
            hasModel?.let { configured ->
                DockDialog(
                    onDismissRequest = { confirm = false },
                    title = if (configured) "使用已配置的模型？" else "配置模型",
                    message = when {
                        readError != null -> readError.orEmpty()
                        !configured -> "配置模型后即可发送。你的问题已保留在草稿中。"
                        card == null -> "将发送空间中的卡名、你的问题和主对话最近的模型聊天记录。"
                        else -> "将发送卡名、你的问题和这张卡最近的模型对话。卡片读数仅在本机查看。"
                    },
                    confirmText = if (configured) "发送给模型" else "前往设置",
                    onConfirm = {
                        confirm = false
                        if (configured) { allowModel = true; send(draft) } else onSettings()
                    },
                )
            }
        }
    }
}
