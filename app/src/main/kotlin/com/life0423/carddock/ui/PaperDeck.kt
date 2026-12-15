package com.life0423.carddock.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockMotion
import com.life0423.carddock.ui.theme.dockPressable
import com.life0423.carddock.ui.theme.dockSharedContainer
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** 在卡组列表、卡包和对话结果里按首页的规则生成同一幅封面。 */
@Composable
internal fun GroupPortrait(group: CompareGroup, cards: Map<String, CardRecord>, modifier: Modifier) {
    val members = group.memberCardIds.map { id ->
        cards[id]?.let { rememberAppCover(it, includeIcon = false) }?.takeUnless { it.printed }?.art
    }
    DeckPicture(sceneForDeck(group.name, members), members, modifier)
}

/** 混合卡组露出两个不同用途的纸片。只使用卡片的场景插画，不在小封面显示照片、组件或个人读数。 */
@Composable
private fun DeckPicture(art: PaperArt, members: List<PaperArt?>, modifier: Modifier, spread: Float = 0f) {
    val pair = remember(art, members) {
        if (art == PaperArt.Portfolio) members.filterNotNull().distinct().take(2) else emptyList()
    }
    if (pair.size < 2) {
        PaperPicture(art, modifier)
        return
    }
    Box(modifier) {
        PaperPicture(art, Modifier.align(Alignment.BottomCenter).fillMaxSize(.85f))
        // 按收纳袋原画的袋沿裁切，封面缩到列表尺寸仍保持相对位置。
        Box(Modifier.matchParentSize().testTag("deck_inserts").drawWithCache {
            val w = size.width
            val h = size.height
            val rim = Path().apply {
                lineTo(w, 0f)
                lineTo(w, h * .36f)
                quadraticTo(w * .5f, h * .67f, 0f, h * .36f)
                close()
            }
            onDrawWithContent { clipPath(rim) { this@onDrawWithContent.drawContent() } }
        }) {
            pair.forEachIndexed { index, scene ->
                val back = index == 0
                val tint = lerp(Color(0xFFFFFEF8), scene.ink, .09f)
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth(.335f).fillMaxHeight(.55f)
                    .graphicsLayer {
                        rotationZ = if (back) -12f - 6f * spread else 8f + 5f * spread
                        translationX = size.width * if (back) -.423f - spread * .03f else .35f + spread * .04f
                        translationY = size.height * ((if (back) .15f else .24f) - .06f * spread)
                    }
                    .shadow(2.dp, RoundedCornerShape(14)).background(tint),
                    contentAlignment = Alignment.TopCenter) {
                    PaperPicture(scene, Modifier.fillMaxWidth(.92f).aspectRatio(1f)
                        .graphicsLayer { translationY = size.height * .04f })
                }
            }
        }
    }
}

/** 首页露出两层底纸。示例和真实卡组使用同一个可拨动的封面与转场。 */
@Composable
internal fun PaperDeckCover(
    title: String,
    entries: List<DeckEntry>,
    key: String,
    tag: String,
    match: String? = null,
    initialIndex: Int = 0,
    example: Boolean = false,
    footer: (@Composable () -> Unit)? = null,
    open: (Int) -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val spread by animateFloatAsState(if (pressed) 1f else 0f, DockMotion.PressSpring, label = "paper_spread")
    val dark = DockColors.isDark
    // 每个成员都参与主题判断。封面只显示前四个图标，后续成员仅查询名称和类别。
    val visible = entries.take(4)
    val covers = entries.mapIndexed { index, entry ->
        entry.card?.let { rememberAppCover(it, includeIcon = index < visible.size) }
    }
    val scenes = remember(covers) { covers.map { cover -> cover?.art?.takeUnless { cover.printed } } }
    val art = remember(title, scenes) { sceneForDeck(title, scenes) }
    // 扣除网格与封面内边距，四字应用名放不下时，把整行图标移到插图下方。
    val labelWidth = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.fontSize.toDp() } * 4 + 4.dp
    val railWidth = minOf(320.dp, LocalConfiguration.current.screenWidthDp.dp - 52.dp) * .59f
    val belowArt = visible.size == 4 || railWidth < labelWidth * visible.size
    val warm = art == PaperArt.Meal || art == PaperArt.Books
    val shape = RoundedCornerShape(23.dp)
    val card = when {
        dark && warm -> Color(0xFF322B26)
        warm -> Color(0xFFFFF4E4)
        else -> lerp(DockColors.Surface, art.ink, if (dark) .16f else .115f)
    }
    val papers = remember(art, covers) {
        // 混合卡组借用成员颜色；同色时辅以明亮的第二层纸。
        val colors = covers.take(visible.size).filterNotNull().map { it.ink }.distinct()
        when {
            warm -> listOf(Color(0xFFF6C056), Color(0xFFEA795C))
            art == PaperArt.Portfolio && colors.isNotEmpty() -> listOf(
                lerp(colors.getOrElse(1) { Color(0xFFE9B25C) }, Color.White, .24f),
                lerp(colors.first(), art.ink, .25f),
            )
            else -> listOf(lerp(art.ink, Color.White, .45f), art.ink)
        }
    }
    Box(
        // 封面与两张底纸共用一套缩放，收起时不会先露出底纸。
        Modifier.fillMaxWidth().dockSharedContainer(key, deck = true).testTag(tag)
            .clickable(press, indication = null, role = Role.Button, onClickLabel = "展开卡组") { open(initialIndex) },
    ) {
        papers.forEachIndexed { index, color ->
            Box(
                Modifier.matchParentSize().padding(horizontal = (15 - index * 8).dp).padding(
                    top = (6 + index * 8).dp, bottom = 12.dp)
                    .graphicsLayer {
                        rotationZ = if (index == 0) -2.5f - 1.4f * spread else -1f + 1.5f * spread
                        translationY = -spread * 2.dp.toPx()
                    }.background(color.copy(alpha = if (dark) .68f else .96f), shape),
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 23.dp).dockPressable(press, 0.975f)
                .shadow(if (dark) 1.dp else 7.dp, shape, ambientColor = Color(0xFF74543B), spotColor = Color(0xFF725135))
                .clip(shape).background(Brush.linearGradient(listOf(DockColors.Surface, card))),
        ) {
            // 封面只跟随标题和图标的高度，比价栏单独占一行，避免遮住插画。
            Box(Modifier.fillMaxWidth()) {
                if (!belowArt) DeckPicture(art, scenes, Modifier.matchParentSize().wrapContentSize(Alignment.CenterEnd)
                    .offset(x = 12.dp, y = if (art == PaperArt.Portfolio) 0.dp else 6.dp).widthIn(max = 350.dp).fillMaxWidth(.45f).aspectRatio(1f), spread)
                Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 17.dp, bottom = 11.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(DockIcons.Folder, null, Modifier.size(17.dp), tint = DockColors.Text)
                                Text(if (example) "示例卡组" else "卡组 · ${entries.size} 张", style = MaterialTheme.typography.labelLarge,
                                    color = DockColors.Text, fontWeight = FontWeight.Medium)
                            }
                            Text(title, Modifier.fillMaxWidth(if (belowArt) 1f else .60f).padding(top = 6.dp),
                                style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 33.sp,
                                color = DockColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (match != null) Text(match, Modifier.fillMaxWidth(if (belowArt) 1f else .61f), style = MaterialTheme.typography.bodySmall,
                                color = DockColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (belowArt) DeckPicture(art, scenes, Modifier.size(96.dp), spread)
                    }

                    Spacer(Modifier.height(13.dp))
                    DeckRail(visible, selectedIndex = null,
                        modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(if (belowArt) 1f else .59f),
                        onSelect = open, onTap = open)
                }
            }
            if (footer != null) Box(Modifier.padding(start = 18.dp, end = 10.dp)) { footer() }
        }
    }
}

/**
 * 图标按手指与中心的实际距离连续缩放，邻居向外让位。越过系统滑动阈值才接管横移，
 * 让首页纵向滚动和子按钮的点按仍由 Compose 处理。滑动松开只聚焦，不启动来源。
 */
@Composable
internal fun DeckRail(
    entries: List<DeckEntry>,
    selectedIndex: Int?,
    modifier: Modifier = Modifier,
    onTrack: ((Float) -> Unit)? = null,
    onSelect: (Int) -> Unit,
    onTap: (Int) -> Unit,
) {
    val expanded = selectedIndex != null
    val maxColumns = if (expanded && LocalDensity.current.fontScale > 1.25f) 3 else 4
    val rowCount = (entries.size + maxColumns - 1) / maxColumns
    val columns = (entries.size + rowCount - 1) / rowCount
    Column(modifier.testTag(if (expanded) "deck_rail" else "cover_rail"),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        entries.chunked(columns).forEachIndexed { row, items ->
            DeckRailRow(items, row * columns, selectedIndex, onTrack, onSelect, onTap)
        }
    }
}

/** 每行内只处理横向手势。分行保留图标触控面积，纵向交给预览页滚动。 */
@Composable
private fun DeckRailRow(
    entries: List<DeckEntry>,
    start: Int,
    selectedIndex: Int?,
    onTrack: ((Float) -> Unit)?,
    onSelect: (Int) -> Unit,
    onTap: (Int) -> Unit,
) {
    val expanded = selectedIndex != null
    val count = entries.size
    val haptics = LocalHapticFeedback.current
    val select by rememberUpdatedState(onSelect)
    val track by rememberUpdatedState(onTrack)
    var finger by remember { mutableFloatStateOf(0f) }
    var pressing by remember { mutableStateOf(false) }
    val nearest by remember { derivedStateOf { finger.roundToInt() } }
    val pressure by animateFloatAsState(if (pressing) 1f else 0f, DockMotion.PressSpring, label = "dock_press")
    val rail = Modifier.fillMaxWidth().pointerInput(start, count, expanded) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slot = size.width.toFloat() / count
            fun position(x: Float) = (x / slot - 0.5f).coerceIn(0f, count - 1f)
            finger = position(down.position.x)
            pressing = true
            var last = finger.roundToInt()
            var sliding = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || event.changes.size != 1) {
                        if (sliding && expanded) select(start + last)
                        break
                    }
                    val delta = change.position - down.position
                    if (!sliding && abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) > abs(delta.x)) break
                    if (abs(delta.x) > viewConfiguration.touchSlop) sliding = true
                    if (sliding) {
                        change.consume()
                        finger = position(change.position.x)
                        if (change.pressed) track?.invoke(start + finger)
                        val nearest = finger.roundToInt()
                        if (nearest != last) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            last = nearest
                        }
                    }
                    if (!change.pressed) {
                        if (sliding) select(start + last)
                        break
                    }
                }
            } finally {
                pressing = false
            }
        }
    }
    Row(rail, verticalAlignment = Alignment.CenterVertically) {
        entries.forEachIndexed { index, entry ->
            val selected = selectedIndex == start + index
            val resting by animateFloatAsState(
                targetValue = if (selected) .38f else 0f,
                animationSpec = DockMotion.PressSpring, label = "dock_focus",
            )
            Column(
                Modifier.weight(1f)
                    .zIndex(if (pressing && index == nearest) 1f else 0f).semantics { this.selected = selected }
                    .testTag(if (expanded) "member_${entry.id}" else "cover_${entry.id}")
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button,
                        onClickLabel = if (expanded && entry.card != null) "打开卡片" else "选中卡片") {
                        onTap(start + index)
                    }
                    .padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(Modifier.graphicsLayer {
                    // 连续位置只影响绘制层。整行无需在每个手指采样点重新组合与排版。
                    val distance = index - finger
                    val zoom = resting * (1f - pressure) + pressure * exp(-1.48f * distance * distance)
                    val push = pressure * distance.coerceIn(-1f, 1f) * exp(-.39f * distance * distance)
                    scaleX = 1f + zoom * .39f
                    scaleY = scaleX
                    translationY = -zoom * (if (expanded) 14.dp else 9.dp).toPx()
                    translationX = push * 11.dp.toPx()
                }) { DeckIcon(entry, if (expanded) 46.dp else 34.dp) }
                Text(entry.title, color = if (selected) DockColors.Accent else DockColors.Text,
                    style = if (expanded) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** 一次只呈现一张成员卡。分页和滑过图标共享焦点，切换不发起网络读取或刷新。 */
@Composable
internal fun DeckStage(
    entries: List<DeckEntry>,
    initialPage: Int,
    onFocused: (Int) -> Unit = {},
    openMember: ((String) -> Unit)? = null,
) {
    val example = openMember == null
    val window = LocalWindowInfo.current
    val start = initialPage.coerceIn(0, entries.lastIndex)
    // 真实卡组由外层按成员 ID 恢复，避免翻页器自己的旧下标覆盖从比价表选中的来源。
    val pager = if (example) rememberPagerState(start) { entries.size }
        else remember { PagerState(start) { entries.size } }
    if (!example) LaunchedEffect(start) {
        if (pager.currentPage != start) pager.scrollToPage(start)
    }
    val scope = rememberCoroutineScope()
    val focus: (Int) -> Unit = { index -> scope.launch { pager.animateScrollToPage(index) } }
    LaunchedEffect(pager.settledPage) { onFocused(pager.settledPage) }
    HorizontalPager(
        state = pager,
        key = { entries[it].id },
        pageSpacing = 8.dp,
        contentPadding = PaddingValues(horizontal = 18.dp),
        modifier = Modifier.fillMaxWidth().testTag("deck_pages"),
    ) { index ->
        val entry = entries[index]
        val card = entry.card
        val cover = card?.let { rememberAppCover(it) }
        val tint = when {
            cover != null -> lerp(DockColors.Surface, cover.ink, if (DockColors.isDark) .2f else .15f)
            index == 0 -> DockColors.AmberSoft
            index == 1 -> DockColors.ErrorSoft
            else -> DockColors.SuccessSoft
        }
        Surface(
            modifier = Modifier.fillMaxWidth().graphicsLayer {
                val distance = abs((pager.currentPage - index) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                scaleY = 1f - .1f * distance
                alpha = 1f - .27f * distance
                rotationZ = (index - pager.currentPage - pager.currentPageOffsetFraction).coerceIn(-1f, 1f) * 2f
            }.testTag("focus_${entry.id}").cardOrigin(entry.id).albumEdge(entry.id, RoundedCornerShape(24.dp))
                // 在弹层内使用实体键盘时，后台露边的相邻页不能抢走焦点并触发自动翻页。
                .focusProperties { if (!window.isWindowFocused) canFocus = false }
                .then(if (openMember == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = "打开卡片") {
                    openMember(entry.id)
                }),
            shape = RoundedCornerShape(24.dp), color = DockColors.Surface, contentColor = DockColors.Text,
            border = BorderStroke(.7.dp, DockColors.Outline),
        ) {
            Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(DockColors.Surface, tint)))) {
                if (cover != null) {
                    CardPortrait(card, cover, Modifier.matchParentSize().wrapContentSize(Alignment.CenterEnd)
                        .padding(end = 8.dp).widthIn(max = 360.dp).fillMaxWidth(.40f).aspectRatio(1f))
                } else {
                    PaperPicture(PaperArt.Meal, Modifier.matchParentSize().wrapContentSize(Alignment.BottomEnd)
                        .offset(x = 14.dp, y = 12.dp).widthIn(max = 350.dp).fillMaxWidth(.47f).aspectRatio(1f))
                }
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val page = card?.page
                    val kind = when {
                        card == null -> "示例"
                        page?.route != null -> "直达页"
                        page?.url != null -> "网页"
                        page?.widget != null -> "小组件"
                        page != null -> "应用卡"
                        else -> "任务卡"
                    }
                    val textWidth = if (example) .59f else .58f
                    Row(Modifier.fillMaxWidth(if (example) 1f else textWidth), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // 无来源图标的任务已经在右侧展示原插画，标题旁不再重复放一个缩略图。
                        if (card?.coverUri != null || (cover?.printed != true && (card?.templateArt == null || cover?.icon != null))) {
                            DeckIcon(entry, if (example) 42.dp else 32.dp)
                        }
                        val pageNumber = "${index + 1} / ${entries.size}"
                        val compact = LocalDensity.current.fontScale > 1.2f || LocalConfiguration.current.screenWidthDp < 360
                        Text(if (example || compact) pageNumber else "$kind  ·  $pageNumber",
                            color = DockColors.Muted, style = MaterialTheme.typography.labelLarge)
                    }
                    val dot = card?.cardDot()
                    val linked = card?.let { LocalCardSignals.current?.linked(it) }
                    Box(Modifier.fillMaxWidth(textWidth)) {
                        FaceTitle(entry.title, MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), dot)
                    }
                    val summary = when {
                        card == null -> "滑动切换"
                        dot == CardDot.Notification -> card.summaryLine(dot)
                        linked != null -> linked.summaryLine(dot)
                        page?.route != null -> card.routeSubtitle ?: "直达此页  ›"
                        card.snapshot != null -> card.summaryLine(dot)
                        page?.url != null -> android.net.Uri.parse(page.url).host.orEmpty()
                        page?.widget != null -> page.widget?.appName.orEmpty()
                        page != null -> "打开应用  ›"
                        else -> "查看详情  ›"
                    }
                    Text(summary, Modifier.fillMaxWidth(textWidth), style = MaterialTheme.typography.bodyMedium,
                        color = if (example) DockColors.Muted else DockColors.Accent, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    DeckRail(entries, pager.currentPage, Modifier.fillMaxWidth().padding(top = 8.dp),
        // 在两个图标之间也连续翻动上方卡片，松开后才吸附到最近的一张。
        onTrack = { position ->
            val offset = position - pager.currentPage - pager.currentPageOffsetFraction
            val width = pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing
            pager.dispatchRawDelta(offset * width)
        },
        onSelect = focus, onTap = { index ->
            if (openMember == null) focus(index) else scope.launch {
                pager.scrollToPage(index)
                openMember(entries[index].id)
            }
        })
}

@Composable
internal fun LunchExamplePreview(initialPage: Int, onClose: () -> Unit, hasGroup: Boolean, onContinue: () -> Unit) {
    PreviewWindow("今天吃什么", onClose, modifier = Modifier.dockSharedContainer("lunch_example", deck = true)) {
        Text("示例卡组", color = DockColors.Amber, style = MaterialTheme.typography.labelLarge)
        DeckStage(lunchExample, initialPage)
        PracticePrices()
        Text("按住图标滑动，或记两笔到手价看差额。", style = MaterialTheme.typography.bodyLarge,
            color = DockColors.Text)
        Text("示例不会打开应用。下拉顶部可收起，离开后清空练习价格。",
            color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("example_create"),
            shape = RoundedCornerShape(16.dp)) { Text(if (hasGroup) "打开已建卡组" else "用我的应用建一组") }
    }
}
