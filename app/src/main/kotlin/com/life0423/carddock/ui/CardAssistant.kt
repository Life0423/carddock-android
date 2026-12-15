package com.life0423.carddock.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.R
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.ai.modelText
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.data.textReadings
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog

internal val CardRecord.pinActionTitle get() = if (pinOrder == null) "置顶卡片" else "取消置顶"

/** 打开历史结果时取最新名称和成员。失效链接只保留原名，避免把同名新卡组当成旧卡组。 */
private data class ReplyLink(val id: String, val title: String, val isGroup: Boolean)

private fun CardMessage.replyLinks(cards: Map<String, CardRecord>, groups: Map<String, CompareGroup>) =
    groupLinks.map { (id, saved) -> ReplyLink(id, groups[id]?.name ?: saved, true) } +
        cardLinks.map { (id, saved) -> ReplyLink(id, cards[id]?.spaceTitle ?: saved, false) }

private fun ReplyLink.matches(filter: String, cards: Map<String, CardRecord>, groups: Map<String, CompareGroup>): Boolean =
    title.contains(filter, true) || if (isGroup) {
        groups[id]?.memberCardIds?.any { cards[it]?.matchesCardName(filter) == true } == true
    } else cards[id]?.matchesCardName(filter) == true

@Composable
private fun CardReplyLinks(message: CardMessage, cards: Map<String, CardRecord>, groups: Map<String, CompareGroup>, book: PriceBook,
    filter: String, modifier: Modifier, openGroup: (String) -> Unit, openCard: (String) -> Unit,
    openChat: (String) -> Unit) {
    var expanded by rememberSaveable(message.time) { mutableStateOf(false) }
    val links = message.replyLinks(cards, groups)
    val matching = if (filter.isEmpty()) emptyList() else links.filter { it.matches(filter, cards, groups) }
    val entries = matching.ifEmpty { links }
    val nameCounts = links.groupingBy { it.title }.eachCount()
    Column(modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        val groupCount = matching.count { it.isGroup }
        val summary = if (matching.isEmpty()) message.text else "匹配 ${resultCounts(matching.size - groupCount, groupCount)}"
        Text(summary, Modifier.padding(vertical = 4.dp), color = DockColors.Muted, style = MaterialTheme.typography.labelLarge)
        (if (expanded || matching.isNotEmpty()) entries else entries.take(3)).forEach { (id, title, isGroup) ->
            val card = if (isGroup) null else cards[id]
            val group = if (isGroup) groups[id] else null
            val available = card != null || group != null && group.memberCardIds.all { it in cards }
            Row(Modifier.fillMaxWidth().clickable(enabled = available, role = Role.Button,
                onClickLabel = if (isGroup) "打开卡组" else "进入卡片会话") {
                if (isGroup) openGroup(id) else openChat(id)
            }.testTag(if (isGroup) "reply_group_$id" else "reply_card_$id").heightIn(min = 52.dp).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    group != null -> GroupPortrait(group, cards, Modifier.size(40.dp))
                    isGroup -> PaperPicture(PaperArt.Deck, Modifier.size(40.dp))
                    card != null -> BotAvatar(card, Modifier.size(40.dp))
                    else -> PaperPicture(PaperArt.Files, Modifier.size(40.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium,
                        color = if (available) DockColors.Text else DockColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val detail = when {
                        group != null -> groupSubtitle(group, cards, book)
                        isGroup -> "卡组已解散"
                        card == null -> "已移除"
                        else -> card.routeSubtitle ?: if (nameCounts[title] != 1) card.resultSource() else ""
                    }
                    if (detail.isNotBlank()) Text(detail, color = DockColors.Muted, style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (card != null) {
                    TextButton(onClick = { openCard(id) }, modifier = Modifier.testTag("reply_open_$id"),
                        contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("打开", color = DockColors.Accent)
                    }
                } else if (available) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
            }
        }
        if (matching.isEmpty() && entries.size > 3) TextButton(onClick = { expanded = !expanded }) {
            val unit = if (message.groupLinks.isEmpty()) "张" else "项"
            Text(if (expanded) "收起" else "展开其余 ${entries.size - 3} $unit")
        }
    }
}

@Composable
internal fun CardAssistant(cards: List<CardRecord>, actions: PrototypeActions, card: CardRecord?, browsing: Boolean,
    conversations: AssistantConversations, keyboardVisible: Boolean, onBrowse: () -> Unit, onSelect: (String?) -> Unit, onOpenCard: (String) -> Unit,
    groups: List<CompareGroup>, priceBook: PriceBook, onOpenGroup: (String) -> Unit,
    onWorkspace: () -> Unit, onSettings: () -> Unit, onBrowseTemplates: () -> Unit,
    onCreationHistory: (() -> Unit)? = null) {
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
                    entry.id to (draft?.takeIf { it.isNotBlank() }?.let { "草稿 · $it" }
                        ?: conversations.messages(entry.id).lastOrNull()?.text?.lineSequence()?.firstOrNull()
                        ?: entry.resultSource())
                },
                recentTimes = cards.mapNotNull { entry -> conversations.messages(entry.id).lastOrNull()?.let { entry.id to it.time } }.toMap(),
                historyFor = conversations::messages,
                onHistoryMatch = { id, index -> openConversation(id, index) },
                onSelect = { openConversation(it) },
                onRename = actions.renameCard,
                onMain = { onSelect(null) }, onWorkspace = onWorkspace, onSettings = onSettings,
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
            val result = if (card == null) localSpaceAnswer(input, cards, groups, priceBook::hasRound) else null
            val reply = if (card == null) result?.text else when (command) {
                "查看近况", "卡片近况", "查看状态" -> buildString {
                    val snapshot = card.snapshot
                    val page = card.page
                    if (snapshot != null) {
                        append("上次核验 · ${formatShortTimestamp(snapshot.fetchedAt)}")
                        card.textReadings.forEach { append("\n${it.label} · ${it.value}") }
                        if (snapshot.sourceLabel.isNotBlank()) append("\n来源 · ${snapshot.sourceLabel}")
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
                conversations.append(id, reply, false, cardLinks = result?.cards.orEmpty(), groupLinks = result?.groups.orEmpty())
                if (prompt == draft) updateDraft("")
                return
            }
            if (!allowModel) { confirm = true; return }
            // 失败时只有用户问题带 modelTurn，紧跟的是本机错误。只回传完整问答，修改后再发不夹带旧问题。
            val threadContext = messages.filter { it.modelTurn }.takeLast(12).zipWithNext()
                .filter { (question, answer) -> question.mine && !answer.mine }
                .joinToString("\n") { (question, answer) ->
                    "用户：${modelText(question.text)}\n助手：${modelText(answer.text)}"
                }
            val contextTitle = if (card == null) {
                "空间中的卡片：" + cards.joinToString("、") { modelText(it.title) }
            } else "卡片：${modelText(card.title)}"
            conversations.ask(id, input, "$contextTitle\n$threadContext\n用户：${modelText(input)}")
            updateDraft("")
        }
        val title = card?.spaceTitle ?: "主对话"
        var showingProfile by rememberSaveable { mutableStateOf(false) }
        var quickOpen by remember { mutableStateOf(false) }
        var searching by rememberSaveable { mutableStateOf(false) }
        var query by rememberSaveable { mutableStateOf("") }
        val filter = query.trim()
        val cardsById = remember(cards) { cards.associateBy { it.id } }
        val groupsById = remember(groups) { groups.associateBy { it.id } }
        val matches = remember(searching, filter, messages, cardsById, groupsById) {
            if (!searching || filter.isEmpty()) null else messages.indices.filter { index ->
                val msg = messages[index]
                msg.text.contains(filter, true) || msg.replyLinks(cardsById, groupsById).any {
                    it.matches(filter, cardsById, groupsById)
                }
            }
        }
        val focus = LocalFocusManager.current
        val composerFocus = remember { FocusRequester() }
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
        AnimatedContent(showingProfile, transitionSpec = {
            val direction = if (targetState) 1 else -1
            (fadeIn(tween(150)) + slideInHorizontally(tween(180)) { direction * it / 12 }) togetherWith
                (fadeOut(tween(100)) + slideOutHorizontally(tween(140)) { -direction * it / 18 })
        }, label = "角色资料") { profile ->
            if (profile) {
                AssistantProfile(card, onBack = { showingProfile = false },
                    onOpen = { if (card == null) onWorkspace() else onOpenCard(card.id) },
                    onSettings = onSettings, onRename = actions.renameCard)
            } else Column(Modifier.fillMaxSize().spaceBackdrop().safeDrawingPadding()) {
                if (searching || !compactChatInput()) Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (searching || card != null) IconButton(onClick = {
                        if (searching) { searching = false; query = "" } else leaveCard()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack,
                            if (searching) "退出查找" else if (openedFromReply) "返回主对话" else "返回会话",
                            tint = DockColors.Text)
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
                                modifier = Modifier.focusRequester(focus).padding(horizontal = 12.dp, vertical = 10.dp),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = DockColors.Text),
                                cursorBrush = SolidColor(DockColors.Text),
                                decorationBox = { inner -> Box { if (query.isEmpty()) Text("在聊天中查找", color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium); inner() } },
                            )
                        }
                    } else {
                        val welcome = messages.isEmpty()
                        Row(
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                .clickable(role = Role.Button, onClickLabel = "查看资料") { showingProfile = true }
                                .padding(start = if (card == null) 10.dp else 0.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!welcome) BotAvatar(card, Modifier.size(36.dp))
                            Text(
                                text = if (!welcome) title else if (card == null) "卡坞助手" else "卡片会话",
                                style = if (welcome) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = DockColors.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (card == null) IconButton(onClick = onBrowse) {
                            Icon(DockIcons.Conversation, "卡片会话", Modifier.size(23.dp), tint = DockColors.Text)
                        } else if (!welcome) IconButton(onClick = { onOpenCard(card.id) }) {
                            Icon(painterResource(R.drawable.ic_expand_card), "打开卡片详情", Modifier.size(19.dp), tint = DockColors.Text)
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(DockIcons.MoreHoriz, "会话选项", tint = DockColors.Text)
                        }
                        DropdownMenu(
                            expanded = menu,
                            onDismissRequest = { menu = false },
                            modifier = Modifier.widthIn(min = 200.dp),
                            shape = RoundedCornerShape(16.dp),
                            containerColor = DockColors.Surface,
                        ) {
                            if (onCreationHistory != null) DropdownMenuItem(text = { Text("建卡会话") },
                                onClick = { menu = false; onCreationHistory() }, leadingIcon = { Icon(DockIcons.Conversation, null) })
                            DropdownMenuItem(
                                text = { Text("查看资料", style = MaterialTheme.typography.bodyMedium) },
                                onClick = { menu = false; showingProfile = true },
                                leadingIcon = { Icon(DockIcons.PersonOutline, null, Modifier.size(18.dp)) },
                            )
                            DropdownMenuItem(
                                text = { Text("在聊天中查找", style = MaterialTheme.typography.bodyMedium) },
                                onClick = { menu = false; searching = true },
                                leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) },
                            )
                            DropdownMenuItem(
                                text = { Text("模型设置", style = MaterialTheme.typography.bodyMedium) },
                                onClick = { menu = false; onSettings() },
                                leadingIcon = { Icon(Icons.Rounded.Settings, null, Modifier.size(18.dp)) },
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (messages.isEmpty() || matches?.isEmpty() == true) {
                        if (searching) {
                            Text("未找到消息", Modifier.align(Alignment.Center), color = DockColors.Muted,
                                style = MaterialTheme.typography.bodyMedium)
                        } else {
                            AssistantWelcome(card, cards.isNotEmpty(), keyboardVisible || draft.isNotEmpty(),
                                Modifier.align(Alignment.Center), onBrowseTemplates, onOpenCard, ::send)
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
                            items(matches?.size ?: messages.size, key = { matches?.get(it) ?: it }) { index ->
                                val sourceIndex = matches?.get(index) ?: index
                                val msg = messages[sourceIndex]
                                val latestAnswer = !searching && !msg.mine && sourceIndex == messages.lastIndex
                                val entrance = if (latestAnswer) Modifier.animateItem(
                                    fadeInSpec = tween(180), placementSpec = null, fadeOutSpec = null,
                                ) else Modifier
                                Column(Modifier.fillMaxWidth().then(entrance)) {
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
                                        shape = if (msg.mine) RoundedCornerShape(18.dp, 14.dp, 18.dp, 18.dp)
                                            else RoundedCornerShape(14.dp, 18.dp, 18.dp, 18.dp),
                                        color = if (msg.mine) DockColors.AccentSoft else DockColors.Surface,
                                    ) {
                                        Row(openResult, verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.weight(1f, fill = false)) {
                                                if (msg.cardLinks.isNotEmpty() || msg.groupLinks.isNotEmpty()) {
                                                    CardReplyLinks(msg, cardsById, groupsById, priceBook, filter, Modifier.width(bubbleWidth), onOpenGroup, onOpenCard) {
                                                        openConversation(it, fromReply = true)
                                                    }
                                                } else {
                                                    Text(
                                                        text = msg.text,
                                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        color = DockColors.Text,
                                                    )
                                                }
                                            }
                                            if (matches != null) Icon(
                                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                "查看消息上下文",
                                                Modifier.padding(end = 10.dp).size(18.dp),
                                                tint = DockColors.Muted,
                                            )
                                        }
                                    }
                                    if (latestAnswer && !msg.modelTurn && !busy && draft.isEmpty()) {
                                        val question = messages.getOrNull(sourceIndex - 1)
                                        if (question?.mine == true && question.modelTurn) {
                                            TextButton(onClick = {
                                                updateDraft(question.text)
                                                composerFocus.requestFocus()
                                            }) { Text("重新编辑", color = DockColors.Accent) }
                                        }
                                    }
                                }
                            }
                            if (busy && !searching) item(key = "request") {
                                AssistantWorking()
                            }
                        }
                    }
                }
                if (!searching) AssistantComposer(
                    value = draft,
                    onValueChange = ::updateDraft,
                    hint = "向${card?.spaceTitle ?: "助手"}提问",
                    busy = busy,
                    onSend = { send(draft) },
                    fieldModifier = Modifier.focusRequester(composerFocus).testTag("card_chat_draft"),
                    sendLabel = "发送",
                    disclosure = if (allowModel) "继续向模型提问会附带卡名和最近的模型对话。" else null,
                ) {
                    Box {
                        IconButton(onClick = { quickOpen = true }) {
                            Icon(Icons.Rounded.Add, "快捷操作", Modifier.size(24.dp), tint = DockColors.Text)
                        }
                        DropdownMenu(quickOpen, { quickOpen = false }, shape = RoundedCornerShape(16.dp), containerColor = DockColors.Surface) {
                            if (card == null) DropdownMenuItem({ Text("跨卡整理") }, { quickOpen = false; onWorkspace() },
                                leadingIcon = { PaperPicture(PaperArt.Files, Modifier.size(30.dp)) },
                                modifier = Modifier.testTag("assistant_workspace"))
                            val quick = if (card == null) listOfNotNull(
                                "空间概览" to PaperArt.Portfolio, "列出卡片" to PaperArt.Deck,
                                ("列出卡组" to PaperArt.Apps).takeIf { groups.isNotEmpty() },
                                ("查看比价" to PaperArt.Calculator).takeIf { groups.any { priceBook.hasRound(it.id) } },
                            ) else listOfNotNull(
                                "查看近况" to PaperArt.Clock,
                                ("刷新卡片" to PaperArt.Tools).takeIf { card.rule != null || card.phoneRoute },
                                card.pinActionTitle to PaperArt.Clip,
                            )
                            quick.forEach { (label, art) ->
                                DropdownMenuItem({ Text(label) }, { quickOpen = false; send(label) }, enabled = !busy,
                                    leadingIcon = { PaperPicture(art, Modifier.size(30.dp)) })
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
                        !configured && card == null -> "问题已保留在草稿中。输入名称或关键词可在本机查找卡片和卡组，其他问题需先配置模型。"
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
