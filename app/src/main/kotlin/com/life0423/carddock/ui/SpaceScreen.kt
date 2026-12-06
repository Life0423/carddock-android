package com.life0423.carddock.ui

import android.content.ComponentName
import androidx.compose.ui.platform.LocalContext
import com.life0423.carddock.platform.mika.nativePreviewUnavailableReason
import com.life0423.carddock.platform.routes.AppControlActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.clickable
import com.life0423.carddock.platform.mika.NativeLiveCover
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageFieldTarget
import kotlinx.serialization.json.Json
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.R
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.ui.theme.DockColors

/** 置顶区只认手动置顶的卡片。对比组从同一份卡片列表读取成员及结果。 */
@Composable
internal fun SpaceScreen(
    state: PrototypeState,
    actions: PrototypeActions,
    onCreatePage: () -> Unit,
    onRoute: (String, String) -> Unit,
    onBrowseTemplates: () -> Unit,
    onOpenCard: (String) -> Unit,
    onOpenGroup: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var directions by rememberSaveable { mutableStateOf(false) }
    var grouping by rememberSaveable { mutableStateOf(false) }
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(expandedId) {
        val id = expandedId ?: return@LaunchedEffect
        val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "card:$id" }
        if (item != null) gridState.animateScrollToItem(item.index)
    }
    BackHandler(expandedId != null) { expandedId = null }
    val byId = remember(state.cards) { state.cards.associateBy { it.id } }
    val groupedIds = state.groups.flatMap { it.memberCardIds }.toSet()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(R.drawable.carddock_logo), null, Modifier.size(32.dp))
            Text("卡坞", Modifier.weight(1f), fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
            IconButton({
                searchOpen = !searchOpen
                if (!searchOpen) query = ""
            }) {
                Icon(if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                    if (searchOpen) "关闭搜索" else "搜索卡片")
            }
            Box {
                Button({ creating = true }, Modifier.testTag("open_creator"), contentPadding = PaddingValues(horizontal = 14.dp)) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("建卡")
                }
                DropdownMenu(creating, { creating = false }) {
                    DropdownMenuItem(text = { Text("创建任务卡") }, onClick = {
                        creating = false
                        actions.openCreator(null)
                    }, modifier = Modifier.testTag("create_card"))
                    DropdownMenuItem(text = { Text("保存页面") }, onClick = {
                        creating = false
                        onCreatePage()
                    }, modifier = Modifier.testTag("create_page"))
                    DropdownMenuItem(text = { Text("规划路线") }, onClick = { creating = false; directions = true })
                    DropdownMenuItem(text = { Text("创建对比组") }, onClick = {
                        creating = false
                        grouping = true
                    }, modifier = Modifier.testTag("create_group"))
                }
            }
        }
        if (searchOpen) {
            val focus = remember { FocusRequester() }
            BackHandler { query = ""; searchOpen = false }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth()
                .padding(horizontal = 20.dp).focusRequester(focus).testTag("space_search"),
                label = { Text("搜索卡片、组或结果") }, singleLine = true,
                shape = RoundedCornerShape(16.dp))
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
        SpaceCategories("cards", state.cards.associate { it.id to it.title },
            assignments = state.cards.mapNotNull { card -> card.category?.let { card.id to it } }.toMap(),
            onAssign = actions.setCategory) { visibleIds ->
            val inCategory = state.cards.filter { visibleIds == null || it.id in visibleIds }
            val matchingCards = inCategory.filter { card ->
                card.title.contains(query.trim(), ignoreCase = true) ||
                    card.snapshot?.fields.orEmpty().any { it.value.contains(query.trim(), ignoreCase = true) }
            }
            val matchingIds = matchingCards.map { it.id }.toSet()
            val pinned = matchingCards.filter { it.pinOrder != null }.sortedBy { it.pinOrder }
            val singles = matchingCards.filter { it.id !in groupedIds && it.pinOrder == null }
            val groups = state.groups.filter { group ->
                (group.name.contains(query.trim(), ignoreCase = true) && group.memberCardIds.any { byId[it] in inCategory }) ||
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
                        SpaceCard(card, expandedId == card.id,
                            { expandedId = if (expandedId == card.id) null else card.id }) { onOpenCard(card.id) }
                    }
                }
                if (groups.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("对比组") }
                    items(groups, key = { "group:${it.id}" }) { group ->
                        Surface(onClick = { onOpenGroup(group.id) }, modifier = Modifier.testTag("preview_${group.id}"),
                            color = DockColors.Raised, shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.heightIn(min = 142.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Box(Modifier.height(56.dp).fillMaxWidth()) {
                                    group.memberCardIds.take(3).withIndex().toList().asReversed().forEach { (index, id) ->
                                        Surface(Modifier.offset(x = (index * 13).dp, y = (index * 3).dp).size(56.dp, 46.dp),
                                            shape = RoundedCornerShape(8.dp), color = DockColors.Surface,
                                            border = BorderStroke(1.dp, DockColors.Outline)) {
                                            Box(contentAlignment = Alignment.Center) { CardFace(byId.getValue(id), compact = true) }
                                        }
                                    }
                                }
                                Text(group.name, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
                                val hits = group.memberCardIds.filter { it in matchingIds }
                                val members = if (query.isNotBlank() && hits.isNotEmpty())
                                    "匹配：" + hits.joinToString(" · ") { byId.getValue(it).title }
                                else group.memberCardIds.joinToString(" · ") { byId.getValue(it).title }
                                Text("${group.memberCardIds.size} 张卡", style = MaterialTheme.typography.labelSmall)
                                Text(members,
                                    style = MaterialTheme.typography.bodySmall, color = DockColors.Muted,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                        SpaceCard(card, expandedId == card.id,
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
    if (directions) DirectionsCard({ title, url -> directions = false; onRoute(title, url) }, { directions = false })
    if (grouping) GroupEditor(state, state.cards.filter { it.id !in groupedIds }, actions) { grouping = false }
}

@Composable
internal fun SpaceHeading(title: String) {
    Text(title, Modifier.padding(top = 8.dp), fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold)
}

internal fun CardRecord.livePackage(): String? = when (val source = rule?.sourceId) {
    CAINIAO_PACKAGE, MEITUAN_PACKAGE, FANQIE_PACKAGE -> source
    LUNCH_SOURCE -> MEITUAN_PACKAGE
    else -> null
}

@Composable
private fun SpaceCard(card: CardRecord, expanded: Boolean,
                      onExpand: () -> Unit, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val route = remember(card.page, card.rule) {
        card.page?.route ?: card.rule?.takeIf { it.sourceId == PAGE_FIELD_SOURCE }?.let {
            Json.decodeFromString<PageFieldTarget>(it.targetKey).route
        }
    }
    val appPackage = route?.packageName ?: card.livePackage()
    val url = card.page?.url
    val context = LocalContext.current
    val control = card.page?.controlActivity?.let(ComponentName::unflattenFromString)
    val touch = control != null && nativePreviewUnavailableReason() == null
    val live = card.coverUri == null && (url != null || appPackage != null)
    val tag = Modifier.testTag("preview_${card.id}")
    Surface(modifier = Modifier.fillMaxWidth().then(if (live) Modifier else tag.clickable(onClick = onOpen)),
        color = DockColors.Surface, shape = shape, border = BorderStroke(1.dp, DockColors.Outline)) {
        Column {
            val ratio = when {
                expanded -> .68f
                live && appPackage != null -> .92f
                else -> 1.35f
            }
            Box(Modifier.fillMaxWidth().aspectRatio(ratio)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(DockColors.Raised), contentAlignment = Alignment.Center) {
                when {
                    control != null -> TextButton({
                        val intent = if (touch) context.controlPreviewIntent(control, card.id)
                            else AppControlActivity.intent(context, control, card.title)
                        context.startActivity(intent)
                    }, Modifier.testTag("control_face_${card.id}")) {
                        Text(if (touch) "卡内触控" else "分屏操作")
                    }
                    live && appPackage != null -> NativeLiveCover(card.id, route, Modifier.fillMaxSize(), appPackage, expanded)
                    live && url != null -> WebLiveCover(url, Modifier.fillMaxSize())
                    else -> CardFace(card)
                }
            }
            Row(Modifier.fillMaxWidth().then(if (live) Modifier.testTag("details_${card.id}")
                .clickable(onClickLabel = "查看详情", onClick = onOpen) else Modifier)
                .padding(start = 12.dp, end = if (live) 2.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(card.title, Modifier.weight(1f).padding(vertical = 12.dp),
                    fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (live) IconButton(onExpand, tag) {
                    if (expanded) Icon(Icons.Rounded.Close, "收起", Modifier.size(18.dp), tint = DockColors.Muted)
                    else Icon(painterResource(R.drawable.ic_expand_card), "放大", Modifier.size(18.dp), tint = DockColors.Muted)
                }
            }
            if (card.page == null) Column(Modifier.fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val phase = card.latestPhase()
                val pendingResult = phase != RunPhase.IDLE && phase != RunPhase.SUCCEEDED
                if (pendingResult) StatusBadge(phase)
                card.snapshot?.fields?.firstOrNull()?.let { field ->
                    Text("${field.label} · ${field.value}", style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val source = when {
                    card.rule?.sourceId?.startsWith("demo.") == true -> "演示"
                    else -> card.resultSource()
                }
                val timestamp = card.snapshot?.fetchedAt?.let {
                    if (pendingResult && card.snapshot != null) "上次成功 ${formatShortTimestamp(it)}" else formatShortTimestamp(it)
                }
                val metadata = listOfNotNull(source.takeIf { it.isNotBlank() }, timestamp).joinToString(" · ")
                if (metadata.isNotEmpty()) Text(metadata, fontSize = 13.sp, lineHeight = 18.sp, color = DockColors.Muted)
            }
        }
    }
}

/** 首页单卡和组封面共用同一图片来源。 */
@Composable
private fun CardFace(card: CardRecord, compact: Boolean = false) {
    val sourcePhoto = if (card.coverUri == null) lunchPhotoUrl(card.rule, card.snapshot?.fields) else null
    val cover = if (sourcePhoto != null) rememberLunchPhoto(sourcePhoto) else rememberCover(card.coverUri)
    val demoPhoto = if (card.rule?.sourceId?.startsWith("demo.") == true) when (card.kind) {
        TemplateKind.EXPRESS -> R.drawable.demo_parcels
        TemplateKind.DELIVERY -> R.drawable.demo_meal
        TemplateKind.TRAVEL -> R.drawable.demo_canal
        TemplateKind.READING, TemplateKind.PAGE, null -> null
    } else null
    if (cover != null) Image(cover, if (sourcePhoto != null) "首选餐品的美团图片" else "卡片封面", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else if (demoPhoto != null) Image(painterResource(demoPhoto), "演示封面",
        Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else if (card.page != null) {
        val source = card.resultSource()
        Box(Modifier.fillMaxSize().background(DockColors.Blue), contentAlignment = if (compact) Alignment.Center else Alignment.BottomStart) {
            Text(if (compact) source.removePrefix("www.").take(1).uppercase() else source,
                modifier = Modifier.padding(if (compact) 2.dp else 12.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = DockColors.Surface,
                maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
        }
    }
    else Icon(card.kind.icon(), null, Modifier.size(29.dp), tint = DockColors.Mint)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupEditor(
    state: PrototypeState, cards: List<CardRecord>, actions: PrototypeActions, onClose: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val comparisonState = rememberSaveableStateHolder()
    val initialGroups = rememberSaveable { ArrayList(state.groups.map { it.id }) }
    LaunchedEffect(state.groups) { if (state.groups.any { it.id !in initialGroups }) onClose() }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Surface) {
        if (comparing) {
            Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ComparePagePreviews(cards.filter { it.id in selected })
                TextButton({ comparing = false }) { Text("返回选卡") }
                comparisonState.SaveableStateProvider("selection") {
                    CompareWithAssistant(cards.filter { it.id in selected }, initiallyExpanded = true)
                }
            }
        } else Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).imePadding().padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("创建对比组", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            OutlinedTextField(name, { name = it }, label = { Text("对比组名称") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("group_name"), isError = name.trim().length > 30)
            state.notice?.let { Text(it, color = DockColors.Error) }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (cards.size < 2) Text("至少需要两张未分组的卡片。", color = DockColors.Muted)
                cards.forEach { card ->
                    val checked = card.id in selected
                    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                        comparisonState.removeState("selection")
                        selected = if (it) selected + card.id else selected - card.id
                    }.testTag("select_${card.id}").padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KindIcon(card.kind)
                        Text(card.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Checkbox(checked, onCheckedChange = null)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ comparing = true }, enabled = selected.size >= 2, modifier = Modifier.testTag("compare_selected")) {
                    Text("比较所选")
                }
                Button({ actions.createGroup(name, selected) }, enabled = name.trim().length in 1..30 && selected.size >= 2,
                    modifier = Modifier.weight(1f).testTag("save_group")) { Text("保存对比组") }
            }
        }
    }
}
