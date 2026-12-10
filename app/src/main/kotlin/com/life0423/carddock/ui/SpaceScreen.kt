package com.life0423.carddock.ui

import android.appwidget.AppWidgetProviderInfo
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.life0423.carddock.R
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.embedding.CardActivityHost
import com.life0423.carddock.platform.mika.NativeLiveCover
import com.life0423.carddock.platform.mika.nativePreviewUnavailableReason
import com.life0423.carddock.platform.routes.AppControlActivity
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockEditorialSubNav
import com.life0423.carddock.ui.theme.DockSheetHeader
import com.life0423.carddock.ui.theme.LiveBreathDot
import com.life0423.carddock.ui.theme.dockPressable
import com.life0423.carddock.ui.theme.dockSharedContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * 空间页顶栏品牌行（永久置顶）：
 * 克制纤细的品牌标题 + 暖纸卡匣矢量标 + 极简搜索与圆形 `+` 主按钮。
 */
@Composable
internal fun SpaceBrandHeaderRow(
    searching: Boolean = false,
    onSearchClick: (() -> Unit)?,
    onCreateClick: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_carddock_mark),
            contentDescription = null,
            modifier = Modifier.size(28.dp),
        )
        Text(
            text = "卡坞",
            modifier = Modifier.weight(1f),
            fontSize = 19.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.3).sp,
            color = DockColors.Text,
        )
        if (onSearchClick != null) {
            IconButton(onClick = onSearchClick, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (!searching) Icons.Rounded.Search else Icons.Rounded.Close,
                    contentDescription = if (!searching) "搜索卡片" else "关闭搜索",
                    tint = DockColors.Text.copy(alpha = 0.76f),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        if (onCreateClick != null) {
            val interaction = remember { MutableInteractionSource() }
            Surface(
                onClick = onCreateClick,
                interactionSource = interaction,
                modifier = Modifier
                    .size(34.dp)
                    .dockPressable(interaction, pressedScale = 0.92f)
                    .testTag("open_creator"),
                shape = CircleShape,
                color = DockColors.Text,
                contentColor = DockColors.Background,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "建卡",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

/**
 * 空间首页（精密画廊 + 确定性 Bento 布局）：
 * - 分类管理图标并入编辑式子导航行右侧，无自定义分类时彻底消除多余空行；
 * - 网页框选通过 CroppedWebViewport 保持 1:1 真实可读字号；
 * - 置顶卡、横向框选卡、落单奇数末卡自动全宽，杜绝锯齿与半屏白洞。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpaceScreen(
    state: PrototypeState,
    actions: PrototypeActions,
    webHistory: MutableMap<Pair<String, String>, Bundle>,
    currentSpace: SpacePage = SpacePage.Cards,
    onSelectSpace: (SpacePage) -> Unit = {},
    onCreatePage: () -> Unit,
    onRoute: (String, String) -> Unit,
    onBrowseTemplates: () -> Unit,
    onOpenCard: (String) -> Unit,
    onOpenGroup: (String) -> Unit,
) {
    val hasCards = state.cards.isNotEmpty()
    var search by rememberSaveable { mutableStateOf<String?>(null) }
    val query = search.orEmpty()
    LaunchedEffect(hasCards) { if (!hasCards) search = null }
    var creating by remember { mutableStateOf(false) }
    var choosingRoute by rememberSaveable { mutableStateOf(false) }
    var directions by rememberSaveable { mutableStateOf(false) }
    var grouping by rememberSaveable { mutableStateOf(false) }
    var requestedExpandedId by rememberSaveable { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val density = LocalDensity.current
    val cropStore = LocalViewportCrops.current
    val expandedHeight by remember(gridState, density) {
        derivedStateOf {
            val layout = gridState.layoutInfo
            with(density) { (layout.viewportSize.height - layout.beforeContentPadding).coerceAtLeast(0).toDp() }
        }
    }
    val gridCanScroll by remember(gridState) { derivedStateOf { gridState.canScrollForward || gridState.canScrollBackward } }
    val nativePreviewUnavailable = nativePreviewUnavailableReason()
    val widgets = LocalCoverWidgets.current
    val hasLogisticsCard = remember(state.cards) {
        state.cards.any {
            it.coverUri == null && (it.sourceRoute()?.packageName ?: it.livePackage()) == CAINIAO_PACKAGE
        }
    }
    val logisticsProvider = if (nativePreviewUnavailable != null && hasLogisticsCard) {
        remember(widgets, widgets?.providerRevision) { widgets?.smallLogisticsProvider() }
    } else null
    val widgetIds = widgets?.ids?.toMap().orEmpty()
    val boundWidgets = remember(widgets, widgetIds, widgets?.providerRevision) {
        widgetIds.mapNotNull { (cardId, id) -> widgets?.manager?.getAppWidgetInfo(id)?.let { cardId to it } }.toMap()
    }
    val byId = remember(state.cards) { state.cards.associateBy { it.id } }
    val expandedId = requestedExpandedId?.takeIf { id ->
        val card = byId[id] ?: return@takeIf false
        card.coverUri == null && (
            card.page?.url != null ||
                card.page?.widget != null && id in boundWidgets ||
                nativePreviewUnavailable == null && (card.sourceRoute()?.packageName ?: card.livePackage()) != null
            )
    }
    LaunchedEffect(expandedId, requestedExpandedId) {
        if (expandedId == null) {
            requestedExpandedId = null
            return@LaunchedEffect
        }
        val id = expandedId
        val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "card:$id" }
        if (item != null) gridState.animateScrollToItem(item.index)
    }
    BackHandler(expandedId != null) { requestedExpandedId = null }
    val groupedIds = state.groups.flatMap { it.memberCardIds }.toSet()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SpaceBrandHeaderRow(
            searching = search != null,
            onSearchClick = if (hasCards) ({ search = if (search == null) "" else null }) else null,
            onCreateClick = { creating = true },
        )
        SpaceCategories(
            scope = "cards",
            items = state.cards.associate { card ->
                val label = if (card.phoneRoute && card.title == card.phoneDefaultTitle) card.reviewedPhoneTitle else card.title
                card.id to label
            },
            assignments = state.cards.mapNotNull { card -> card.category?.let { card.id to it } }.toMap(),
            onAssign = actions.setCategory,
            inlineHeader = { manageButton ->
                DockEditorialSubNav(
                    items = SpacePage.entries.map { it.title },
                    selectedIndex = currentSpace.ordinal,
                    onSelect = { onSelectSpace(SpacePage.entries[it]) },
                    trailing = manageButton,
                )
            },
        ) { visibleIds ->
            AnimatedVisibility(
                visible = hasCards && search != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                val focus = remember { FocusRequester() }
                BackHandler { search = null }
                OutlinedTextField(
                    value = query,
                    onValueChange = { search = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .focusRequester(focus)
                        .testTag("space_search"),
                    placeholder = { Text("搜索卡片、组或结果", color = DockColors.Muted) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, null, tint = DockColors.Muted, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Rounded.Close, "清空搜索", tint = DockColors.Muted, modifier = Modifier.size(17.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = DockColors.Surface,
                        focusedContainerColor = DockColors.Surface,
                        unfocusedBorderColor = DockColors.Outline,
                        focusedBorderColor = DockColors.Text,
                        cursorColor = DockColors.Text,
                    ),
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            }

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

            val wideSingleIds = remember(singles, cropStore) {
                val explicitWide = singles.filter { cropStore?.get(it.id)?.prefersWideCard == true }.map { it.id }.toSet()
                val regular = singles.filterNot { it.id in explicitWide }
                if (regular.size % 2 == 1) explicitWide + regular.last().id else explicitWide
            }
            val routeNumbers = remember(state.cards) {
                val counts = mutableMapOf<String, Int>()
                state.cards.filter { it.phoneRoute && it.title == it.phoneDefaultTitle }.associate { card ->
                    val title = card.reviewedPhoneTitle
                    val number = counts.getOrDefault(title, 0) + 1
                    counts[title] = number
                    card.id to number
                }
            }
            val orderedSingles = remember(singles, wideSingleIds) {
                val pairs = singles.filterNot { it.id in wideSingleIds }
                val wides = singles.filter { it.id in wideSingleIds }
                pairs + wides
            }

            BoxWithConstraints(Modifier.fillMaxSize()) {
                val availableWidth = constraints.maxWidth - 2 * with(density) { 16.dp.roundToPx() }
                val tileWidth = with(density) { ((availableWidth - 12.dp.roundToPx()) / 2).toDp() }
                val singleColumn = tileWidth - 20.dp < with(density) { 16.sp.toDp() * 6 }
                val captionHeight = rememberSpaceCaptionHeight(
                    pinned + singles,
                    if (singleColumn) with(density) { availableWidth.toDp() } else tileWidth,
                    singleColumn,
                    nativePreviewUnavailable == null,
                    logisticsProvider != null,
                    boundWidgets.keys,
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (singleColumn) 1 else 2),
                    state = gridState,
                    modifier = Modifier.fillMaxSize().testTag("space_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (pinned.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("置顶", pinned.size) }
                        itemsIndexed(
                            items = pinned,
                            key = { _, it -> "card:${it.id}" },
                            span = { _, _ -> GridItemSpan(maxLineSpan) },
                        ) { _, card ->
                            SpaceCard(
                                card = card,
                                wide = true,
                                expandedHeight = if (expandedId == card.id) expandedHeight else null,
                                singleColumn = true,
                                gridCanScroll = gridCanScroll,
                                captionHeight = captionHeight,
                                logisticsProvider = logisticsProvider,
                                boundWidget = boundWidgets[card.id],
                                nativePreviewUnavailable = nativePreviewUnavailable,
                                webHistory = webHistory,
                                viewportCrop = cropStore?.get(card.id),
                                onExpand = { requestedExpandedId = if (expandedId == card.id) null else card.id },
                                onOpen = { onOpenCard(card.id) },
                            )
                        }
                    }

                    if (groups.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("对比组", groups.size) }
                        itemsIndexed(
                            items = groups,
                            key = { _, it -> "group:${it.id}" },
                            span = { index, _ ->
                                val isLoneLast = groups.size % 2 == 1 && index == groups.lastIndex
                                GridItemSpan(if (isLoneLast || singleColumn) maxLineSpan else 1)
                            },
                        ) { _, group ->
                            CompareGroupTile(
                                group = group,
                                byId = byId,
                                query = query,
                                matchingIds = matchingIds,
                                onOpen = { onOpenGroup(group.id) },
                            )
                        }
                    }

                    if (orderedSingles.isNotEmpty()) {
                        if (groups.isNotEmpty() || pinned.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("我的卡片", orderedSingles.size) }
                        }
                        itemsIndexed(
                            items = orderedSingles,
                            key = { _, it -> "card:${it.id}" },
                            span = { _, card ->
                                val isWide = expandedId == card.id || singleColumn || card.id in wideSingleIds
                                GridItemSpan(if (isWide) maxLineSpan else 1)
                            },
                        ) { _, card ->
                            val isWide = expandedId == card.id || singleColumn || card.id in wideSingleIds
                            SpaceCard(
                                card = card,
                                wide = isWide,
                                routeNumber = routeNumbers[card.id] ?: 1,
                                expandedHeight = if (expandedId == card.id) expandedHeight else null,
                                singleColumn = isWide,
                                gridCanScroll = gridCanScroll,
                                captionHeight = captionHeight,
                                logisticsProvider = logisticsProvider,
                                boundWidget = boundWidgets[card.id],
                                nativePreviewUnavailable = nativePreviewUnavailable,
                                webHistory = webHistory,
                                viewportCrop = cropStore?.get(card.id),
                                onExpand = { requestedExpandedId = if (expandedId == card.id) null else card.id },
                                onOpen = { onOpenCard(card.id) },
                            )
                        }
                    }

                    if (!hasCards) {
                        // 首屏空态：深墨建筑感 Hero 启动卡 + 一体化紧凑推荐模板列表
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            val interaction = remember { MutableInteractionSource() }
                            val palette = DockColors.palette
                            Surface(
                                onClick = onCreatePage,
                                interactionSource = interaction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .dockPressable(interaction)
                                    .testTag("first_page"),
                                shape = RoundedCornerShape(18.dp),
                                color = Color.Transparent,
                                border = BorderStroke(0.6.dp, DockColors.OutlineStrong),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Brush.linearGradient(listOf(palette.heroDarkStart, palette.heroDarkEnd)))
                                        .padding(horizontal = 20.dp, vertical = 20.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color.White.copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(DockIcons.Layers, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = "保存第一个页面",
                                                style = MaterialTheme.typography.titleLarge,
                                                color = Color.White,
                                            )
                                            Text(
                                                text = "停靠常用网页、微件或应用页面",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.68f),
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(Color.White),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                contentDescription = null,
                                                tint = Color(0xFF151821),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "从模板建卡",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = DockColors.Muted,
                                )
                                TextButton(onBrowseTemplates, Modifier.testTag("browse_templates")) {
                                    Text("全部模板", style = MaterialTheme.typography.labelLarge, color = DockColors.Mint)
                                }
                            }
                        }
                        val starters = state.templates.filter {
                            it.catalogCover in setOf(TemplateCover.Parcels, TemplateCover.Lunch, TemplateCover.Books)
                        }.ifEmpty { state.templates.take(3) }
                        if (starters.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                                    Column {
                                        starters.forEachIndexed { idx, template ->
                                            if (idx > 0) {
                                                HorizontalDivider(Modifier.padding(start = 66.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                            }
                                            val cover = template.catalogCover
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("first_template_${template.id}")
                                                    .clickable { actions.openCreator(template) }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                if (cover != null) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(40.dp)
                                                            .clip(RoundedCornerShape(11.dp))
                                                            .background(cover.paper),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        TemplateIllustration(cover, Modifier.size(26.dp))
                                                    }
                                                } else {
                                                    KindIcon(template.kind, Modifier.size(40.dp))
                                                }
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                    Text(
                                                        text = template.title,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = DockColors.Text,
                                                    )
                                                    val sub = cover?.source ?: if (template.rule.sourceId.startsWith("demo.")) "演示模板" else null
                                                    sub?.let {
                                                        Text(it, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                                    }
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = DockColors.Muted.copy(alpha = 0.65f),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else if (pinned.isEmpty() && groups.isEmpty() && orderedSingles.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("没有匹配的卡片", style = MaterialTheme.typography.titleMedium, color = DockColors.Text)
                                if (query.isNotBlank()) {
                                    TextButton({ search = null }) { Text("清除搜索", color = DockColors.Mint) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        CreateCardActionSheet(
            onDismiss = { creating = false },
            onCreateTask = {
                creating = false
                actions.openCreator(null)
            },
            onCreatePage = {
                creating = false
                onCreatePage()
            },
            onCreateDirections = {
                creating = false
                directions = true
            },
            onCreateGroup = {
                creating = false
                grouping = true
            },
            onChooseRoute = {
                creating = false
                choosingRoute = true
            },
        )
    }

    if (choosingRoute) PhoneTools.Picker(dismiss = { choosingRoute = false }) { id ->
        choosingRoute = false
        onOpenCard(id)
    }
    if (directions) DirectionsCard({ title, url -> directions = false; onRoute(title, url) }, { directions = false })
    if (grouping) GroupEditor(state, state.cards.filter { it.id !in groupedIds }, actions) { grouping = false }
}

@Composable
internal fun SpaceHeading(title: String, count: Int? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 1.dp, start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = DockColors.Muted,
        )
        if (count != null) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelSmall,
                color = DockColors.Muted.copy(alpha = 0.72f),
            )
        }
    }
}

internal fun CardRecord.livePackage(): String? = when (val source = rule?.sourceId) {
    CAINIAO_PACKAGE, MEITUAN_PACKAGE, FANQIE_PACKAGE -> source
    LUNCH_SOURCE -> MEITUAN_PACKAGE
    else -> null
}

internal fun CardRecord.sourceRoute() = page?.route ?: rule?.takeIf { it.sourceId == PAGE_FIELD_SOURCE }?.let {
    Json.decodeFromString<PageFieldTarget>(it.targetKey).route
}

@Composable
private fun CompareGroupTile(
    group: CompareGroup,
    byId: Map<String, CardRecord>,
    query: String,
    matchingIds: Set<String>,
    onOpen: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    DockCardFrame(
        modifier = Modifier
            .fillMaxWidth()
            .dockSharedContainer("group_${group.id}")
            .dockPressable(interaction)
            .testTag("preview_${group.id}")
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen),
        shape = RoundedCornerShape(18.dp),
        containerColor = DockColors.SurfaceSubtle,
    ) {
        Column(
            modifier = Modifier.heightIn(min = 138.dp).padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.height(46.dp).fillMaxWidth()) {
                group.memberCardIds.take(3).withIndex().toList().asReversed().forEach { (index, id) ->
                    Surface(
                        modifier = Modifier
                            .offset(x = (index * 14).dp, y = (index * 3).dp)
                            .size(50.dp, 38.dp),
                        shape = RoundedCornerShape(9.dp),
                        color = DockColors.Surface,
                        border = BorderStroke(0.6.dp, DockColors.OutlineStrong),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            byId[id]?.let { CardFace(it, compact = true) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val hits = group.memberCardIds.filter { it in matchingIds }
                val members = if (query.isNotBlank() && hits.isNotEmpty()) {
                    "匹配：" + hits.joinToString(" · ") { byId[it]?.title.orEmpty() }
                } else {
                    group.memberCardIds.joinToString(" · ") { byId[it]?.title.orEmpty() }
                }
                Text(
                    text = "${group.memberCardIds.size} 张卡 · $members",
                    style = MaterialTheme.typography.bodySmall,
                    color = DockColors.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpaceCard(
    card: CardRecord,
    wide: Boolean,
    expandedHeight: Dp?,
    singleColumn: Boolean,
    gridCanScroll: Boolean,
    captionHeight: Dp,
    logisticsProvider: AppWidgetProviderInfo?,
    boundWidget: AppWidgetProviderInfo?,
    nativePreviewUnavailable: String?,
    webHistory: MutableMap<Pair<String, String>, Bundle>,
    viewportCrop: ViewportCrop?,
    onExpand: () -> Unit,
    onOpen: () -> Unit,
    routeNumber: Int = 1,
) {
    val expanded = expandedHeight != null
    val cardShape = RoundedCornerShape(18.dp)
    val matteShape = RoundedCornerShape(12.dp)
    val route = remember(card.page, card.rule) { card.sourceRoute() }
    val appPackage = route?.packageName ?: card.livePackage()
    val widgetPage = card.page?.widget
    val control = card.page?.controlActivity
    val activityEntry = remember(control, card.page?.embeddedActivity) {
        (control ?: card.page?.embeddedActivity)?.let(android.content.ComponentName::unflattenFromString)
    }
    val url = card.page?.url
    val widgets = LocalCoverWidgets.current
    val widgetId = widgets?.ids?.get(card.id)?.takeIf { card.coverUri == null && (widgetPage != null || appPackage == CAINIAO_PACKAGE) }
    val widget = boundWidget?.takeIf { widgetId != null }
    val fallback = nativePreviewUnavailable?.takeIf { card.coverUri == null && appPackage != null && widget == null }
    val live = widgetPage != null && widget != null ||
        widget == null && card.coverUri == null && fallback == null && (appPackage != null || url != null)
    val hasRouteShortcut = fallback != null && route != null
    val fields = card.snapshot?.fields.orEmpty()
    val field = fields.firstOrNull()
    val readingTime = card.snapshot?.fetchedAt?.takeIf { field != null && (fallback != null || widget != null && singleColumn) }
    val widgetOffer = logisticsProvider?.takeIf { fallback != null && appPackage == CAINIAO_PACKAGE }
    val tag = Modifier.testTag("preview_${card.id}")
    val hasNativeEntrance = activityEntry != null && (card.coverUri == null || control != null)
    val hasDemoPhoto = card.rule?.sourceId?.startsWith("demo.") == true && card.kind in setOf(
        TemplateKind.EXPRESS, TemplateKind.DELIVERY, TemplateKind.TRAVEL,
    )
    val hasSourcePhoto = card.coverUri != null || hasDemoPhoto ||
        lunchPhotoUrl(card.rule, card.snapshot?.fields) != null
    val showHeroDataStage = !hasNativeEntrance && widget == null && !live && fallback == null &&
        wide && card.pinOrder != null && !hasSourcePhoto && field != null
    val showEditorialDataStage = !hasNativeEntrance && widget == null && !live && fallback == null &&
        !showHeroDataStage && !hasSourcePhoto && card.page == null && field != null
    val interaction = remember { MutableInteractionSource() }
    val cardClickable = !(widget != null || live || hasRouteShortcut || hasNativeEntrance)
    val reviewedRouteTile = PhoneTools.available && !wide && !expanded && card.reviewedPhoneResult && !hasSourcePhoto
    val reviewedWebTile = PhoneTools.available && !wide && !expanded && live && url != null && viewportCrop == null
    val reviewedTile = reviewedRouteTile || reviewedWebTile
    var pageTitle by remember(card.id, url) { mutableStateOf<String?>(null) }
    var pageHost by remember(card.id, url) { mutableStateOf<String?>(null) }
    val phoneTarget = if (reviewedRouteTile) fields.firstOrNull { it.key == "target" }?.value.orEmpty() else ""
    val phoneReading = if (reviewedRouteTile) remember(card.snapshot) {
        reviewedReading(fields.first { it.key == "result" }.value, phoneTarget, card.snapshot?.sourceLabel)
    } else null

    DockCardFrame(
        modifier = Modifier
            .fillMaxWidth()
            .dockSharedContainer("card_${card.id}")
            .then(if (cardClickable) Modifier.dockPressable(interaction) else Modifier)
            .then(
                if (cardClickable) {
                    tag.clickable(interactionSource = interaction, indication = null, onClickLabel = "查看详情", onClick = onOpen)
                } else Modifier,
            ),
        shape = cardShape,
    ) {
        val viewportHeight = expandedHeight?.takeIf { it > 0.dp }
        val pageHeight = viewportHeight?.takeIf { widgetPage == null }
        val phase = card.latestPhase()
        val pendingResult = phase != RunPhase.IDLE && phase != RunPhase.SUCCEEDED
        val fullBleedHero = showHeroDataStage && !pendingResult && !expanded
        Column(if (pageHeight != null) Modifier.height(pageHeight) else Modifier) {
            val coverSize = when {
                pageHeight != null -> Modifier.weight(1f)
                viewportHeight != null && widget != null -> Modifier.heightIn(max = viewportHeight).aspectRatio(widget.contentAspect)
                fullBleedHero -> Modifier.fillMaxWidth().height(156.dp)
                reviewedTile -> Modifier.fillMaxWidth().heightIn(min = 110.dp).aspectRatio(1.53f)
                wide -> Modifier.aspectRatio(if (viewportCrop != null) 2.0f else 1.92f)
                else -> Modifier.aspectRatio(1.08f)
            }
            val matteBg = if (fullBleedHero) Color.Transparent else if (widget != null) DockColors.Surface else DockColors.SurfaceSubtle
            val outerPad = if (fullBleedHero) 0.dp else 6.dp
            val coverShape = if (fullBleedHero) cardShape else matteShape
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = outerPad, top = outerPad, end = outerPad, bottom = if (fullBleedHero) 0.dp else 0.dp)
                    .then(coverSize)
                    .clip(coverShape)
                    .background(matteBg)
                    .then(
                        if (live && (url != null || appPackage != null)) {
                            Modifier.border(0.6.dp, DockColors.OutlineStrong, coverShape)
                        } else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    hasNativeEntrance -> {
                        val context = LocalContext.current
                        var icon by remember(activityEntry) { mutableStateOf<ImageBitmap?>(null) }
                        LaunchedEffect(activityEntry) {
                            icon = withContext(Dispatchers.IO) {
                                try {
                                    context.packageManager.getActivityIcon(activityEntry).toBitmap(112, 112).asImageBitmap()
                                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                                    null
                                }
                            }
                        }
                        val touch = control != null && nativePreviewUnavailable == null
                        val action = if (touch) "卡内触控" else if (control != null) "分屏操作" else "在卡坞内操作"
                        if (card.coverUri != null) {
                            CardFace(card, crop = if (expanded) null else viewportCrop)
                        }
                        val tagName = if (control != null) "open_control_" else "open_native_"
                        val onLaunchControl = {
                            context.startActivity(
                                when {
                                    touch -> context.controlPreviewIntent(activityEntry, card.id)
                                    control != null -> AppControlActivity.intent(context, activityEntry, card.title)
                                    else -> CardActivityHost.openIntent(context, activityEntry, card.title)
                                },
                            )
                        }
                        if (wide && card.coverUri == null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag(tagName + card.id)
                                    .clickable(role = Role.Button, onClickLabel = action, onClick = onLaunchControl)
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Surface(
                                    modifier = Modifier.size(50.dp),
                                    shape = RoundedCornerShape(13.dp),
                                    color = DockColors.Surface,
                                    border = BorderStroke(0.6.dp, DockColors.Outline),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        icon?.let { Image(it, null, Modifier.size(34.dp)) }
                                            ?: Icon(DockIcons.Layers, null, Modifier.size(21.dp), tint = DockColors.Text)
                                    }
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = action,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (touch) DockColors.Mint else DockColors.Text,
                                    )
                                    Text(
                                        text = if (touch) "直接操控实时页面" else "并排分屏打开原应用",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DockColors.Muted,
                                    )
                                }
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp), tint = DockColors.Muted)
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag(tagName + card.id)
                                    .clickable(role = Role.Button, onClickLabel = action, onClick = onLaunchControl)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (card.coverUri == null) {
                                    Surface(
                                        modifier = Modifier.size(48.dp),
                                        shape = RoundedCornerShape(13.dp),
                                        color = DockColors.Surface,
                                        border = BorderStroke(0.6.dp, DockColors.Outline),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            icon?.let { Image(it, null, Modifier.size(32.dp)) }
                                                ?: Icon(DockIcons.Layers, null, Modifier.size(21.dp), tint = DockColors.Text)
                                        }
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (touch) DockColors.AccentSoft else DockColors.Surface,
                                    border = BorderStroke(0.6.dp, DockColors.Outline),
                                ) {
                                    Text(
                                        text = action,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (touch) DockColors.Mint else DockColors.Text,
                                    )
                                }
                            }
                        }
                    }
                    widgetPage != null && widget != null && widgets != null && widgetId != null ->
                        WidgetCover(widgets, widgetId, widget, respectMinSize = true)
                    widgetPage != null && card.coverUri == null ->
                        Text("重新连接组件", style = MaterialTheme.typography.labelLarge, color = DockColors.Mint)
                    widget != null && widgets != null && widgetId != null -> {
                        Row(
                            modifier = Modifier.fillMaxSize().background(DockColors.Surface),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(if (singleColumn) Modifier.fillMaxHeight().aspectRatio(1f) else Modifier.fillMaxSize()) {
                                WidgetCover(widgets, widgetId, widget)
                            }
                            if (singleColumn) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clickable(onClickLabel = "查看详情", onClick = onOpen)
                                        .padding(start = 12.dp, end = 14.dp),
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    SourceReading(
                                        label = field?.label ?: if (route != null) "已保存页面" else "核验记录",
                                        value = field?.value ?: route?.targetLabel ?: "尚未核验",
                                        verifiedAt = readingTime,
                                        valueSize = 19.sp,
                                    )
                                }
                            }
                        }
                    }
                    live && appPackage != null -> Box(Modifier.fillMaxSize()) {
                        NativeLiveCover(
                            cardId = card.id,
                            route = route,
                            modifier = Modifier.fillMaxSize(),
                            packageName = appPackage,
                            expanded = expanded,
                            crop = viewportCrop,
                        )
                        if (!expanded) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(18.dp)
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, DockColors.Surface.copy(alpha = 0.88f)))),
                            )
                            LiveWindowCornerBadge(
                                text = if (viewportCrop != null) "已框选" else "实时",
                                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                            )
                        }
                    }
                    live && url != null -> Box(Modifier.fillMaxSize()) {
                        if (expanded) {
                            WebLiveCover(
                                url = url,
                                modifier = Modifier.fillMaxSize(),
                                scrollPage = !gridCanScroll || expanded,
                                history = webHistory.getOrPut(card.id to url) { Bundle() },
                            )
                        } else {
                            CroppedWebViewport(
                                crop = viewportCrop,
                                modifier = Modifier.fillMaxSize(),
                            ) { webMod ->
                                WebLiveCover(
                                    url = url,
                                    modifier = webMod,
                                    scrollPage = !gridCanScroll,
                                    history = webHistory.getOrPut(card.id to url) { Bundle() },
                                    onPageTitle = if (reviewedWebTile) ({ title, currentUrl ->
                                        pageTitle = title
                                        pageHost = currentUrl?.let { android.net.Uri.parse(it).host }
                                    }) else null,
                                )
                            }
                            if (reviewedWebTile) Column(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Transparent,
                                                DockColors.SurfaceSubtle.copy(alpha = 0.92f),
                                                DockColors.SurfaceSubtle,
                                            ),
                                        ),
                                    )
                                    .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = pageTitle?.takeIf(String::isNotBlank) ?: pageHost ?: card.resultSource(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = DockColors.Text,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(DockIcons.Globe, null, tint = DockColors.Muted, modifier = Modifier.size(11.dp))
                                    Text("网页预览", style = MaterialTheme.typography.labelSmall, color = DockColors.Muted)
                                }
                            } else Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(18.dp)
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, DockColors.Surface.copy(alpha = 0.88f)))),
                            )
                            LiveWindowCornerBadge(
                                text = if (viewportCrop != null) "已框选" else "实时",
                                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                            )
                        }
                    }
                    fallback != null -> {
                        val context = LocalContext.current
                        val accent = card.kind.accent()
                        val openRoute = if (route == null) Modifier else Modifier.testTag("source_${card.id}").clickable(
                            role = Role.Button,
                            onClickLabel = "打开保存的页面",
                        ) { context.openRecordedRoute(route) }
                        val face = Modifier
                            .fillMaxSize()
                            .background(lerp(DockColors.SurfaceSubtle, accent, if (DockColors.isDark) 0.10f else 0.05f))
                            .then(openRoute)
                            .padding(14.dp)
                        if (card.page?.route != null && route != null && field == null) {
                            val iconPx = with(LocalDensity.current) { 46.dp.roundToPx() }
                            var appIcon by remember(context, route.packageName, iconPx) { mutableStateOf<ImageBitmap?>(null) }
                            LaunchedEffect(context, route.packageName, iconPx) {
                                appIcon = withContext(Dispatchers.IO) {
                                    val pm = context.packageManager
                                    pm.getLaunchIntentForPackage(route.packageName)?.resolveActivityInfo(pm, 0)
                                        ?.loadIcon(pm)?.toBitmap(iconPx, iconPx)?.asImageBitmap()
                                }
                            }
                            Column(
                                modifier = face,
                                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                appIcon?.let { Image(it, null, Modifier.size(44.dp)) }
                                    ?: Icon(card.kind.icon(), null, Modifier.size(40.dp), tint = accent)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "打开 ${route.appName}",
                                        modifier = Modifier.weight(1f, fill = false),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = DockColors.Text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(painterResource(R.drawable.ic_open_source), null, Modifier.size(13.dp), tint = DockColors.Muted)
                                }
                            }
                        } else {
                            Column(face, verticalArrangement = Arrangement.SpaceBetween) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(card.kind.icon(), null, Modifier.size(15.dp), tint = accent)
                                    Text(
                                        text = route?.let { "打开 ${it.appName}" } ?: card.resultSource(),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (route != null) {
                                        Icon(painterResource(R.drawable.ic_open_source), null, Modifier.size(13.dp), tint = accent)
                                    }
                                }
                                if (wide && fields.size >= 2) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.Bottom,
                                    ) {
                                        Column(Modifier.weight(1.2f)) {
                                            Text(field?.label ?: "核心状态", style = MaterialTheme.typography.labelSmall, color = DockColors.Muted)
                                            Text(
                                                text = field?.value.orEmpty().ifBlank { "待首次核验" },
                                                fontSize = 24.sp,
                                                lineHeight = 28.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = DockColors.Text,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            fields.drop(1).take(2).forEach { extra ->
                                                Text(
                                                    text = "${extra.label} · ${extra.value}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = DockColors.Muted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    SourceReading(
                                        label = field?.label ?: if (route != null) "已保存页面" else "核验结果",
                                        value = field?.value ?: route?.targetLabel ?: "待首次核验",
                                        verifiedAt = readingTime,
                                        valueSize = if (wide) 22.sp else 19.sp,
                                    )
                                }
                            }
                        }
                    }
                    showHeroDataStage -> {
                        val heroField = requireNotNull(field)
                        val palette = DockColors.palette
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.linearGradient(listOf(palette.heroDarkStart, palette.heroDarkEnd)))
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    LiveBreathDot(color = Color(0xFF34D399))
                                    Text(
                                        text = card.resultSource(),
                                        color = Color.White.copy(alpha = 0.72f),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.12f),
                                ) {
                                    Text(
                                        text = heroField.label,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                        color = Color.White.copy(alpha = 0.82f),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            Text(
                                text = heroField.value,
                                color = Color.White,
                                fontSize = 32.sp,
                                lineHeight = 36.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.6).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.12f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = fields.getOrNull(1)?.let { "${card.title} · ${it.value}" } ?: card.title,
                                    color = Color.White.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                card.snapshot?.fetchedAt?.let { ts ->
                                    Text(
                                        text = formatShortTimestamp(ts),
                                        color = Color.White.copy(alpha = 0.55f),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                    phoneReading != null -> {
                        Column(Modifier.fillMaxSize().background(DockColors.AccentSoft).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                            Text("本次结果", style = MaterialTheme.typography.labelMedium, color = DockColors.Accent)
                            if (phoneReading.labels.isNotEmpty()) {
                                Text("${phoneReading.labels.size} 个标签", style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold, color = DockColors.Text)
                            }
                            Text(phoneReading.labels.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: phoneReading.excerpt,
                                style = MaterialTheme.typography.bodySmall, color = DockColors.Muted,
                                maxLines = if (phoneReading.labels.isEmpty()) 3 else 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    showEditorialDataStage -> {
                        val editorialField = requireNotNull(field)
                        val accent = card.kind.accent()
                        val stageTint = if (DockColors.isDark) Color(0xFF1C212C) else Color(0xFFF3F6FB)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(stageTint)
                                .padding(13.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = editorialField.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = editorialField.value,
                                    fontSize = if (wide) 24.sp else 19.sp,
                                    lineHeight = if (wide) 28.sp else 23.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.3).sp,
                                    color = DockColors.Text,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(DockColors.Outline),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.68f)
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(accent),
                                    )
                                }
                            }
                            Text(
                                text = fields.getOrNull(1)?.value ?: card.resultSource(),
                                style = MaterialTheme.typography.bodySmall,
                                color = DockColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    else -> CardFace(card, crop = if (expanded) null else viewportCrop)
                }
            }

            if (!fullBleedHero) {
                val splitDate = LocalDensity.current.fontScale >= 1.3f && !expanded && !singleColumn
                val labels = when {
                    reviewedRouteTile -> SpaceCaption(reviewedSourceName(card.snapshot?.sourceLabel),
                        null, card.snapshot?.let { formatShortTimestamp(it.fetchedAt) }, null)
                    reviewedWebTile -> SpaceCaption(pageHost ?: card.resultSource(), null, null, null)
                    else -> card.spaceCaption(fallback != null, widget != null, singleColumn, expanded, splitDate)
                }
                val caption = when {
                    expanded || wide -> Modifier
                    reviewedTile -> Modifier.heightIn(min = 72.dp)
                    else -> Modifier.heightIn(min = captionHeight)
                }
                val visibleTitle = if (!reviewedRouteTile) card.title
                    else card.reviewedPhoneTitle + if (routeNumber > 1) " · $routeNumber" else ""
                Column(
                    caption.then(
                        if (widget != null && !live || hasRouteShortcut || hasNativeEntrance) {
                            tag.clickable(onClickLabel = "查看详情", onClick = onOpen)
                        } else Modifier,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (live) Modifier.testTag("details_${card.id}").clickable(onClickLabel = "查看详情", onClick = onOpen)
                                else Modifier,
                            )
                            .padding(start = 12.dp, end = if (live) 4.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (live) LiveBreathDot()
                        Text(
                            text = visibleTitle,
                            modifier = Modifier.weight(1f).padding(top = 9.dp, bottom = 3.dp),
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                            color = DockColors.Text,
                            maxLines = if (singleColumn && !expanded) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (live) {
                            IconButton(onClick = onExpand, modifier = tag.size(32.dp)) {
                                if (expanded) {
                                    Icon(Icons.Rounded.Close, "收起", Modifier.size(15.dp), tint = DockColors.Muted)
                                } else {
                                    Icon(painterResource(R.drawable.ic_expand_card), "放大", Modifier.size(15.dp), tint = DockColors.Muted)
                                }
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                        val statusColor = when (phase) {
                            RunPhase.FAILED -> DockColors.Error
                            RunPhase.QUEUED, RunPhase.RUNNING, RunPhase.NEEDS_USER -> DockColors.Amber
                            else -> DockColors.Muted
                        }
                        if (widgetOffer != null && widgets != null) {
                            CainiaoWidgetChoice(
                                card = card,
                                widgets = widgets,
                                provider = widgetOffer,
                                content = { _, bind ->
                                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        labels.actionNote?.let { note ->
                                            Text(
                                                text = note,
                                                modifier = Modifier.align(Alignment.CenterVertically),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (pendingResult) statusColor else DockColors.Muted,
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = bind),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(Icons.Rounded.Add, null, Modifier.size(15.dp), tint = DockColors.Mint)
                                            Text("启用物流组件", style = MaterialTheme.typography.labelLarge, color = DockColors.Mint)
                                        }
                                    }
                                },
                            ) {}
                        } else {
                            if (labels.summary != null && !showHeroDataStage && !showEditorialDataStage && labels.summary != card.title) {
                                Text(
                                    text = labels.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (fallback != null && pendingResult) statusColor else DockColors.Text.copy(alpha = 0.80f),
                                    maxLines = if (expanded) 2 else 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!showHeroDataStage || pendingResult) {
                                val displayStatus = labels.status?.takeUnless { it == card.title && labels.timestamp == null }
                                    ?: if (url != null && labels.status == card.title) "实时网页" else null
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (displayStatus != null) {
                                        Text(
                                            text = displayStatus,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp,
                                            color = if (pendingResult) statusColor else DockColors.Muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (labels.timestamp != null) {
                                        Text(
                                            text = labels.timestamp,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp,
                                            color = DockColors.Muted,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveWindowCornerBadge(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = Color(0xB8111827),
        contentColor = Color.White,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LiveBreathDot(color = Color(0xFF34D399))
            Text(
                text = text,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * 成熟简洁的分组列表建卡弹窗：消除 2×2 方格堆砌与高饱和色圆点，在 150% 大字号下依然舒展从容。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateCardActionSheet(
    onDismiss: () -> Unit,
    onCreateTask: () -> Unit,
    onCreatePage: () -> Unit,
    onCreateDirections: () -> Unit,
    onCreateGroup: () -> Unit,
    onChooseRoute: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Surface,
        contentColor = DockColors.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DockSheetHeader(title = "新建卡片", onClose = onDismiss)
            DockCardFrame(shape = RoundedCornerShape(16.dp), containerColor = DockColors.SurfaceSubtle) {
                Column {
                    CreateActionRow(
                        title = "保存页面",
                        subtitle = "停靠网页、应用操作卡或桌面组件",
                        icon = DockIcons.Globe,
                        tint = DockColors.Mint,
                        tintBg = DockColors.AccentSoft,
                        modifier = Modifier.testTag("create_page"),
                        onClick = onCreatePage,
                    )
                    HorizontalDivider(Modifier.padding(start = 62.dp), thickness = 0.5.dp, color = DockColors.Outline)
                    CreateActionRow(
                        title = "创建任务卡",
                        subtitle = "自动核验快递、外卖或页面数据",
                        icon = DockIcons.Inventory2,
                        tint = DockColors.Success,
                        tintBg = DockColors.SuccessSoft,
                        modifier = Modifier.testTag("create_card"),
                        onClick = onCreateTask,
                    )
                    if (PhoneTools.available) {
                        HorizontalDivider(Modifier.padding(start = 62.dp), thickness = 0.5.dp, color = DockColors.Outline)
                        CreateActionRow(
                            title = "个人路线",
                            subtitle = "从已验证的路线创建并运行",
                            icon = DockIcons.Route,
                            tint = DockColors.Text,
                            tintBg = DockColors.Raised,
                            modifier = Modifier.testTag("create_personal_route"),
                            onClick = onChooseRoute,
                        )
                    }
                    HorizontalDivider(Modifier.padding(start = 62.dp), thickness = 0.5.dp, color = DockColors.Outline)
                    CreateActionRow(
                        title = "规划路线",
                        subtitle = "一键直达实时地图导航",
                        icon = DockIcons.Train,
                        tint = DockColors.Amber,
                        tintBg = DockColors.AmberSoft,
                        onClick = onCreateDirections,
                    )
                    HorizontalDivider(Modifier.padding(start = 62.dp), thickness = 0.5.dp, color = DockColors.Outline)
                    CreateActionRow(
                        title = "创建对比组",
                        subtitle = "将多张卡片按维度并排比对",
                        icon = DockIcons.AutoAwesomeMosaic,
                        tint = DockColors.Text,
                        tintBg = DockColors.Raised,
                        modifier = Modifier.testTag("create_group"),
                        onClick = onCreateGroup,
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateActionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    tintBg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = 62.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(tintBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.SemiBold,
                color = DockColors.Text,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = DockColors.Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
    }
}

@Composable
private fun SourceReading(label: String, value: String, verifiedAt: Long?, valueSize: TextUnit = 19.sp) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (verifiedAt != null) {
            Text(
                text = "上次核验 · ${formatShortTimestamp(verifiedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = DockColors.Muted,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = DockColors.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            fontSize = valueSize,
            lineHeight = valueSize * 1.2f,
            fontWeight = FontWeight.SemiBold,
            color = DockColors.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun CardFace(card: CardRecord, compact: Boolean = false, crop: ViewportCrop? = null) {
    val sourcePhoto = if (card.coverUri == null) lunchPhotoUrl(card.rule, card.snapshot?.fields) else null
    val cover = if (sourcePhoto != null) rememberLunchPhoto(sourcePhoto) else rememberCover(card.coverUri)
    val demoPhoto = if (card.rule?.sourceId?.startsWith("demo.") == true) when (card.kind) {
        TemplateKind.EXPRESS -> R.drawable.demo_parcels
        TemplateKind.DELIVERY -> R.drawable.demo_meal
        TemplateKind.TRAVEL -> R.drawable.demo_canal
        TemplateKind.READING, TemplateKind.PAGE, null -> null
    } else null
    val cropMod = Modifier.fillMaxSize().applyViewportCrop(if (compact) null else crop)
    if (cover != null) {
        Image(
            bitmap = cover,
            contentDescription = if (sourcePhoto != null) "首选餐品的美团图片" else "卡片封面",
            modifier = cropMod,
            contentScale = ContentScale.Crop,
        )
    } else if (demoPhoto != null) {
        Image(
            painter = painterResource(demoPhoto),
            contentDescription = "演示封面",
            modifier = cropMod,
            contentScale = ContentScale.Crop,
        )
    } else if (card.page != null) {
        val source = card.resultSource()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(DockColors.palette.heroDarkStart, DockColors.palette.heroDarkEnd))),
            contentAlignment = if (compact) Alignment.Center else Alignment.BottomStart,
        ) {
            Text(
                text = if (compact) source.removePrefix("www.").take(1).uppercase() else source,
                modifier = Modifier.padding(if (compact) 2.dp else 14.dp),
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                color = Color.White,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Icon(card.kind.icon(), null, Modifier.size(26.dp), tint = card.kind.accent())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupEditor(
    state: PrototypeState,
    cards: List<CardRecord>,
    actions: PrototypeActions,
    onClose: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val comparisonState = rememberSaveableStateHolder()
    val initialGroups = rememberSaveable { ArrayList(state.groups.map { it.id }) }
    LaunchedEffect(state.groups) { if (state.groups.any { it.id !in initialGroups }) onClose() }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Surface,
        contentColor = DockColors.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        if (comparing) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 600.dp)
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DockSheetHeader(
                    title = "对比预览",
                    onBack = { comparing = false },
                    backLabel = "返回选卡",
                    onClose = onClose,
                )
                ComparePagePreviews(cards.filter { it.id in selected })
                comparisonState.SaveableStateProvider("selection") {
                    CompareWithAssistant(cards.filter { it.id in selected }, initiallyExpanded = true)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DockSheetHeader(title = "创建对比组", onClose = onClose)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("输入对比组名称", color = DockColors.Muted) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = DockColors.SurfaceSubtle,
                        focusedContainerColor = DockColors.Surface,
                        unfocusedBorderColor = DockColors.Outline,
                        focusedBorderColor = DockColors.Text,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("group_name"),
                    isError = name.trim().length > 30,
                )
                state.notice?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (cards.size < 2) {
                        Text("至少需要两张未分组的卡片。", color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Surface(
                            color = DockColors.SurfaceSubtle,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.6.dp, DockColors.Outline),
                        ) {
                            Column {
                                cards.forEachIndexed { idx, card ->
                                    if (idx > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = DockColors.Outline)
                                    val checked = card.id in selected
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .toggleable(checked, role = Role.Checkbox) {
                                                comparisonState.removeState("selection")
                                                selected = if (it) selected + card.id else selected - card.id
                                            }
                                            .testTag("select_${card.id}")
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        val displayTitle = if (card.phoneRoute && card.title == card.phoneDefaultTitle) {
                                            card.reviewedPhoneTitle
                                        } else card.title
                                        val tileIcon = when {
                                            card.page?.controlActivity != null -> DockIcons.SplitScreen
                                            card.page?.url != null -> DockIcons.Globe
                                            card.phoneRoute -> DockIcons.Route
                                            else -> card.kind.icon()
                                        }
                                        val tileAccent = if (card.phoneRoute) DockColors.Accent else card.kind.accent()
                                        Surface(
                                            modifier = Modifier.size(36.dp),
                                            color = tileAccent.copy(alpha = if (DockColors.isDark) 0.18f else 0.11f),
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(tileIcon, null, tint = tileAccent, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Text(
                                            text = displayTitle,
                                            modifier = Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Checkbox(checked, onCheckedChange = null)
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { comparing = true },
                        enabled = selected.size >= 2,
                        modifier = Modifier.testTag("compare_selected"),
                    ) { Text("比较所选") }
                    Button(
                        onClick = { actions.createGroup(name, selected) },
                        enabled = name.trim().length in 1..30 && selected.size >= 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_group"),
                    ) { Text("保存对比组") }
                }
            }
        }
    }
}
