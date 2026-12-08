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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.ui.theme.DockColors

/**
 * 现代精致双色线性模板标识：
 * 淘汰旧版高饱和糖果底色与幼稚简笔画，统一为低饱和莫兰迪底色（深浅双模式自适应）+ 极细建筑感几何线性符号。
 */
internal enum class TemplateCover(
    val source: String,
    val title: String,
    private val lightPaper: Color,
    private val darkPaper: Color,
    private val lightInk: Color,
    private val darkInk: Color,
) {
    Empty("菜鸟", "核验无待取件", Color(0xFFEEF3F8), Color(0xFF1A222E), Color(0xFF2B5C8F), Color(0xFF7CB2E8)),
    Parcels("菜鸟", "查看待取包裹", Color(0xFFEDF2F8), Color(0xFF1A212D), Color(0xFF2553E5), Color(0xFF7FA2FF)),
    Lunch("美团外卖", "按预算选午餐", Color(0xFFF8F3E8), Color(0xFF252017), Color(0xFFB56B12), Color(0xFFE6A84E)),
    Books("番茄小说", "找完结未读书", Color(0xFFF7EFEF), Color(0xFF261C1E), Color(0xFFB04A44), Color(0xFFE8867F)),
    Order("美团外卖", "美团外卖订单", Color(0xFFF6F2E9), Color(0xFF241F17), Color(0xFF9C5D14), Color(0xFFE2A856));

    val paper: Color
        @Composable get() = if (DockColors.isDark) darkPaper else lightPaper

    val ink: Color
        @Composable get() = if (DockColors.isDark) darkInk else lightInk
}

internal val TemplateDefinition.catalogCover: TemplateCover?
    get() = when (id) {
        "cainiao-empty" -> TemplateCover.Empty
        "cainiao-summary" -> TemplateCover.Parcels
        "meituan-lunch" -> TemplateCover.Lunch
        "fanqie-finished-unread" -> TemplateCover.Books
        else -> null
    }

@Composable
internal fun TemplateIllustration(cover: TemplateCover, modifier: Modifier) {
    val ink = cover.ink
    val softFill = ink.copy(alpha = 0.14f)
    Canvas(modifier) {
        val stroke = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({ scale(size.width / 48f, size.height / 48f, Offset.Zero) }) {
            when (cover) {
                TemplateCover.Empty -> {
                    // 极简已核验凭证图标
                    drawRoundRect(softFill, Offset(9f, 7f), Size(24f, 30f), CornerRadius(5f))
                    drawRoundRect(ink, Offset(9f, 7f), Size(24f, 30f), CornerRadius(5f), style = stroke)
                    drawLine(ink, Offset(15f, 16f), Offset(27f, 16f), 2.4f, StrokeCap.Round)
                    drawLine(ink, Offset(15f, 22f), Offset(22f, 22f), 2.4f, StrokeCap.Round)
                    drawCircle(ink, 8.5f, Offset(33f, 33f))
                    drawPath(
                        Path().apply { moveTo(29.2f, 33.2f); lineTo(32f, 36f); lineTo(37f, 30.5f) },
                        Color.White,
                        style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                TemplateCover.Parcels -> {
                    // 极简几何快递立方体
                    val cube = Path().apply {
                        moveTo(24f, 8f); lineTo(39f, 16f); lineTo(39f, 32f)
                        lineTo(24f, 40f); lineTo(9f, 32f); lineTo(9f, 16f); close()
                    }
                    drawPath(cube, softFill)
                    drawPath(cube, ink, style = stroke)
                    drawLine(ink, Offset(9f, 16f), Offset(24f, 24f), 2.4f, StrokeCap.Round)
                    drawLine(ink, Offset(39f, 16f), Offset(24f, 24f), 2.4f, StrokeCap.Round)
                    drawLine(ink, Offset(24f, 24f), Offset(24f, 40f), 2.4f, StrokeCap.Round)
                    drawLine(ink, Offset(16.5f, 12f), Offset(31.5f, 20f), 2.4f, StrokeCap.Round)
                }
                TemplateCover.Lunch -> {
                    // 极简几何餐碗与热气弧线
                    val bowl = Path().apply {
                        moveTo(9f, 24f); lineTo(39f, 24f)
                        cubicTo(39f, 34.5f, 32.5f, 39f, 24f, 39f)
                        cubicTo(15.5f, 39f, 9f, 34.5f, 9f, 24f); close()
                    }
                    drawPath(bowl, softFill)
                    drawPath(bowl, ink, style = stroke)
                    drawLine(ink, Offset(17f, 41f), Offset(31f, 41f), 2.6f, StrokeCap.Round)
                    drawLine(ink, Offset(18f, 17f), Offset(18f, 12f), 2.2f, StrokeCap.Round)
                    drawLine(ink, Offset(24f, 17f), Offset(24f, 10f), 2.2f, StrokeCap.Round)
                    drawLine(ink, Offset(30f, 17f), Offset(30f, 12f), 2.2f, StrokeCap.Round)
                }
                TemplateCover.Books -> {
                    // 极简书页与书签
                    drawRoundRect(softFill, Offset(10f, 8f), Size(28f, 32f), CornerRadius(5f))
                    drawRoundRect(ink, Offset(10f, 8f), Size(28f, 32f), CornerRadius(5f), style = stroke)
                    drawLine(ink, Offset(16f, 8f), Offset(16f, 40f), 2.2f, StrokeCap.Round)
                    val ribbon = Path().apply {
                        moveTo(27f, 8f); lineTo(33f, 8f); lineTo(33f, 21f)
                        lineTo(30f, 18.5f); lineTo(27f, 21f); close()
                    }
                    drawPath(ribbon, ink)
                }
                TemplateCover.Order -> {
                    // 极简小票订单符号
                    val receipt = Path().apply {
                        moveTo(12f, 8f); lineTo(36f, 8f); lineTo(36f, 39f)
                        lineTo(31f, 35.5f); lineTo(26f, 39f); lineTo(22f, 35.5f)
                        lineTo(17f, 39f); lineTo(12f, 35.5f); close()
                    }
                    drawPath(receipt, softFill)
                    drawPath(receipt, ink, style = stroke)
                    drawLine(ink, Offset(18f, 17f), Offset(30f, 17f), 2.4f, StrokeCap.Round)
                    drawLine(ink, Offset(18f, 23f), Offset(27f, 23f), 2.4f, StrokeCap.Round)
                    drawLine(ink, Offset(18f, 29f), Offset(24f, 29f), 2.4f, StrokeCap.Round)
                }
            }
        }
    }
}
