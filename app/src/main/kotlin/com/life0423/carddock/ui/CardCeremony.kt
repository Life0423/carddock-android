package com.life0423.carddock.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val gold = Color(0xFFFFB23E)
private val pearl = Color(0xFFFFF5CC)
private val indigo = Color(0xFF254ED5)
private val flecks = listOf(gold, Color(0xFFF47B38), Color(0xFF81CFF3), pearl, Color(0xFFD1B9FF))

/** 一枚四尖星。路径缓存一次，光晕和星芯在同一个坐标系下绘制。 */
private fun starPath() = Path().apply {
    moveTo(0f, -1.4f)
    quadraticTo(.06f, -.08f, 1f, 0f)
    quadraticTo(.06f, .08f, 0f, 1.4f)
    quadraticTo(-.06f, .08f, -1f, 0f)
    quadraticTo(-.06f, -.08f, 0f, -1.4f)
    close()
}

private fun DrawScope.spark(shape: Path, point: Offset, radius: Float, color: Color, intensity: Float) {
    withTransform({
        translate(point.x, point.y)
        scale(radius, radius, Offset.Zero)
    }) {
        drawPath(shape, color, alpha = intensity)
        drawCircle(Color.White, .14f, Offset.Zero, alpha = intensity)
    }
}

/** 获卡时沿着卡面两侧飞出一对折纸飞机。鼻尖跟随曲线切线，过弯时机翼侧倾，纸带留在身后。 */
internal fun Modifier.paperFlight(progress: () -> Float) = drawWithCache {
    val radius = minOf(size.width * .5f, size.height * .32f, 264.dp.toPx())
    val middle = Offset(size.width * .5f, size.height * .5f)
    val star = starPath()
    val wing = Path().apply {
        moveTo(1f, 0f); lineTo(-.92f, -.74f); lineTo(-.48f, -.105f); close()
    }
    val fold = Path().apply {
        moveTo(1f, 0f); lineTo(-.48f, -.105f); lineTo(-.75f, .26f); close()
    }
    val tip = Path().apply {
        moveTo(1f, 0f); lineTo(-.29f, .12f); lineTo(-.75f, .26f); close()
    }
    val light = Brush.radialGradient(listOf(pearl, Color(0x7BFFB947), Color.Transparent), Offset.Zero, 1.76f)
    val trail = Path()
    val thread = Stroke(1.15.dp.toPx())
    val glow = Stroke(5.dp.toPx())
    fun point(u: Float, side: Float): Offset {
        val sweep = 2.52f * u - .24f
        return middle + Offset(
            side * radius * (sin(sweep) * .91f + .08f * u),
            radius * (.88f - 1.96f * u + .17f * sin(u * 6.28f)) + side * radius * .08f,
        )
    }
    onDrawBehind {
        val t = progress()
        if (t < .26f || t > .77f) return@onDrawBehind
        for (i in 0..1) {
            val side = if (i == 0) 1f else -1f
            val u = ((t - .26f - .036f * i) / .47f).coerceIn(0f, 1f)
            val opacity = u.phase(0f, .12f) - u.phase(.81f, 1f)
            if (opacity <= 0f) continue
            val pos = point(u, side)
            val d = point(u+.003f, side) - pos
            val angle = atan2(d.y, d.x) * 57.29578f
            val width = (11f + 17f * sin(u * 3.14159f)).dp.toPx()
            val bank = .32f + .68f * abs(cos(u * 6.28f + .85f))
            trail.reset()
            for (j in 0..19) {
                val p = point((u - j * .014f).coerceAtLeast(0f), side)
                if (j == 0) trail.moveTo(p.x, p.y) else trail.lineTo(p.x, p.y)
                if (j % 4 == 2) spark(star, p + Offset(sin(j + 17f*t), cos(j + 11f*t)) * 8.dp.toPx(),
                    (6f - j * .24f).dp.toPx(), pearl, opacity * .86f)
            }
            drawPath(trail, gold, alpha = .33f * opacity, style = glow)
            drawPath(trail, pearl, alpha = .91f * opacity, style = thread)
            withTransform({
                translate(pos.x, pos.y)
                rotate(angle, Offset.Zero)
                scale(width, width * side, Offset.Zero)
            }) {
                drawCircle(light, 1.76f, Offset.Zero, alpha = opacity * .84f)
                withTransform({ scale(1f, bank, Offset.Zero) }) {
                    drawPath(wing, Color.White, alpha = opacity)
                    drawPath(fold, Color(0xFFD56D13), alpha = opacity)
                    drawPath(tip, Color(0xFFFFD075), alpha = opacity)
                    withTransform({ scale(1f, -1f, Offset.Zero) }) { drawPath(wing, pearl, alpha = opacity) }
                }
            }
        }
    }
}

/** 靛蓝烫金卡背，中央是两张叠放的纸卡。翻至侧面后才换到用户保存的正面。 */
internal fun Modifier.stampedBack() = drawWithCache {
    val radius = size.width * .306f
    val outline = Stroke(1.1.dp.toPx())
    val hairline = Stroke(.6f.dp.toPx())
    val blue = Brush.linearGradient(listOf(Color(0xFF5899FA), indigo, Color(0xFF14275C)))
    val gilding = Brush.linearGradient(listOf(pearl, gold, Color.White, gold, pearl))
    val star = starPath()
    val corner = CornerRadius(24.dp.toPx())
    onDrawBehind {
        drawRoundRect(blue, cornerRadius = corner)
        for (i in listOf(3, 8)) {
            val d = i.dp.toPx()
            drawRoundRect(gilding, Offset(d, d), Size(size.width - 2*d, size.height - 2*d),
                CornerRadius(corner.x - d), style = if (i == 3) outline else hairline)
        }
        for (i in 0..7) {
            withTransform({ rotate(i * 22.5f) }) {
                drawOval(pearl, center - Offset(radius * .62f, radius),
                    Size(radius * 1.24f, radius * 2f), alpha = .49f, style = hairline)
            }
        }
        drawCircle(gilding, radius * .71f, center, style = outline)
        drawCircle(Color(0xFF2649BE), radius * .68f)
        for (side in -1..1 step 2) {
            withTransform({ rotate(side * 13f) }) {
                val start = center - Offset((.26f - side * .105f) * radius, radius * .34f)
                drawRoundRect(if (side < 0) gold else pearl, start, Size(radius*.48f, radius*.68f),
                    CornerRadius(radius*.075f))
            }
            spark(star, center + Offset(0f, side * size.height * .385f), radius * .116f, pearl, 1f)
        }
        spark(star, center + Offset(radius*.1f, 0f), radius*.19f, indigo, 1f)
    }
}

/** 让整张卡的边框和印刷面依次接光。高光按圆角裁切，星尖允许越过卡框。 */
internal fun Modifier.gildedReveal(progress: () -> Float) = drawWithCache {
    val w = size.width
    val h = size.height
    val corner = CornerRadius(23.dp.toPx())
    val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, corner)) }
    val film = Brush.linearGradient(listOf(Color.Transparent, Color(0x337DD6FF), Color(0xCFFFFFFF),
        Color(0x55FFE6A6), Color.Transparent), Offset.Zero, Offset(w * .47f, h * .14f))
    val rim = Brush.linearGradient(listOf(Color(0xFFE99029), Color.White, gold, pearl, Color(0xFFFFBA54)))
    val outer = Stroke(5.dp.toPx())
    val inner = Stroke(2.dp.toPx())
    val star = starPath()
    onDrawWithContent {
        drawContent()
        val t = progress()
        val alpha = t.phase(.25f, .33f) - t.phase(.69f, .83f)
        if (alpha <= 0f) return@onDrawWithContent
        val x = w * (-1.12f + 2.32f * t.phase(.3f, .68f))
        clipPath(shape) {
            withTransform({ translate(x, 0f) }) {
                drawRect(film, topLeft = Offset(-x, 0f), size = size, alpha = .87f*alpha)
            }
        }
        drawRoundRect(pearl, cornerRadius = corner, style = outer, alpha = alpha * .68f)
        drawRoundRect(rim, cornerRadius = corner, style = inner, alpha = alpha)
        spark(star, Offset(w*.91f, 1f), (11f + 8f*sin(t*28f)).dp.toPx(), gold, alpha)
        spark(star, Offset(w*.09f, h-1f), (10f + 7f*cos(t*35f)).dp.toPx(), pearl, alpha)
    }
}

/** 星盘、聚光、冲击波和双层纸屑共用一次缓存。碎卡以刚才按下的卡面中心为原点。 */
internal fun Modifier.ceremonyLight(gain: Boolean, focus: Offset?, progress: () -> Float) = drawWithCache {
    val origin = focus ?: Offset(size.width/2f, size.height/2f)
    val radius = minOf(size.minDimension * .46f, 210.dp.toPx())
    val star = starPath()
    val disk = Brush.radialGradient(
        listOf(Color(0xFFFFF2BD), Color(0xEEFFB748), Color(0x55F2A450), Color(0x00112543)),
        origin, radius * 1.56f,
    )
    val ringColor = Color(0xFFFFEA96)
    val halo = Brush.radialGradient(listOf(Color.White, pearl, Color(0x00FFCB5C)), origin, radius)
    val stroke = Stroke(.9f.dp.toPx())
    val ray = Path().apply {
        moveTo(origin.x, origin.y)
        lineTo(origin.x - radius*.064f, origin.y - radius*1.86f)
        lineTo(origin.x + radius*.064f, origin.y - radius*1.86f)
        close()
    }
    val rayPaint = Brush.radialGradient(listOf(pearl, Color(0xFFFFE5A1), Color(0x00FFDD94)), origin, radius*1.86f)
    onDrawBehind {
        val t = progress()
        val hit = if (gain) .306f else .29f
        val haze = t.phase(0f,.12f) - t.phase(if (gain) .68f else .43f, .89f)
        val burst = ((t - hit) / .45f).coerceIn(0f, 1f)
        val impact = t.phase(hit-.064f, hit+.03f) - t.phase(hit+.03f, hit+.24f)
        drawCircle(disk, radius * 1.56f, origin, alpha = (if (gain) .96f else .7f)*haze)
        if (gain) {
            repeat(24) { i ->
                withTransform({
                    rotate(i * 15f + t*25f, origin)
                    val r = (.65f + i%3 * .18f) * (.7f + t.phase(.23f,.42f)*.42f)
                    scale(r, r, origin)
                }) { drawPath(ray, rayPaint, alpha = (.23f + .63f*impact)*haze) }
            }
            for (i in 0..2) {
                val r = radius * (.86f + .071f*i) * (.65f + .35f*t.phase(.05f,.44f))
                drawCircle(ringColor, r, origin, alpha = haze*(if (i==1) .46f else .21f), style = stroke)
                repeat(10) { n ->
                    val a = .628319f * n + t * (if (i == 1) .9f else -.66f)
                    val location = origin + Offset(cos(a),sin(a))*r
                    if (i == 1) spark(star, location, 6.dp.toPx(), ringColor, .82f*haze)
                    else drawCircle(ringColor, 1.dp.toPx(), location, alpha = .57f*haze)
                }
            }
        }
        // 蓄力时细线向心收拢，第一次揭晓的瞬间逆向展开。
        val pull = t.phase(0f, hit)
        if (pull < 1f) repeat(29) { i ->
            val a = i * 2.39996f + pull * .65f
            val d = Offset(cos(a), sin(a)) * radius
            val r = .12f + (1f-pull)*(.96f + (i%5)*.12f)
            drawLine(if (i%3==0) Color.White else gold, origin+d*r, origin+d*(r+.09f), 1.4.dp.toPx(), alpha = .8f*haze)
        }
        drawCircle(halo, radius, origin, alpha = impact*.85f)
        if (burst > 0f && burst < 1f) {
            val r = radius * (.12f + 1.5f*burst*(2f-burst))
            drawCircle(pearl, r, origin, alpha = 1f-burst, style = Stroke((1f+6f*(1f-burst)).dp.toPx()))
            drawCircle(gold, r*.94f, origin, alpha = 1f-burst, style = stroke)
        }
        // 前景中较近的亮粒穿过镜头，另一层较小的星尘缓慢上升。
        repeat(52) { i ->
            val x = size.width * ((i*31 % 53 + .5f) / 53f)
            val y = size.height * ((i*17 % 59 + .5f)/59f - t*(i%3+1)*.082f)
            val twinkle = (.57f + .42f * sin(i*4.18f + t*16f))*haze
            if (i%5==1) spark(star, Offset(x,y), (2+i%6).dp.toPx(), pearl, twinkle)
            else drawCircle(pearl, (1f + i%5*.22f).dp.toPx(), Offset(x,y), alpha = twinkle)
        }
        if (impact > 0f) {
            // 水平方向镜头光从中心扩散，留出深色上下边供卡名显示。
            for (i in 1..6) {
                drawOval(pearl, origin - Offset(radius*impact*1.6f, i*i*.7f*density),
                    Size(radius*impact*3.2f, i*i*1.4f*density), alpha = impact/(i*1.5f))
            }
        }
        repeat(84) { i ->
            val start = hit - .025f + .009f*(i*7%12)
            val u = ((t-start)/(.38f + i%8*.034f)).coerceIn(0f,1f)
            if (u <= 0f || u >= 1f) return@repeat
            val angle = i * 2.399963f + u * (.3f - .15f * (i%4))
            val strength = u*(2f-u)
            val distance = radius * (.24f + strength*(.52f + i*13%23 * .042f))
            val point = origin + Offset(cos(angle),sin(angle))*distance +
                Offset(0f, radius*(.48f*u*u - u*(i%4)*.075f))
            val opacity = u.phase(0f,.08f) - u.phase(.52f,1f)
            val r = (1.5f + i%5*1.2f).dp.toPx() * (1f - .48f*u)
            val hue = flecks[i%flecks.size]
            when (i%4) {
                0 -> spark(star, point, r*1.9f, hue, opacity)
                1 -> drawCircle(hue, r*.63f, point, alpha = opacity)
                else -> withTransform({
                    translate(point.x,point.y)
                    rotate(i*67f + u*255f, Offset.Zero)
                    scale(.14f + abs(cos(i+u*9f)), 1f, Offset.Zero)
                }) { drawRect(hue, Offset(-r*.53f,-r), Size(r*1.06f,2f*r), alpha = opacity) }
            }
        }
    }
}
