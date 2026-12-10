package com.life0423.carddock.ui

import android.content.Context
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowInsetsControllerCompat
import com.life0423.carddock.ui.theme.DockColors
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 卡片实时视口归一化裁切框（坐标均在 [0f, 1f] 区间内）。
 * 参照标准手机竖屏取景画布（约 9:16 比例），驱动 TextureView GPU 矩阵、WebView 1:1 视口定位与首页宽/方卡归档。
 */
@Immutable
@Serializable
data class ViewportCrop(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(MIN_SPAN)
    val height: Float get() = (bottom - top).coerceAtLeast(MIN_SPAN)

    /** 结合标准手机视口（9:16）推算用户框选区域的实际展示宽高比。 */
    val effectiveAspect: Float get() = (width * 9f) / (height * 16f)

    /** 横向宽幅特写（如取件码、状态横条）自动升格为首页全宽卡。 */
    val prefersWideCard: Boolean get() = effectiveAspect >= 1.28f

    fun clamped(): ViewportCrop {
        val l = left.coerceIn(0f, 1f - MIN_SPAN)
        val t = top.coerceIn(0f, 1f - MIN_SPAN)
        val r = right.coerceIn(l + MIN_SPAN, 1f)
        val b = bottom.coerceIn(t + MIN_SPAN, 1f)
        return ViewportCrop(l, t, r, b)
    }

    /**
     * 计算把归一化区域无损铺满目标容器的 Android Matrix（用于 TextureView 实时流 GPU 变换与触控逆矩阵）。
     * 采用基于源竖屏比例的合理缩放，避免在 2:1 宽卡中对文字产生 3x 以上过度放大。
     */
    fun toTextureMatrix(viewWidth: Float, viewHeight: Float): Matrix {
        val scale = (1f / width).coerceAtMost(2.4f)
        val centerX = (left + right) * 0.5f
        val centerY = (top + bottom) * 0.5f
        return Matrix().apply {
            setScale(scale, scale)
            postTranslate(
                viewWidth * (0.5f - centerX * scale),
                viewHeight * (0.5f - centerY * scale),
            )
        }
    }

    companion object {
        const val MIN_SPAN = 0.16f
        const val REFERENCE_ASPECT = 9f / 16f
        val WIDE_2_1 = ViewportCrop(0.05f, 0.20f, 0.95f, 0.48f)
        val SQUARE_1_1 = ViewportCrop(0.08f, 0.18f, 0.92f, 0.65f)
    }
}

/** UI 层轻量本地裁切存储（SharedPreferences），不污染 `core` 持久化模型。 */
internal class ViewportCropStore(context: Context) {
    private val prefs = context.getSharedPreferences("card-viewport-crops-v1", Context.MODE_PRIVATE)
    private val map = mutableStateMapOf<String, ViewportCrop>()

    init {
        val raw = prefs.getString(KEY_ITEMS, null)
        if (!raw.isNullOrBlank()) {
            runCatching { Json.decodeFromString<Map<String, ViewportCrop>>(raw) }
                .getOrNull()
                ?.forEach { (id, crop) -> map[id] = crop.clamped() }
        }
    }

    operator fun get(cardId: String): ViewportCrop? = map[cardId]

    fun set(cardId: String, crop: ViewportCrop?) {
        if (crop == null) map.remove(cardId) else map[cardId] = crop.clamped()
        prefs.edit().putString(KEY_ITEMS, Json.encodeToString(map.toMap())).apply()
    }

    fun retain(validCardIds: Set<String>) {
        val stale = map.keys.filterNot { it in validCardIds }
        if (stale.isEmpty()) return
        stale.forEach { map.remove(it) }
        prefs.edit().putString(KEY_ITEMS, Json.encodeToString(map.toMap())).apply()
    }

    companion object {
        private const val KEY_ITEMS = "items"
    }
}

internal val LocalViewportCrops = compositionLocalOf<ViewportCropStore?> { null }

/**
 * 为动态排版的 WebView 提供 1:1 忠实框选容器：
 * 内部仍按手机竖屏比例（width × width/0.56）排版网页，再仅按宽度比例平移缩放对准 [crop]，
 * 彻底杜绝在 2:1 矮宽卡里被 3.3x 过度放大成巨型截断字符的问题。
 */
@Composable
internal fun CroppedWebViewport(
    crop: ViewportCrop?,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.TopStart) {
        val cardW = maxWidth
        val cardH = maxHeight
        // 以最小 360dp 手机视口排版，显式 Constraints.fixed + place(0, 0) 锚定左上角，
        // 避免 Compose requiredWidth 自动居中把网页内容推出左侧可视区。
        val virtualW = maxOf(cardW, 360.dp)
        val fullH = virtualW / ViewportCrop.REFERENCE_ASPECT
        val density = LocalDensity.current
        val cardWPx = with(density) { cardW.toPx() }.roundToInt().coerceAtLeast(1)
        val cardHPx = with(density) { cardH.toPx() }.roundToInt().coerceAtLeast(1)
        val virtualWPx = with(density) { virtualW.toPx() }.roundToInt().coerceAtLeast(1)
        val fullHPx = with(density) { fullH.toPx() }.roundToInt().coerceAtLeast(1)
        val baseScale = cardWPx.toFloat() / virtualWPx.toFloat()

        val scale: Float
        val tx: Float
        val ty: Float
        if (crop == null) {
            scale = baseScale
            tx = 0f
            ty = 0f
        } else {
            scale = (baseScale / crop.width).coerceIn(baseScale, baseScale * 2.2f)
            val centerX = (crop.left + crop.right) * 0.5f
            val centerY = (crop.top + crop.bottom) * 0.5f
            val rawTx = cardWPx * 0.5f - centerX * virtualWPx * scale
            val rawTy = cardHPx * 0.5f - centerY * fullHPx * scale
            tx = rawTx.coerceIn((cardWPx - virtualWPx * scale).coerceAtMost(0f), 0f)
            ty = rawTy.coerceIn((cardHPx - fullHPx * scale).coerceAtMost(0f), 0f)
        }

        content(
            Modifier
                .layout { measurable, _ ->
                    val placeable = measurable.measure(Constraints.fixed(virtualWPx, fullHPx))
                    layout(cardWPx, cardHPx) {
                        placeable.place(0, 0)
                    }
                }
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = tx
                    translationY = ty
                },
        )
    }
}

/**
 * 对静态照片封面应用居中裁切缩放（限制最大倍率避免画质崩坏）。
 */
internal fun Modifier.applyViewportCrop(crop: ViewportCrop?): Modifier {
    if (crop == null) return this
    return this.graphicsLayer {
        val scale = max(1f / crop.width, 1f / crop.height).coerceAtMost(2.2f)
        val centerX = (crop.left + crop.right) * 0.5f
        val centerY = (crop.top + crop.bottom) * 0.5f
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = scale
        scaleY = scale
        translationX = (size.width * (0.5f - centerX * scale)).coerceIn(size.width * (1f - scale), 0f)
        translationY = (size.height * (0.5f - centerY * scale)).coerceIn(size.height * (1f - scale), 0f)
        clip = true
    }
}

private enum class CropDragHandle { NONE, TL, TR, BL, BR, BODY }

/**
 * 全屏「自定义实时框选器」：
 * 配合 `decorFitsSystemWindows = false` 与 `systemBarsPadding()`，在 Android 16 手势导航与 150% 大字号下绝不裁切底部操作与说明。
 */
@Composable
internal fun LiveCropEditorOverlay(
    initialCrop: ViewportCrop?,
    onCancel: () -> Unit,
    onApply: (ViewportCrop?) -> Unit,
    previewContent: @Composable () -> Unit,
) {
    var crop by remember(initialCrop) { mutableStateOf(initialCrop ?: ViewportCrop.WIDE_2_1) }
    var activePreset by remember(initialCrop) { mutableStateOf(if (initialCrop == null) 0 else -1) }
    val density = LocalDensity.current
    val view = LocalView.current
    val context = LocalContext.current
    val appIsDark = DockColors.isDark

    // 深色取景画布启用白色系统栏图标；退出（应用/恢复全图/取消/返回）时在同一宿主窗口内确定性恢复主题图标对比度。
    DisposableEffect(view, appIsDark) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: context.findActivity()?.window
        if (window != null) {
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
        onDispose {
            val hostWindow = context.findActivity()?.window ?: window
            if (hostWindow != null) {
                val restoreLight = !appIsDark
                WindowInsetsControllerCompat(hostWindow, hostWindow.decorView).apply {
                    isAppearanceLightStatusBars = restoreLight
                    isAppearanceLightNavigationBars = restoreLight
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0B0E))
            .systemBarsPadding()
            .testTag("live_crop_editor"),
    ) {
        // 顶栏：取消 · 标题 · 应用
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "取消",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Text(
                text = "框选实时显示区",
                color = Color.White,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Surface(
                onClick = { onApply(crop.clamped()) },
                shape = CircleShape,
                color = Color.White,
                contentColor = Color(0xFF121318),
                modifier = Modifier.testTag("crop_apply"),
            ) {
                Text(
                    text = "应用",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 6.dp),
                )
            }
        }

        // 中央完整页面画布 + 可拖拽四角取景框
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF161922)),
        ) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val canvasHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val touchSlopPx = with(density) { 36.dp.toPx() }
            var dragHandle by remember { mutableStateOf(CropDragHandle.NONE) }

            Box(Modifier.fillMaxSize()) {
                previewContent()
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .pointerInput(canvasWidthPx, canvasHeightPx) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val l = crop.left * canvasWidthPx
                                val t = crop.top * canvasHeightPx
                                val r = crop.right * canvasWidthPx
                                val b = crop.bottom * canvasHeightPx
                                dragHandle = when {
                                    hypot(start.x - l, start.y - t) <= touchSlopPx -> CropDragHandle.TL
                                    hypot(start.x - r, start.y - t) <= touchSlopPx -> CropDragHandle.TR
                                    hypot(start.x - l, start.y - b) <= touchSlopPx -> CropDragHandle.BL
                                    hypot(start.x - r, start.y - b) <= touchSlopPx -> CropDragHandle.BR
                                    start.x in l..r && start.y in t..b -> CropDragHandle.BODY
                                    else -> CropDragHandle.NONE
                                }
                            },
                            onDragEnd = { dragHandle = CropDragHandle.NONE },
                            onDragCancel = { dragHandle = CropDragHandle.NONE },
                            onDrag = { change, dragAmount ->
                                if (dragHandle == CropDragHandle.NONE) return@detectDragGestures
                                change.consume()
                                activePreset = 0
                                val dx = dragAmount.x / canvasWidthPx
                                val dy = dragAmount.y / canvasHeightPx
                                val cur = crop
                                crop = when (dragHandle) {
                                    CropDragHandle.TL -> cur.copy(
                                        left = (cur.left + dx).coerceIn(0f, cur.right - ViewportCrop.MIN_SPAN),
                                        top = (cur.top + dy).coerceIn(0f, cur.bottom - ViewportCrop.MIN_SPAN),
                                    )
                                    CropDragHandle.TR -> cur.copy(
                                        right = (cur.right + dx).coerceIn(cur.left + ViewportCrop.MIN_SPAN, 1f),
                                        top = (cur.top + dy).coerceIn(0f, cur.bottom - ViewportCrop.MIN_SPAN),
                                    )
                                    CropDragHandle.BL -> cur.copy(
                                        left = (cur.left + dx).coerceIn(0f, cur.right - ViewportCrop.MIN_SPAN),
                                        bottom = (cur.bottom + dy).coerceIn(cur.top + ViewportCrop.MIN_SPAN, 1f),
                                    )
                                    CropDragHandle.BR -> cur.copy(
                                        right = (cur.right + dx).coerceIn(cur.left + ViewportCrop.MIN_SPAN, 1f),
                                        bottom = (cur.bottom + dy).coerceIn(cur.top + ViewportCrop.MIN_SPAN, 1f),
                                    )
                                    CropDragHandle.BODY -> {
                                        val w = cur.width
                                        val h = cur.height
                                        val nl = (cur.left + dx).coerceIn(0f, 1f - w)
                                        val nt = (cur.top + dy).coerceIn(0f, 1f - h)
                                        ViewportCrop(nl, nt, nl + w, nt + h)
                                    }
                                    CropDragHandle.NONE -> cur
                                }
                            },
                        )
                    },
            ) {
                val rect = Rect(
                    left = crop.left * size.width,
                    top = crop.top * size.height,
                    right = crop.right * size.width,
                    bottom = crop.bottom * size.height,
                )
                val radius = 14.dp.toPx()
                drawRect(Color(0x9908090D))
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = rect.topLeft,
                    size = rect.size,
                    cornerRadius = CornerRadius(radius, radius),
                    blendMode = BlendMode.Clear,
                )
                // 细腻三分辅助线
                val gridColor = Color.White.copy(alpha = 0.22f)
                val gridStroke = 0.7.dp.toPx()
                drawLine(gridColor, Offset(rect.left + rect.width / 3f, rect.top), Offset(rect.left + rect.width / 3f, rect.bottom), gridStroke)
                drawLine(gridColor, Offset(rect.left + rect.width * 2f / 3f, rect.top), Offset(rect.left + rect.width * 2f / 3f, rect.bottom), gridStroke)
                drawLine(gridColor, Offset(rect.left, rect.top + rect.height / 3f), Offset(rect.right, rect.top + rect.height / 3f), gridStroke)
                drawLine(gridColor, Offset(rect.left, rect.top + rect.height * 2f / 3f), Offset(rect.right, rect.top + rect.height * 2f / 3f), gridStroke)
                // 细腻白框
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.92f),
                    topLeft = rect.topLeft,
                    size = rect.size,
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(width = 1.6.dp.toPx()),
                )
                val arm = 16.dp.toPx()
                val stroke = 3.2.dp.toPx()
                drawLine(Color.White, Offset(rect.left, rect.top + arm), rect.topLeft, stroke, StrokeCap.Round)
                drawLine(Color.White, rect.topLeft, Offset(rect.left + arm, rect.top), stroke, StrokeCap.Round)
                drawLine(Color.White, Offset(rect.right - arm, rect.top), rect.topRight, stroke, StrokeCap.Round)
                drawLine(Color.White, rect.topRight, Offset(rect.right, rect.top + arm), stroke, StrokeCap.Round)
                drawLine(Color.White, Offset(rect.left, rect.bottom - arm), rect.bottomLeft, stroke, StrokeCap.Round)
                drawLine(Color.White, rect.bottomLeft, Offset(rect.left + arm, rect.bottom), stroke, StrokeCap.Round)
                drawLine(Color.White, Offset(rect.right - arm, rect.bottom), rect.bottomRight, stroke, StrokeCap.Round)
                drawLine(Color.White, rect.bottomRight, Offset(rect.right, rect.bottom - arm), stroke, StrokeCap.Round)
            }
        }

        // 底部比例预设与单行简洁提示（保留充分底部安全区，杜绝手势条裁切）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val haptics = LocalHapticFeedback.current
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CropPresetPill("自由框选", activePreset == 0) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    activePreset = 0
                }
                CropPresetPill("宽卡 2:1", activePreset == 1) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    activePreset = 1
                    crop = ViewportCrop.WIDE_2_1
                }
                CropPresetPill("方卡 1:1", activePreset == 2) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    activePreset = 2
                    crop = ViewportCrop.SQUARE_1_1
                }
                CropPresetPill("恢复全图", false) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onApply(null)
                }
            }
            Text(
                text = "拖动四角框选展示区 · 点卡片看全页",
                color = Color.White.copy(alpha = 0.60f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CropPresetPill(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) Color.White else Color.White.copy(alpha = 0.12f),
        contentColor = if (active) Color(0xFF121318) else Color.White.copy(alpha = 0.85f),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}
