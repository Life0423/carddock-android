package com.life0423.carddock.ui

import android.animation.ValueAnimator
import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val cardColors = listOf(
    Color(0xFF14BAA6), Color(0xFFFF495E), Color(0xFF9B6BF9), Color(0xFFFFAA40), Color(0xFF80CA45),
)

@Composable
internal fun BotAvatar(id: String, modifier: Modifier = Modifier, active: Boolean = false, working: Boolean = false) {
    val seed = remember(id) { (id.hashCode() xor (id.hashCode() ushr 16)) and Int.MAX_VALUE }
    val context = LocalContext.current
    val slot = remember(context, id) {
        if (id == "carddock:main") return@remember -1
        val prefs = context.getSharedPreferences("assistant-avatar-slots", Context.MODE_PRIVATE)
        val key = "card:$id"
        if (prefs.contains(key)) prefs.getInt(key, 0) else {
            val next = prefs.getInt("next", 0)
            prefs.edit().putInt(key, next).putInt("next", (next + 1) % (cardColors.size * 4)).apply()
            next
        }
    }
    val color = if (slot == -1) Color(0xFF2687FF) else cardColors[slot % cardColors.size]
    val shape = (slot + 1) % 4
    val body = remember(shape) {
        Path().apply {
            when (shape) {
                0 -> {
                    moveTo(46f, 9f)
                    cubicTo(71f, 5f, 92f, 24f, 92f, 49f)
                    cubicTo(94f, 73f, 75f, 90f, 48f, 91f)
                    cubicTo(24f, 91f, 8f, 75f, 8f, 53f)
                    cubicTo(8f, 32f, 22f, 14f, 46f, 9f)
                }
                1 -> {
                    moveTo(28f, 12f)
                    cubicTo(45f, 7f, 66f, 7f, 76f, 14f)
                    cubicTo(88f, 20f, 92f, 47f, 92f, 65f)
                    cubicTo(91f, 84f, 68f, 89f, 47f, 91f)
                    cubicTo(28f, 92f, 17f, 82f, 12f, 63f)
                    cubicTo(5f, 39f, 8f, 19f, 28f, 12f)
                }
                2 -> {
                    moveTo(55f, 7f)
                    cubicTo(67f, 8f, 90f, 39f, 90f, 59f)
                    cubicTo(90f, 78f, 73f, 91f, 50f, 91f)
                    cubicTo(25f, 91f, 9f, 76f, 10f, 56f)
                    cubicTo(11f, 40f, 42f, 6f, 55f, 7f)
                }
                else -> {
                    moveTo(34f, 11f)
                    quadraticTo(40f, 6f, 50f, 9f)
                    lineTo(74f, 17f)
                    quadraticTo(81f, 19f, 84f, 27f)
                    lineTo(93f, 54f)
                    quadraticTo(95f, 61f, 90f, 68f)
                    lineTo(71f, 88f)
                    quadraticTo(66f, 93f, 58f, 91f)
                    lineTo(25f, 83f)
                    quadraticTo(17f, 81f, 14f, 73f)
                    lineTo(7f, 49f)
                    quadraticTo(5f, 42f, 11f, 35f)
                }
            }
            close()
        }
    }
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val motionEnabled = scale?.let { it.scaleFactor > 0f } ?: ValueAnimator.areAnimatorsEnabled()
    val phase = if (motionEnabled) {
        rememberInfiniteTransition(label = "Avatar").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(
                durationMillis = (if (working) 1450 else 3300) + seed % 600, easing = LinearEasing,
            )),
            label = "Breath and gaze",
        )
    } else null
    Canvas(modifier.size(46.dp)) {
        val side = size.minDimension
        val t = ((phase?.value ?: 0f) + (seed % 97) / 97f) % 1f
        val wave = if (motionEnabled) sin(2 * PI * t).toFloat() else 0f
        val blink = if (motionEnabled) (abs(t - 0.78f) / 0.035f).coerceIn(0.15f, 1f) else 1f
        val eyeHeight = (if (active) 20f else 17f) * blink
        val gaze = wave * (if (working) 5.5f else 1.5f)
        withTransform({
            translate((size.width - side) / 2f, (size.height - side) / 2f)
            scale(side / 100f, side / 100f, Offset.Zero)
            rotate(-13f + wave * (if (working) 6f else 3f), Offset(50f, 50f))
            scale(1f - 0.015f * wave, 1f + 0.025f * wave, Offset(50f, 78f))
        }) {
            drawPath(body, color)
            repeat(2) { index ->
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(48f + index * 17f + gaze, 42f - eyeHeight / 2f - index * 1.5f),
                    size = Size(8.5f - index, eyeHeight), cornerRadius = CornerRadius(4.3f),
                )
            }
        }
    }
}
