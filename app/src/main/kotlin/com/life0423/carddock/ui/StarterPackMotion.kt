package com.life0423.carddock.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos

/** 在单位矩形上先分出大小不一的纸片，再沿共享边撕出缺口。相邻两片反向走同一条裂缝。 */
internal fun paperPieces(): List<List<Offset>> {
    val corners = listOf(
        Offset.Zero, Offset(.43f, 0f), Offset(.70f, 0f), Offset(1f, 0f),
        Offset(0f, .31f), Offset(.28f, .20f), Offset(.61f, .31f), Offset(1f, .22f),
        Offset(0f, .49f), Offset(.37f, .53f), Offset(.66f, .45f), Offset(1f, .54f),
        Offset(0f, .81f), Offset(.25f, .72f), Offset(.76f, .77f), Offset(1f, .71f),
        Offset(0f, 1f), Offset(.36f, 1f), Offset(.62f, 1f), Offset(1f, 1f),
    )
    fun edge(a: Int, b: Int): List<Offset> {
        if (a > b) return edge(b, a).asReversed()
        val origin = corners[a]
        val delta = corners[b] - origin
        if (delta.x == 0f || delta.y == 0f) return listOf(origin, corners[b])
        val normal = Offset(-delta.y, delta.x)
        return buildList {
            add(origin)
            for (j in 1..6) {
                val bend = ((a * 17 + b * 7 + j * 11) % 19 - 9) * .006f
                add(origin + delta * (j / 7f) + normal * bend)
            }
            add(corners[b])
        }
    }
    fun piece(vararg ids: Int): List<Offset> = buildList {
        for (i in ids.indices) addAll(edge(ids[i], ids[(i + 1) % ids.size]).dropLast(1))
    }
    return buildList {
        for (row in 0..3) for (column in 0..2) {
            val a = row * 4 + column
            when (a) {
                1, 8, 14 -> {
                    add(piece(a, a + 1, a + 5))
                    add(piece(a, a + 5, a + 4))
                }
                4, 6, 9 -> {
                    add(piece(a, a + 1, a + 4))
                    add(piece(a + 1, a + 5, a + 4))
                }
                else -> add(piece(a, a + 1, a + 5, a + 4))
            }
        }
    }
}

/** 原卡从偏心的冲击点向四边放射开裂。共用内圈顶点，爆开前每块纸都和原图严丝合缝。 */
internal fun radialPieces(): List<List<Offset>> {
    val core = Offset(.46f, .48f)
    val perimeter = listOf(
        Offset.Zero, Offset(.15f, 0f), Offset(.36f, 0f), Offset(.51f, 0f), Offset(.79f, 0f),
        Offset(1f, 0f), Offset(1f, .28f), Offset(1f, .77f), Offset(1f, 1f),
        Offset(.86f, 1f), Offset(.68f, 1f), Offset(.47f, 1f), Offset(.26f, 1f), Offset(.14f, 1f),
        Offset(0f, 1f), Offset(0f, .58f), Offset(0f, .38f),
    )
    val middle = perimeter.mapIndexed { i, point ->
        core + (point - core) * (.25f + (i*19%13)*.033f)
    }
    return buildList {
        for (i in perimeter.indices) {
            val next = (i+1)%perimeter.size
            add(listOf(core, middle[i], middle[next]))
            val a = middle[i]
            val b = perimeter[i]
            val c = perimeter[next]
            val d = middle[next]
            if (i%3 == 0) {
                add(listOf(a,b,c))
                add(listOf(a,c,d))
            } else add(listOf(a,b,c,d))
        }
    }
}

/** 只记录原卡的绘制指令，所有碎片共用这一个图层。标题、边框、纸面和插图一起裂开。 */
@Composable
internal fun Modifier.tearPaperCard(fracture: Boolean = false, progress: () -> Float): Modifier {
    val original = rememberGraphicsLayer()
    return graphicsLayer {
        val t = progress()
        val press = t.phase(0f, .15f) - t.phase(.15f, .32f)
        val lift = if (fracture) t.phase(0f,.08f) - t.phase(.08f, .23f) else 0f
        scaleX = 1f - .065f * press + .027f * lift
        scaleY = 1f - .042f * press + .037f * lift
        rotationZ = -1.4f * press
        // 逐片淡出，避免整层半透明时离屏缓冲将飞出原卡边界的纸片切掉。
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = 1f - t.phase(.57f, 1f)
    }.drawWithCache {
        val pieces = (if (fracture) radialPieces() else paperPieces()).map { points ->
            val pixels = points.map { Offset(it.x * size.width, it.y * size.height) }
            val pivot = pixels.reduce { sum, point -> sum + point } / pixels.size.toFloat()
            val outline = Path().apply {
                moveTo(pixels.first().x, pixels.first().y)
                for (i in 1..pixels.lastIndex) lineTo(pixels[i].x, pixels[i].y)
                close()
            }
            pivot to outline
        }
        val fiber = Stroke(1.15.dp.toPx())
        val fissure = Stroke(3.8.dp.toPx())
        val origin = Offset(size.width*.46f, size.height*.48f)
        val foil = Brush.linearGradient(listOf(Color(0xFFFFA81C), Color(0xFFFFF6B7), Color(0xFFEA7B20),
            Color(0xFFFEE6B9), Color(0xFFDA9B3B)))
        val clip = Path().apply {
            val edge = 1.8.dp.toPx()
            addRoundRect(RoundRect(edge, edge, size.width-edge, size.height-edge, CornerRadius(18.dp.toPx())))
        }
        val beam = Brush.radialGradient(listOf(Color(0xFFFFF7D3), Color(0xFFFFC14B), Color(0x00FFE0B5)),
            origin, size.minDimension * .8f)
        val thickness = Offset(1.2.dp.toPx(), 2.5.dp.toPx())
        val ring = Path()
        onDrawWithContent {
            val time = progress()
            val t = if (fracture) .15f + (time-.29f) * (.85f/.71f) else time
            // 先在印刷面内部点亮共享裂缝，再沿完全相同的轮廓分开。
            if (fracture && time < .29f) {
                drawContent()
                val crack = time.phase(.07f,.275f)
                if (crack > 0f) {
                    val r = crack * size.maxDimension * .64f
                    ring.reset()
                    ring.addOval(androidx.compose.ui.geometry.Rect(origin, r))
                    clipPath(clip) {
                        clipPath(ring) {
                            drawCircle(beam, r, origin, alpha = crack*.43f)
                            for ((_, path) in pieces) {
                                drawPath(path, Color(0xFFE97911), alpha = .8f*crack, style = fissure)
                                drawPath(path, Color(0xFFFFFCCD), alpha = crack, style = fiber)
                            }
                        }
                    }
                }
                return@onDrawWithContent
            }
            if (t <= .15f) {
                drawContent()
                return@onDrawWithContent
            }
            original.record { this@onDrawWithContent.drawContent() }
            pieces.forEachIndexed { i, (pivot, outline) ->
                // 裂缝由中部向两端展开。每片绕自身旋转，横向减速，纵向先上扬再下落。
                val start = .15f + abs(pivot.y / size.height - .48f) * (if (fracture) .105f else .24f) + i % 4 * .012f
                val u = ((t - start) / (1f - start)).coerceIn(0f, 1f)
                val spread = if (fracture) 1f - (1f-u)*(1f-u)*(1f-u) else u * (2f - u)
                val flight = if (fracture) .31f + (i%7)*.049f else .75f
                val dx = ((pivot.x - center.x) * flight + (i % 5 - 2) * size.width * .032f) * spread
                val dy = (pivot.y - center.y) * (if (fracture) 1.95f else .6f) * spread +
                    size.height * (1.24f * u * u - (.15f + i % 5 * .061f) * u)
                val turn = (if (i % 2 == 0) 1f else -1f) * (28f + i * 17 % 79) * u
                val shrink = 1f - .68f * u.phase(.17f, 1f)
                val yaw = if (fracture) cos(u * (3.3f + i%5 * .91f)) else 1f - .36f*u
                withTransform({
                    translate(dx, dy)
                    rotate(turn, pivot)
                    scale(shrink * yaw, shrink, pivot)
                }) {
                    if (fracture) withTransform({ translate(thickness.x, thickness.y) }) {
                        drawPath(outline, Color(0xFFB94F0E), alpha = 1f - u)
                    }
                    clipPath(outline) {
                        if (yaw >= 0f) drawLayer(original) else drawPath(outline, foil)
                        if (fracture) {
                            drawPath(outline, Color(0xFFFFB12E), alpha = .87f*(1f-u), style = fissure)
                            drawPath(outline, Color(0xFFFFFDF4), alpha = 1f-u, style = fiber)
                        } else drawPath(outline, Color.White, alpha = .72f * u.phase(0f, .13f), style = fiber)
                    }
                }
            }
        }
    }
}

/** 收藏反馈直接落在这张卡上。卡片先侧倾再回正，光带掠过纸面，边缘飞出几片彩纸。 */
internal fun Modifier.collectPaperCard(tint: Color, progress: () -> Float): Modifier = graphicsLayer {
    val t = progress()
    val lean = t.phase(0f, .17f) - t.phase(.17f, .53f)
    val rebound = t.phase(.22f, .38f) - t.phase(.38f, .69f)
    cameraDistance = 14f * density
    rotationY = -21f * lean + 5f * rebound
    rotationZ = -4.5f * lean + 1.5f * rebound
    scaleX = 1f - .115f * lean + .035f * rebound
    scaleY = scaleX
}.drawWithCache {
    val w = size.width
    val h = size.height
    val corner = CornerRadius(26.dp.toPx())
    val mask = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, corner)) }
    val ribbon = Brush.linearGradient(
        listOf(Color.Transparent, Color.White.copy(.55f), Color.Transparent),
        Offset.Zero, Offset(w * .41f, h * .08f),
    )
    val colors = listOf(tint, Color(0xFF3473DC), Color(0xFFFF9938), Color(0xFF5EB88E))
    val rim = Stroke(2.dp.toPx())
    onDrawWithContent {
        drawContent()
        val t = progress()
        val glow = t.phase(.14f, .29f) - t.phase(.58f, .96f)
        val sweep = w * (-.66f + 2.18f * t.phase(.14f, .72f))
        clipPath(mask) {
            withTransform({ translate(sweep, 0f) }) {
                drawRect(ribbon, Offset(-sweep, 0f), size, alpha = glow)
            }
            drawRoundRect(tint, cornerRadius = corner, style = rim, alpha = glow)
        }
        repeat(22) { i ->
            val delay = .21f + (i * 7 % 9) * .017f
            val u = ((t - delay) / (1f - delay)).coerceIn(0f, 1f)
            if (u == 0f) return@repeat
            val x = .12f + (i * 13 % 11) * .076f - u * (2f - u) * .24f
            val y = (.18f + i * 17 % 40 * .01f) - .64f * u + .98f * u * u
            val width = (3 + i % 4).dp.toPx() * (.2f + .8f * abs(cos(u * 9f + i)))
            withTransform({
                translate(w * (if (i % 2 == 0) x else 1f - x), h * y)
                rotate(i * 118f + u * 250f, Offset.Zero)
            }) {
                drawRoundRect(colors[i % colors.size], size = Size(width, 8.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx()), alpha = u.phase(0f, .09f) - u.phase(.46f, 1f))
            }
        }
    }
}
