package com.life0423.carddock.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.data.textReadings
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import kotlin.math.ceil

internal data class SpaceCaption(
    val summary: String?,
    val status: String?,
    val timestamp: String?,
    val actionNote: String?,
)

internal fun CardRecord.previewField() = textReadings.firstOrNull()

internal fun CardRecord.spaceCaption(
    fallback: Boolean,
    widget: Boolean,
    singleColumn: Boolean,
    expanded: Boolean,
    splitDate: Boolean,
    formatTime: (Long) -> String = ::formatShortTimestamp,
): SpaceCaption {
    page?.widget?.let { return SpaceCaption(it.appName, null, null, null) }
    val pending = if (refreshPendingAt != null && !latestPhase().isBusy()) "本次待检查" else latestPhase().takeUnless { it == RunPhase.IDLE || it == RunPhase.SUCCEEDED }?.label()
    val readings = textReadings
    val field = readings.firstOrNull()
    val wideWidget = widget && singleColumn
    val source = when {
        widget -> "菜鸟物流组件"
        fallback -> null
        rule?.sourceId?.startsWith("demo.") == true -> "演示"
        else -> resultSource()
    }
    val result = if (expanded && field != null) "${field.label} · ${field.value}" else field?.value
    val summary = when {
        fallback && pending != null -> pending
        fallback -> readings.getOrNull(1)
            ?.takeUnless { it.key == "reviewSummary" }
            ?.let { "${it.label} · ${it.value}" }
        wideWidget -> source
        else -> result ?: source
    }
    val status = when {
        fallback -> null
        pending != null -> pending
        result != null && !wideWidget -> source
        else -> null
    }
    val time = snapshot?.fetchedAt ?: page?.verifiedAt?.takeIf { fallback }
    val timestamp = time?.takeUnless { field != null && (fallback || wideWidget) }?.let {
        val formatted = formatTime(it)
        when {
            pending == null && fallback && snapshot == null && sourceRoute() != null -> "已核对 · $formatted"
            pending == null && (!fallback || snapshot == null) -> formatted
            splitDate -> "上次成功\n$formatted"
            expanded -> "上次成功 $formatted"
            else -> "上次 $formatted"
        }
    }
    return SpaceCaption(summary?.takeIf { it.isNotBlank() }, status?.takeIf { it.isNotBlank() },
        timestamp, pending ?: timestamp)
}

@Composable
internal fun rememberSpaceCaptionHeight(
    cards: List<CardRecord>,
    width: Dp,
    singleColumn: Boolean,
    nativePreviewAvailable: Boolean,
    hasLogisticsProvider: Boolean,
    boundWidgetCards: Set<String>,
): Dp {
    if (cards.size <= 1) return 0.dp
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val baseStyle = LocalTextStyle.current
    return remember(cards, width, singleColumn, nativePreviewAvailable, hasLogisticsProvider, boundWidgetCards,
        measurer, density, typography, baseStyle) {
        with(density) {
            val tileWidth = width.roundToPx()
            val inset = 12.dp.roundToPx()
            val bottomInset = 10.dp.roundToPx()
            val contentWidth = (tileWidth - 2 * inset).coerceAtLeast(0)
            val minButton = 32.dp.roundToPx()
            val titleStyle = baseStyle.copy(fontSize = 14.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
            val detailStyle = baseStyle.copy(fontSize = 11.5.sp, lineHeight = 16.sp)
            val formattedTimes = mutableMapOf<Long, String>()
            val formatTime: (Long) -> String = { time -> formattedTimes.getOrPut(time) { formatShortTimestamp(time) } }
            val textSizes = mutableMapOf<TextMeasurement, IntSize>()
            fun textSize(text: String?, style: TextStyle, lines: Int = Int.MAX_VALUE, maxWidth: Int = contentWidth): IntSize {
                if (text == null) return IntSize.Zero
                return textSizes.getOrPut(TextMeasurement(text, style, lines, maxWidth)) {
                    measurer.measure(text, style, maxLines = lines,
                        overflow = if (lines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = maxWidth.coerceAtLeast(0))).size
                }
            }
            fun flowHeight(first: IntSize, second: IntSize, gap: Dp): Int =
                if (first.height > 0 && second.height > 0 && first.width + ceil(gap.toPx()).toInt() + second.width > contentWidth)
                    first.height + second.height else maxOf(first.height, second.height)

            val titleLines = if (singleColumn) 1 else 2
            val titlePadding = 9.dp.roundToPx() + 3.dp.roundToPx()
            val tiles = cards.map { card ->
                val app = card.sourceRoute()?.packageName ?: card.livePackage()
                val widgetPage = card.page?.widget != null
                val widget = card.coverUri == null && (widgetPage || app == CAINIAO_PACKAGE) && card.id in boundWidgetCards
                val fallback = !widgetPage && !nativePreviewAvailable && card.coverUri == null && app != null && !widget
                val live = if (widgetPage) widget else !widget && !fallback && card.coverUri == null && (app != null || card.page?.url != null)
                val editorialStage = !widget && !fallback && !live && card.coverUri == null && card.page == null &&
                    card.snapshot?.fields?.isNotEmpty() == true
                val raw = card.spaceCaption(fallback, widget, singleColumn, expanded = false,
                    splitDate = fontScale >= 1.3f && !singleColumn, formatTime = formatTime)
                val adjusted = if (editorialStage || raw.summary == card.title) raw.copy(summary = null) else raw
                CaptionTile(card.title, live, fallback && app == CAINIAO_PACKAGE && hasLogisticsProvider, adjusted)
            }
            // 用当前卡片实际出现的独立字形测行高。连写、组合符和表情继续逐条排版。
            fun simpleGlyph(c: Char) = c in ' '..'~' || c in '\u4e00'..'\u9fff' || c == '·'
            val glyphs = buildSet {
                add('…')
                tiles.forEach { tile ->
                    for (text in listOfNotNull(tile.title, tile.labels.summary, tile.labels.status, tile.labels.timestamp)) {
                        text.forEach { if (simpleGlyph(it)) add(it) }
                    }
                }
            }.joinToString("")
            val titleProbe = if (singleColumn) glyphs else "$glyphs\n$glyphs"
            val maxTitle = textSize(titleProbe, titleStyle, titleLines, Constraints.Infinity).height + titlePadding
            val maxSummary = textSize(glyphs, typography.bodySmall, 1, Constraints.Infinity).height
            val maxStatus = textSize(glyphs, detailStyle, 1, Constraints.Infinity).height
            // 各个时间的数字可能不同宽。在同一次原生排版中取得每条单行时间的真实宽度。
            val dates = tiles.mapNotNull { it.labels.timestamp }.distinct().filter { '\n' !in it }
            val dateWidths = if (dates.isEmpty()) emptyMap() else {
                val paragraph = measurer.measure(dates.joinToString("\n"), detailStyle, softWrap = false).multiParagraph
                dates.mapIndexed { index, text -> text to ceil(paragraph.getLineWidth(index)).toInt() }.toMap()
            }
            var tallest = 0
            tiles.forEach { (titleText, live, widgetOffer, labels) ->
                val titleWidth = if (live) tileWidth - inset - 4.dp.roundToPx() - minButton - 12.dp.roundToPx() else contentWidth
                val minTitle = if (live) minButton else 0
                val ordinaryTitle = titleText.all(::simpleGlyph)
                val bodyHeight = if (widgetOffer) {
                    val icon = 16.dp.roundToPx()
                    val leading = icon + 4.dp.roundToPx()
                    val label = textSize("启用物流组件", typography.labelLarge, maxWidth = contentWidth - leading)
                    val button = IntSize((leading + label.width).coerceAtMost(contentWidth), maxOf(44.dp.roundToPx(), icon, label.height))
                    flowHeight(textSize(labels.actionNote, typography.bodySmall), button, 8.dp)
                } else {
                    val status = textSize(labels.status, detailStyle, 1)
                    val dateWidth = dateWidths[labels.timestamp]
                    val timeBound = if (dateWidth != null && dateWidth <= contentWidth) IntSize(dateWidth, maxStatus)
                        else textSize(labels.timestamp, detailStyle)
                    val upper = maxOf(maxTitle, minTitle) + bottomInset + flowHeight(status, timeBound, 6.dp) +
                        (if (labels.summary == null) 0 else maxSummary)
                    if (upper <= tallest && ordinaryTitle && labels.summary.orEmpty().all(::simpleGlyph)) return@forEach
                    textSize(labels.summary, typography.bodySmall, 1).height +
                        flowHeight(status, textSize(labels.timestamp, detailStyle), 6.dp)
                }
                if (bodyHeight + bottomInset + maxOf(maxTitle, minTitle) > tallest || !ordinaryTitle) {
                    val title = textSize(titleText, titleStyle, titleLines, titleWidth)
                    tallest = maxOf(tallest, bodyHeight + bottomInset + maxOf(title.height + titlePadding, minTitle))
                }
            }
            tallest.toDp()
        }
    }
}

private data class TextMeasurement(val text: String, val style: TextStyle, val lines: Int, val width: Int)

private data class CaptionTile(val title: String, val live: Boolean, val widgetOffer: Boolean, val labels: SpaceCaption)
