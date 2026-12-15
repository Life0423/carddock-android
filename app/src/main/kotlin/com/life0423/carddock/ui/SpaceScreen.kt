package com.life0423.carddock.ui

import android.appwidget.AppWidgetProviderInfo
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.life0423.carddock.R
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.data.textReadings
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.core.session.groupAppPackage
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.mika.NativeLiveCover
import com.life0423.carddock.platform.mika.nativePreviewUnavailableReason
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockCheckCircle
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockSheetHeader
import com.life0423.carddock.ui.theme.LiveBreathDot
import com.life0423.carddock.ui.theme.LocalSharedTransitionScope
import com.life0423.carddock.ui.theme.dockPressable
import com.life0423.carddock.ui.theme.dockSharedContainer
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.WidgetPage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** 本机视图共用一张背景。切换时，标题栏下面的天色保持不变。 */
@Composable
internal fun Modifier.spaceBackdrop(): Modifier {
    val sky = if (DockColors.isDark) Color(0xFF212B3D) else Color(0xFFE0ECFB)
    return background(Brush.verticalGradient(listOf(sky, DockColors.Background),
        endY = with(LocalDensity.current) { 258.dp.toPx() }))
}

/** 页面横移时只绘制一份标题。图标的开合跟随菜单，切换视图不会重置弹簧。 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AnimatedSpacePages(
    target: SpacePage,
    onSelectSpace: (SpacePage) -> Unit,
    content: @Composable (page: SpacePage, selector: @Composable () -> Unit) -> Unit,
) {
    var choosing by remember(target) { mutableStateOf(false) }
    val mark = rememberDockFanPainter(expanded = choosing)
    val shared = LocalSharedTransitionScope.current
    AnimatedContent(
        targetState = target,
        modifier = Modifier.fillMaxSize().spaceBackdrop(),
        transitionSpec = {
            val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
            (fadeIn(tween(180)) + slideInHorizontally(tween(190)) { dir * it / 16 }) togetherWith
                (fadeOut(tween(120)) + slideOutHorizontally(tween(140)) { -dir * it / 24 })
        },
        label = "space_subpage_transition",
    ) { currentSpace ->
        val pageScope = this
        content(currentSpace) {
            // 退场页只提供共享元素的起点，不再接收点击或被读屏重复播报。
            val isTarget = currentSpace == target
            if (!isTarget && shared == null) return@content
            val title = if (shared == null) Modifier else with(shared) {
                Modifier.sharedElement(rememberSharedContentState("space_title"), pageScope)
            }
            val switchAction = if (isTarget) {
                Modifier.clickable(role = Role.Button, onClickLabel = "切换视图") { choosing = true }
                    .testTag("space_switch")
            } else Modifier.clearAndSetSemantics { }
            Row(
                title.clip(RoundedCornerShape(13.dp)).then(switchAction).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(mark, null, Modifier.size(34.dp))
                Text(if (currentSpace == SpacePage.Cards) stringResource(R.string.app_name) else currentSpace.title,
                    Modifier.weight(1f, fill = false).padding(start = 7.dp),
                    fontSize = 23.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold,
                    color = DockColors.Text, maxLines = 1)
                Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(21.dp), tint = DockColors.Muted)
            }
            DropdownMenu(expanded = isTarget && choosing, onDismissRequest = { choosing = false },
                shape = RoundedCornerShape(20.dp), containerColor = DockColors.Surface) {
                SpacePage.entries.forEach { page ->
                    val active = page == currentSpace
                    DropdownMenuItem(
                        text = { Text(page.title, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) DockColors.Accent else DockColors.Text) },
                        leadingIcon = {
                            val icon = when (page) {
                                SpacePage.Cards -> DockIcons.Layers
                                SpacePage.Groups -> DockIcons.Folder
                                SpacePage.Tasks -> DockIcons.Workflow
                            }
                            Icon(icon, null, Modifier.size(20.dp), tint = if (active) DockColors.Accent else DockColors.Muted)
                        },
                        trailingIcon = { if (active) DockCheckCircle(true) },
                        modifier = Modifier.width(184.dp).testTag("space_${page.name}").semantics { selected = active },
                        onClick = { choosing = false; if (!active) onSelectSpace(page) },
                    )
                }
            }
        }
    }
}

/** 左侧保留视图切换入口，右侧由各页提供搜索、管理和新建操作。 */
@Composable
internal fun SpaceCompactTopBar(
    selector: @Composable () -> Unit,
    searching: Boolean = false,
    onSearchClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 62.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { selector() }
        if (onSearchClick != null) {
            IconButton(onClick = onSearchClick) {
                Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                    if (searching) "关闭搜索" else "搜索卡片", tint = DockColors.Text, modifier = Modifier.size(22.dp))
            }
        }
        trailing?.invoke()
    }
}

/**
 * 空间首页（精密画廊 + 确定性 Bento 布局）：
 * - 分类管理图标并入编辑式子导航行右侧，无自定义分类时彻底消除多余空行；
 * - 网页框选与详情统一参照同一页面尺寸；
 * - 置顶卡、横向框选卡、落单奇数末卡自动全宽，杜绝锯齿与半屏白洞。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpaceScreen(
    state: PrototypeState,
    actions: PrototypeActions,
    webHistory: MutableMap<Pair<String, String>, Bundle>,
    selector: @Composable () -> Unit,
    onCreatePage: (PageEntry) -> Unit,
    onBrowseTemplates: () -> Unit,
    onOpenCard: (String) -> Unit,
    priceBook: PriceBook,
    onOpenGroup: (String, Int, Boolean?) -> Unit,
    onExample: (Int) -> Unit,
    onNewGroup: (String?) -> Unit,
    onCreateTask: () -> Unit,
    onPack: () -> Unit = {},
    onAlbum: () -> Unit = {},
    onStack: (List<String>) -> Unit = {},
    addedAppId: String? = null,
    onAppLocated: () -> Unit = {},
) {
    val album = LocalAlbum.current
    val hasCards = state.cards.isNotEmpty()
    var search by rememberSaveable { mutableStateOf<String?>(null) }
    val query = search.orEmpty()
    LaunchedEffect(hasCards) { if (!hasCards) search = null }
    var creating by remember { mutableStateOf(false) }
    var requestedExpandedId by rememberSaveable { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val density = LocalDensity.current
    val cropStore = LocalViewportCrops.current
    val gridCanScroll by remember(gridState) { derivedStateOf { gridState.canScrollForward || gridState.canScrollBackward } }
    val nativePreviewUnavailable = nativePreviewUnavailableReason()
    val widgets = LocalCoverWidgets.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickWidget = widgets?.let { host ->
        rememberPageWidgetRequest(host) { widgetId, info ->
            val label = info.loadLabel(context.packageManager).orEmpty().ifBlank { info.provider.packageName }
            val appName = try {
                val app = context.packageManager.getApplicationInfo(info.provider.packageName, 0)
                app.loadLabel(context.packageManager).toString()
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                info.provider.packageName
            }
            val page = PageTarget(url = null, verifiedAt = System.currentTimeMillis(),
                widget = WidgetPage(info.provider.packageName, info.provider.className, appName))
            scope.launch {
                val id = withContext(NonCancellable) {
                    actions.saveWidgetPage(label, page).also { cardId ->
                        if (cardId == null) host.host.deleteAppWidgetId(widgetId) else host.bind(cardId, widgetId)
                    }
                }
                if (id != null) onOpenCard(id)
                else android.widget.Toast.makeText(context, "组件卡未保存，请重试。", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    val hasLogisticsCard = remember(state.cards) {
        state.cards.any {
            it.coverUri == null && (it.sourceRoute()?.packageName ?: it.livePackage()) == CAINIAO_PACKAGE
        }
    }
    val logisticsProvider = if (nativePreviewUnavailable != null && hasLogisticsCard) {
        remember(widgets, widgets?.providerRevision) { widgets?.smallLogisticsProvider() }
    } else null
    val widgetIds = widgets?.ids?.toMap().orEmpty()
    val providers = remember(widgets, widgetIds, widgets?.providerRevision) {
        if (widgets == null) emptyMap() else widgetIds.mapNotNull { (cardId, id) ->
            widgets.manager.getAppWidgetInfo(id)?.let { cardId to BoundWidget(widgets, id, it) }
        }.toMap()
    }
    val byId = remember(state.cards) { state.cards.associateBy { it.id } }
    val boundWidgets = remember(providers, byId) {
        providers.filter { (cardId, widget) ->
            val provider = widget.info.provider
            byId[cardId]?.acceptsWidgetCover(provider?.packageName, provider?.className) == true
        }
    }
    val stack = remember(gridState, density) {
        CardStackGesture(gridState, with(density) { 12.dp.toPx() })
    }
    // 与卡内网页的返回历史分层处理，先收起当前卡，下一次返回再退出搜索。
    BackHandler(requestedExpandedId != null || search != null) {
        if (requestedExpandedId != null) requestedExpandedId = null else search = null
    }
    if (creating) {
        AddToDockSheet(
            canPickWidget = pickWidget != null,
            onDismiss = { creating = false },
        ) { action ->
            creating = false
            when (action) {
                CreateAction.Web -> onCreatePage(PageEntry.Web)
                CreateAction.App -> onCreatePage(PageEntry.Application)
                CreateAction.Widget -> pickWidget?.invoke(null)
                CreateAction.Task -> onCreateTask()
                CreateAction.AppGroup -> onNewGroup(null)
            }
        }
    }
    val groupedIds = state.groups.flatMap { it.memberCardIds }.toSet()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SpaceCategories(
            scope = "cards",
            items = state.cards.associate { it.id to it.spaceTitle },
            assignments = state.cards.mapNotNull { card -> card.category?.let { card.id to it } }.toMap(),
            onAssign = actions.setCategory,
            inlineHeader = { manageButton ->
                SpaceCompactTopBar(
                    selector = selector,
                    searching = search != null,
                    onSearchClick = if (hasCards) ({ search = if (search == null) "" else null }) else null,
                    trailing = {
                        manageButton()
                        val interaction = remember { MutableInteractionSource() }
                        Surface(
                            onClick = { creating = true },
                            interactionSource = interaction,
                            modifier = Modifier
                                .size(40.dp)
                                .dockPressable(interaction, pressedScale = 0.92f)
                                .testTag("open_creator"),
                            shape = CircleShape,
                            color = DockColors.Surface,
                            contentColor = DockColors.Text,
                            shadowElevation = 3.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "新建",
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    },
                )
            },
        ) { visibleIds ->
            AnimatedVisibility(
                visible = hasCards && search != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                val focus = remember { FocusRequester() }
                DockSearch(query, { search = it }, "搜索卡片或结果", "space_search",
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp).focusRequester(focus))
                LaunchedEffect(Unit) { focus.requestFocus() }
            }

            val inCategory = state.cards.filter { visibleIds == null || it.id in visibleIds }
            val term = query.trim()
            val matchingCards = inCategory.filter { card ->
                card.matchesCardName(term) ||
                    card.textReadings.any { it.value.contains(term, ignoreCase = true) }
            }

            val matchingIds = matchingCards.map { it.id }.toSet()
            // 收回的卡保留成员关系，主动搜索时仍可找到并打开。
            val onDesk = matchingCards.filter {
                val pinned = it.pinOrder != null
                val grouped = it.id in groupedIds
                val entry = album?.entry(it.id)
                if (term.isNotBlank() && entry?.place == Placement.Stored) true
                else entry?.onDesk(grouped, pinned) ?: (!grouped || pinned)
            }
            // 搜索、分类或归组移走原卡时立即恢复拖叠，清除筛选也不要复活旧的放大状态。
            val expandedId = requestedExpandedId?.takeIf { id ->
                val card = onDesk.firstOrNull { it.id == id } ?: return@takeIf false
                card.coverUri == null && (
                    card.page?.url != null ||
                        (card.page?.widget != null || card.isAppWindowTile) && id in boundWidgets ||
                        nativePreviewUnavailable == null && (card.sourceRoute()?.packageName ?: card.livePackage()) != null
                    )
            }
            LaunchedEffect(expandedId, requestedExpandedId) {
                if (expandedId == null) {
                    requestedExpandedId = null
                } else {
                    val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "card:$expandedId" }
                    if (item != null) gridState.animateScrollToItem(item.index)
                }
            }
            val pinned = onDesk.filter { it.pinOrder != null }.sortedBy { it.pinOrder }
            val singles = onDesk.filter { it.pinOrder == null }
            val groups = state.groups.filter { group ->
                (group.name.contains(term, ignoreCase = true) && group.memberCardIds.any { byId[it] in inCategory }) ||
                    group.memberCardIds.any { it in matchingIds }
            }

            val (appCards, contentSingles) = remember(singles) {
                singles.partition { it.isAppWindowTile }
            }
            val appNeighbors by remember(appCards, boundWidgets.keys, cropStore) { derivedStateOf {
                val fullWidth = boundWidgets.keys.toMutableSet()
                appCards.forEach { card ->
                    if (card.coverUri != null && cropStore?.get(card.id)?.prefersWideCard == true) fullWidth += card.id
                }
                appTileNeighbors(appCards, fullWidth)
            } }
            // 一次性标出刚定位的应用。只重绘边缘，不挪动组件的实际触摸区域。
            var located by remember { mutableStateOf<String?>(null) }
            val emphasis = remember { Animatable(0f) }
            val accent = DockColors.Accent
            LaunchedEffect(located) {
                if (located != null) {
                    emphasis.snapTo(.85f)
                    emphasis.animateTo(0f, tween(1250))
                    located = null
                }
            }
            fun Modifier.showLocation(id: String): Modifier = if (located != id) this else drawWithContent {
                drawContent()
                drawRoundRect(accent.copy(alpha = emphasis.value), cornerRadius = CornerRadius(19.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx()))
            }
            val wideContentIds by remember(contentSingles, cropStore, boundWidgets.keys) { derivedStateOf {
                val explicitWide = contentSingles.filter {
                    it.page?.widget != null && it.id in boundWidgets || cropStore?.get(it.id)?.prefersWideCard == true
                }.map { it.id }.toSet()
                val regular = contentSingles.filterNot { it.id in explicitWide }
                if (regular.size % 2 == 1) explicitWide + regular.last().id else explicitWide
            } }
            val orderedContent = remember(contentSingles, wideContentIds) {
                val pairs = contentSingles.filterNot { it.id in wideContentIds }
                val wides = contentSingles.filter { it.id in wideContentIds }
                pairs + wides
            }
            // 网格标题和卡组也各占一个位置，定位时与下方的网格顺序保持一致。
            LaunchedEffect(addedAppId, pinned, groups.size, appCards, orderedContent) {
                val id = addedAppId ?: return@LaunchedEffect
                val index = buildList<String?> {
                    if (pinned.isNotEmpty()) {
                        add(null)
                        pinned.mapTo(this) { it.id }
                    }
                    repeat(groups.size) { add(null) }
                    for (section in listOf(appCards, orderedContent)) {
                        if (section.isEmpty()) continue
                        if (isNotEmpty()) add(null)
                        section.mapTo(this) { it.id }
                    }
                }.indexOf(id)
                if (index < 0) return@LaunchedEffect
                val layout = gridState.layoutInfo
                val tile = layout.visibleItemsInfo.find { it.key == "card:$id" }
                if (tile == null || tile.offset.y < 0 || tile.offset.y + tile.size.height > layout.viewportEndOffset)
                    gridState.scrollToItem(index)
                located = id
                onAppLocated()
            }

            BoxWithConstraints(Modifier.fillMaxSize()) {
                val top = 4.dp
                val availableHeight = (maxHeight - top).coerceAtLeast(0.dp)
                val availableWidth = constraints.maxWidth - 2 * with(density) { 12.dp.roundToPx() }
                val tileWidth = with(density) { ((availableWidth - 10.dp.roundToPx()) / 2).toDp() }
                val singleColumn = tileWidth - 20.dp < with(density) { 16.sp.toDp() * 6 }
                val captionHeight = rememberSpaceCaptionHeight(
                    contentSingles,
                    if (singleColumn) with(density) { availableWidth.toDp() } else tileWidth,
                    singleColumn,
                    nativePreviewUnavailable == null,
                    logisticsProvider != null,
                    boundWidgets.keys,
                )
                // 组件自己逐帧改变高度。再给相邻卡叠加位移弹簧会遮住表盘，收起时也会拉开空白。
                val followWidget = onDesk.any { it.id in boundWidgets && it.coverUri == null }
                fun LazyGridItemScope.cardMotion() =
                    if (followWidget) Modifier.animateItem(placementSpec = null) else Modifier.animateItem()
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (singleColumn) 1 else 2),
                    state = gridState,
                    modifier = with(stack) {
                        Modifier.fillMaxSize().testTag("space_list")
                            .listen(onDesk.size >= 2 && expandedId == null, byId, onStack)
                    },
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = top, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (pinned.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("置顶") }
                        itemsIndexed(
                            items = pinned,
                            key = { _, it -> "card:${it.id}" },
                            span = { _, _ -> GridItemSpan(maxLineSpan) },
                        ) { _, card ->
                            Box(with(stack) { cardMotion().cardOrigin(card.id).tile(card.id).showLocation(card.id) }) {
                                SpaceCard(
                                    card = card,
                                    wide = true,
                                    availableHeight = availableHeight,
                                    expanded = expandedId == card.id,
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
                    }

                    if (groups.isNotEmpty()) {
                        itemsIndexed(
                            items = groups, key = { _, it -> "group:${it.id}" },
                            span = { _, _ -> GridItemSpan(maxLineSpan) },
                        ) { _, group ->
                            Box(cardMotion()) {
                                val members = group.memberCardIds.mapNotNull { byId[it] }
                                val hits = members.filter { it.id in matchingIds }
                                PaperDeckCover(
                                    title = group.name,
                                    entries = members.map { DeckEntry(it.id, it.spaceTitle, it) },
                                    initialIndex = members.indexOfFirst { it.id in matchingIds }.coerceAtLeast(0),
                                    key = "group_${group.id}", tag = "preview_${group.id}",
                                    match = if (query.isNotBlank() && hits.isNotEmpty()) {
                                        "匹配 " + hits.joinToString(" · ") { it.spaceTitle }
                                    } else null,
                                    footer = {
                                        PriceRoundLink(group, members, priceBook) { onOpenGroup(group.id, it, true) }
                                    },
                                    open = { onOpenGroup(group.id, it, null) },
                                )
                            }
                        }
                    }

                    if (appCards.isNotEmpty()) {
                        if (pinned.isNotEmpty() || groups.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("常用应用") }
                        }
                        itemsIndexed(
                            items = appCards,
                            key = { _, it -> "card:${it.id}" },
                            span = { _, card ->
                                GridItemSpan(if (singleColumn || card.id !in appNeighbors) maxLineSpan else 1)
                            },
                        ) { _, card ->
                            Box(with(stack) { cardMotion().cardOrigin(card.id).tile(card.id).showLocation(card.id) }) {
                                val neighbor = if (singleColumn) null else appNeighbors[card.id]
                                AppCardTile(card, neighbor == null, boundWidgets[card.id], neighbor = neighbor,
                                    availableHeight = availableHeight,
                                    expanded = expandedId == card.id,
                                    onExpand = { requestedExpandedId = if (expandedId == card.id) null else card.id },
                                    onOpen = { onOpenCard(card.id) })
                            }
                        }
                    }

                    if (orderedContent.isNotEmpty()) {
                        if (pinned.isNotEmpty() || groups.isNotEmpty() || appCards.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("全部卡片") }
                        }
                        itemsIndexed(
                            items = orderedContent,
                            key = { _, it -> "card:${it.id}" },
                            span = { _, card ->
                                val isWide = expandedId == card.id || singleColumn || card.id in wideContentIds
                                GridItemSpan(if (isWide) maxLineSpan else 1)
                            },
                        ) { _, card ->
                            val isWide = expandedId == card.id || singleColumn || card.id in wideContentIds
                            Box(with(stack) { cardMotion().cardOrigin(card.id).tile(card.id).showLocation(card.id) }) {
                                SpaceCard(
                                    card = card,
                                    wide = isWide,
                                    availableHeight = availableHeight,
                                    expanded = expandedId == card.id,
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
                    }

                    val firstApp = onDesk.size == 1 && state.cards.singleOrNull()?.groupAppPackage() != null && query.isBlank() &&
                        visibleIds == null && expandedId == null
                    if (!hasCards || firstApp) {
                        item(key = "first_steps", span = { GridItemSpan(maxLineSpan) }) {
                            Column(Modifier.fillMaxWidth()) {
                                if (firstApp && widgets != null && onDesk.first().coverUri == null && onDesk.first().id !in boundWidgets) {
                                    OfferAppWidget(onDesk.first(), widgets)
                                }
                                FirstGroupGuide(firstApp, onExample, onAdd = { creating = true },
                                    onGroup = { onNewGroup(if (firstApp) onDesk.first().id else null) })
                                if (album != null && !album.opened) {
                                    StarterInvitation(onPack, Modifier.padding(top = 12.dp))
                                }
                            }
                        }
                        if (!hasCards) item(span = { GridItemSpan(maxLineSpan) }) {
                            StarterTemplates(state.templates, onBrowseTemplates, actions.openCreator)
                        }

                    } else if (groups.size == 1 && onDesk.isEmpty() && album != null && !album.opened && !album.deferred &&
                        search == null && visibleIds == null && expandedId == null) {
                        item(key = "first_group_pack", span = { GridItemSpan(maxLineSpan) }) {
                            StarterInvitation(onPack)
                        }
                    } else if (onDesk.size == 2 && state.cards.size == 2 && state.groups.isEmpty() &&
                        search == null && visibleIds == null && expandedId == null) {
                        item(key = "stack_hint", span = { GridItemSpan(maxLineSpan) }) {
                            FirstStackHint { onStack((pinned + appCards + orderedContent).map { it.id }) }
                        }
                    } else if (pinned.isEmpty() && groups.isEmpty() && appCards.isEmpty() && orderedContent.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (term.isEmpty() && visibleIds == null && album != null) {
                                    PaperPicture(PaperArt.Letter, Modifier.size(108.dp))
                                    Text("卡片已收进卡册", style = MaterialTheme.typography.titleMedium, color = DockColors.Text)
                                    TextButton(onAlbum) { Text("从卡册取出") }
                                } else Text("没有匹配的卡片", style = MaterialTheme.typography.titleMedium, color = DockColors.Text)
                                if (query.isNotBlank()) {
                                    TextButton({ search = null }) { Text("清除搜索", color = DockColors.Mint) }
                                }
                            }
                        }
                    }
                }
                stack.Preview(byId)
            }
        }
    }

}

@Composable
internal fun SpaceHeading(title: String, count: Int? = null) {
    Text(
        text = title,
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp, top = 4.dp, bottom = 0.dp),
        style = MaterialTheme.typography.labelMedium,
        color = DockColors.Muted,
    )
}

/** 应用卡始终在自己的位置，切换图片只改变卡面，不跟随普通内容卡重新排序。 */
private val CardRecord.isAppWindowTile: Boolean
    get() = page?.let { it.controlActivity != null || it.embeddedActivity != null || it.route != null } == true

/** 记录同排的另一张卡用于对齐标题。组件、框选的宽图和落单应用独占一行。 */
internal fun appTileNeighbors(cards: List<CardRecord>, fullWidth: Set<String>): Map<String, CardRecord> = buildMap {
    var left: CardRecord? = null
    for (card in cards) {
        when {
            card.id in fullWidth -> left = null
            left == null -> left = card
            else -> {
                put(left.id, card)
                put(card.id, left)
                left = null
            }
        }
    }
}

/** 应用卡核对来源包，独立组件卡还需核对原组件类。个人封面始终优先，任务卡沿用菜鸟物流限制。 */
internal fun CardRecord.acceptsWidgetCover(providerPackage: String?, providerClass: String?): Boolean {
    if (coverUri != null || providerPackage == null || providerClass == null) return false
    val target = page
    if (target == null) {
        return providerPackage == CAINIAO_PACKAGE && (sourceRoute()?.packageName ?: livePackage()) == CAINIAO_PACKAGE
    }
    target.widget?.let { return it.packageName == providerPackage && it.className == providerClass }
    return appWidgetSource() == providerPackage
}

/** 组件自行处理触摸，标题栏保留原应用卡入口。未绑定时仍可点按整张卡。 */
@Composable
private fun AppCardTile(card: CardRecord, wide: Boolean, boundWidget: BoundWidget?, availableHeight: Dp, expanded: Boolean,
    onExpand: () -> Unit, onOpen: () -> Unit, neighbor: CardRecord? = null) {
    val interaction = remember { MutableInteractionSource() }
    val widgetPage = card.page?.widget
    val website = card.page?.url
    val subtitle = if (website != null) "网页链接" else widgetPage?.appName ?: card.routeSubtitle ?: if (wide) "打开应用" else null
    val open = Modifier.testTag(if (widgetPage == null) "preview_${card.id}" else "details_${card.id}")
        .clickable(interaction, indication = null, role = Role.Button,
            onClickLabel = if (widgetPage == null && website == null) "打开应用卡" else "查看详情", onClick = onOpen)
    DockCardFrame(
        modifier = Modifier.fillMaxWidth().dockSharedContainer("card_${card.id}").dockPressable(interaction)
            .albumEdge(card.id, RoundedCornerShape(19.dp))
            .then(if (boundWidget == null) open else Modifier),
        shape = RoundedCornerShape(19.dp),
    ) {
        if (boundWidget != null) {
            boundWidget.ResizableCover(card, availableHeight, expanded) { beside ->
                if (beside) {
                    Column(Modifier.fillMaxWidth().then(open).padding(start = 8.dp, end = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                                CardSourceIcon(card, 32.dp)
                            }
                            WidgetZoomButton(card, expanded, onExpand)
                        }
                        AppCoverLabels(card.spaceTitle, subtitle, wide, Modifier.fillMaxWidth().heightIn(min = 48.dp))
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).then(open).heightIn(min = 48.dp).padding(start = 6.dp, top = 10.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CardSourceIcon(card, 31.dp)
                            AppCoverLabels(card.spaceTitle, subtitle, wide, Modifier.weight(1f))
                        }
                        WidgetZoomButton(card, expanded, onExpand)
                    }
                }
            }
        } else {
            val cover = if (website == null) rememberAppCover(card)
                else rememberAppCover(null, card.title, templateArt = PaperArt.Globe)
            AppCoverFace(cover, card.spaceTitle, subtitle, wide, neighbor,
                photo = rememberCover(card.coverUri, maxSide = if (wide) 1200 else 760),
                photoCrop = LocalViewportCrops.current?.get(card.id))
        }
    }
}

/** 有核验结果的通栏任务卡。只有真实保存的字段参与排版，演示标识和核验时间保持可见。 */
@Composable
private fun PaperTaskTile(card: CardRecord, art: PaperArt, fields: List<FieldValue>) {
    val snapshot = requireNotNull(card.snapshot)
    val main = fields.first()
    val detail = fields.drop(1).firstOrNull { it.key != "reviewSummary" }
    val source = if (card.rule?.sourceId?.startsWith("demo.") == true) "演示" else card.resultSource()
    val compact = LocalDensity.current.fontScale > 1.2f
    val tone = if (art == PaperArt.Meal || art == PaperArt.Books) DockColors.AmberSoft else DockColors.AccentSoft
    Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(DockColors.Surface, tone)))
        .padding(start = 18.dp, end = 8.dp, top = 15.dp, bottom = 15.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(card.title, style = MaterialTheme.typography.titleLarge, color = DockColors.Text,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(main.label, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(main.value, fontSize = if (main.value.length <= 8) 28.sp else 20.sp,
                lineHeight = if (main.value.length <= 8) 32.sp else 26.sp,
                fontWeight = FontWeight.Bold, color = DockColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail.value, style = MaterialTheme.typography.bodyMedium,
                color = DockColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(source, formatShortTimestamp(snapshot.fetchedAt)).filter { it.isNotBlank() }.joinToString("  ·  "),
                style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
        }
        PaperPicture(art, Modifier.size(if (compact) 86.dp else 122.dp))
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


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpaceCard(
    card: CardRecord,
    wide: Boolean,
    availableHeight: Dp,
    expanded: Boolean,
    singleColumn: Boolean,
    gridCanScroll: Boolean,
    captionHeight: Dp,
    logisticsProvider: AppWidgetProviderInfo?,
    boundWidget: BoundWidget?,
    nativePreviewUnavailable: String?,
    webHistory: MutableMap<Pair<String, String>, Bundle>,
    viewportCrop: ViewportCrop?,
    onExpand: () -> Unit,
    onOpen: () -> Unit,
) {
    val externalWeb = card.page?.url != null && card.coverUri == null && LocalPageSession.current.value == null
    if (externalWeb || card.isAppWindowTile || card.page?.widget != null && boundWidget != null) {
        AppCardTile(card, wide, boundWidget, availableHeight, expanded, onExpand, onOpen)
        return
    }
    val cardShape = RoundedCornerShape(14.dp)
    val topBleedShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
    val route = remember(card.page, card.rule) { card.sourceRoute() }
    val appPackage = route?.packageName ?: card.livePackage()
    val widgetPage = card.page?.widget
    val url = card.page?.url
    var visibleHost by remember(url, expanded, viewportCrop) { mutableStateOf<String?>(null) }
    var previousPage by remember(url, expanded, viewportCrop) { mutableStateOf<android.webkit.WebView?>(null) }
    val widgets = LocalCoverWidgets.current
    val widget = boundWidget?.info
    val fallback = nativePreviewUnavailable?.takeIf { card.coverUri == null && appPackage != null && widget == null }
    val live = widget == null && card.coverUri == null && fallback == null && (appPackage != null || url != null)
    val hasRouteShortcut = fallback != null && route != null
    val fields = card.textReadings
    val field = fields.firstOrNull()
    val readingTime = card.snapshot?.fetchedAt?.takeIf { field != null && (fallback != null || widget != null && singleColumn) }
    val widgetOffer = logisticsProvider?.takeIf { fallback != null && appPackage == CAINIAO_PACKAGE }
    val tag = Modifier.testTag("preview_${card.id}")
    val hasDemoPhoto = card.rule?.sourceId?.startsWith("demo.") == true && card.kind in setOf(
        TemplateKind.EXPRESS, TemplateKind.DELIVERY, TemplateKind.TRAVEL,
    )
    val hasPersonalPhoto = card.coverUri != null || lunchPhotoUrl(card.rule, card.snapshot?.fields) != null
    val hasSourcePhoto = hasPersonalPhoto || hasDemoPhoto
    val taskArt = if (card.page == null && !hasPersonalPhoto && viewportCrop == null &&
        !expanded && !live && widget == null && fallback == null) {
        card.templateArt ?: remember(card.title) { paperArtFor(card.title) }
    } else null
    val showHeroDataStage = widget == null && !live && fallback == null &&
        wide && card.pinOrder != null && !hasSourcePhoto && field != null
    val showEditorialDataStage = widget == null && !live && fallback == null &&
        !showHeroDataStage && !hasSourcePhoto && card.page == null && field != null
    val interaction = remember { MutableInteractionSource() }
    val cardClickable = !(widget != null || live || hasRouteShortcut)

    DockCardFrame(
        modifier = Modifier
            .fillMaxWidth()
            .dockSharedContainer("card_${card.id}")
            .albumEdge(card.id, cardShape)
            .then(if (cardClickable) Modifier.dockPressable(interaction) else Modifier)
            .then(
                if (cardClickable) {
                    tag.clickable(interactionSource = interaction, indication = null, onClickLabel = "查看详情", onClick = onOpen)
                } else Modifier,
            ),
        shape = cardShape,
    ) {
        val pageHeight = availableHeight.takeIf { expanded && it > 0.dp && widgetPage == null }
        val phase = card.latestPhase()
        val pendingResult = card.refreshPendingAt != null || phase != RunPhase.IDLE && phase != RunPhase.SUCCEEDED
        if (wide && taskArt != null && field != null && !pendingResult) {
            PaperTaskTile(card, taskArt, fields)
            return@DockCardFrame
        }
        val fullBleedHero = showHeroDataStage && !pendingResult && !expanded
        Column(if (pageHeight != null) Modifier.height(pageHeight) else Modifier) {
            val coverSize = when {
                pageHeight != null -> Modifier.weight(1f)
                fullBleedHero -> Modifier.fillMaxWidth().height(152.dp)
                live && url != null && viewportCrop != null ->
                    Modifier.aspectRatio(viewportCrop.webAspect)
                wide -> Modifier.aspectRatio(if (viewportCrop != null) 2.0f else 1.92f)
                else -> Modifier.aspectRatio(1.28f)
            }
            val matteBg = if (fullBleedHero) Color.Transparent else if (widget != null) DockColors.Surface else DockColors.SurfaceSubtle
            val coverShape = if (fullBleedHero) cardShape else topBleedShape
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(coverSize)
                    .clip(coverShape)
                    .background(matteBg),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    widgetPage != null && card.coverUri == null ->
                        Text("重新连接组件", style = MaterialTheme.typography.labelLarge, color = DockColors.Mint)
                    boundWidget != null -> {
                        Row(
                            modifier = Modifier.fillMaxSize().background(DockColors.Surface),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(if (singleColumn) Modifier.fillMaxHeight().aspectRatio(1f) else Modifier.fillMaxSize()) {
                                WidgetCover(boundWidget.widgets, boundWidget.id, boundWidget.info)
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
                    live && url != null -> {
                        val crop = viewportCrop.takeUnless { expanded }
                        WebLiveCover(
                            url = url,
                            modifier = Modifier.fillMaxSize().testTag("web_window_${card.id}"),
                            scrollPage = expanded || !gridCanScroll,
                            // 固定取景只看保存地址。展开浏览时恢复上次读到的页面。
                            history = webHistory.getOrPut(card.id to url) { Bundle() },
                            cardPreview = !expanded,
                            crop = crop,
                            onBackChange = { previousPage = it },
                            onVisiblePage = { view -> visibleHost = view?.url?.let { android.net.Uri.parse(it).host } },
                        )
                    }
                    fallback != null -> {
                        val context = LocalContext.current
                        val accent = card.kind.accent()
                        val openRoute = if (route == null) Modifier else Modifier.testTag("source_${card.id}").clickable(
                            role = Role.Button,
                            onClickLabel = "打开保存的页面",
                        ) { if (card.page?.route != null) onOpen() else context.openRecordedRoute(route) }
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
                    taskArt != null -> PaperPicture(taskArt, Modifier.fillMaxSize().padding(8.dp))
                    else -> CardFace(card, crop = if (expanded) null else viewportCrop)
                }
            }

            if (!fullBleedHero) {
                val splitDate = LocalDensity.current.fontScale >= 1.3f && !expanded && !singleColumn
                val labels = card.spaceCaption(fallback != null, widget != null, singleColumn, expanded, splitDate)
                // 网页浏览时始终显示实际来源。放大后域名与卡名交换位置，同一名称只展示一次。
                val currentHost = visibleHost?.takeIf { live }
                val captionTitle = if (expanded) currentHost ?: card.title else card.title
                val summary = if (currentHost != null) (if (expanded) card.title else currentHost) else labels.summary
                val caption = if (expanded || wide) Modifier else Modifier.heightIn(min = captionHeight)
                Column(
                    caption.then(
                        if (widget != null && !live || hasRouteShortcut) {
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
                        if (live && previousPage != null) WebBackButton(previousPage, Modifier.size(36.dp))
                        else if (live && (url == null || visibleHost != null)) LiveBreathDot()
                        Text(
                            text = captionTitle,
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
                            if (summary != null && !showHeroDataStage && !showEditorialDataStage && summary != captionTitle) {
                                Text(
                                    text = summary,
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
            contentScale = if (card.coverUri?.let { it.startsWith("file:") && "/mika-covers/task-" in it } == true)
                ContentScale.Fit else ContentScale.Crop,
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun GroupEditor(
    state: PrototypeState,
    cards: List<CardRecord>,
    actions: PrototypeActions,
    appGroup: Boolean = false,
    initialSelection: List<String> = emptyList(),
    onFlow: ((List<String>) -> Unit)? = null,
    onPlan: ((List<String>) -> Unit)? = null,
    onSaved: ((String) -> Unit)? = null,
    onClose: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(initialSelection) }
    val ordered = remember(cards, initialSelection) {
        val byId = cards.associateBy { it.id }
        initialSelection.mapNotNull(byId::get) + cards.filterNot { it.id in initialSelection }
    }
    val members = selected.mapNotNull(cards.associateBy { it.id }::get)
    val valid = members.size == selected.size && members.size >= 2
    val needsPlan = members.none { it.textReadings.isNotEmpty() } && nativePreviewUnavailableReason() != null
    val comparisonState = rememberSaveableStateHolder()
    val initialGroups = rememberSaveable { ArrayList(state.groups.map { it.id }) }
    LaunchedEffect(state.groups) {
        val saved = state.groups.firstOrNull { it.id !in initialGroups } ?: return@LaunchedEffect
        if (onSaved != null) onSaved(saved.id) else onClose()
    }
    ModalBottomSheet(
        onDismissRequest = onClose,
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = {
            if (WindowInsets.isImeVisible || LocalConfiguration.current.screenHeightDp < 420) {
                Spacer(Modifier.height(10.dp))
            } else BottomSheetDefaults.DragHandle()
        },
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
                ComparePagePreviews(members)
                TextButton({ comparing = false }) { Text("返回选卡") }
                comparisonState.SaveableStateProvider("selection") {
                    CompareWithAssistant(members, initiallyExpanded = true)
                }
            }
        } else {
            val focus = LocalFocusManager.current
            val short = LocalConfiguration.current.screenHeightDp < 420
            val editingInShortWindow = short && WindowInsets.isImeVisible
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(if (short) 6.dp else 12.dp),
            ) {
                if (!editingInShortWindow) PickerSheetHeader(if (appGroup) "新建卡组" else "选择卡片对比",
                    if (appGroup) PaperArt.Deck else PaperArt.Checklist, enabled = true, onClose = onClose)
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("卡组名称") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    shape = RoundedCornerShape(16.dp),
                    colors = pickerFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("group_name"),
                    isError = name.trim().length > 30,
                )
                state.notice?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
                if (name.trim().length > 30) Text("名称最多 30 个字", color = DockColors.Error,
                    style = MaterialTheme.typography.bodySmall)
                if (editingInShortWindow) return@Column
                if (cards.size < 2) {
                    Text("至少需要两张不同的卡片。", color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(ordered, key = { it.id }) { card ->
                            val position = selected.indexOf(card.id)
                            val press = remember { MutableInteractionSource() }
                            val detail = card.routeSubtitle ?: card.page?.widget?.appName
                                ?: card.page?.url?.let { android.net.Uri.parse(it).host ?: "网页卡" }
                                ?: card.resultSource()
                            Row(
                                Modifier.fillMaxWidth().dockPressable(press).clip(RoundedCornerShape(16.dp))
                                    .background(if (position >= 0) DockColors.AccentSoft else Color.Transparent)
                                    .toggleable(position >= 0, interactionSource = press, indication = null, role = Role.Checkbox) {
                                        comparisonState.removeState("selection")
                                        comparisonState.removeState("selection")
                                        selected = if (it) selected + card.id else selected - card.id
                                    }
                                    .testTag("select_${card.id}").padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CardPortrait(card, rememberAppCover(card), Modifier.size(46.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(card.spaceTitle, style = MaterialTheme.typography.titleMedium, color = DockColors.Text,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (detail.isNotBlank() && detail != card.spaceTitle) {
                                        Text(detail, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                PickerPosition(position)
                            }
                        }
                    }
                }
                if (onFlow != null && valid && members.all { it.rule != null }) {
                    TextButton({ onFlow(selected) }, Modifier.fillMaxWidth().testTag("prepare_flow")) {
                        Icon(DockIcons.Workflow, null, Modifier.size(18.dp))
                        Text("改为顺序流程", Modifier.padding(start = 8.dp))
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!appGroup || initialSelection.isNotEmpty()) OutlinedButton(
                        onClick = {
                            // 两张应用入口还没有可比结果时，先给出可编辑的目标，不发送请求。
                            if (onPlan != null && needsPlan)
                                onPlan(selected)
                            else comparing = true
                        },
                        enabled = valid,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, if (selected.size >= 2) DockColors.OutlineStrong else DockColors.Outline),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("compare_selected"),
                    ) { Text("比较所选", color = if (selected.size >= 2) DockColors.Text else DockColors.Muted) }
                    Button(
                        onClick = { actions.createGroup(name, selected) },
                        enabled = name.trim().length in 1..30 && valid,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_group"),
                    ) {
                        Text(
                            text = if (selected.size >= 2) "保存卡组 (${selected.size})" else "保存卡组",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
