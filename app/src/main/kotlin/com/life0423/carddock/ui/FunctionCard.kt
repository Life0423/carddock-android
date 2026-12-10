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
import androidx.compose.material3.AlertDialog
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
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors

internal fun CardRecord.resultSource(): String = snapshot?.sourceLabel ?: if (phoneRoute) "手机助手" else when (val source = rule?.sourceId) {
    FANQIE_PACKAGE -> "番茄免费小说"
    CAINIAO_PACKAGE -> "菜鸟"
    MEITUAN_PACKAGE, LUNCH_SOURCE -> "美团"
    null -> if (page?.controlActivity != null) "应用操作卡" else if (page?.embeddedActivity != null) "原生应用窗口" else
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
    onDelete: () -> Unit,
) {
    val phase = card.latestPhase()
    val fields = card.snapshot?.fields.orEmpty()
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
                Icon(card.kind.icon(), null, Modifier.size(18.dp), tint = card.kind.accent())
                Text(if (widget != null) "菜鸟物流组件" else card.resultSource(), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
                if (phase != RunPhase.IDLE) StatusBadge(phase)
                Box {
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
            card.run?.message?.takeIf { it.isNotBlank() && phase != RunPhase.SUCCEEDED }?.let { msg ->
                val isErr = phase == RunPhase.FAILED
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isErr) DockColors.ErrorSoft else DockColors.AmberSoft,
                    border = BorderStroke(0.6.dp, (if (isErr) DockColors.Error else DockColors.Amber).copy(alpha = 0.25f)),
                ) {
                    Text(
                        text = msg,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isErr) DockColors.Error else DockColors.Amber,
                    )
                }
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
                    Text(if (phase == RunPhase.SUCCEEDED || phase == RunPhase.IDLE) primary.label else "上次核验 · ${primary.label}", style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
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

    if (confirmDelete) ConfirmRemoveCard(card, { confirmDelete = false }, onDelete)
}

@Composable
internal fun ConfirmRemoveCard(card: CardRecord, close: () -> Unit, delete: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        containerColor = DockColors.Surface,
        title = { Text("移除这张卡片？") },
        text = { Text("“${card.title}”将从空间移除，之后可以从模板重新添加。") },
        confirmButton = {
            TextButton(
                onClick = { close(); delete() },
                modifier = Modifier.testTag("confirm_remove_${card.id}"),
            ) { Text("移除", color = DockColors.Error) }
        },
        dismissButton = { TextButton(onClick = close) { Text("保留") } },
    )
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
