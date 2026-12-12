package com.life0423.carddock.ui

import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors

private val clockApp = Regex("系统时钟|\\bClock\\b", RegexOption.IGNORE_CASE)
private val clockTabs = Regex("标签|页签|\\btabs?\\b", RegexOption.IGNORE_CASE)
private val clockTabNames = setOf("闹钟", "世界时钟", "秒表", "计时器")
private val rowMarker = Regex("""^\s*(?:\d+[.、)）]|[-•*·])\s*(.+)$""")
private val selectedMarker = Regex("""当前选中[^\n「“"]{0,20}[「“"]([^」”"\n]+)[」”"]""")

internal data class ReviewedReading(
    val labels: List<String>,
    val selected: String?,
    val excerpt: String,
)

internal fun reviewedRouteTitle(demand: String): String =
    if (clockApp.containsMatchIn(demand) && clockTabs.containsMatchIn(demand)) "系统时钟标签" else demand

/** 时钟标签只有在回执实际逐项列出时才拆成结构化结果。其他任务保留文字节录。 */
internal fun reviewedReading(raw: String, demand: String, source: String?): ReviewedReading {
    val plain = raw.replace("**", "").replace("__", "").replace("`", "")
    val lines = plain.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
    val excerpt = lines.firstOrNull()?.trimStart('#', ' ')?.take(160).orEmpty()
    if (!source.equals("com.android.BBKClock", ignoreCase = true) || reviewedRouteTitle(demand) != "系统时钟标签") {
        return ReviewedReading(emptyList(), null, excerpt)
    }
    fun label(value: String) = value.substringBefore('（').substringBefore('(')
        .trim(' ', '「', '」', '“', '”', '"', '。')
    val rows = lines.mapNotNull { line -> rowMarker.matchEntire(line)?.groupValues?.get(1)?.let(::label) }
    val inline = lines.firstNotNullOfOrNull { line ->
        val parts = line.substringAfter('：').substringAfter(':').split('、', '，', ',').map(::label)
        parts.takeIf { it.size >= 2 && it.all(clockTabNames::contains) }
    }
    val labels = if (rows.size >= 2 && rows.all(clockTabNames::contains)) rows else inline.orEmpty()
    val selected = lines.firstNotNullOfOrNull { line ->
        val marked = line.takeIf { it.contains("（当前选中）") || it.contains("(当前选中)") }
            ?.let { rowMarker.matchEntire(it)?.groupValues?.get(1) }?.let(::label)
        (marked ?: selectedMarker.find(line)?.groupValues?.get(1))?.takeIf(labels::contains)
    }
    return ReviewedReading(labels.distinct(), selected, excerpt)
}

@Composable
internal fun reviewedSourceName(packageName: String?): String {
    val manager = LocalContext.current.packageManager
    return remember(manager, packageName) {
        if (packageName.isNullOrBlank()) "手机助手" else try {
            manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
    }
}

/** 试查与路线卡共用的可打开行，整行保留足够的触控区域。 */
@Composable
internal fun ReviewedLink(label: String, onClick: () -> Unit, note: String? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted) }
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = DockColors.Muted)
    }
}

/** 有证据时显示可扫读的列表，并保留完整证据的阅读入口；传入 [badge] 时采用精简单行元数据栏避免标题重复。 */
@Composable
internal fun ReviewedResult(
    raw: String,
    goal: String,
    sourcePackage: String?,
    at: Long,
    title: String? = null,
    badge: String? = null,
    badgeVerified: Boolean = true,
    numbered: Boolean = false,
    originalLabel: String = "查看原文",
    verified: Boolean = true,
    expand: @Composable (String) -> Unit = { Text(it, style = MaterialTheme.typography.bodyMedium) },
) {
    val data = remember(raw, goal, sourcePackage, verified) {
        reviewedReading(raw, goal, sourcePackage.takeIf { verified })
    }
    val source = reviewedSourceName(sourcePackage)
    var showOriginal by rememberSaveable(raw) { mutableStateOf(false) }
    DockCardFrame(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 6.dp)) {
            if (badge != null && title == null) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (at > 0) "$source · ${formatTimestamp(at)}" else source,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = DockColors.Muted,
                        fontWeight = FontWeight.Medium,
                    )
                    Surface(
                        color = if (badgeVerified) DockColors.SuccessSoft else DockColors.AmberSoft,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            badge,
                            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            color = if (badgeVerified) DockColors.Success else DockColors.Amber,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            } else {
                Text(
                    title ?: if (data.labels.isNotEmpty()) "底部有 ${data.labels.size} 个标签" else "本次结果",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                )
                Text(
                    if (at > 0) "$source · ${formatTimestamp(at)}" else source,
                    Modifier.padding(top = 4.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = DockColors.Muted,
                )
            }
            if (numbered && data.labels.isNotEmpty()) {
                data.labels.forEachIndexed { index, label ->
                    val active = label == data.selected
                    Surface(
                        color = if (active) DockColors.AccentSoft else DockColors.Surface,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text((index + 1).toString().padStart(2, '0'), color = if (active) DockColors.Accent else DockColors.Muted,
                                style = MaterialTheme.typography.labelMedium)
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            if (active) Text("当前选中", style = MaterialTheme.typography.labelMedium, color = DockColors.Accent)
                        }
                    }
                    if (index < data.labels.lastIndex) HorizontalDivider(color = DockColors.Outline)
                }
            } else {
                Text(
                    if (data.labels.isEmpty()) data.excerpt else data.labels.joinToString("、"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                data.selected?.let {
                    Text("当前选中「$it」", Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                }
            }
            HorizontalDivider(Modifier.padding(top = 6.dp), color = DockColors.Outline)
            ReviewedLink(if (showOriginal) "收起原文" else originalLabel, { showOriginal = !showOriginal })
            if (showOriginal) SelectionContainer(Modifier.padding(bottom = 12.dp)) { expand(raw) }
        }
    }
}
