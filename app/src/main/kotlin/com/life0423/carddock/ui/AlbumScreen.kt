package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.ui.theme.DockColors

/** “我的”只按实际卡片计数，待启用建议分列。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CollectionLinks(cards: List<CardRecord>, album: CardAlbum, openAlbum: () -> Unit, openPack: () -> Unit) {
    val pending = Starter.entries.count { album.pick(it).state == PickState.Saved }
    val activated = Starter.entries.count { album.pick(it).state == PickState.Active }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = DockColors.Surface,
        border = BorderStroke(.6.dp, DockColors.Outline)) {
        Column {
            Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(DockColors.AccentSoft, DockColors.Surface)))
                .testTag("my_album").clickable(role = Role.Button, onClick = openAlbum)
                .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                Box(Modifier.size(62.dp, 66.dp), contentAlignment = Alignment.Center) {
                    listOf(-15f, 2f, 14f).forEachIndexed { index, angle ->
                        val card = cards.getOrNull(2 - index)
                        val shade = card?.let { album.entry(it.id).face }
                            ?: listOf(CardFinish.Blue, CardFinish.Gold, CardFinish.White)[index]
                        val shape = RoundedCornerShape(7.dp)
                        Box(Modifier.offset(x = ((index - 1) * 9).dp, y = if (index == 1) (-4).dp else 0.dp)
                            .rotate(angle).size(38.dp, 51.dp).clip(shape).background(shade.film())
                            .border(.6.dp, Color.White, shape), contentAlignment = Alignment.Center) {
                            if (index == 2) {
                                if (card == null) PaperPicture(PaperArt.Letter, Modifier.size(32.dp))
                                else CardSourceIcon(card, 25.dp)
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("我的卡册", color = DockColors.Text, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("已收录 ${cards.size} 张卡", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                        if (pending > 0) Text("$pending 份待启用",
                            style = MaterialTheme.typography.bodySmall, color = DockColors.Accent)
                    }
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = DockColors.Muted)
            }
            Row(Modifier.fillMaxWidth().testTag("my_pack").clickable(role = Role.Button, onClick = openPack)
                .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                PackArtwork(0f, Modifier.width(62.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("我的卡包", color = DockColors.Text, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium)
                    Text(if (!album.opened) "待拆封" else "已启用 $activated / ${Starter.entries.size}",
                        style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = DockColors.Muted)
            }
        }
    }
}

/** 卡册把同一张卡在不同卡组里的引用合并展示。收回只改变首页单卡的位置。 */
@Composable
internal fun AlbumScreen(
    state: PrototypeState, album: CardAlbum, onOpen: (String) -> Unit, onPack: (Starter) -> Unit,
    onClose: () -> Unit, onUnpin: (String) -> Unit, onDelete: (String) -> Unit,
) {
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = state.cards.find { it.id == selection }
    val grouped = remember(state.groups) { state.groups.flatMap { it.memberCardIds }.toSet() }
    val saved = Starter.entries.filter { album.pick(it).state == PickState.Saved }
    val grid = rememberLazyGridState()
    fun back() { if (selected != null) selection = null else onClose() }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().testTag("album_screen")) {
        CollectionHeader(if (selected == null) "我的卡册" else "卡片收藏", ::back) {
            if (selected == null) {
                TextButton({ onPack(Starter.Meal) }, Modifier.testTag("album_pack")) { Text("卡包") }
            } else DeleteCardButton(selected, onDelete, compact = false)
        }
        if (selected != null) {
            val groups = state.groups.filter { selected.id in it.memberCardIds }.map { it.name }
            CollectionDetail(selected, album, groups, onOpen, onUnpin)
            return@Column
        }
        val large = LocalDensity.current.fontScale > 1.3f
        LazyVerticalGrid(columns = GridCells.Adaptive(if (large) 218.dp else 144.dp),
            state = grid, modifier = Modifier.fillMaxSize().testTag("album_grid"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
            if (saved.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("待启用", saved.size) }
                items(saved, key = { "pick:${it.name}" }) { item ->
                    Surface({ onPack(item) }, Modifier.fillMaxWidth().testTag("pending_${item.name}"),
                        shape = RoundedCornerShape(18.dp), color = DockColors.Surface) {
                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            PaperPicture(item.art, Modifier.size(82.dp))
                            Text(item.title, color = DockColors.Text, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            Text("去启用", color = DockColors.Accent, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (state.cards.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (saved.isEmpty()) 60.dp else 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (saved.isEmpty()) PackArtwork(.78f, Modifier.widthIn(max = 230.dp).fillMaxWidth())
                        Text("还没有收录的卡", style = MaterialTheme.typography.titleLarge,
                            color = DockColors.Text, fontWeight = FontWeight.SemiBold)
                        Text("添加卡片后，你可以在这里翻看、换卡面，或把它收起来。", color = DockColors.Muted,
                            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        Button({ onPack(Starter.Meal) }, shape = RoundedCornerShape(16.dp)) { Text("看看初始卡包") }
                    }
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("已收录", state.cards.size) }
                items(state.cards, key = { "owned:${it.id}" }) { card ->
                    val entry = album.entry(card.id)
                    val placed = entry.onDesk(card.id in grouped, card.pinOrder != null)
                    Box(Modifier.fillMaxWidth().testTag("owned_${card.id}").clickable(
                        role = Role.Button, onClickLabel = "查看卡面", onClick = { selection = card.id })) {
                        PrintedCard(card, entry, entry.face, placed)
                    }
                }
            }
        }
    }
}

/** 预览不解锁，只有已经获得的卡面才能应用。保留“自动”可随使用天数升级。 */
@Composable
private fun CollectionDetail(
    card: CardRecord, album: CardAlbum, groups: List<String>, onOpen: (String) -> Unit, onUnpin: (String) -> Unit,
) {
    val entry = album.entry(card.id)
    val placed = entry.onDesk(groups.isNotEmpty(), card.pinOrder != null)
    val scale = LocalDensity.current.fontScale
    val big = scale > 1.35f
    BoxWithConstraints(Modifier.fillMaxSize().testTag("album_detail")) {
        // 竖屏保留常用操作。横屏和分屏可用高度很小时，让按钮跟着内容一起滚动。
        val fixed = maxHeight >= if (big) 440.dp else 340.dp
        // 4 字按钮在常见大字手机上依然能并排。置顶时文案更长，要给足空间。
        val stack = big && (card.pinOrder != null || maxWidth < 340.dp || scale > 1.6f)
        val scroll = rememberScrollState()
        Column(if (fixed) Modifier.fillMaxSize() else Modifier.fillMaxSize().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally) {
            val body = if (fixed) Modifier.weight(1f).verticalScroll(scroll) else Modifier
            AlbumChoices(card, entry, album, groups, placed, body, big)
            AlbumActions(card, album, groups, placed, onOpen, onUnpin, stack)
        }
    }
}

/** 锁定的卡面可以预览，进度和固定选择只取自本机卡册。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlbumChoices(
    card: CardRecord, entry: AlbumEntry, album: CardAlbum, groups: List<String>, placed: Boolean,
    modifier: Modifier, big: Boolean,
) {
    var preview by rememberSaveable(card.id, entry.face) { mutableStateOf(entry.face) }
    var reverse by rememberSaveable(card.id) { mutableStateOf(false) }
    val allowed = preview.threshold <= entry.days
    val next = CardFinish.entries.firstOrNull { entry.days < it.threshold }
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AlbumPortrait(card, entry, preview, placed, groups, reverse, { reverse = !reverse },
            Modifier.widthIn(max = if (big) 308.dp else 260.dp).fillMaxWidth(.92f))
        Text(if (reverse) "轻点翻回正面" else if (preview == CardFinish.Foil) "轻点翻面 · 左右拖动或倾斜手机看反光" else "轻点卡片翻面",
            color = DockColors.Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(DockColors.Surface).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (allowed) preview.label else "${preview.label} · 预览",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = DockColors.Text)
                TextButton({ album.choose(card.id, null); preview = entry.earned; reverse = false },
                    Modifier.testTag("auto_finish")) {
                    Text(if (entry.selected == null) "自动升级 ✓" else "自动升级")
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // 紧凑屏分行，不缩小点击区域。
                val count = if (maxWidth >= 336.dp) 7 else 4
                Column(Modifier.fillMaxWidth()) {
                    CardFinish.entries.chunked(count).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            row.forEach { item ->
                                val chosen = item == preview
                                val locked = item.threshold > entry.days
                                val label = if (locked) "${item.label}，使用 ${item.threshold} 天解锁"
                                    else if (entry.face == item) "${item.label}，使用中" else item.label
                                Box(Modifier.widthIn(min = 48.dp).weight(1f, fill = count == 7).height(48.dp)
                                    .clip(CircleShape).testTag("finish_${item.name}").semantics {
                                        contentDescription = label
                                        selected = chosen
                                    }.clickable(role = Role.RadioButton) { preview = item; reverse = false },
                                    contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(40.dp)
                                        .then(if (chosen) Modifier.border(1.5.dp, DockColors.Accent, CircleShape) else Modifier)
                                        .padding(4.dp).clip(CircleShape).background(item.film())
                                        .border(.6.dp, Color.Black.copy(.09f), CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        if (locked || item == entry.face) Icon(
                                            if (locked) Icons.Rounded.Lock else Icons.Rounded.Check,
                                            null, Modifier.size(16.dp), tint = Color(0xFF262C39))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val line = when {
                !allowed -> "再使用 ${preview.threshold - entry.days} 天解锁${preview.label}"
                next == null -> "所有卡面均已解锁"
                else -> "再使用 ${next.threshold - entry.days} 天解锁${next.label}"
            }
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text(line, Modifier.align(Alignment.CenterVertically).padding(vertical = 5.dp), color = DockColors.Muted,
                    style = MaterialTheme.typography.bodyMedium)
                if (allowed && preview != entry.selected) TextButton({ album.choose(card.id, preview) },
                    Modifier.testTag("apply_finish")) {
                    Text(if (preview == entry.face) "固定为${preview.label}" else "使用${preview.label}")
                } else if (!allowed) TextButton({ preview = entry.face; reverse = false }) { Text("回到当前卡面") }
                else Text("已固定为${entry.face.label}", Modifier.align(Alignment.CenterVertically).padding(vertical = 12.dp),
                    color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** 摆放只改变首页是否单独展示，不会影响该卡所在的组。 */
@Composable
private fun AlbumActions(
    card: CardRecord, album: CardAlbum, groups: List<String>, placed: Boolean, onOpen: (String) -> Unit,
    onUnpin: (String) -> Unit, stack: Boolean,
) {
    Column(Modifier.widthIn(max = 504.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shape = RoundedCornerShape(16.dp)
        @Composable
        fun PlacementButton(modifier: Modifier) {
            val pinned = card.pinOrder != null
            OutlinedButton({
                album.place(card.id, if (placed) Placement.Stored else Placement.Shown)
                if (pinned) onUnpin(card.id)
            },
                modifier.heightIn(min = 50.dp).testTag("change_placement"), shape = shape,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                Text(when {
                    pinned -> "取消置顶并收回"
                    placed -> "收回卡册"
                    else -> "放到首页"
                }, color = DockColors.Text)
            }
        }
        @Composable
        fun OpenButton(modifier: Modifier) {
            Button({ onOpen(card.id) }, modifier.heightIn(min = 50.dp).testTag("album_open"), shape = shape) {
                Text("打开卡片")
            }
        }
        if (stack) {
            PlacementButton(Modifier.fillMaxWidth())
            OpenButton(Modifier.fillMaxWidth())
        } else Row(Modifier.widthIn(max = 480.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlacementButton(Modifier.weight(1f))
            OpenButton(Modifier.weight(1f))
        }
        Text(if (groups.isEmpty()) "收回仅隐藏首页单卡，内容和记录都会保留。" else "首页单独展示不会影响所在卡组。",
            color = DockColors.Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}
