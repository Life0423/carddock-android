package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.life0423.carddock.platform.mika.NativeHomeThumbnail
import com.life0423.carddock.platform.mika.NativeLiveCover
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageFieldTarget
import kotlinx.serialization.json.Json
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.ui.theme.DockColors

/** 置顶区只认手动置顶的卡片。对比组从同一份卡片列表读取成员及结果。 */
@Composable
internal fun SpaceScreen(
    state: PrototypeState,
    actions: PrototypeActions,
    onCreatePage: () -> Unit,
    onUseOrder: () -> Unit,
    onRoute: (String, String) -> Unit,
    onBrowseTemplates: () -> Unit,
    onOpenCard: (String) -> Unit,
    onOpenGroup: (String) -> Unit,
    onCreateBoard: () -> Unit,
) {
    val phoneContext = androidx.compose.ui.platform.LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var directions by rememberSaveable { mutableStateOf(false) }
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    // Lazy 网格会预组合相邻卡片；只给真正进入可见范围的卡片分配采集机会。
    val visibleKeys by remember(gridState) { derivedStateOf {
        val layout = gridState.layoutInfo
        layout.visibleItemsInfo.filter {
            it.offset.y < layout.viewportEndOffset && it.offset.y + it.size.height > layout.viewportStartOffset
        }.mapTo(mutableSetOf()) { it.key }
    } }
    val foreground = lifecycleState == Lifecycle.State.RESUMED
    LaunchedEffect(expandedId) {
        val id = expandedId ?: return@LaunchedEffect
        val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "card:$id" }
        if (item != null) gridState.animateScrollToItem(item.index)
    }
    BackHandler(expandedId != null) { expandedId = null }
    val byId = remember(state.cards) { state.cards.associateBy { it.id } }
    Column(Modifier.fillMaxSize()) {
        if (searchOpen) {
            val focus = remember { FocusRequester() }
            val closeSearch = { query = ""; searchOpen = false }
            BackHandler(onBack = closeSearch)
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 8.dp).focusRequester(focus).testTag("space_search"),
                label = { Text("搜索卡片、分类、组或结果") }, singleLine = true,
                trailingIcon = { IconButton(closeSearch) { Icon(Icons.Rounded.Close, "关闭搜索") } },
                shape = RoundedCornerShape(16.dp))
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
        SpaceCategories("cards", state.cards.associate { it.id to it.title },
            assignments = state.cards.mapNotNull { card -> card.category?.let { card.id to it } }.toMap(),
            onAssign = actions.setCategory,
            categoryToolbar = { categoryMenu ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(if (searchOpen) Modifier else Modifier.widthIn(max = 96.dp)) { categoryMenu() }
                    if (!searchOpen) {
                        // 整个胶囊共用一个点击入口；只有展开后的文本框接收输入焦点。
                        Surface(onClick = { searchOpen = true },
                            modifier = Modifier.weight(1f).semantics { role = Role.Button },
                            shape = RoundedCornerShape(50), color = DockColors.Raised.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, DockColors.Mint.copy(alpha = 0.14f))) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = DockColors.Text)
                                Text("搜索卡片", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Box {
                            Button({ creating = true }, Modifier.testTag("open_creator"), contentPadding = PaddingValues(horizontal = 14.dp)) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("建卡")
                            }

                        }
                    }
                }
            },
        ) { visibleIds ->
            val inCategory = state.cards.filter { visibleIds == null || it.id in visibleIds }
            val term = query.trim()
            val matchingCards = inCategory.filter { card ->
                card.title.contains(term, ignoreCase = true) || card.category?.contains(term, ignoreCase = true) == true ||
                    card.snapshot?.fields.orEmpty().any { it.value.contains(term, ignoreCase = true) }
            }
            val matchingIds = matchingCards.map { it.id }.toSet()
            val pinned = matchingCards.filter { it.pinOrder != null }.sortedBy { it.pinOrder }
            val singles = matchingCards.filter { it.pinOrder == null }
            val groups = state.groups.filter { group ->
                (group.name.contains(term, ignoreCase = true) && group.memberCardIds.any { byId[it] in inCategory }) ||
                    group.memberCardIds.any { it in matchingIds }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                modifier = Modifier.fillMaxSize().testTag("space_list"),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (pinned.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("置顶") }
                    items(pinned, key = { "card:${it.id}" }, span = { card ->
                        GridItemSpan(if (expandedId == card.id) maxLineSpan else 1)
                    }) { card ->
                        SpaceCard(card, expandedId == card.id, foreground && "card:${card.id}" in visibleKeys,
                            { expandedId = if (expandedId == card.id) null else card.id }) { onOpenCard(card.id) }
                    }
                }
                if (groups.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("看板") }
                    items(groups, key = { "group:${it.id}" }) { group ->
                        Surface(onClick = { onOpenGroup(group.id) }, modifier = Modifier.fillMaxWidth().testTag("preview_${group.id}"),
                            color = DockColors.Surface, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, DockColors.Outline)) {
                            Column {
                                Row(Modifier.fillMaxWidth().aspectRatio(HOME_COVER_RATIO).background(DockColors.Raised),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    group.memberCardIds.take(2).mapNotNull(byId::get).forEach { member ->
                                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                            HomeCardFace(member, compact = true)
                                        }
                                    }
                                }
                                HomeCardCaption(group.name, "${group.memberCardIds.size} 张卡")
                            }
                        }
                    }
                }
                if (singles.isNotEmpty()) {
                    if (groups.isNotEmpty() || pinned.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("我的卡片") }
                    }
                    items(singles, key = { "card:${it.id}" }, span = { card ->
                        GridItemSpan(if (expandedId == card.id) maxLineSpan else 1)
                    }) { card ->
                        SpaceCard(card, expandedId == card.id, foreground && "card:${card.id}" in visibleKeys,
                            { expandedId = if (expandedId == card.id) null else card.id }) { onOpenCard(card.id) }
                    }
                }
                if (pinned.isEmpty() && groups.isEmpty() && singles.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (query.isBlank() && visibleIds == null) "空间里还没有卡片" else "没有匹配的卡片",
                                style = MaterialTheme.typography.titleMedium)
                            if (query.isNotBlank()) TextButton({ query = ""; searchOpen = false }) { Text("清除搜索") }
                            else if (visibleIds == null) TextButton(onBrowseTemplates, Modifier.testTag("browse_templates")) {
                                Text("浏览模板")
                            }
                        }
                    }
                }
            }
        }
    }
    if (creating) CardTemplatePicker(state, actions, dismiss = { creating = false }, onCreated = onOpenCard,
        onUseOrder = onUseOrder, onTrial = { PhoneTools.trial(phoneContext) }, onCreatePage = onCreatePage,
        onDirections = { directions = true }, onCreateBoard = onCreateBoard)
    if (directions) DirectionsCard({ title, url -> directions = false; onRoute(title, url) }, { directions = false })
}

@Composable
internal fun SpaceHeading(title: String, modifier: Modifier = Modifier.padding(top = 8.dp)) {
    Text(title, modifier, fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold)
}

internal fun CardRecord.livePackage(): String? = when (val source = rule?.sourceId) {
    CAINIAO_PACKAGE, MEITUAN_PACKAGE, FANQIE_PACKAGE -> source
    LUNCH_SOURCE -> MEITUAN_PACKAGE
    else -> null
}

@Composable
private fun SpaceCard(card: CardRecord, expanded: Boolean, previewVisible: Boolean,
                      onExpand: () -> Unit, onOpen: () -> Unit) {
    val route = remember(card.page, card.rule) {
        card.page?.route ?: card.rule?.takeIf { it.sourceId == PAGE_FIELD_SOURCE }?.let {
            Json.decodeFromString<PageFieldTarget>(it.targetKey).route
        }
    }
    val appPackage = route?.packageName ?: card.livePackage()
    val url = card.page?.url
    val live = card.coverUri == null && (url != null || appPackage != null)
    val previewTag = Modifier.testTag("preview_${card.id}")
    // 浮层遮挡首页时暂停采集。展开态的操作菜单仍属于当前预览会话。
    val sampleVisible = previewVisible && !expanded && LocalWindowInfo.current.isWindowFocused
    var frameTime by remember(card.id, route, url, appPackage, card.coverUri) { mutableStateOf<Long?>(null) }
    Surface(modifier = Modifier.fillMaxWidth().then(if (live) Modifier else previewTag.clickable(onClick = onOpen)),
        color = DockColors.Surface, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, DockColors.Outline)) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(if (expanded) .68f else HOME_COVER_RATIO)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(DockColors.Raised)
                .then(if (live && !expanded) previewTag.clickable(role = Role.Button, onClickLabel = "展开预览", onClick = onExpand)
                else Modifier), contentAlignment = Alignment.Center) {
                when {
                    live && expanded && previewVisible && appPackage != null ->
                        NativeLiveCover(card.id, route, Modifier.fillMaxSize(), appPackage, true)
                    live && expanded && previewVisible && url != null -> WebLiveCover(url, Modifier.fillMaxSize())
                    // 明确保存的应用页面使用画面；业务任务仍用内容封面，避免把取件码或地址带上首页。
                    live && card.page?.route != null && appPackage != null -> NativeHomeThumbnail(card.id, route, appPackage, sampleVisible,
                        Modifier.fillMaxSize(), { frameTime = it }) { HomeCardFace(card) }
                    live && url != null -> WebHomeThumbnail(url, sampleVisible, Modifier.fillMaxSize(),
                        { frameTime = it }) { HomeCardFace(card) }
                    else -> HomeCardFace(card)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                HomeCardCaption(card.title, card.homeSummary(frameTime),
                    Modifier.weight(1f).then(if (live) Modifier.testTag("details_${card.id}")
                        .clickable(onClickLabel = "查看详情", role = Role.Button, onClick = onOpen) else Modifier))
                if (expanded) IconButton(onExpand, previewTag) { Icon(Icons.Rounded.Close, "收起", tint = DockColors.Muted) }
            }
        }
    }
}

private const val HOME_COVER_RATIO = 1.45f
internal const val HOME_FRAME_INTERVAL_MS = 30_000L

/** 每张卡留同样的两行文字，系统字体变大时跟随行高一起增长。 */
@Composable
private fun HomeCardCaption(title: String, summary: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(summary, color = DockColors.Muted, fontSize = 14.sp, lineHeight = 20.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
