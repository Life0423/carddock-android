package com.life0423.carddock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform

/** 模板索引用的任务插画，独立于用户的来源页面和卡片封面。 */
internal enum class TemplateCover(val source: String, val title: String, val paper: Color, val ink: Color) {
    Empty("菜鸟", "核验无待取件", Color(0xFFDCECF6), Color(0xFF23577E)),
    Parcels("菜鸟", "查看待取包裹", Color(0xFFD4E5F2), Color(0xFF23577E)),
    Lunch("美团外卖", "按预算选午餐", Color(0xFFFAE7AD), Color(0xFF78500E)),
    Books("番茄小说", "找完结未读书", Color(0xFFFADED4), Color(0xFF943E30)),
    Order("美团外卖", "美团外卖订单", Color(0xFFFAE7AD), Color(0xFF78500E)),
}

@Composable
internal fun TemplateIllustration(cover: TemplateCover, modifier: Modifier) {
    Canvas(modifier) {
        val ink = cover.ink
        val stroke = Stroke(2f, cap = StrokeCap.Round)
        withTransform({ scale(size.width / 64f, size.height / 64f, Offset.Zero) }) {
            fun segment(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 2f) =
                drawLine(ink, Offset(x1, y1), Offset(x2, y2), width, StrokeCap.Round)
            fun shape(path: Path) {
                drawPath(path, Color.White.copy(alpha = .85f))
                drawPath(path, ink, style = stroke)
            }
            when (cover) {
                TemplateCover.Empty -> {
                    drawRoundRect(ink.copy(alpha = .13f), Offset(15f, 17f), Size(36f, 43f), CornerRadius(5f))
                    drawRoundRect(Color.White, Offset(11f, 11f), Size(36f, 43f), CornerRadius(5f))
                    drawRoundRect(ink, Offset(11f, 11f), Size(36f, 43f), CornerRadius(5f), style = stroke)
                    segment(18f, 21f, 36f, 21f)
                    segment(18f, 27f, 28f, 27f)
                    drawCircle(ink, 12f, Offset(45f, 45f))
                    drawPath(Path().apply { moveTo(39f, 45f); lineTo(43f, 49f); lineTo(51f, 41f) },
                        Color.White, style = Stroke(2.6f, cap = StrokeCap.Round))
                }
                TemplateCover.Parcels -> {
                    shape(Path().apply {
                        moveTo(7f, 26f); lineTo(34f, 13f); lineTo(58f, 24f); lineTo(58f, 44f)
                        lineTo(31f, 58f); lineTo(7f, 46f); close()
                    })
                    segment(7f, 26f, 31f, 37f)
                    segment(31f, 37f, 58f, 24f)
                    segment(31f, 37f, 31f, 57f)
                    drawPath(Path().apply {
                        moveTo(16f, 22f); lineTo(21f, 19f); lineTo(45f, 30f); lineTo(45f, 39f)
                        lineTo(40f, 42f); lineTo(40f, 33f); close()
                    }, ink)
                    segment(13f, 41f, 21f, 45f)
                }
                TemplateCover.Lunch -> {
                    segment(32f, 35f, 57f, 10f)
                    segment(37f, 35f, 62f, 13f)
                    shape(Path().apply {
                        moveTo(5f, 34f); lineTo(56f, 34f); quadraticTo(53f, 54f, 34f, 55f)
                        lineTo(26f, 55f); quadraticTo(8f, 53f, 5f, 34f); close()
                    })
                    segment(9f, 40f, 52f, 40f)
                    segment(23f, 57f, 39f, 57f, 3f)
                    drawPath(Path().apply {
                        moveTo(17f, 29f); cubicTo(24f, 22f, 14f, 20f, 20f, 13f)
                        moveTo(26f, 29f); cubicTo(33f, 22f, 23f, 20f, 29f, 13f)
                    }, ink, style = stroke)
                }
                TemplateCover.Books -> {
                    shape(Path().apply {
                        moveTo(3f, 17f); quadraticTo(19f, 14f, 31f, 23f)
                        quadraticTo(45f, 14f, 60f, 17f); lineTo(60f, 48f)
                        quadraticTo(44f, 46f, 31f, 55f); quadraticTo(18f, 47f, 3f, 49f); close()
                    })
                    segment(31f, 24f, 31f, 54f)
                    segment(9f, 26f, 23f, 29f)
                    segment(9f, 32f, 23f, 35f)
                    drawPath(Path().apply {
                        moveTo(43f, 18f); lineTo(51f, 16f); lineTo(51f, 34f)
                        lineTo(47f, 31f); lineTo(43f, 36f); close()
                    }, ink)
                }
                TemplateCover.Order -> {
                    shape(Path().apply {
                        moveTo(13f, 7f); lineTo(51f, 7f); lineTo(51f, 56f); lineTo(44f, 52f)
                        lineTo(38f, 56f); lineTo(32f, 52f); lineTo(25f, 56f); lineTo(19f, 52f); lineTo(13f, 56f); close()
                    })
                    segment(21f, 19f, 42f, 19f)
                    segment(21f, 28f, 36f, 28f)
                    segment(21f, 41f, 42f, 41f)
                }
            }
        }
    }
}
