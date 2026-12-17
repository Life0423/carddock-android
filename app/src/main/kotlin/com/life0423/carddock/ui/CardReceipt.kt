package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import com.life0423.carddock.R
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import kotlin.math.sin

/** 只对已提交的卡册变化做反馈。建立首份快照、修改卡名或刷新读数不触发。 */
internal data class CardReceipt(val card: CardRecord, val entry: AlbumEntry, val acquired: Boolean, val count: Int = 1,
    val imprint: HomeImprint? = null, val restored: Boolean = false)

internal fun cardReceipt(
    previous: Map<String, CardRecord>?, current: Map<String, CardRecord>, album: CardAlbum,
): CardReceipt? {
    if (previous == null || previous.keys == current.keys) return null
    val added = current.keys - previous.keys
    val gone = previous.keys - current.keys
    // 重置演示会批量替换空间，默认示例不属于用户新建的卡。
    if (added.any { it.startsWith("starter-") }) return null
    return when {
        added.isNotEmpty() && gone.isEmpty() -> {
            val first = added.first()
            CardReceipt(current.getValue(first), album.entry(first), true, added.size)
        }
        added.isEmpty() && gone.size == 1 -> {
            val id = gone.single()
            // 裁剪信息与图片引用随删除一起释放。碎卡沿用卡纸和来源插画，不再解码旧封面。
            CardReceipt(previous.getValue(id).copy(coverUri = null), album.entry(id), false)
        }
        else -> null
    }
}

/** 保存或删除成功后播放。获卡翻面后可轻点跳过，系统返回始终可用。 */
@Composable
internal fun CardReceiptOverlay(receipt: CardReceipt, onHome: Boolean, dismiss: () -> Unit) = key(receipt) {
    val gain = receipt.acquired
    val progress = remember { Animatable(0f) }
    val tactile = LocalHapticFeedback.current
    val origins = LocalCardOrigins.current
    val home by rememberUpdatedState(onHome)
    var target by remember { mutableStateOf<Rect?>(null) }
    val title = when {
        !gain -> "卡片已删除"
        receipt.restored -> "卡片已归位"
        receipt.count > 1 -> "获得 ${receipt.count} 张新卡"
        else -> "获得新卡"
    }
    LaunchedEffect(Unit) {
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            var hit = false
            var located = false
            progress.animateTo(1f, tween(if (gain) 2880 else 1580, easing = LinearEasing)) {
                if (!hit && value >= .293f) {
                    tactile.performHapticFeedback(HapticFeedbackType.LongPress)
                    hit = true
                }
                if (gain && !located && value >= .645f && home) {
                    // 等待新建后的筛选重置、首页滚动和网格重新排版，落位时只读一次。
                    target = origins.bounds(receipt.card.id)
                    located = target != null
                }
            }
        }
        dismiss()
    }
    BackHandler(onBack = dismiss)
    val ink = Color(0xFFFFF3CE)
    val tile = receipt.imprint?.takeIf { onHome }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("card_receipt")
        .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "收起") {
            // 保存按钮上的第二次点击会落到新出现的全屏层，至少等正面翻至镜头前。
            if (!gain || progress.value >= .43f) dismiss()
        }
        .semantics { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.Center) {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val tight = maxHeight < 540.dp
        val width = minOf(if (tight) 169.dp else 246.dp, maxWidth * .64f, maxHeight * .41f)
        Image(painterResource(R.drawable.dock_evening), null, contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().graphicsLayer {
                val t = progress.value
                if (gain) {
                    scaleX = 1.062f - .062f * t.phase(0f, .72f)
                    scaleY = scaleX
                    translationY = size.height * .021f * (1f - t.phase(0f, .65f))
                }
                alpha = if (gain) t.phase(0f, .066f) - t.phase(.747f,.951f)
                    else t.phase(0f,.105f) - t.phase(.657f,.99f)
            })
        Box(Modifier.matchParentSize().ceremonyLight(gain, tile?.bounds?.center) { progress.value })
        if (tile != null) {
            // 使用原位、原尺寸、原来的图案和文字，不会以一张通用卡替换掉用户所选的横卡。
            ImprintedTile(tile, Modifier.tearPaperCard(fracture = true) { progress.value }.testTag("shatter_original"))
        } else {
            val cardMotion = if (gain) Modifier.graphicsLayer {
                val t = progress.value
                val rise = t.phase(.02f, .19f)
                val turn = t.phase(.16f, .405f)
                val drop = t.phase(.735f, .967f)
                val pop = sin(3.141593f * t.phase(.29f, .48f))
                val hit = target
                val ease = 1f - rise
                val base = .22f + rise * .77f + .132f * pop + .021f * sin(t * 12f)
                cameraDistance = 13f * density
                rotationY = (if (turn < .5f) turn else turn-1f)*180f
                rotationX = -32f * ease + 5f * drop
                rotationZ = -22f * ease - 5f * (1f-turn) + 2.4f * pop - 4f * drop
                translationX = ((hit?.center?.x ?: w/2f) - w/2f) * drop
                translationY = size.height * (.85f * ease - .028f * pop) +
                    ((hit?.center?.y ?: (h*.63f)) - h/2f) * drop - size.height*.185f * sin(3.141593f*drop)
                val landing = if (hit == null) .7f else minOf(hit.width / size.width, hit.height / size.height, .9f)
                scaleX = base + (landing - base) * drop
                scaleY = scaleX
                alpha = t.phase(.015f,.066f) - t.phase(.864f,.962f)
            }.gildedReveal { progress.value } else Modifier.tearPaperCard(fracture = true) { progress.value }
            Box(Modifier.width(width).then(cardMotion).clearAndSetSemantics {}) {
                val reverse by remember { derivedStateOf { gain && progress.value < .2825f } }
                Box(Modifier.fillMaxWidth().graphicsLayer { alpha = if (reverse) 0f else 1f }) {
                    PrintedCard(receipt.card, receipt.entry, receipt.entry.face, placed = onHome, compact = tight,
                        newCard = gain && !receipt.restored)
                }
                if (reverse) Box(Modifier.matchParentSize().stampedBack())
            }
        }
        if (gain && !tight) Box(Modifier.matchParentSize().paperFlight { progress.value })
        if (gain && target != null) {
            val end = requireNotNull(target)
            Box(Modifier.align(Alignment.TopStart).offset { IntOffset(end.left.roundToInt(), end.top.roundToInt()) }
                .size(maxWidth*(end.width/w), maxHeight*(end.height/h))
                .graphicsLayer {
                    val t = progress.value
                    val amount = t.phase(.86f,.94f) - t.phase(.94f,1f)
                    alpha = amount
                    scaleX = 1f + .038f*amount
                    scaleY = scaleX
                }.then(Modifier.gildedReveal { .46f }))
        }
        val offset = if (tight) maxHeight * .364f else minOf(maxHeight*.365f, 229.dp)
        val showAtBottom = tile != null && tile.bounds.center.y < h/2f
        Text(title, Modifier.offset(y = if (showAtBottom) offset else -offset).graphicsLayer {
            val t = progress.value
            val appear = if (gain) t.phase(.26f,.405f) else t.phase(.31f,.45f)
            alpha = appear - t.phase(if (gain) .69f else .635f, if (gain) .79f else .81f)
            translationY = size.height * .39f * (1f-appear)
            scaleX = .81f + .19f*appear
            scaleY = scaleX
        }, color = ink, fontWeight = FontWeight.Black, letterSpacing = if (gain) 4.sp else 2.sp,
            style = (if (!gain || tight) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge)
                .copy(shadow = Shadow(Color(0xAA132452), Offset(0f, 3f), 10f)))
        if (gain && !tight) {
            Text(if (onHome) "已放入卡坞" else "已收录到我的卡册",
                Modifier.offset(y = offset).graphicsLayer {
                    val t = progress.value
                    alpha = t.phase(.395f,.5f) - t.phase(.68f,.78f)
                }, color = ink, fontWeight = FontWeight.Medium, letterSpacing = 2.sp,
                style = MaterialTheme.typography.bodyLarge.copy(shadow = Shadow(Color(0xFF142763), Offset(0f, 1f), 6f)))
        }
    }
}

/** 直接用原卡在根布局的像素框定位，预览与碎开的第一帧共用尺寸。 */
@Composable
internal fun BoxScope.ImprintedTile(tile: HomeImprint, motion: Modifier = Modifier) {
    val density = LocalDensity.current
    Image(tile.face, null, contentScale = ContentScale.FillBounds,
        modifier = Modifier.align(Alignment.TopStart)
            .offset { IntOffset(tile.bounds.left.roundToInt(), tile.bounds.top.roundToInt()) }
            .requiredSize(with(density) { tile.bounds.width.toDp() }, with(density) { tile.bounds.height.toDp() })
            .then(motion))
}
