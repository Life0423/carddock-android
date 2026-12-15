package com.life0423.carddock.ui

import android.annotation.SuppressLint
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.R
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** 只给同一来源的应用卡选择桌面组件。独立组件、任务和网页已有各自的展示方式。 */
internal fun CardRecord.appWidgetSource(): String? {
    val target = page ?: return null
    if (rule != null || phoneRoute || target.url != null || target.widget != null) return null
    val entry = (target.controlActivity ?: target.embeddedActivity)?.substringBefore('/')
    val route = target.route?.packageName
    if (entry != null && route != null && entry != route) return null
    return route ?: entry
}

private data class WidgetOption(val info: AppWidgetProviderInfo, val title: String)

/** 添加应用时的提示与实际选择器共用这条规则。基础版 API 26、27 没有组件特性字段。 */
@get:SuppressLint("ObsoleteSdkInt")
internal val AppWidgetProviderInfo.visibleOnHome: Boolean
    get() = widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 &&
        (Build.VERSION.SDK_INT < 28 || widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0)

/** 独立组件和卡面组件共用此入口。基础版 API 26、27 没有重新配置标记，首次配置页也不能直接复用。 */
@get:SuppressLint("ObsoleteSdkInt")
internal val AppWidgetProviderInfo.reconfigurationActivity: ComponentName?
    get() = configure?.takeIf {
        Build.VERSION.SDK_INT >= 28 && widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
    }

/** 只展开同名项。描述和尺寸也相同时，沿用提供方类名的固定顺序编号。 */
private fun distinguishWidgets(context: Context, group: List<WidgetOption>): List<WidgetOption> {
    if (group.size == 1) return group
    val density = context.resources.displayMetrics.density
    val labels = group.map { (info, title) ->
        val description = if (Build.VERSION.SDK_INT >= 31) {
            info.loadDescription(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != title }
        } else null
        val size = when {
            Build.VERSION.SDK_INT >= 31 && info.targetCellWidth > 0 && info.targetCellHeight > 0 ->
                "${info.targetCellWidth} × ${info.targetCellHeight} 格"
            info.minWidth > 0 && info.minHeight > 0 ->
                "最小 ${(info.minWidth / density).roundToInt()} × ${(info.minHeight / density).roundToInt()} dp"
            else -> null
        }
        listOfNotNull(title, description, size).joinToString(" · ")
    }
    val counts = labels.groupingBy { it }.eachCount()
    return group.mapIndexed { index, option ->
        val label = labels[index]
        option.copy(title = if (label == option.title || counts[label] != 1) "$label · 样式 ${index + 1}" else label)
    }
}

/** 由系统宿主直接编辑已绑定的 ID。无需接收结果，取消或失败都不能走会释放旧 ID 的 bind。 */
internal fun Context.reconfigureWidget(widgets: CoverWidgets, id: Int) {
    fun unavailable() = Toast.makeText(this, "当前无法配置这个应用组件", Toast.LENGTH_SHORT).show()
    val activity = findActivity() ?: return unavailable()
    try {
        widgets.host.startAppWidgetConfigureActivityForResult(activity, id, 0, -1, null)
    } catch (_: ActivityNotFoundException) {
        unavailable()
    } catch (_: SecurityException) {
        unavailable()
    }
}

/** 先完成加卡。仅在应用确有可用组件时，才在第一张卡或当前卡组成员旁提供入口。 */
@Composable
internal fun OfferAppWidget(card: CardRecord, widgets: CoverWidgets) {
    key(card.id) {
        WidgetCoverChoice(card, widgets, actionLabel = "添加「${card.spaceTitle}」组件") {}
    }
}

/** 有些方形时钟在桌面占 3×2 格，最小尺寸却是正方形。横跨两倍宽度的工具栏仍保留通栏。 */
private val AppWidgetProviderInfo.squareFootprint: Boolean
    get() {
        val cells = if (Build.VERSION.SDK_INT >= 31 && targetCellWidth > 0 && targetCellHeight > 0)
            targetCellWidth.toFloat() / targetCellHeight else null
        if (cells != null && cells !in .66f..1.5f) return false
        return cells == 1f || minWidth > 0 && minHeight > 0 && contentAspect in .75f..1.3f
    }

/** 纸面只包在系统组件外面。标题与组件各自接收触摸，不在原生操作区叠加控件。 */
internal class BoundWidget(val widgets: CoverWidgets, val id: Int, val info: AppWidgetProviderInfo) {
    @Composable
    fun ResizableCover(
        card: CardRecord,
        availableHeight: Dp,
        expanded: Boolean,
        titleAbove: Boolean = false,
        compactAspect: Float = 1.92f,
        onExpanded: (() -> Unit)? = null,
        title: @Composable (beside: Boolean) -> Unit,
    ) {
        val ink = rememberAppCover(card).ink
        BoxWithConstraints(Modifier.fillMaxWidth().paperWash(ink).padding(horizontal = 10.dp)) {
            val caption = if (titleAbove) 48.dp else 76.dp
            val landscape = maxWidth >= 460.dp && maxWidth / compactAspect + caption + 10.dp > availableHeight
            val roomForTitle = with(LocalDensity.current) { 17.sp.toDp() * 6 + 24.dp }
            val square = !landscape && info.squareFootprint && maxWidth * .52f >= roomForTitle
            // 短窗口把标题移到底部反而会压小表盘。比较两种排布能放下的方形，再决定是否换行。
            val stackedHeight = availableHeight - caption - 10.dp
            val expandedSide = minOf(maxWidth * .60f, maxWidth - roomForTitle)
            // 方形原生视图只在放大开始和收起结束时换尺寸。中间帧缩放整个表盘，避免裁切或反复通知提供方。
            val zoom = animateFloatAsState(if (expanded && square) 1f else 0f, tween(240),
                label = "组件缩放", finishedListener = { if (it == 1f) onExpanded?.invoke() })
            val scaling by remember { derivedStateOf { zoom.value > 0f } }
            val large = expanded || square && scaling
            val beside = landscape || square && (!large || stackedHeight < expandedSide)
            val compactSide = minOf(maxWidth * .48f, 192.dp)
            val compactHeight = minOf(compactSide, (availableHeight - 20.dp).coerceAtLeast(144.dp) * .8f)
            val width = when {
                landscape -> maxWidth * .58f
                !beside -> maxWidth
                large -> expandedSide
                else -> compactSide
            }
            val titleWidth = maxWidth - width
            val limit = (if (beside) availableHeight - 20.dp else stackedHeight).coerceAtLeast(144.dp)
            // 搜索栏等狭长组件通常在一行和两行操作之间切换。正方形区域只会撑大留白。
            val toolbar = !info.squareFootprint && info.contentAspect >= 3f
            val height = when {
                toolbar -> minOf(width / (if (expanded) 1.92f else 3.5f), if (expanded) limit else limit * .75f)
                square && beside -> if (large) minOf(width, limit) else compactHeight
                large -> minOf(width / info.contentAspect.coerceIn(.8f, 1.2f), limit)
                else -> minOf(width / compactAspect, limit * .75f)
            }
            val resize = if (square) Modifier else Modifier.animateContentSize(tween(240), alignment = Alignment.TopCenter) { from, to ->
                if (expanded && to.height > from.height) onExpanded?.invoke()
            }
            // 侧排时上下各留 10dp。改为竖排时，用同一进度把其中一侧平滑展开成标题区。
            val captionSlot = if (!square || beside) Modifier else Modifier.clipToBounds().layout { measurable, constraints ->
                val child = measurable.measure(constraints)
                val edge = 10.dp.roundToPx()
                layout(child.width, edge + ((child.height - edge) * zoom.value).roundToInt()) {
                    child.placeWithLayer(0, 0) { alpha = zoom.value }
                }
            }
            Column(Modifier.fillMaxWidth().padding(
                top = if (titleAbove && !beside) 0.dp else 10.dp,
                bottom = if (beside || titleAbove) 10.dp else 0.dp,
            ).then(resize)) {
                if (titleAbove && !beside) Box(captionSlot) { title(false) }
                // 缩放时只改变最终尺寸和标题的排布，始终保留同一个 AppWidgetHostView。
                Box(Modifier.fillMaxWidth()) {
                    val fit = if (!square || !large) Modifier else Modifier.layout { measurable, constraints ->
                        val child = measurable.measure(constraints)
                        val start = compactHeight.roundToPx()
                        val visible = start + ((child.height - start) * zoom.value).roundToInt()
                        val scale = visible.toFloat() / child.height.coerceAtLeast(1)
                        layout(child.width, visible) {
                            child.placeWithLayer(0, 0) {
                                transformOrigin = TransformOrigin(1f, 0f)
                                scaleX = scale
                                scaleY = scale
                            }
                        }
                    }
                    // 原生触摸坐标以最终尺寸派发。仅缩放的 240ms 内拦住组件内容，返回和缩放键不受影响。
                    val guard = if (!square || !large) Modifier else Modifier.pointerInput(id) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (zoom.value < 1f) event.changes.forEach { it.consume() }
                            }
                        }
                    }
                    Box(Modifier.align(Alignment.CenterEnd).then(fit).width(width).height(height)
                        .then(guard).testTag("widget_content_$id")) {
                        WidgetCover(widgets, id, info, respectMinSize = true)
                    }
                    if (beside) Box(Modifier.align(Alignment.CenterStart).width(titleWidth)) { title(true) }
                }
                if (!titleAbove && !beside) Box(captionSlot) { title(false) }
            }
        }
    }
}
@Composable
internal fun WidgetZoomButton(card: CardRecord, expanded: Boolean, toggle: () -> Unit) {
    IconButton(toggle, Modifier.size(48.dp).testTag("widget_zoom_${card.id}")) {
        if (expanded) {
            Icon(Icons.Rounded.Close, "收起${card.spaceTitle}组件", Modifier.size(20.dp), tint = DockColors.Text)
        } else {
            Icon(painterResource(R.drawable.ic_expand_card), "放大${card.spaceTitle}组件",
                Modifier.size(18.dp), tint = DockColors.Text)
        }
    }
}

/** 成员归组后可能不再单独出现在首页。跟随卡组当前焦点呈现组件，标题和滑轨仍用于选卡。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FocusedWidget(card: CardRecord, availableHeight: Dp) {
    if (card.coverUri != null || card.appWidgetSource() == null) return
    val widgets = LocalCoverWidgets.current ?: return
    val id = widgets.ids[card.id]
    val info = remember(widgets, id, widgets.providerRevision) { id?.let { widgets.manager.getAppWidgetInfo(it) } }
    if (id == null || info == null || !card.acceptsWidgetCover(info.provider.packageName, info.provider.className)) {
        OfferAppWidget(card, widgets)
        return
    }
    val context = LocalContext.current
    val label = remember(context, info) { info.loadLabel(context.packageManager).orEmpty().ifBlank { "应用组件" } }
    // 切换到另一张卡立即收起。返回上一张卡时不沿用离开前的放大状态。
    var expanded by rememberSaveable(card.id, id) { mutableStateOf(false) }
    BackHandler(expanded) { expanded = false }
    val viewport = remember(card.id) { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    DockCardFrame(modifier = Modifier.fillMaxWidth().bringIntoViewRequester(viewport).testTag("member_widget_${card.id}")) {
        BoundWidget(widgets, id, info).ResizableCover(
            card, availableHeight, expanded, titleAbove = true, compactAspect = info.contentAspect.coerceIn(1.45f, 3f),
            // 组件位于卡组下方，放大完成后只滚动被遮挡的距离。
            onExpanded = { scope.launch { viewport.bringIntoView() } },
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f).padding(start = 6.dp), color = DockColors.Text,
                    style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                WidgetZoomButton(card, expanded) { expanded = !expanded }
            }
        }
    }
}

/** 复用独立组件卡的系统授权与配置流程。取消或来源不符时保留原封面和绑定。 */
@Composable
internal fun WidgetCoverChoice(
    card: CardRecord,
    widgets: CoverWidgets,
    actionLabel: String? = null,
    onBound: () -> Unit,
) {
    val source = card.appWidgetSource() ?: return
    val context = LocalContext.current
    val pm = context.packageManager
    val options = remember(widgets, widgets.providerRevision, source, context) {
        widgets.manager.getInstalledProvidersForPackage(source, android.os.Process.myUserHandle())
            .filter { it.provider.packageName == source && it.visibleOnHome }
            .map { WidgetOption(it, it.loadLabel(pm).orEmpty().ifBlank { "应用组件" }) }
            .sortedWith(compareBy({ it.title }, { it.info.provider.className }))
            .groupBy { it.title }.values.flatMap { distinguishWidgets(context, it) }
    }
    var choosing by rememberSaveable(card.id) { mutableStateOf(false) }
    var selected by rememberSaveable(card.id) { mutableStateOf<String?>(null) }
    val request = rememberPageWidgetRequest(widgets) { widgetId, info ->
        if (info.provider.packageName == source && info.provider.flattenToString() == selected) {
            widgets.bind(card.id, widgetId)
            onBound()
        } else {
            widgets.host.deleteAppWidgetId(widgetId)
        }
    }
    if (options.isEmpty()) return
    val boundId = widgets.ids[card.id]
    val current = remember(widgets, boundId, widgets.providerRevision) {
        boundId?.let { widgets.manager.getAppWidgetInfo(it) }
    }
    val active = options.firstOrNull { it.info.provider == current?.provider && card.coverUri == null }
    val configurableId = boundId?.takeIf { active != null && current?.reconfigurationActivity != null }
    val open = {
        selected = (active ?: options.first()).info.provider.flattenToString()
        choosing = true
    }
    val tag = Modifier.testTag("source_widget_picker")
    val canChange = active == null || options.size > 1 || configurableId != null
    if (actionLabel != null) {
        if (!canChange) return
        TextButton(onClick = open, modifier = tag.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(DockIcons.Widgets, null, Modifier.size(18.dp))
            val label = when {
                active == null -> actionLabel
                options.size == 1 && configurableId != null -> "配置卡面组件"
                else -> "更换卡面组件"
            }
            Text(label, Modifier.padding(start = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    } else {
        FilterChip(selected = active != null, enabled = canChange, onClick = open, modifier = tag,
            label = { Text(active?.title ?: "应用组件", maxLines = 1, overflow = TextOverflow.Ellipsis) })
    }
    if (!choosing) return
    val chosen = options.firstOrNull { it.info.provider.flattenToString() == selected }
    val configureId = configurableId?.takeIf { chosen == active }
    val replacement = chosen?.takeUnless { it == active }
    DockDialog(
        title = "选择应用组件", onDismissRequest = { choosing = false },
        confirmText = if (configureId != null) "配置组件" else "放到卡面", confirmTag = "use_widget",
        confirmEnabled = configureId != null || replacement != null,
        onConfirm = {
            choosing = false
            if (configureId != null) context.reconfigureWidget(widgets, configureId)
            else if (replacement != null) request(replacement.info)
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("组件由原应用提供。点击卡片标题仍能打开原入口。",
                style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
            options.forEach { option ->
                WidgetOptionRow(option.info, option.title, selected = chosen == option, current = option == active) {
                    selected = option.info.provider.flattenToString()
                }
            }
        }
    }
}
