package com.life0423.carddock.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockColors
import java.time.LocalDate
import kotlin.math.abs

/** 同一种纸色在首页只露边缘，卡册中才展示整张彩纸和压纹。 */
internal val CardFinish.pigment: Color
    get() = when (this) {
        CardFinish.White -> Color(0xFFB6B3A8)
        CardFinish.Green -> Color(0xFF48A779)
        CardFinish.Blue -> Color(0xFF4781D9)
        CardFinish.Purple -> Color(0xFF9965C9)
        CardFinish.Gold -> Color(0xFFDCA12F)
        CardFinish.Red -> Color(0xFFDB504A)
        CardFinish.Foil -> Color(0xFF56A9C1)
    }

internal fun CardFinish.film(): Brush {
    val stops = when (this) {
        CardFinish.White -> listOf(Color(0xFFFFFDF7), Color(0xFFD8D5CB), Color.White)
        CardFinish.Gold -> listOf(Color(0xFFBD7A14), Color(0xFFFFEEA5), Color(0xFFD8A13A), Color(0xFFFFE7A0))
        CardFinish.Foil -> listOf(Color(0xFF7F77DB), Color(0xFF77DCC8), Color(0xFFFFEBA7),
            Color(0xFFEB94C8), Color(0xFF8BACFE), Color(0xFFA2E5DB))
        else -> listOf(pigment, lerp(pigment, Color.White, .57f), pigment, lerp(pigment, Color.White, .35f))
    }
    return Brush.linearGradient(stops)
}

@Composable
internal fun Modifier.albumEdge(id: String, shape: Shape): Modifier {
    val finish = LocalAlbum.current?.entry(id)?.face ?: return this
    if (finish == CardFinish.White) return this
    val film = remember(finish) {
        if (finish == CardFinish.Foil || finish == CardFinish.Gold) finish.film()
        else Brush.linearGradient(listOf(finish.pigment.copy(.68f), finish.pigment.copy(.17f), finish.pigment.copy(.7f)))
    }
    return border(if (finish == CardFinish.Foil) 1.6.dp else 1.dp, film, shape)
}

/** 只在闪卡正面可见时读取横向重力。切后台或退出预览即注销，不持久化传感器数据。 */
@Composable
private fun foilTilt(): State<Float> {
    val context = LocalContext.current
    val tilt = remember { mutableFloatStateOf(0f) }
    LifecycleResumeEffect(context) {
        val manager = context.getSystemService(SensorManager::class.java)
        val gravity = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val listener = object : SensorEventListener {
            private var filtered = tilt.floatValue
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                val x = (event.values[0] / 4.8f).coerceIn(-1f, 1f)
                filtered += (x - filtered) * .25f
                // 600 像素宽的卡面上约等于 1 像素反光位移。微小变化先积累，避免静置时持续重绘。
                if (abs(filtered - tilt.floatValue) >= .002f) tilt.floatValue = filtered
            }
        }
        if (gravity != null) manager.registerListener(listener, gravity, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose { manager?.unregisterListener(listener) }
    }
    return tilt
}

/** 卡面翻至侧边才替换文字，背面不镜像。水平拖动调节反光，纵向手势留给详情滚动。 */
@Composable
internal fun AlbumPortrait(
    card: CardRecord, entry: AlbumEntry, finish: CardFinish, placed: Boolean, groups: List<String>,
    reverse: Boolean, flip: () -> Unit, modifier: Modifier = Modifier,
) {
    val angle by animateFloatAsState(if (reverse) 180f else 0f, tween(470), label = "album_flip")
    val back by remember { derivedStateOf { angle >= 90f } }
    var touch by remember(finish) { mutableFloatStateOf(0f) }
    val hand by animateFloatAsState(touch, tween(115), label = "album_tilt")
    val sensor = if (finish == CardFinish.Foil && !back) foilTilt() else null
    val tilt = { (hand + (sensor?.value ?: 0f)).coerceIn(-1f, 1f) }
    Box(modifier.cardOrigin(card.id).testTag("album_flip").graphicsLayer {
        rotationY = (if (angle < 90f) angle else angle - 180f) + tilt() * 8f
        cameraDistance = 14f * density
        rotationX = tilt() * 2.4f
    }.pointerInput(finish) {
        detectHorizontalDragGestures(
            onDragEnd = { touch = 0f }, onDragCancel = { touch = 0f },
            onHorizontalDrag = { change, _ ->
                change.consume()
                touch = (2 * change.position.x / size.width - 1).coerceIn(-1f, 1f)
            })
    }.clickable(role = Role.Button, onClickLabel = if (reverse) "翻到正面" else "翻看背面", onClick = flip)) {
        PrintedCard(card, entry, finish, placed, compact = false, tilt = tilt, back = back, groups = groups)
    }
}

/** 卡册缩略图与可翻转大卡共享版式和纸张，来源图标始终使用本机数据。 */
@Composable
internal fun PrintedCard(
    card: CardRecord, entry: AlbumEntry, finish: CardFinish, placed: Boolean,
    compact: Boolean = true, tilt: () -> Float = { 0f }, back: Boolean = false, groups: List<String> = emptyList(),
    newCard: Boolean = false,
) {
    val paper = DockColors.Surface
    val dark = DockColors.isDark
    val hue = finish.pigment
    val weight = when (finish) {
        CardFinish.White -> if (dark) .08f else .17f
        else -> if (dark) .32f else .29f
    }
    val base = lerp(paper, hue, weight)
    val corners = if (compact) 18.dp else 24.dp
    val shape = RoundedCornerShape(corners)
    val edge = remember(finish) { finish.film() }
    val tint = lerp(DockColors.Muted, hue, .44f)
    val face = remember(paper, base, finish) {
        if (finish == CardFinish.Foil) Brush.linearGradient(listOf(
            lerp(paper, Color(0xFF939BFF), .4f), lerp(paper, Color(0xFF5AE5C5), .33f),
            lerp(paper, Color(0xFFF5D098), .3f), lerp(paper, Color(0xFFF59FCD), .39f),
            lerp(paper, Color(0xFF6EB5FB), .3f)))
        else Brush.verticalGradient(listOf(base, lerp(base, paper, .53f), paper))
    }
    Box(Modifier.fillMaxWidth().shadow(if (compact) 3.dp else 10.dp, shape, clip = false)
        .clip(shape).background(face).border(if (compact) 1.dp else 1.7.dp, edge, shape)
        .padding(if (compact) 5.dp else 7.dp)
        .border(.65.dp, tint.copy(alpha = .48f), RoundedCornerShape(corners - 5.dp))) {
        // 压纹留在图案层，亮斑不会遮住标题和有效天数。
        if (!back) Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width * .5f, size.height * .43f)
            repeat(10) { n ->
                val line = if (dark) Color.White.copy(.065f) else hue.copy(alpha = .17f)
                drawCircle(line, radius = size.width * (.225f + n * .021f), center = center,
                    style = Stroke(.65.dp.toPx()))
            }
        }
        if (finish == CardFinish.Foil || finish == CardFinish.Gold) Box(Modifier.matchParentSize().drawWithCache {
            val shine = Color.White.copy(if (dark) .14f else .48f)
            val band = Brush.linearGradient(listOf(Color.Transparent, shine, Color.Transparent),
                start = Offset.Zero, end = Offset(size.width * .6f, size.height * .22f))
            onDrawBehind {
                val x = (tilt() * .8f + .42f) * size.width
                translate(x, 0f) { drawRect(band, topLeft = Offset(-x, 0f), size = size) }
            }
        })
        @Composable
        fun Side(reverse: Boolean) {
            Column(Modifier.fillMaxWidth().heightIn(min = if (compact) 0.dp else 274.dp)
                .padding(horizontal = if (compact) 9.dp else 18.dp, vertical = if (compact) 10.dp else 17.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (reverse) {
                    Text(card.spaceTitle, color = DockColors.Text, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    val date = LocalDate.ofEpochDay(entry.since)
                    val rows = listOf("收录于" to date.toString().replace('-', '.'),
                        "有效使用" to "${entry.days} 天", "已解锁" to entry.earned.label,
                        "位置" to if (placed) "卡坞首页" else "卡册",
                        "卡组" to groups.joinToString("、").ifBlank { "未加入" })
                    rows.forEach { (label, value) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(label, color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                            Text(value, Modifier.weight(1f), color = DockColors.Text, style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.End)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val use = when {
                        card.page?.route != null -> "核验到达直达页"
                        card.page?.widget != null -> "打开已连接的组件"
                        card.page?.url != null -> "成功载入网页"
                        card.page != null -> "打开应用入口"
                        else -> "查看核验结果或完成流程步骤"
                    }
                    Text("$use\n每天只计一次，无需连续", color = DockColors.Muted,
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(finish.label, Modifier.weight(1f), color = DockColors.Text,
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (placed) "首页" else "收录", style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                    }
                    Box(Modifier.fillMaxWidth().aspectRatio(if (compact) 1.29f else 1.4f), contentAlignment = Alignment.Center) {
                        val cover = rememberAppCover(card)
                        CardPortrait(card, cover, Modifier.fillMaxHeight().aspectRatio(1f))
                        if (!cover.printed || card.coverUri != null) {
                            Box(Modifier.align(Alignment.BottomEnd)) { CardSourceIcon(card, if (compact) 22.dp else 34.dp) }
                        }
                    }
                    Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
                    Text(card.spaceTitle, color = DockColors.Text, fontWeight = FontWeight.Bold,
                        style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                        maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                    val caption = when {
                        !newCard -> "使用 ${entry.days} 天"
                        card.page?.widget != null -> "小组件"
                        card.page?.url != null -> "网页卡"
                        card.page == null -> "任务卡"
                        else -> "应用卡"
                    }
                    Text(caption, color = DockColors.Muted,
                        style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium)
                }
            }
        }
        // 仅大卡需要双面。两面同时测量，翻到侧边时只切换摆放，避免大字号推动下方按钮。
        if (compact) Side(false) else Layout(content = { Side(false); Side(true) }) { sides, constraints ->
            val front = sides[0].measure(constraints)
            val reverse = sides[1].measure(constraints)
            val height = maxOf(front.height, reverse.height)
            val visible = if (back) reverse else front
            layout(front.width, height) { visible.placeRelative(0, (height - visible.height) / 2) }
        }
    }
}
