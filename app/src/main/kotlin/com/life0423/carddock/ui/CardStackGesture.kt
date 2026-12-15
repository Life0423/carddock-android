package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockColors
import kotlin.math.roundToInt

/** 只在首页单卡之间响应叠放。手指下的预览不挪动网格原件，命中位置不会随着放大而漂移。 */
internal class CardStackGesture(private val grid: LazyGridState, private val inset: Float) {
    var source by mutableStateOf<String?>(null)
        private set
    var point by mutableStateOf(Offset.Zero)
        private set

    private fun hit(position: Offset): String? {
        val layout = grid.layoutInfo
        // 滚动后首末行可能只露出一部分，拖到网格外松手一律取消。
        if (position.x < 0 || position.x >= layout.viewportSize.width ||
            position.y < 0 || position.y >= layout.viewportSize.height) return null
        val x = position.x - inset
        val y = position.y - layout.beforeContentPadding
        val item = layout.visibleItemsInfo.firstOrNull {
            x >= it.offset.x && x < it.offset.x + it.size.width &&
                y >= it.offset.y && y < it.offset.y + it.size.height
        } ?: return null
        val key = item.key as? String ?: return null
        return if (key.startsWith("card:")) key.removePrefix("card:") else null
    }

    val target by derivedStateOf { source?.let { id -> hit(point)?.takeUnless { it == id } } }

    @Composable
    fun Modifier.listen(enabled: Boolean, cards: Map<String, CardRecord>, onPair: (List<String>) -> Unit): Modifier {
        if (!enabled) return this
        val current by rememberUpdatedState(onPair)
        val byId by rememberUpdatedState(cards)
        val haptic = LocalHapticFeedback.current
        return pointerInput(this@CardStackGesture, haptic) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = hit(down.position) ?: return@awaitEachGesture
                val hold = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                source = start
                point = hold.position
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                try {
                    // 长按前不消费滚动。长按后先于子项接管移动和抬手，避免触发点击打开应用。
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (event.changes.size > 1 || source == null) break
                        point = change.position
                        if (!change.pressed) {
                            val end = target
                            if (end != null && start in byId && end in byId) current(listOf(start, end))
                            break
                        }
                    }
                } finally { source = null }
            }
        }
    }

    @Composable
    fun Modifier.tile(id: String): Modifier {
        val lift = source == id
        val under = target == id
        val scale by animateFloatAsState(if (under) 1.035f else if (lift) .95f else 1f,
            spring(stiffness = 500f), label = "stack_tile")
        val shape = RoundedCornerShape(19.dp)
        return graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (lift) .38f else 1f
        }.then(if (under) Modifier.border(2.dp, DockColors.Accent, shape) else Modifier)
    }

    @Composable
    fun Preview(byId: Map<String, CardRecord>) {
        val card = byId[source] ?: return
        val landing = target
        val haptic = LocalHapticFeedback.current
        val density = LocalDensity.current
        val edge = with(density) { 40.dp.toPx() }
        BackHandler { source = null }
        LaunchedEffect(landing) {
            if (landing != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        // 靠近上下边沿时滚动，使不在同一屏的卡也能组成一组。
        LaunchedEffect(card.id, edge) {
            var before = withFrameNanos { it }
            while (true) {
                val time = withFrameNanos { it }
                val y = point.y
                val h = grid.layoutInfo.viewportSize.height
                val velocity = when {
                    y < edge -> y - edge
                    y > h - edge -> y - h + edge
                    else -> 0f
                }.coerceIn(-edge, edge)
                if (velocity != 0f) grid.scrollBy(velocity * ((time - before) / 1_000_000f).coerceAtMost(32f) * .009f)
                before = time
            }
        }
        Surface(Modifier.offset {
            val x = (point.x.roundToInt() - 76.dp.roundToPx()).coerceIn(0,
                (grid.layoutInfo.viewportSize.width - 152.dp.roundToPx()).coerceAtLeast(0))
            IntOffset(x, (point.y.roundToInt() - 100.dp.roundToPx()).coerceAtLeast(0))
        }.width(152.dp).graphicsLayer { rotationZ = if (landing == null) -4f else 0f }
            .testTag("dragging_card"), shape = RoundedCornerShape(19.dp),
            color = DockColors.Surface, shadowElevation = 12.dp,
            border = BorderStroke(1.dp, if (landing == null) DockColors.Outline else DockColors.Accent)) {
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                CardSourceIcon(card, 36.dp)
                Column(Modifier.weight(1f)) {
                    Text(card.spaceTitle, style = MaterialTheme.typography.titleSmall,
                        color = DockColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (landing == null) "拖到另一张卡" else "松手组合",
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = DockColors.Accent)
                }
            }
        }
    }
}
