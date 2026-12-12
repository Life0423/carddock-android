package com.life0423.carddock.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.statusBarsPadding
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.core.model.CardRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class DirectoryLayout(
    val groups: List<String> = emptyList(),
    val membership: Map<String, String> = emptyMap(),
    val pinned: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
)

private data class DirectorySection(val title: String, val cards: List<CardRecord>, val group: Boolean = false)
private data class DirectoryMatch(val excerpt: String, val messageIndex: Int? = null)

private fun String.matchingExcerpt(query: String): String? = lineSequence().firstNotNullOfOrNull { line ->
    val match = line.indexOf(query, ignoreCase = true)
    if (match < 0) null else {
        val start = (match - 4).coerceAtLeast(0)
        val end = (match + query.length + 48).coerceAtMost(line.length)
        buildString {
            if (start > 0) append('…')
            append(line, start, end)
            if (end < line.length) append('…')
        }
    }
}

private fun lineIcon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
    addPath(PathParser().parsePathString(path).toNodes(), stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

private val pinIcon = lineIcon("Pin", "M16 3l5 5-3 1-3 5 1 3-2 1-4-4-6 6 5-7-4-4 1-2 4 1 5-3z")
private val renameIcon = lineIcon("Rename", "M13 5H6a2 2 0 0 0-2 2v11a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2v-7M10 11l8-8 3 3-8 8-4 1z")
private val copyIcon = lineIcon("Copy", "M9 3h10a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zM4 8v12a1 1 0 0 0 1 1h9")
private val hiddenIcon = lineIcon("Hidden", "M3 3l18 18M9 5.5a11 11 0 0 1 3-.5c5 0 9 5 10 7a19 19 0 0 1-3 4M6 7a21 21 0 0 0-4 5c1 2 5 7 10 7a12 12 0 0 0 5-1M10 10a3 3 0 0 0 4 4")
private val bellIcon = lineIcon("Bell", "M5 16l2-3V9a5 5 0 0 1 10 0v4l2 3v1H5zM10 20a2.5 2.5 0 0 0 4 0")

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ConversationDirectory(
    cards: List<CardRecord>, selected: String?, previews: Map<String, String>, recentTimes: Map<String, Long>,
    unread: Set<String>, onRead: (String, Boolean) -> Unit, onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit, onMain: () -> Unit, onWorkspace: () -> Unit, onSettings: () -> Unit,
    onCreationHistory: (() -> Unit)? = null,
    historyFor: (String) -> List<CardMessage> = { emptyList() },
    onHistoryMatch: (String, Int) -> Unit = { id, _ -> onSelect(id) },
) {
    val context = LocalContext.current
    // 在宽手机上维持头像、文字列和行间留白的比例，平板上沿用手机的上限。
    val width = LocalConfiguration.current.screenWidthDp.coerceIn(360, 448)
    val titleLine = (width * .063f).sp
    val previewLine = (width * .054f).sp
    val titleHeight = with(LocalDensity.current) { titleLine.toDp() }
    val previewHeight = with(LocalDensity.current) { previewLine.toDp() }

    val prefs = remember(context) { context.getSharedPreferences("assistant-directory", Context.MODE_PRIVATE) }
    var layout by remember(prefs) {
        mutableStateOf(Json.decodeFromString<DirectoryLayout>(prefs.getString("layout", null) ?: "{}"))
    }
    fun save(next: DirectoryLayout) {
        layout = next
        prefs.edit().putString("layout", Json.encodeToString(next)).apply()
    }
    fun move(cardId: String, group: String?) {
        val members = if (group == null) layout.membership - cardId else layout.membership + (cardId to group)
        save(layout.copy(membership = members))
    }
    var hiddenView by rememberSaveable { mutableStateOf(false) }
    var headerMenu by remember { mutableStateOf(false) }
    var editTitle by rememberSaveable { mutableStateOf<String?>(null) }
    var editCard by rememberSaveable { mutableStateOf<String?>(null) }
    var editGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var moveOnCreate by rememberSaveable { mutableStateOf<String?>(null) }
    var removeGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var field by rememberSaveable { mutableStateOf("") }
    fun edit(title: String, card: CardRecord? = null, group: String? = null, assign: String? = null) {
        editTitle = title
        editCard = card?.id
        editGroup = group
        moveOnCreate = assign
        field = card?.title ?: group.orEmpty()
    }
    var query by rememberSaveable(hiddenView) { mutableStateOf("") }
    var collapsed by rememberSaveable { mutableStateOf(listOf<String>()) }
    val filter = query.trim()
    val unreadCount = cards.count { it.id in unread && it.id !in layout.hidden }
    var unreadFilter by rememberSaveable { mutableStateOf(false) }
    val onlyUnread = unreadFilter && !hiddenView && unreadCount > 0
    LaunchedEffect(unreadCount == 0) { if (unreadCount == 0) unreadFilter = false }
    val filtering = onlyUnread || filter.isNotEmpty()
    val candidates = cards.filter { (it.id in layout.hidden) == hiddenView && (!onlyUnread || it.id in unread) }
    val matches by remember(filter, candidates, previews, recentTimes, historyFor) {
        derivedStateOf {
            if (filter.isEmpty()) emptyMap() else buildMap<String, DirectoryMatch> {
                for (card in candidates) {
                    val preview = previews[card.id].orEmpty()
                    val verifiedLabel = recentTimes[card.id]?.let(::formatShortTimestamp).orEmpty()
                    val excerpt = preview.matchingExcerpt(filter) ?: verifiedLabel.matchingExcerpt(filter)
                    if (excerpt != null || card.reviewedPhoneTitle.contains(filter, ignoreCase = true) || card.title.contains(filter, ignoreCase = true)) {
                        put(card.id, DirectoryMatch(excerpt ?: preview))
                        continue
                    }
                    val history = historyFor(card.id)
                    for (index in history.indices.reversed()) {
                        val hit = history[index].text.matchingExcerpt(filter) ?: continue
                        put(card.id, DirectoryMatch(hit, index))
                        break
                    }
                }
            }
        }
    }
    val visible = candidates.filter { filter.isEmpty() || it.id in matches }.sortedByDescending { recentTimes[it.id] ?: 0L }
    val sections = buildList<DirectorySection> {
        if (hiddenView) add(DirectorySection("已隐藏的会话", visible)) else {
            val pinned = visible.filter { it.id in layout.pinned }
            if (pinned.isNotEmpty()) add(DirectorySection("置顶", pinned))
            val rest = visible.filter { it.id !in layout.pinned }
            layout.groups.forEach { group -> add(DirectorySection(group, rest.filter { layout.membership[it.id] == group }, group = true)) }
            val other = rest.filter { it.id !in layout.membership }
            if (other.isNotEmpty() || layout.groups.isEmpty() && pinned.isEmpty())
                add(DirectorySection(if (layout.groups.isEmpty()) "卡片会话" else "未分组", other))
        }
    }
    BackHandler(enabled = query.isNotEmpty() || hiddenView || onlyUnread) {
        when {
            query.isNotEmpty() -> query = ""
            hiddenView -> hiddenView = false
            else -> unreadFilter = false
        }
    }
    Column(Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding().imePadding()) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (hiddenView) IconButton(onClick = { hiddenView = false }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回会话", tint = DockColors.Text)
                    }
                    Text(if (hiddenView) "已隐藏" else "会话", Modifier.weight(1f).padding(start = 8.dp),
                        fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                    if (!hiddenView) {
                        IconButton(onClick = { edit("新建分组") }) {
                            Icon(Icons.Rounded.Add, "新建分组", tint = DockColors.Text)
                        }
                        Box {
                            IconButton(onClick = { headerMenu = true }) { Icon(DockIcons.MoreHoriz, "会话选项", tint = DockColors.Text) }
                            DirectoryMenu(headerMenu, { headerMenu = false }) {
                                if (onCreationHistory != null) {
                                    MenuAction("建卡记录", DockIcons.Conversation) { headerMenu = false; onCreationHistory() }
                                }
                                MenuAction("已隐藏的会话", hiddenIcon) { headerMenu = false; hiddenView = true }
                            }
                        }
                    }
                }
                if (!hiddenView) {
                    if (!filtering) Box(Modifier.fillMaxWidth().padding(bottom = 20.dp), contentAlignment = Alignment.Center) {
                        Column(Modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onMain)
                            .padding(horizontal = 24.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            BotAvatar("carddock:main", Modifier.size((width * .30f).dp), active = selected == null)
                            Text("主对话", Modifier.padding(top = 3.dp), color = DockColors.Text,
                                fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            if (filtering && sections.all { it.cards.isEmpty() }) item {
                Text("没有匹配的会话", Modifier.padding(16.dp), color = DockColors.Muted)
            }
            sections.forEach { (label, members, isGroup) ->
                val sectionKey = if (isGroup) "group:$label" else "section:$label"
                val folded = sectionKey in collapsed && !filtering
                if (filtering && members.isEmpty()) return@forEach
                item {
                    var menu by remember(label) { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().padding(start = 9.dp, end = 4.dp, top = 10.dp).heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clip(CircleShape).clickable(enabled = !filtering) {
                            collapsed = if (folded) collapsed - sectionKey else collapsed + sectionKey
                        }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f, fill = false), color = DockColors.Muted, fontSize = 15.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (folded) Text("  ${members.size}", color = DockColors.Muted, fontSize = 14.sp)
                            if (!filtering) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, if (folded) "展开" else "收起",
                                Modifier.padding(start = 4.dp).size(17.dp).graphicsLayer { rotationZ = if (folded) 0f else 90f }, tint = DockColors.Muted)
                        }
                        if (isGroup) Box {
                            IconButton(onClick = { menu = true }) { Icon(DockIcons.MoreHoriz, "管理分组${label}", Modifier.size(20.dp), tint = DockColors.Muted) }
                            DirectoryMenu(menu, { menu = false }) {
                                MenuAction("重命名分组", renameIcon) { menu = false; edit("重命名分组", group = label) }
                                MenuAction("移除分组", Icons.Rounded.Close) {
                                    menu = false
                                    removeGroup = label
                                }
                            }
                        }
                    }
                    if (!folded && members.isEmpty()) {
                        Text(if (hiddenView) "没有隐藏的会话" else if (isGroup) "暂无会话" else "还没有卡片会话",
                            Modifier.padding(start = 9.dp, top = 2.dp, bottom = 18.dp), color = DockColors.Muted, fontSize = 14.sp)
                    }
                }
                if (!folded) items(members, key = { it.id }) { card ->
                    var menu by remember { mutableStateOf(false) }
                    var moving by remember { mutableStateOf(false) }
                    fun openMenu() { moving = false; menu = true }
                    val match = matches[card.id]
                    val preview = match?.excerpt ?: previews[card.id].orEmpty()
                    val pinnedGroup = if (card.id in layout.pinned && !hiddenView && filter.isEmpty()) layout.membership[card.id] else null
                    val subtitle = listOfNotNull(pinnedGroup, preview.takeIf { it.isNotBlank() }).joinToString(" · ")
                    val isUnread = card.id in unread
                    val hasSecondLine = subtitle.isNotBlank() || isUnread
                    val active = selected == card.id
                    val touch = remember { MutableInteractionSource() }
                    val pressed by touch.collectIsPressedAsState()
                    val scale by animateFloatAsState(if (pressed) .976f else 1f, tween(if (pressed) 80 else 160), label = "会话按压")
                    Row(Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale }.testTag("thread_${card.id}").clip(RoundedCornerShape(16.dp))
                        .background(if (active) DockColors.Raised else Color.Transparent)
                        .combinedClickable(interactionSource = touch, indication = androidx.compose.foundation.LocalIndication.current,
                            onClick = {
                                val index = match?.messageIndex
                                if (index == null) onSelect(card.id) else onHistoryMatch(card.id, index)
                            }, onLongClickLabel = "管理会话", onLongClick = ::openMenu)
                        .padding(start = 11.dp, end = 1.dp).heightIn(min = (width * .214f).dp), verticalAlignment = Alignment.CenterVertically) {
                        BotAvatar(card.id, Modifier.size((width * .145f).dp), active = active)
                        Column(Modifier.weight(1f).padding(start = 14.dp, top = 9.dp, bottom = 9.dp)) {
                            Box(Modifier.heightIn(min = titleHeight), contentAlignment = Alignment.CenterStart) {
                                Text(card.reviewedPhoneTitle, color = DockColors.Text, fontSize = (width * .046f).sp, lineHeight = titleLine,
                                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (hasSecondLine) Box(Modifier.padding(top = 3.dp).heightIn(min = previewHeight), contentAlignment = Alignment.CenterStart) {
                                Text(subtitle, color = DockColors.Muted, fontSize = (width * .040f).sp, lineHeight = previewLine,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Box {
                            val time = recentTimes[card.id]
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(start = 6.dp),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = time?.let(::formatShortTimestamp) ?: "未核验",
                                        fontSize = 12.sp,
                                        color = DockColors.Muted,
                                        maxLines = 1,
                                    )
                                    if (isUnread) Box(
                                        Modifier.size(7.dp).clip(CircleShape).background(DockColors.Mint)
                                            .semantics { contentDescription = "未读" },
                                    )
                                }
                                IconButton(
                                    onClick = ::openMenu,
                                    modifier = Modifier.size(36.dp).semantics { contentDescription = "管理${card.title}" },
                                ) {
                                    Icon(DockIcons.MoreHoriz, null, Modifier.size(18.dp), tint = DockColors.Muted)
                                }
                            }
                            DirectoryMenu(menu, { menu = false }) {
                                if (moving) {
                                    MenuAction("移出分组", DockIcons.Conversation) { menu = false; move(card.id, null) }
                                    layout.groups.forEach { group ->
                                        MenuAction(group, if (layout.membership[card.id] == group) Icons.Rounded.Check else DockIcons.Folder) {
                                            menu = false; move(card.id, group)
                                        }
                                    }
                                    MenuAction("新建分组", Icons.Rounded.Add) { menu = false; edit("新建分组", assign = card.id) }
                                } else if (hiddenView) {
                                    MenuAction("恢复到会话列表", DockIcons.Conversation) {
                                        menu = false; save(layout.copy(hidden = layout.hidden - card.id))
                                    }
                                } else {
                                    val pinned = card.id in layout.pinned
                                    MenuAction(if (pinned) "取消置顶" else "置顶", pinIcon) {
                                        menu = false; save(layout.copy(pinned = if (pinned) layout.pinned - card.id else layout.pinned + card.id))
                                    }
                                    MenuAction("移至分组", DockIcons.Folder, hasNext = true) { moving = true }
                                    MenuAction(if (card.id in unread) "标为已读" else "标为未读", bellIcon) {
                                        menu = false; onRead(card.id, card.id in unread)
                                    }
                                    HorizontalDivider(color = DockColors.Outline)
                                    MenuAction("重命名卡片", renameIcon) { menu = false; edit("重命名卡片", card = card) }
                                    MenuAction("复制对话 ID", copyIcon) {
                                        menu = false
                                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("对话 ID", card.id))
                                        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, "已复制对话 ID", Toast.LENGTH_SHORT).show()
                                    }
                                    HorizontalDivider(color = DockColors.Outline)
                                    MenuAction("从列表隐藏", hiddenIcon) { menu = false; save(layout.copy(hidden = layout.hidden + card.id)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.weight(1f), shape = CircleShape, color = DockColors.Surface, shadowElevation = 2.dp) {
                BasicTextField(query, { query = it }, Modifier.fillMaxWidth().semantics { contentDescription = "搜索会话" },
                    singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = DockColors.Text),
                    decorationBox = { inner ->
                        Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = if (query.isEmpty()) 16.dp else 2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = DockColors.Text)
                            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                                if (query.isEmpty()) Text("搜索", color = DockColors.Muted)
                                inner()
                            }
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "清空搜索") }
                        }
                    })
            }
            if (!hiddenView && unreadCount > 0) Surface(selected = onlyUnread, onClick = { unreadFilter = !onlyUnread },
                shape = CircleShape, color = if (onlyUnread) DockColors.Mint else DockColors.Raised,
                contentColor = if (onlyUnread) Color.White else DockColors.Mint) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onlyUnread) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
                    Text("${unreadCount} 个未读", fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
    removeGroup?.let { group ->
        DockDialog(
            onDismissRequest = { removeGroup = null },
            title = "移除“${group}”？",
            message = "组内会话将回到未分组。",
            confirmText = "移除",
            confirmDestructive = true,
            onConfirm = {
                save(layout.copy(groups = layout.groups - group, membership = layout.membership.filterValues { it != group }))
                removeGroup = null
            },
        )
    }
    editTitle?.let { title ->
        val name = field.trim()
        val duplicate = editCard == null && name != editGroup && name in layout.groups
        val tooLong = editCard != null && name.length > 40
        DockDialog(
            onDismissRequest = { editTitle = null },
            title = title,
            confirmText = "保存",
            confirmEnabled = name.isNotEmpty() && !duplicate && !tooLong,
            onConfirm = {
                val group = editGroup
                val cardId = editCard
                when {
                    cardId != null -> onRename(cardId, name)
                    group != null -> save(layout.copy(groups = layout.groups.map { if (it == group) name else it },
                        membership = layout.membership.mapValues { if (it.value == group) name else it.value }))
                    else -> save(layout.copy(groups = layout.groups + name,
                        membership = moveOnCreate?.let { layout.membership + (it to name) } ?: layout.membership))
                }
                editTitle = null
            },
        ) {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = duplicate || tooLong,
                label = { Text(if (editCard == null) "分组名称" else "卡片名称") },
                supportingText = when {
                    tooLong -> ({ Text("卡片名称最多 40 个字符") })
                    duplicate -> ({ Text("已有同名分组") })
                    else -> null
                },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = DockColors.SurfaceSubtle,
                    focusedContainerColor = DockColors.Surface,
                    unfocusedBorderColor = DockColors.Outline,
                    focusedBorderColor = DockColors.Text,
                ),
            )
        }
    }
}

@Composable
private fun DirectoryMenu(open: Boolean, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = close, modifier = Modifier.widthIn(min = 204.dp),
        shape = RoundedCornerShape(17.dp), containerColor = DockColors.Surface, content = content)
}

@Composable
private fun MenuAction(label: String, icon: ImageVector, modifier: Modifier = Modifier, hasNext: Boolean = false, action: () -> Unit) {
    DropdownMenuItem(modifier = modifier, text = { Text(label, color = DockColors.Text, fontSize = 15.sp) },
        leadingIcon = { Icon(icon, null, Modifier.size(20.dp), tint = DockColors.Muted) },
        trailingIcon = if (hasNext) ({ Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(17.dp), tint = DockColors.Muted) }) else null,
        onClick = action)
}
