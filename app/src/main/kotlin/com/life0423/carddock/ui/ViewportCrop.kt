package com.life0423.carddock.ui

import android.annotation.SuppressLint
import android.content.Context
import com.life0423.carddock.data.LocalSpace
import android.graphics.Matrix
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
    // 横条按框选的实际比例显示，超长竖条限制外框高度，内容居中完整显示。
    val webAspect: Float get() = effectiveAspect.coerceAtLeast(REFERENCE_ASPECT)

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
        val FULL = ViewportCrop(0f, 0f, 1f, 1f)
        val WIDE_2_1 = ViewportCrop(0.05f, 0.20f, 0.95f, 0.20f + .90f * REFERENCE_ASPECT / 2)
        val SQUARE_1_1 = ViewportCrop(0.08f, 0.18f, 0.92f, 0.18f + .84f * REFERENCE_ASPECT)
    }
}

/** UI 层轻量本地裁切存储（SharedPreferences），不污染 `core` 持久化模型。 */
internal class ViewportCropStore(context: Context, space: LocalSpace = LocalSpace.Original) {
    private val prefs = space.preferences(context, "card-viewport-crops-v1")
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
 * 用原生父视图同时转换网页画面和输入事件。仅变换 Compose 层会让 WebView 收到未经逆缩放的坐标。
 * 固定取景在 360 × 640 dp 上排版，普通卡面按可见长宽比排版，展开时直接使用窗口尺寸。
 * 由 Compose 的 AndroidView 传入已配置的页面，不支持在 XML 布局里单独创建空容器。
 */
@SuppressLint("ViewConstructor")
internal class WebViewport(
    val page: WebView,
    private val cardPreview: Boolean,
    private val crop: ViewportCrop?,
) : FrameLayout(page.context) {
    init {
        addView(page)
        page.pivotX = 0f
        page.pivotY = 0f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!cardPreview) return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val reference = (360 * resources.displayMetrics.density).roundToInt()
        val pageWidth = if (crop == null) maxOf(width, reference) else reference
        // 未取景时应让网页的固定底栏落在卡面内。缩放后高度和实际触摸区域一致。
        val pageHeight = if (crop == null) (height * (pageWidth.toFloat() / width.coerceAtLeast(1))).roundToInt()
            else (pageWidth / ViewportCrop.REFERENCE_ASPECT).roundToInt()
        page.measure(MeasureSpec.makeMeasureSpec(pageWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(pageHeight, MeasureSpec.EXACTLY))
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (!cardPreview) return super.onLayout(changed, l, t, r, b)
        val pageWidth = page.measuredWidth
        val pageHeight = page.measuredHeight
        page.layout(0, 0, pageWidth, pageHeight)
        val base = width.toFloat() / pageWidth
        // 和编辑器使用同一视口。局部放大时也只呈现选区，不能把相邻内容带进卡片。
        val scale = if (crop == null) base else
            minOf(base / crop.width, height / (pageHeight * crop.height))
        page.scaleX = scale
        page.scaleY = scale
        if (crop != null) {
            val x = (crop.left + crop.right) / 2f
            val y = (crop.top + crop.bottom) / 2f
            page.translationX = (width / 2f - x * pageWidth * scale).coerceIn(minOf(width - pageWidth * scale, 0f), 0f)
            page.translationY = (height / 2f - y * pageHeight * scale).coerceIn(minOf(height - pageHeight * scale, 0f), 0f)
        }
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

private val CropDraftSaver = Saver<ViewportCrop, FloatArray>(
    save = { floatArrayOf(it.left, it.top, it.right, it.bottom) },
    restore = { ViewportCrop(it[0], it[1], it[2], it[3]) },
)

/** 只在“应用”时写入卡片。调整字号、旋转或切到分屏时保留未确认的选区。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveCropEditorOverlay(
    initialCrop: ViewportCrop?,
    onCancel: () -> Unit,
    onApply: (ViewportCrop?) -> Unit,
    webPage: Boolean = false,
    previewContent: @Composable () -> Unit,
) {
    var crop by rememberSaveable(initialCrop, stateSaver = CropDraftSaver) {
        mutableStateOf(initialCrop ?: ViewportCrop.WIDE_2_1)
    }
    var activePreset by rememberSaveable(initialCrop) {
        mutableIntStateOf(when (initialCrop) {
            ViewportCrop.WIDE_2_1 -> 1
            ViewportCrop.SQUARE_1_1 -> 2
            else -> 0
        })
    }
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

    CropLayout(webPage, header = {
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

    }, canvas = {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .then(if (webPage) Modifier.wrapContentSize(Alignment.Center).aspectRatio(ViewportCrop.REFERENCE_ASPECT) else Modifier)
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
                    .testTag("crop_canvas")
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .pointerInput(canvasWidthPx, canvasHeightPx) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val l = crop.left * canvasWidthPx
                                val t = crop.top * canvasHeightPx
                                val r = crop.right * canvasWidthPx
                                val b = crop.bottom * canvasHeightPx
                                // 小框的热区可能重叠，取最近的角，中央始终可移动整个选区。
                                val left = start.x < (l + r) / 2
                                val top = start.y < (t + b) / 2
                                val inside = start.x in l..r && start.y in t..b
                                val radius = if (inside) minOf(touchSlopPx, (r - l) * .4f, (b - t) * .4f) else touchSlopPx
                                val distance = hypot(start.x - (if (left) l else r), start.y - (if (top) t else b))
                                dragHandle = when {
                                    distance > radius -> if (inside) CropDragHandle.BODY else CropDragHandle.NONE
                                    top -> if (left) CropDragHandle.TL else CropDragHandle.TR
                                    else -> if (left) CropDragHandle.BL else CropDragHandle.BR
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
                val arm = minOf(16.dp.toPx(), rect.width * .35f, rect.height * .35f)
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

    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val haptics = LocalHapticFeedback.current
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                maxItemsInEachRow = if (with(density) { 12.sp.toDp() } > 14.dp) 2 else 4,
            ) {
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

/** 横屏时竖版网页独占左侧高度，按钮放在右侧，避免字号变大后挤没取景区。 */
@Composable
private fun CropLayout(
    webPage: Boolean,
    header: @Composable () -> Unit,
    canvas: @Composable () -> Unit,
    controls: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0A0B0E))
        .systemBarsPadding().testTag("live_crop_editor")) {
        if (webPage && maxWidth > maxHeight && maxWidth >= 540.dp) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { canvas() }
                Column(Modifier.weight(1.45f).verticalScroll(rememberScrollState())) {
                    header()
                    controls()
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                header()
                Box(Modifier.weight(1f)) { canvas() }
                controls()
            }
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
