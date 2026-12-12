package com.life0423.carddock.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardRefreshSchedule
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.ui.theme.DockSegmentedToggle
import java.util.Locale

private val weekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private fun timeLabel(hour: Int, minute: Int) = String.format(Locale.ROOT, "%02d:%02d", hour, minute)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskRefreshSettings(card: CardRecord, actions: PrototypeActions, onCreationChat: (() -> Unit)? = null) {
    val schedule = card.refreshSchedule
    val supportsAutoRefresh = card.rule != null || card.phoneRoute
    var expanded by remember(card.id) { mutableStateOf(false) }
    var editing by rememberSaveable(card.id) { mutableStateOf(false) }
    var confirmDelete by remember(card.id) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (card.refreshPendingAt != null) Text("本次待检查", color = DockColors.Muted, fontSize = 12.sp)
        Box {
            IconButton(onClick = { expanded = true }, modifier = Modifier.testTag("menu_${card.id}")) {
                Icon(DockIcons.MoreHoriz, contentDescription = "${card.title}的更多操作", tint = DockColors.Text)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = RoundedCornerShape(14.dp),
                containerColor = DockColors.Surface,
            ) {
                if (supportsAutoRefresh) {
                    val status = schedule?.let {
                        val frequency = if (it.days.isEmpty()) "每天"
                        else "每周" + it.days.sorted().joinToString("、") { day -> weekdays[day - 1].last().toString() }
                        "$frequency ${timeLabel(it.hour, it.minute)}"
                    } ?: "关闭"
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp), tint = DockColors.Text) },
                        text = {
                            Column {
                                Text("自动刷新", color = DockColors.Text)
                                Text(status, color = DockColors.Muted, fontSize = 12.sp)
                            }
                        },
                        onClick = { expanded = false; editing = true },
                    )
                }
                if (onCreationChat != null) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(DockIcons.Conversation, null, Modifier.size(18.dp), tint = DockColors.Text) },
                        text = { Text("建卡记录", color = DockColors.Text) },
                        onClick = { expanded = false; onCreationChat() },
                    )
                }
                if (supportsAutoRefresh || onCreationChat != null) {
                    HorizontalDivider(Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = DockColors.Outline)
                }
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = DockColors.Error) },
                    text = { Text("移除卡片", color = DockColors.Error) },
                    onClick = { expanded = false; confirmDelete = true },
                    modifier = Modifier.testTag("remove_${card.id}"),
                )
            }
        }
    }
    if (confirmDelete) {
        val subtitle = card.cardMetaSubtitle()
        val restoreHint = if (card.rule != null) "之后可从模板重新添加。" else "移除后需重新添加。"
        DockDialog(
            onDismissRequest = { confirmDelete = false },
            title = "移除这张卡片？",
            message = "「${card.title}」（$subtitle）将从空间移除。$restoreHint",
            confirmText = "移除卡片",
            confirmDestructive = true,
            confirmTag = "confirm_remove_${card.id}",
            dismissText = "取消",
            onConfirm = { confirmDelete = false; actions.deleteCard(card.id) },
        )
    }
    if (editing) {
        val context = LocalContext.current
        var mode by rememberSaveable { mutableIntStateOf(if (schedule == null) 0 else if (schedule.days.isEmpty()) 1 else 2) }
        var days by rememberSaveable { mutableStateOf(ArrayList(schedule?.days.orEmpty())) }
        var hour by rememberSaveable { mutableIntStateOf(schedule?.hour ?: 9) }
        var minute by rememberSaveable { mutableIntStateOf(schedule?.minute ?: 0) }
        DockDialog(onDismissRequest = { editing = false }, title = "自动刷新", confirmText = "保存",
            confirmEnabled = mode != 2 || days.isNotEmpty(), onConfirm = {
                actions.setRefreshSchedule(card.id, if (mode == 0) null else
                    CardRefreshSchedule(hour, minute, if (mode == 2) days.toSet() else emptySet()))
                editing = false
            }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DockSegmentedToggle(listOf("关闭", "每天", "每周"), mode, { mode = it })
                if (mode == 2) {
                    Text("选择刷新日（可多选）", color = DockColors.Muted, fontSize = 13.sp)
                    FlowRow(maxItemsInEachRow = 4, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        weekdays.forEachIndexed { i, label ->
                            val day = i + 1
                            FilterChip(selected = day in days, onClick = {
                                days = ArrayList(if (day in days) days - day else days + day)
                            }, label = { Text(label, maxLines = 1) })
                        }
                    }
                }
                if (mode != 0) {
                    TextButton(onClick = {
                        TimePickerDialog(context, { _, h, m -> hour = h; minute = m }, hour, minute, true).show()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text("刷新时间", color = DockColors.Text)
                        Spacer(Modifier.weight(1f))
                        Text(timeLabel(hour, minute))
                    }
                    Text(if (card.guidedComparison != null) "按手机本地时间检查。到点时需已解锁且目标页可见，否则保留上次结果，等待手动刷新。" else "按手机本地时间安排，系统可能延后执行。", color = DockColors.Muted, fontSize = 13.sp)
                }
            }
        }
    }
}
