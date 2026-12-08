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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private val cardAccents = listOf(
    Color(0xFF2563EB),
    Color(0xFF0D9488),
    Color(0xFF6366F1),
    Color(0xFFD97706),
    Color(0xFFE11D48),
)

/**
 * 成熟克制的几何品牌徽标：
 * - 主对话使用深岩灰至钴蓝渐变圆标，内嵌卡匣叠层 + 精致微星辉；
 * - 单卡会话使用对应卡片主题色圆润方标与极简双层卡徽记，告别卡通贴纸感。
 */
@Composable
internal fun BotAvatar(id: String, modifier: Modifier = Modifier, active: Boolean = false, working: Boolean = false) {
    val context = LocalContext.current
    val slot = remember(context, id) {
        if (id == "carddock:main") return@remember -1
        val prefs = context.getSharedPreferences("assistant-avatar-slots", Context.MODE_PRIVATE)
        val key = "card:$id"
        if (prefs.contains(key)) prefs.getInt(key, 0) else {
            val next = prefs.getInt("next", 0)
            prefs.edit().putInt(key, next).putInt("next", (next + 1) % (cardAccents.size * 4)).apply()
            next
        }
    }
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val motionEnabled = scale?.let { it.scaleFactor > 0f } ?: ValueAnimator.areAnimatorsEnabled()
    val phase = if (motionEnabled && working) {
        rememberInfiniteTransition(label = "Emblem").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 1600, easing = LinearEasing)),
            label = "Halo",
        )
    } else null

    val spark = remember {
        Path().apply {
            moveTo(50f, 26f)
            quadraticTo(52.5f, 47.5f, 74f, 50f)
            quadraticTo(52.5f, 52.5f, 50f, 74f)
            quadraticTo(47.5f, 52.5f, 26f, 50f)
            quadraticTo(47.5f, 47.5f, 50f, 26f)
            close()
        }
    }

    Canvas(modifier.size(46.dp)) {
        val side = size.minDimension
        val pulse = if (phase != null) sin(2 * PI * phase.value).toFloat() else 0f
        withTransform({
            translate((size.width - side) / 2f, (size.height - side) / 2f)
            scale(side / 100f, side / 100f, Offset.Zero)
        }) {
            if (slot < 0) {
                if (working) {
                    drawCircle(
                        color = Color(0xFF2563EB).copy(alpha = 0.14f + 0.08f * pulse),
                        radius = 47f + 2f * pulse,
                        center = Offset(50f, 50f),
                    )
                }
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF141824), Color(0xFF1E3A8A), Color(0xFF2563EB)),
                        start = Offset(12f, 12f),
                        end = Offset(88f, 88f),
                    ),
                    radius = 44f,
                    center = Offset(50f, 50f),
                )
                drawCircle(
                    color = Color.White.copy(alpha = if (active) 0.22f else 0.14f),
                    radius = 43.2f,
                    center = Offset(50f, 50f),
                    style = Stroke(width = 1.6f),
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.24f),
                    topLeft = Offset(28f, 28f),
                    size = Size(44f, 44f),
                    cornerRadius = CornerRadius(13f, 13f),
                    style = Stroke(width = 2.2f),
                )
                drawPath(spark, color = Color.White)
            } else {
                val base = cardAccents[slot % cardAccents.size]
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(base, base.copy(alpha = 0.78f)),
                        start = Offset(10f, 10f),
                        end = Offset(90f, 90f),
                    ),
                    topLeft = Offset(8f, 8f),
                    size = Size(84f, 84f),
                    cornerRadius = CornerRadius(24f, 24f),
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.22f),
                    topLeft = Offset(9f, 9f),
                    size = Size(82f, 82f),
                    cornerRadius = CornerRadius(23f, 23f),
                    style = Stroke(width = 1.5f),
                )
                // 极简双层卡匣徽记
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.45f),
                    topLeft = Offset(28f, 27f),
                    size = Size(44f, 32f),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(width = 3.2f, join = StrokeJoin.Round),
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(28f, 42f),
                    size = Size(44f, 30f),
                    cornerRadius = CornerRadius(8f, 8f),
                )
                drawLine(
                    color = base,
                    start = Offset(38f, 57f),
                    end = Offset(62f, 57f),
                    strokeWidth = 3.5f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
