package com.life0423.carddock.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 卡坞（CardDock）精细化语义色板定义。
 * 遵循精密极简工艺：低饱和温润石白/纯邃暗石基底、克制发丝边线、高辨识深墨主操作与沉稳钴蓝语义焦点。
 */
@Immutable
data class DockPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val raised: Color,
    val outline: Color,
    val outlineStrong: Color,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val accentSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val blue: Color,
    val success: Color,
    val successSoft: Color,
    val error: Color,
    val errorSoft: Color,
    val floatingDock: Color,
    val cardTopHighlight: Color,
    val heroDarkStart: Color,
    val heroDarkEnd: Color,
)

/** 浅色主视觉：清朗中性灰白画布 + 纯白精密卡面 + 发丝冷灰边 + 克制现代钴蓝与翡翠强调。 */
val LightDockPalette = DockPalette(
    isDark = false,
    background = Color(0xFFF2F4F7),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFF6F7F9),
    raised = Color(0xFFEBEEF3),
    outline = Color(0x10111827),
    outlineStrong = Color(0x1F111827),
    ink = Color(0xFF111827),
    muted = Color(0xFF6B7280),
    accent = Color(0xFF2563EB),
    accentSoft = Color(0xFFEFF6FF),
    amber = Color(0xFFD97706),
    amberSoft = Color(0xFFFFFBEB),
    blue = Color(0xFF2563EB),
    success = Color(0xFF10B981),
    successSoft = Color(0xFFECFDF5),
    error = Color(0xFFDC2626),
    errorSoft = Color(0xFFFEF2F2),
    floatingDock = Color(0xFAFFFFFF),
    cardTopHighlight = Color(0x00FFFFFF),
    heroDarkStart = Color(0xFF141824),
    heroDarkEnd = Color(0xFF1E2538),
)

/** 深色 OLED 视觉：纯邃深墨黑底 + 精密暗石浮起卡面 + 细腻冷白微光边。 */
val DarkDockPalette = DockPalette(
    isDark = true,
    background = Color(0xFF0B0D12),
    surface = Color(0xFF161920),
    surfaceSubtle = Color(0xFF1E222B),
    raised = Color(0xFF272C38),
    outline = Color(0x14FFFFFF),
    outlineStrong = Color(0x26FFFFFF),
    ink = Color(0xFFF3F4F6),
    muted = Color(0xFF9CA3AF),
    accent = Color(0xFF60A5FA),
    accentSoft = Color(0x2460A5FA),
    amber = Color(0xFFFBBF24),
    amberSoft = Color(0x26FBBF24),
    blue = Color(0xFF60A5FA),
    success = Color(0xFF34D399),
    successSoft = Color(0x2434D399),
    error = Color(0xFFF87171),
    errorSoft = Color(0x24F87171),
    floatingDock = Color(0xFA12141A),
    cardTopHighlight = Color(0x1AFFFFFF),
    heroDarkStart = Color(0xFF111520),
    heroDarkEnd = Color(0xFF1A2030),
)

val LocalDockPalette = staticCompositionLocalOf { LightDockPalette }

/** 供非 Compose 的系统浮层（Accessibility Overlay 等）按当前系统深浅色读取同一套色板。 */
fun dockPaletteFor(context: Context): DockPalette {
    val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    return if (night) DarkDockPalette else LightDockPalette
}

/**
 * 全局动态语义色入口。所有页面引用此处命名色，自动无缝切换浅/深主题。
 */
object DockColors {
    val palette: DockPalette
        @Composable @ReadOnlyComposable get() = LocalDockPalette.current

    val isDark: Boolean
        @Composable @ReadOnlyComposable get() = palette.isDark

    val Background: Color
        @Composable @ReadOnlyComposable get() = palette.background

    val Surface: Color
        @Composable @ReadOnlyComposable get() = palette.surface

    val SurfaceSubtle: Color
        @Composable @ReadOnlyComposable get() = palette.surfaceSubtle

    val Raised: Color
        @Composable @ReadOnlyComposable get() = palette.raised

    val Outline: Color
        @Composable @ReadOnlyComposable get() = palette.outline

    val OutlineStrong: Color
        @Composable @ReadOnlyComposable get() = palette.outlineStrong

    /** 品牌焦点强调色（沉稳钴蓝），保留 Mint 别名以无痛兼容存量调用点。 */
    val Accent: Color
        @Composable @ReadOnlyComposable get() = palette.accent

    val OnAccent: Color
        @Composable @ReadOnlyComposable get() = if (palette.isDark) Color(0xFF0A0B0E) else Color.White

    val Mint: Color
        @Composable @ReadOnlyComposable get() = palette.accent

    val AccentSoft: Color
        @Composable @ReadOnlyComposable get() = palette.accentSoft

    val Amber: Color
        @Composable @ReadOnlyComposable get() = palette.amber

    val AmberSoft: Color
        @Composable @ReadOnlyComposable get() = palette.amberSoft

    val Blue: Color
        @Composable @ReadOnlyComposable get() = palette.blue

    val Success: Color
        @Composable @ReadOnlyComposable get() = palette.success

    val SuccessSoft: Color
        @Composable @ReadOnlyComposable get() = palette.successSoft

    val Text: Color
        @Composable @ReadOnlyComposable get() = palette.ink

    val Muted: Color
        @Composable @ReadOnlyComposable get() = palette.muted

    val Error: Color
        @Composable @ReadOnlyComposable get() = palette.error

    val ErrorSoft: Color
        @Composable @ReadOnlyComposable get() = palette.errorSoft

    val FloatingDock: Color
        @Composable @ReadOnlyComposable get() = palette.floatingDock

    val CardTopHighlight: Color
        @Composable @ReadOnlyComposable get() = palette.cardTopHighlight
}

private fun dockColorScheme(p: DockPalette) = if (p.isDark) {
    darkColorScheme(
        primary = p.ink,
        onPrimary = p.background,
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.accent,
        secondary = p.accent,
        onSecondary = Color(0xFF0A1024),
        secondaryContainer = p.raised,
        onSecondaryContainer = p.ink,
        tertiary = p.amber,
        background = p.background,
        onBackground = p.ink,
        surface = p.surface,
        onSurface = p.ink,
        surfaceVariant = p.surfaceSubtle,
        onSurfaceVariant = p.muted,
        surfaceContainerLowest = p.background,
        surfaceContainerLow = p.surfaceSubtle,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surface,
        surfaceContainerHighest = p.raised,
        outline = p.outlineStrong,
        outlineVariant = p.outline,
        error = p.error,
    )
} else {
    lightColorScheme(
        primary = p.ink,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.accent,
        secondary = p.accent,
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = p.raised,
        onSecondaryContainer = p.ink,
        tertiary = p.amber,
        background = p.background,
        onBackground = p.ink,
        surface = p.surface,
        onSurface = p.ink,
        surfaceVariant = p.surfaceSubtle,
        onSurfaceVariant = p.muted,
        surfaceContainerLowest = p.background,
        surfaceContainerLow = p.surfaceSubtle,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surface,
        surfaceContainerHighest = p.raised,
        outline = p.outlineStrong,
        outlineVariant = p.outline,
        error = p.error,
    )
}

/**
 * 克制、纤细、具现代编辑感的中文与数字排版字阶：
 * 避免全屏大粗黑字造成的厚重廉价感，靠字阶反差、行高与等宽数字（tnum）建立秩序。
 */
val DockTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontSize = 22.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.35).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.25).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 17.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(
        fontSize = 14.5.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum",
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum",
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
)

/** 更利落克制的几何圆角阶梯，告别肥厚泡泡感。 */
val DockShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** 卡坞统一主题容器，默认跟随系统深浅模式，也允许在截图测试或预览中显式指定 [darkTheme]。 */
@Composable
fun CardDockTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkDockPalette else LightDockPalette
    CompositionLocalProvider(LocalDockPalette provides palette) {
        MaterialTheme(
            colorScheme = dockColorScheme(palette),
            typography = DockTypography,
            shapes = DockShapes,
            content = content,
        )
    }
}
