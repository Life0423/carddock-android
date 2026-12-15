package com.life0423.carddock.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.data.textReadings
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.AccessibilityServiceState
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.navigationPrompt
import com.life0423.carddock.platform.pageReadingPrompt
import com.life0423.carddock.platform.rememberPageService
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageRouteService
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog

internal fun CardRecord.resultSource(): String = snapshot?.sourceLabel ?: when (val source = rule?.sourceId) {
    FANQIE_PACKAGE -> "番茄免费小说"
    CAINIAO_PACKAGE -> "菜鸟"
    MEITUAN_PACKAGE, LUNCH_SOURCE -> "美团"
    null -> if ((page?.controlActivity ?: page?.embeddedActivity) != null) "应用卡" else
        page?.widget?.appName ?: page?.route?.appName ?: page?.url?.let { Uri.parse(it).host }.orEmpty()
    else -> if (source.startsWith("demo.")) "模拟设备 · 演示数据" else source
}

internal fun CardRecord.latestPhase(): RunPhase =
    run?.phase ?: if (snapshot == null) RunPhase.IDLE else RunPhase.SUCCEEDED

/**
 * The same card component renders fresh, stale, running and interrupted states.
 * 没有 run 时：无快照为待运行，有快照视为已更新。
 * 只要有上一份快照，排队、运行、失败、取消、中断和接管都会显示它，并标明不是本次结果。
 * 移除先确认。确认框只活在这里，取消确认不会碰会话。
 */
@Composable
internal fun FunctionCard(
    card: CardRecord,
    onRefresh: () -> Unit,
    onCancel: () -> Unit,
    onResume: () -> Unit,
    onDelete: (() -> Unit)?,
    noticePending: Boolean,
) {
    val phase = card.latestPhase()
    val pending = noticePending || card.refreshPendingAt != null
    val fields = card.textReadings
    val widgets = LocalCoverWidgets.current
    val widgetId = widgets?.ids?.get(card.id)?.takeIf { card.coverUri == null }
    val widget = remember(widgets, widgetId) { widgetId?.let { widgets.manager.getAppWidgetInfo(it) } }
    // 按卡片 id 记住。列表复用到另一张卡时丢掉上一张的删除确认。
    var menuOpen by remember(card.id) { mutableStateOf(false) }
    var confirmDelete by remember(card.id) { mutableStateOf(false) }

    DockCardFrame(
        modifier = Modifier.fillMaxWidth().testTag("card_${card.id}"),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val art = card.templateArt
                if (art != null) PaperPicture(art, Modifier.size(42.dp))
                else Icon(card.kind.icon(), null, Modifier.size(18.dp), tint = card.kind.accent())
                Text(if (widget != null) "菜鸟物流组件" else card.resultSource(), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
                if (phase != RunPhase.IDLE && !(phase == RunPhase.SUCCEEDED && pending)) {
                    if (card.guidedComparison != null && phase == RunPhase.SUCCEEDED) TextPill("已检查", DockColors.Success)
                    else StatusBadge(phase)
                }
                if (onDelete != null) Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("menu_${card.id}")) {
                        Icon(DockIcons.MoreHoriz, contentDescription = "${card.title}的更多操作", tint = DockColors.Muted)
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = DockColors.Surface,
                    ) {
                        DropdownMenuItem(
                            text = { Text("移除卡片", color = DockColors.Error) },
                            onClick = { menuOpen = false; confirmDelete = true },
                            modifier = Modifier.testTag("remove_${card.id}"),
                        )
                    }
                }
            }
            if (widget != null && widgets != null && widgetId != null) {
                Box(Modifier.size(176.dp).align(Alignment.CenterHorizontally)) {
                    WidgetCover(widgets, widgetId, widget)
                }
            }
            val sourceId = card.rule?.sourceId
            // 只在服务断开导致接管时跟踪连接。登录、确认和错单应保留各自的原因与重试按钮。
            val service = if (phase == RunPhase.NEEDS_USER && card.run?.requiresPageService == true) {
                if (sourceId == PAGE_FIELD_SOURCE) rememberPageService(PageRouteService::class.java, PageRouteService.instance != null)
                else rememberPageService(CardDockAccessibilityService::class.java, CardDockAccessibilityService.instance != null)
            } else null
            val message = when {
                service == null -> card.run?.message
                sourceId == PAGE_FIELD_SOURCE -> navigationPrompt(service)
                else -> pageReadingPrompt(service).message
            }
            message?.takeIf { it.isNotBlank() && phase != RunPhase.SUCCEEDED }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium,
                    color = if (phase == RunPhase.FAILED) DockColors.Error else DockColors.Amber)
            }
            if (phase.isBusy()) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = DockColors.Mint, trackColor = DockColors.Raised)
            }
            val showActionFirst = phase.isBusy() || phase == RunPhase.NEEDS_USER ||
                phase == RunPhase.FAILED || phase == RunPhase.INTERRUPTED
            if (showActionFirst) CardActions(card.id, phase, onRefresh, onCancel, onResume,
                needsSettings = service != null && service != AccessibilityServiceState.CONNECTED)
            val primary = fields.firstOrNull()
            if (primary != null || widget == null) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (primary != null) {
                    val current = !pending && (phase == RunPhase.SUCCEEDED || phase == RunPhase.IDLE)
                    Text(if (current) primary.label else "上次核验 · ${primary.label}",
                        style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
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
            if (fields.size > 1 || sourceId == LUNCH_SOURCE && card.snapshot != null) {
                HorizontalDivider(color = DockColors.Outline)
                if (sourceId == LUNCH_SOURCE) {
                    SnapshotFields(fields.drop(1).filterNot { it.key == "reviewSummary" })
                    LunchSourceDetails(card.snapshot?.fields.orEmpty(), card.rule)
                } else SnapshotFields(fields.drop(1))
            }
            if (!showActionFirst) CardActions(card.id, phase, onRefresh, onCancel, onResume,
                idleLabel = if (widget != null) "读取取件明细" else "开始核验")
        }
    }

    if (confirmDelete && onDelete != null) {
        DockDialog(
            onDismissRequest = { confirmDelete = false },
            title = "移除这张卡片？",
            message = cardRemovalMessage(card),
            confirmText = "移除",
            confirmDestructive = true,
            confirmTag = "confirm_remove_${card.id}",
            dismissText = "保留",
            onConfirm = { confirmDelete = false; onDelete() },
        )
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
    needsSettings: Boolean = false,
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
            val context = LocalContext.current
            Button(
                onClick = if (needsSettings) {
                    { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                } else onResume,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("resume_$id"),
                shape = RoundedCornerShape(12.dp),
            ) { Text(if (needsSettings) "打开无障碍设置" else "重新核验", fontWeight = FontWeight.SemiBold) }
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
