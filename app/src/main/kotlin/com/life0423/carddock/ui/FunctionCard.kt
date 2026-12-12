package com.life0423.carddock.ui

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors

internal fun CardRecord.resultSource(): String =
    snapshot?.sourceLabel?.removePrefix("模拟设备 · ")?.trim()?.takeIf { it.isNotEmpty() }
        ?: when (val source = rule?.sourceId) {
            FANQIE_PACKAGE -> "番茄免费小说"
            CAINIAO_PACKAGE -> "菜鸟"
            MEITUAN_PACKAGE, LUNCH_SOURCE -> "美团"
            null -> if ((page?.controlActivity ?: page?.embeddedActivity) != null) "应用卡" else
                page?.widget?.appName ?: page?.route?.appName ?: page?.url?.let { Uri.parse(it).host }.orEmpty()
            else -> if (source.startsWith("demo.")) "演示数据" else source
        }

/** 列表行副标题：合并真实来源与最近核验时间，便于区分同名卡片。 */
internal fun CardRecord.cardMetaSubtitle(): String {
    val source = resultSource().ifBlank { null }
    val verified = snapshot?.fetchedAt?.let(::formatShortTimestamp)
    return when {
        source != null && verified != null -> "$source · $verified"
        verified != null -> verified
        source != null && rule != null -> "$source · 未核验"
        source != null -> source
        else -> "未核验"
    }
}

/** 列表行统一缩略图标：应用卡显示应用图标，网页/路由卡显示图层图标，任务卡按类型显示图标。 */
@Composable
internal fun CardRowLeadingIcon(card: CardRecord, modifier: Modifier = Modifier) {
    val controlTarget = remember(card.page?.controlActivity, card.page?.embeddedActivity) {
        (card.page?.controlActivity ?: card.page?.embeddedActivity)?.let(ComponentName::unflattenFromString)
    }
    val appIcon = rememberActivityIcon(controlTarget)
    when {
        appIcon != null -> Box(
            modifier = modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DockColors.Surface),
            contentAlignment = Alignment.Center,
        ) {
            Image(appIcon, null, Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
        }
        card.page != null -> Box(
            modifier = modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DockColors.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(DockIcons.Layers, null, Modifier.size(19.dp), tint = DockColors.Mint)
        }
        else -> KindIcon(card.kind, modifier)
    }
}

internal fun CardRecord.latestPhase(): RunPhase =
    run?.phase ?: if (snapshot == null) RunPhase.IDLE else RunPhase.SUCCEEDED

/**
 * The same card component renders fresh, stale, running and interrupted states.
 * 没有 run 时：无快照为待运行，有快照视为已更新。
 * 只要有上一份快照，排队、运行、失败、取消、中断和接管都会显示它，并标明不是本次结果。
 * 移除操作与确认弹窗已统一收敛至详情页顶栏更多菜单。
 */
@Composable
internal fun FunctionCard(
    card: CardRecord,
    onRefresh: () -> Unit,
    onCancel: () -> Unit,
    onResume: () -> Unit,
) {
    val phase = card.latestPhase()
    val fields = card.snapshot?.fields.orEmpty()
    val widgets = LocalCoverWidgets.current
    val widgetId = widgets?.ids?.get(card.id)?.takeIf { card.coverUri == null }
    val widget = remember(widgets, widgetId) { widgetId?.let { widgets.manager.getAppWidgetInfo(it) } }

    DockCardFrame(
        modifier = Modifier.fillMaxWidth().testTag("card_${card.id}"),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(card.kind.icon(), null, Modifier.size(18.dp), tint = card.kind.accent())
                Text(if (widget != null) "菜鸟物流组件" else card.resultSource(), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
                if (phase != RunPhase.IDLE && !(phase == RunPhase.SUCCEEDED && card.refreshPendingAt != null)) {
                    if (card.guidedComparison != null && phase == RunPhase.SUCCEEDED) TextPill("已检查", DockColors.Success)
                    else StatusBadge(phase)
                }
            }
            if (widget != null && widgets != null && widgetId != null) {
                Box(Modifier.size(176.dp).align(Alignment.CenterHorizontally)) {
                    WidgetCover(widgets, widgetId, widget)
                }
            }
            card.run?.message?.takeIf { it.isNotBlank() && phase != RunPhase.SUCCEEDED }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium,
                    color = if (phase == RunPhase.FAILED) DockColors.Error else DockColors.Amber)
            }
            if (phase.isBusy()) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = DockColors.Mint, trackColor = DockColors.Raised)
            }
            val showActionFirst = phase.isBusy() || phase == RunPhase.NEEDS_USER ||
                phase == RunPhase.FAILED || phase == RunPhase.INTERRUPTED
            if (showActionFirst) CardActions(card.id, phase, onRefresh, onCancel, onResume)
            val sourceId = card.rule?.sourceId
            if (phase == RunPhase.NEEDS_USER && sourceId in setOf(CAINIAO_PACKAGE, MEITUAN_PACKAGE, LUNCH_SOURCE, FANQIE_PACKAGE) &&
                CardDockAccessibilityService.instance == null) {
                val context = LocalContext.current
                if (card.livePackage() != MEITUAN_PACKAGE || context.packageManager.getLaunchIntentForPackage(MEITUAN_PACKAGE) != null) {
                    TextButton({ context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("打开无障碍设置") }
                }
            }
            val primary = fields.firstOrNull()
            if (primary != null || widget == null) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (primary != null) {
                    Text(if (card.refreshPendingAt == null && (phase == RunPhase.SUCCEEDED || phase == RunPhase.IDLE)) primary.label else "上次核验 · ${primary.label}", style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
                    SelectionContainer {
                        Text(primary.value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    val fieldLabel = card.rule?.steps?.filterIsInstance<RuleStep.ReadField>()?.firstOrNull()?.label
                    if (fieldLabel != null) Text(fieldLabel, style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
                    Text(if (phase == RunPhase.IDLE) "尚未核验" else "尚无核验结果",
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                }
                card.snapshot?.let {
                    Text("上次成功 ${formatTimestamp(it.fetchedAt)}", style = MaterialTheme.typography.bodySmall,
                        color = DockColors.Muted)
                }
            }
            if (fields.size > 1) {
                HorizontalDivider(color = DockColors.Outline)
                if (sourceId == LUNCH_SOURCE) {
                    SnapshotFields(fields.drop(1).filterNot { it.key == "photo" || it.key == "reviewSummary" })
                    LunchSourceDetails(fields, card.rule)
                } else SnapshotFields(fields.drop(1))
            }
            if (!showActionFirst) CardActions(card.id, phase, onRefresh, onCancel, onResume,
                idleLabel = if (widget != null) "读取取件明细" else "开始核验")
        }
    }
}

@Composable
private fun CardActions(
    id: String,
    phase: RunPhase,
    onRefresh: () -> Unit,
    onCancel: () -> Unit,
    onResume: () -> Unit,
    idleLabel: String = "开始核验",
) {
    // NEEDS_USER 不算忙碌：设备读取已经返回，要同时给出接管和取消。忙碌时只能取消。
    when {
        phase.isBusy() -> OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("cancel_$id"),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
        ) {
            Text("取消运行", color = DockColors.Text)
        }
        phase == RunPhase.NEEDS_USER -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onResume,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("resume_$id"),
                shape = RoundedCornerShape(12.dp),
            ) { Text("重新核验", fontWeight = FontWeight.SemiBold) }
            TextButton(onCancel, Modifier.testTag("cancel_$id")) { Text("取消") }
        }
        else -> FilledTonalButton(
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("refresh_$id"),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Rounded.Refresh, null, Modifier.size(17.dp))
            Text(when (phase) {
                RunPhase.IDLE -> idleLabel
                RunPhase.FAILED, RunPhase.INTERRUPTED -> "重新运行"
                else -> "刷新卡片"
            }, Modifier.padding(start = 6.dp), fontWeight = FontWeight.Medium)
        }
    }
}
