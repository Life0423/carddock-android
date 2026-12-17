package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.life0423.carddock.core.session.PrototypeState
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 首页的卡包邀请只提供入口。点开、略过都不会新增任何记录卡。 */
@Composable
internal fun StarterInvitation(open: () -> Unit, modifier: Modifier = Modifier) {
    val album = LocalAlbum.current
    if (album?.deferred == true) return
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = DockColors.Surface, border = BorderStroke(.6.dp, DockColors.Outline)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).testTag("starter_invitation").clickable(role = Role.Button, onClick = open)
                .padding(start = 8.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PackArtwork(0f, Modifier.width(78.dp))
                Column(Modifier.weight(1f)) {
                    Text("拆开初始卡包", color = DockColors.Text, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Text("${Starter.entries.size} 个场景可选", color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
            IconButton({ album?.defer() }) { Icon(Icons.Rounded.Close, "稍后在我的卡包中查看",
                Modifier.size(18.dp), tint = DockColors.Muted) }
        }
    }
}

@Composable
internal fun CollectionHeader(title: String, close: () -> Unit, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        IconButton(close, Modifier.testTag("collection_back")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = DockColors.Text)
        }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold, color = DockColors.Text)
        action()
    }
}

/** 只在当前界面暂留收起前的建议，离开界面后不重放。 */
private class TearingPick(val item: Starter, val face: PackPick) {
    val progress = Animatable(0f)
}

/** 卡包里的每一项都是待配置的建议。激活之后只允许打开真实对象，不能操作已建的卡。 */
@Composable
internal fun StarterPack(
    album: CardAlbum,
    initial: Starter,
    space: PrototypeState,
    onActivate: (Starter) -> Unit,
    onOpen: (Starter, String) -> Unit,
    onTrial: (() -> Unit)?,
    onAlbum: () -> Unit,
    onClose: () -> Unit,
) {
    LaunchedEffect(album) { album.markPackShown() }
    var recovering by rememberSaveable { mutableStateOf(false) }
    var tearing by remember(album) { mutableStateOf<TearingPick?>(null) }
    val broken = Starter.entries.filter { album.pick(it).state == PickState.Broken }
    // 动效期间保持分页数量、位置和原卡面不变，结束后才移除占位并切换到相邻建议。
    val available = Starter.entries.filter { it !in broken || it == tearing?.item }
    var undo by rememberSaveable { mutableStateOf<Starter?>(null) }
    var focus by rememberSaveable { mutableStateOf(initial) }
    LaunchedEffect(tearing) {
        val leaving = tearing ?: return@LaunchedEffect
        leaving.progress.animateTo(1f, tween(930, easing = LinearEasing))
        tearing = null
    }
    fun back() { if (recovering) recovering = false else onClose() }
    fun restore(item: Starter) {
        tearing = null
        album.restore(item)
        undo = null
        focus = item
        recovering = false
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().testTag("starter_pack")) {
        CollectionHeader(if (recovering) "找回建议" else "初始卡包", ::back) {
            when {
                !album.opened -> TextButton({ album.defer(); onClose() }, Modifier.testTag("pack_skip")) { Text("稍后再说") }
                !recovering && broken.isNotEmpty() -> TextButton({
                    tearing = null
                    recovering = true
                }, Modifier.testTag("recover_picks")) {
                    Text("找回 · ${broken.size}")
                }
                !recovering -> TextButton(onAlbum) { Text("我的卡册") }
            }
        }
        if (recovering) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                broken.forEach { item ->
                    Surface(shape = RoundedCornerShape(18.dp), color = DockColors.Surface) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PaperPicture(item.art, Modifier.size(60.dp))
                            Text(item.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                                color = DockColors.Text, fontWeight = FontWeight.SemiBold)
                            TextButton({ restore(item) }, Modifier.testTag("recover_${item.name}")) { Text("找回") }
                        }
                    }
                }
            }
            return@Column
        }
        AnimatedContent(targetState = album.opened, modifier = Modifier.fillMaxSize(),
            transitionSpec = { (fadeIn(tween(280)) + scaleIn(tween(320), .88f)) togetherWith fadeOut(tween(140)) },
            label = "pack_open") { opened ->
            if (!opened) SealedPack(album::unseal)
            else Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 10.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                if (available.isEmpty()) {
                    PackArtwork(0f, Modifier.widthIn(max = 215.dp).fillMaxWidth())
                    Text("建议已全部收起", style = MaterialTheme.typography.titleLarge, color = DockColors.Text)
                    TextButton({ recovering = true }) { Text("找回建议") }
                } else key(available) {
                    OpenPack(available, focus, album, space, onActivate, onOpen, onTrial, tearing,
                        focusChanged = { focus = it },
                        onBreak = { item, animate ->
                            // 点击即提交。返回、旋转或撤销可以取消绘制，不会丢失收起状态。
                            if (animate) tearing = TearingPick(item, album.pick(item))
                            undo = item
                            focus = available.getOrNull(available.indexOf(item) + 1)
                                ?: available.dropLast(1).lastOrNull() ?: initial
                            album.setAside(item, PickState.Broken)
                        })
                }
                val removed = undo
                // 给撤销行留位，收起首张时居中布局不会突然上移。
                if (removed == null) Spacer(Modifier.height(48.dp)) else {
                    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("已收起「${removed.title}」", Modifier.weight(1f, fill = false)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                        TextButton({ restore(removed) }, Modifier.testTag("undo_shatter")) { Text("撤销") }
                    }
                }
            }
        }
    }
}

/** 手势与无障碍按钮共用同一个拆封进度。回拖未过阈值时合拢，完成后才记为已拆。 */
@Composable
private fun SealedPack(unseal: () -> Unit) {
    val reveal = remember { Animatable(0f) }
    var drag by remember { mutableFloatStateOf(0f) }
    var opening by remember { mutableStateOf(false) }
    val distance = with(LocalDensity.current) { 132.dp.toPx() }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(opening) {
        if (opening) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            reveal.snapTo(drag)
            reveal.animateTo(1f, tween((780 * (1f - drag)).toInt().coerceAtLeast(200), easing = FastOutSlowInEasing))
            unseal()
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("挑几张常用的", color = DockColors.Text, style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text("${Starter.entries.size} 个日常场景，由你决定放哪些进卡坞。", color = DockColors.Muted,
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        PackArtwork(if (opening) reveal.value else drag, Modifier.widthIn(max = 340.dp).fillMaxWidth()
            .testTag("sealed_pack")
            .draggable(rememberDraggableState { delta -> drag = (drag - delta / distance).coerceIn(0f, 1f) },
                Orientation.Vertical, enabled = !opening, onDragStopped = { velocity ->
                    if (drag >= .3f || velocity < -distance * 2) opening = true
                    else {
                        reveal.snapTo(drag)
                        reveal.animateTo(0f, tween(180)) { drag = value }
                    }
                })
            .clickable(role = Role.Button, onClickLabel = "拆开卡包", enabled = !opening) { opening = true })
        Spacer(Modifier.height(30.dp))
        Button({ opening = true }, Modifier.widthIn(max = 290.dp).fillMaxWidth().heightIn(min = 54.dp).testTag("unseal"),
            enabled = !opening, shape = RoundedCornerShape(18.dp)) { Text("拆开卡包", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(12.dp))
        Text("也可以按住信封向上滑", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
    }
}

@Composable
private fun OpenPack(
    items: List<Starter>,
    initial: Starter,
    album: CardAlbum,
    space: PrototypeState,
    onActivate: (Starter) -> Unit,
    onOpen: (Starter, String) -> Unit,
    onTrial: (() -> Unit)?,
    tearing: TearingPick?,
    focusChanged: (Starter) -> Unit,
    onBreak: (Starter, Boolean) -> Unit,
) {
    val pager = rememberPagerState(initialPage = items.indexOf(initial).coerceAtLeast(0)) { items.size }
    val current = items[pager.settledPage]
    val pick = tearing?.takeIf { it.item == current }?.face ?: album.pick(current)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val motion = scope.coroutineContext[MotionDurationScale]
    var celebrating by remember(current) { mutableStateOf(false) }
    val ready = tearing == null && !pager.isScrollInProgress
    LaunchedEffect(current) { focusChanged(current) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val side = maxOf(34.dp, (maxWidth - 276.dp) / 2)
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = side), pageSpacing = 12.dp,
            userScrollEnabled = tearing == null, key = { items[it].name },
            modifier = Modifier.fillMaxWidth().testTag("pack_pages")) { index ->
            val item = items[index]
            val shatter = tearing?.takeIf { it.item == item }
            val choice = shatter?.face ?: album.pick(item)
            Box(Modifier.fillMaxWidth().graphicsLayer {
                val offset = index - pager.currentPage - pager.currentPageOffsetFraction
                val distance = abs(offset).coerceAtMost(1f)
                scaleY = 1f - distance * .12f
                rotationZ = offset.coerceIn(-1f, 1f) * 3f
                alpha = 1f - .43f * distance
            }, contentAlignment = Alignment.Center) {
                // 只给刚操作的这一页附加效果。翻页、取消收藏或收起时自动结束收藏动效。
                val effect = when {
                    shatter != null -> Modifier.tearPaperCard { shatter.progress.value }
                    current == item && celebrating && choice.state == PickState.Saved -> {
                        val shine = remember { Animatable(0f) }
                        LaunchedEffect(Unit) {
                            shine.animateTo(1f, tween(1050, easing = LinearEasing))
                            celebrating = false
                        }
                        Modifier.collectPaperCard(item.art.ink) { shine.value }
                    }
                    else -> Modifier
                }
                StarterFace(item, choice, space, effect)
                if (shatter != null) PaperShards(item.art, { shatter.progress.value }, Modifier.matchParentSize())
            }
        }
    }
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
            enabled = ready && pager.currentPage > 0) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "上一张建议")
        }
        Text("${pager.currentPage + 1} / ${items.size}", Modifier.padding(horizontal = 10.dp),
            style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
        IconButton({ scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            enabled = ready && pager.currentPage < items.lastIndex) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "下一张建议")
        }
    }
    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val target = pick.target
        val kind = if (current.group) "卡组" else "卡片"
        Button({ if (target == null) onActivate(current) else onOpen(current, target) },
            Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("activate_pick"),
            shape = RoundedCornerShape(18.dp), enabled = ready) {
            Text(if (target != null) "打开$kind" else "启用$kind", fontWeight = FontWeight.SemiBold)
        }
        if (target == null) {
            if (current == Starter.Parcels && onTrial != null) {
                OutlinedButton(onTrial, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("parcel_trial"),
                    enabled = ready, shape = RoundedCornerShape(16.dp)) { Text("试用菜鸟取件模板") }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val saved = pick.state == PickState.Saved
                TextButton({
                    // 先写入，动效期间也能继续翻页、进入卡册或撤回收藏。
                    album.setAside(current, if (saved) PickState.Available else PickState.Saved)
                    celebrating = !saved && motion?.scaleFactor != 0f
                    if (!saved) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                    Modifier.weight(1.35f).testTag("save_pick"), enabled = ready) {
                    Icon(if (saved) Icons.Rounded.Check else DockIcons.Bookmark, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (saved) "已存卡册" else "存入卡册")
                }
                TextButton({
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    celebrating = false
                    onBreak(current, motion?.scaleFactor != 0f)
                }, Modifier.weight(1f).testTag("shatter_pick"), enabled = ready) {
                    Text("收起", color = DockColors.Muted)
                }
            }
            Text(if (pick.state == PickState.Saved) "已存为待启用建议，收起后仍可找回。" else "只添加你选定的应用，直达页可稍后设置。",
                style = MaterialTheme.typography.bodySmall, color = DockColors.Muted, textAlign = TextAlign.Center)
        } else {
            Text("已加入卡坞", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
        }
    }
}

/** 主插画和信封来自同一套纸艺素材。不同场景用不同色纸，状态有文字和图标双重提示。 */
@Composable
private fun StarterFace(item: Starter, pick: PackPick, space: PrototypeState, modifier: Modifier) {
    val state = pick.state
    val ink = when (item) {
        Starter.Meal -> Color(0xFFE69A3F)
        Starter.Parcels -> Color(0xFFB96F3A)
        Starter.Messages -> Color(0xFF487EE0)
        Starter.Shopping -> Color(0xFFE26458)
        Starter.Sports -> Color(0xFF429269)
        Starter.Campus -> Color(0xFF637EC5)
    }
    val top = lerp(DockColors.Surface, ink, if (DockColors.isDark) .26f else .19f)
    val middle = lerp(DockColors.Surface, ink, .04f)
    val rim = lerp(DockColors.Outline, ink, .34f)
    Surface(modifier.fillMaxWidth().testTag("suggestion_${item.name}"),
        shape = RoundedCornerShape(26.dp), color = DockColors.Surface, border = BorderStroke(1.dp, rim)) {
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(top, middle, DockColors.Surface)))
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            val active = state == PickState.Active
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(if (active || state == PickState.Saved) Icons.Rounded.Check else Icons.Rounded.Lock, null, Modifier.size(15.dp),
                    tint = DockColors.Text)
                Text(when (state) {
                    PickState.Active -> "已启用"
                    PickState.Saved -> "已收藏 · 待启用"
                    else -> "待启用"
                }, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.labelMedium, color = DockColors.Text)
                Text(if (item.group) "卡组" else "单卡", style = MaterialTheme.typography.labelMedium, color = DockColors.Text)
            }
            // 启用后展示用户实际保存的名称和成员。替换了来源的卡组不再承诺原建议的业务。
            val group = if (item.group && active) space.groups.find { it.id == pick.target } else null
            val cards = remember(space.cards) { space.cards.associateBy { it.id } }
            val card = if (active && !item.group) cards[pick.target] else null
            val portrait = Modifier.fillMaxWidth(.83f).aspectRatio(1f)
            when {
                group != null -> GroupPortrait(group, cards, portrait)
                card != null -> CardPortrait(card, rememberAppCover(card), portrait)
                else -> PaperPicture(item.art, portrait)
            }
            val title = if (active) group?.name ?: card?.spaceTitle ?: "暂时无法读取" else item.title
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, color = DockColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(7.dp))
            val sources = when {
                group != null -> groupSubtitle(group, cards, book = null, prefix = "")
                card != null -> card.page?.route?.let { "${it.appName} · ${it.targetLabel}" } ?: card.resultSource()
                active -> ""
                LocalDensity.current.fontScale <= 1.28f -> item.sources
                item == Starter.Meal -> "美团、京东秒送\n淘宝闪购"
                item == Starter.Sports -> "微信里的南望体育\n地图、日历"
                else -> item.sources
            }
            Text(sources, style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted,
                textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
