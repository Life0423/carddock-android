package com.life0423.carddock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ui.theme.DockColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 以 290 × 215 为画幅。封口、翻盖和抽卡共用外部进度，回拖时沿原轨迹合拢。 */
@Composable
internal fun PackArtwork(openFraction: Float, modifier: Modifier = Modifier) {
    val t = openFraction.coerceIn(0f, 1f)
    val dark = DockColors.isDark
    val paper = remember(dark) { EnvelopePaper(dark) }
    val tear = t.phase(0f, .16f)
    val hinge = cos(PI * ((t - .16f) / .32f).coerceIn(0f, 1f)).toFloat()
    val drop = t.phase(.21f, .76f)
    Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(290f / 215f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                envelopeSpace(drop) { with(paper) { back(hinge) } }
            }
            PackCard(PaperArt.Flight, Color(0xFFB6D6EE), Offset(114f, 102f), -9f,
                Offset(76f, 81f), -23f, t.phase(.24f, .72f))
            PackCard(PaperArt.Books, Color(0xFFC5D5AC), Offset(173f, 99f), 7f,
                Offset(214f, 81f), 23f, t.phase(.36f, .84f))
            PackCard(PaperArt.Parcel, Color(0xFFFFCD83), Offset(157f, 88f), -12f,
                Offset(145f, 68f), 0f, t.phase(.49f, 1f))
            Canvas(Modifier.matchParentSize()) {
                envelopeSpace(drop) { with(paper) { front(hinge, tear) } }
            }
        }
    }
}

/** 卡包、获卡和碎卡共用的平滑分段进度。 */
internal fun Float.phase(start: Float, end: Float): Float {
    val u = ((this - start) / (end - start)).coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

/** 纸面与插画保持同一布局，抽出时只移动图层。 */
@Composable
private fun PackCard(
    art: PaperArt, tint: Color, from: Offset, tilt: Float, to: Offset, angle: Float, lift: Float,
) {
    val dark = DockColors.isDark
    val stock = DockColors.Surface
    val wash = remember(tint, stock, dark) {
        Brush.verticalGradient(listOf(
            lerp(stock, tint, if (dark) .45f else .90f),
            lerp(stock, tint, if (dark) .17f else .24f),
            stock,
        ))
    }
    val corners = RoundedCornerShape(12)
    Box(
        Modifier.fillMaxWidth(92f / 290f).aspectRatio(92f / 116f)
            .graphicsLayer {
                val unit = size.width / 92f
                val fan = lift.phase(.14f, 1f)
                translationX = (from.x - 145f + (to.x - from.x) * fan) * unit
                translationY = (from.y - 107.5f + (to.y - from.y) * lift - 56f * lift * (1f - lift)) * unit
                rotationZ = tilt + (angle - tilt) * fan
                scaleX = .92f + (if (angle == 0f) .08f else .02f) * lift
                scaleY = scaleX
                shape = corners
                clip = true
                shadowElevation = (3f + 4f * lift) * unit
                ambientShadowColor = Color(0xFF483522)
                spotShadowColor = Color(0xFF39281F)
            }.background(wash).border(1.2.dp, Color.White.copy(alpha = if (dark) .32f else .84f), corners),
        contentAlignment = Alignment.Center,
    ) {
        PaperPicture(art, Modifier.fillMaxWidth(.88f).aspectRatio(1f))
    }
}

/** 封套两面共用折线中点为原点，退向下方时压缩纵深。 */
private inline fun DrawScope.envelopeSpace(drop: Float, draw: DrawScope.() -> Unit) {
    val unit = size.width / 290f
    withTransform({
        translate((140f + 5f * drop) * unit, (54f + 66f * drop) * unit)
        rotate(-4f * (1f - drop), Offset.Zero)
        scale(unit * (1f - .06f * drop), unit * (1f - .35f * drop), Offset.Zero)
    }, draw)
}

/** 只在切换主题时重建纸样、纤维和油墨，绘制期间不修改路径。 */
private class EnvelopePaper(dark: Boolean) {
    private val shadow = if (dark) Color(0xFF070910) else Color(0xFF443428)
    private val edge = Color(0xFFDAEBFF).copy(alpha = if (dark) .42f else .66f)
    private val side = if (dark) Color(0xFF293F6B) else Color(0xFF4768A2)
    private val pocket = Brush.linearGradient(
        if (dark) listOf(Color(0xFF465F8C), Color(0xFF2D4270))
        else listOf(Color(0xFF7999CF), Color(0xFF476BB0)),
        Offset(-74f, 55f), Offset(74f, 134f),
    )
    private val lid = Brush.linearGradient(
        if (dark) listOf(Color(0xFF6483AE), Color(0xFF385482))
        else listOf(Color(0xFF97B8E3), Color(0xFF557CC2)),
        Offset(-45f, -20f), Offset(0f, 65f),
    )
    private val wax = Brush.radialGradient(
        listOf(Color(0xFFFFAC6D), Color(0xFFE76540), Color(0xFFB9442C)), Offset(-8f, -12f), 35f,
    )
    private val flap = Path().apply {
        moveTo(-104f, 10f)
        cubicTo(-104f, 4f, -100f, 0f, -94f, 0f)
        lineTo(94f, 0f)
        cubicTo(100f, 0f, 104f, 4f, 104f, 10f)
        lineTo(14f, 60f)
        cubicTo(8f, 63f, -8f, 63f, -14f, 60f)
        close()
    }
    private val sides = Path().apply {
        moveTo(-104f, 10f)
        lineTo(0f, 60f)
        lineTo(104f, 10f)
        lineTo(104f, 113f)
        cubicTo(104f, 119f, 99f, 124f, 93f, 124f)
        lineTo(-93f, 124f)
        cubicTo(-99f, 124f, -104f, 119f, -104f, 113f)
        close()
    }
    private val lowerFold = Path().apply {
        moveTo(-101f, 120f)
        lineTo(-12f, 54f)
        cubicTo(-5f, 49f, 5f, 49f, 12f, 54f)
        lineTo(101f, 120f)
        cubicTo(98f, 123f, 96f, 124f, 92f, 124f)
        lineTo(-92f, 124f)
        cubicTo(-96f, 124f, -98f, 123f, -101f, 120f)
        close()
    }
    private val fibres = Path().apply {
        repeat(740) { i ->
            val x = (i * 787 % 2081) * .1f - 104f
            val y = (i * 491 % 1237) * .1f
            moveTo(x, y)
            lineTo(x + .45f + i % 5 * .23f, y + (i % 7 - 3) * .18f)
        }
    }
    private val split = Path().apply {
        moveTo(-22f, 0f)
        lineTo(-17f, -1f)
        lineTo(-13f, 1.8f)
        lineTo(-8f, -.4f)
        lineTo(-4f, .8f)
        lineTo(1f, -2f)
        lineTo(5f, 1.4f)
        lineTo(11f, -.5f)
        lineTo(16f, 1f)
        lineTo(22f, 0f)
    }
    private val upperSeal = Path().apply {
        addPath(split)
        lineTo(29f, 0f)
        lineTo(29f, -27f)
        lineTo(-29f, -27f)
        close()
    }
    private val dock = Path().apply {
        moveTo(-11f, 1f)
        lineTo(-4f, 1f)
        cubicTo(-3f, 5f, 3f, 5f, 4f, 1f)
        lineTo(11f, 1f)
        lineTo(11f, 5f)
        cubicTo(11f, 9f, 9f, 11f, 5f, 11f)
        lineTo(-5f, 11f)
        cubicTo(-9f, 11f, -11f, 9f, -11f, 5f)
        close()
    }

    fun DrawScope.back(hinge: Float) {
        for (i in 1..6) {
            val spread = i * 1.3f
            drawRoundRect(shadow, Offset(-103f - spread, 5f), Size(208f + 2f * spread, 121f + 2f * spread),
                CornerRadius(10f + spread), alpha = .055f - .006f * i)
        }
        // 翻过折线后只画盖子的内面，让卡片自然遮挡它。
        if (hinge < 0f) scale(1f, hinge, Offset.Zero) {
            drawPath(flap, side)
            drawPath(flap, edge, style = Stroke(1f))
        }
        drawRoundRect(Color(0xFF233760), Offset(-104f, 0f), Size(208f, 124f), CornerRadius(11f))
        drawRoundRect(Color(0xFFF0B464), Offset(-101f, 3f), Size(202f, 117f), CornerRadius(9f))
    }

    fun DrawScope.front(hinge: Float, tear: Float) {
        translate(top = 2f) { drawPath(sides, Color(0xFF263D68)) }
        drawPath(sides, side)
        drawPath(sides, edge, style = Stroke(.85f))
        translate(top = -1.4f) { drawPath(lowerFold, shadow, alpha = .2f) }
        drawPath(lowerFold, pocket)
        drawPath(lowerFold, edge, style = Stroke(.9f))
        clipPath(sides) { drawPath(fibres, Color.White, alpha = .17f, style = Stroke(.55f)) }

        if (hinge > 0f) scale(1f, hinge, Offset.Zero) {
            translate(top = 5f) { drawPath(flap, shadow, alpha = .10f) }
            translate(top = 2f) { drawPath(flap, shadow, alpha = .17f) }
            drawPath(flap, lid)
            clipPath(flap) { drawPath(fibres, Color.White, alpha = .22f, style = Stroke(.55f)) }
            drawPath(flap, edge, style = Stroke(1f))
            if (hinge < 1f) translate(top = 62f) { clipPath(upperSeal) { seal() } }
        }
        translate(top = 62f) {
            // 合起时整枚绘制，避免两块抗锯齿边缘拼出细缝。
            if (hinge == 1f) seal() else clipPath(upperSeal, ClipOp.Difference) { seal() }
            if (tear > 0f) clipRect(-23f, -4f, -23f + 46f * tear, 4f) {
                drawPath(split, shadow, alpha = .6f, style = Stroke(2.3f))
                drawPath(split, Color(0xFFFFE8BC), style = Stroke(1.3f))
            }
        }
    }

    /** 暖色压印中叠两张卡和带缺口的坞槽。 */
    private fun DrawScope.seal() {
        val ivory = Color(0xFFFFF1CC)
        drawCircle(shadow, 23f, Offset(1f, 3f), alpha = .22f)
        drawCircle(Color(0xFF913D2C), 22f, Offset(0f, 1.6f))
        drawCircle(wax, 22f, Offset.Zero)
        drawCircle(ivory, 21.5f, Offset.Zero, alpha = .68f, style = Stroke(.85f))
        drawCircle(Color(0xFFAA4127), 17.7f, Offset.Zero, alpha = .6f, style = Stroke(1.4f))
        drawCircle(ivory, 17f, Offset(0f, .45f), alpha = .52f, style = Stroke(.8f))
        drawRoundRect(ivory, Offset(-7f, -10f), Size(14f, 3f), CornerRadius(1.5f), alpha = .77f)
        drawRoundRect(ivory, Offset(-9f, -5.4f), Size(18f, 4.5f), CornerRadius(1.6f))
        drawPath(dock, ivory)
    }
}

/** 大片来自真实卡面，这里只在裂开后补少量轻纸屑。进度在绘制时读取，避免整页逐帧重组。 */
@Composable
internal fun PaperShards(art: PaperArt, progress: () -> Float, modifier: Modifier = Modifier) {
    val tint = art.ink
    val paper = if (DockColors.isDark) Color(0xFFDCD4C2) else Color(0xFFFFEDCD)
    val reverse = lerp(tint, paper, .55f)
    val scrap = remember {
        Path().apply {
            moveTo(-1f, -.45f)
            lineTo(.36f, -.9f)
            lineTo(.94f, .13f)
            lineTo(.45f, .24f)
            lineTo(.27f, .73f)
            lineTo(-.72f, .51f)
            close()
        }
    }
    val crease = remember {
        Path().apply {
            moveTo(-1f, -.45f)
            lineTo(.36f, -.9f)
            lineTo(.27f, .73f)
            close()
        }
    }
    Canvas(modifier.clipToBounds()) {
        val fraction = (progress() - .15f) / .85f
        if (fraction <= 0f || fraction >= 1f) return@Canvas
        val unit = minOf(size.width / 220f, size.height / 275f)
        withTransform({
            translate(center.x, center.y)
            scale(unit, unit, Offset.Zero)
        }) {
            repeat(23) { i ->
                val x = (i * 19 % 43) / 21f - 1f
                val y = (i * 13 % 43) / 21f - 1f
                val delay = .08f * (1f + y) + (i % 5) * .019f
                val u = ((fraction - delay) / (1f - delay)).coerceAtLeast(0f)
                if (u == 0f) return@repeat

                // 横向减速，纵向先抛起再加速下落。翻到背面时露出浅色纸芯。
                val impulse = 86f + (i * 37 % 93)
                val fall = 22f + (i * 17 % 41)
                val dx = x * (65f + 29f * u * (2f - u)) + (i % 9 - 4) * sin(PI.toFloat() * u)
                val dy = 72f * y - 13f - impulse * u + (impulse + fall) * u * u
                val turn = cos(i * 2.4f + u * (4f + i % 7))
                val radius = (1.6f + i * 13 % 4) * (1f - .42f * u)
                val alpha = u.phase(0f, .12f) * (1f - u.phase(.43f + .05f * (i % 5), 1f))
                val color = if (turn < 0f) reverse else if (i % 3 == 0) paper else tint
                withTransform({
                    translate(dx, dy)
                    rotate(i * 137f + (i % 2 * 2 - 1) * u * (95f + i % 6 * 37f), Offset.Zero)
                    scale(radius * (.12f + .88f * abs(turn)), radius * (.55f + i % 4 * .14f), Offset.Zero)
                }) {
                    drawPath(scrap, color, alpha)
                    drawPath(crease, if (turn < 0f) Color(0xFF79512C) else Color.White, .28f * alpha)
                }
            }
        }
    }
}
