package com.life0423.carddock.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardRefreshSchedule
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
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
    var expanded by remember(card.id) { mutableStateOf(false) }
    var editing by rememberSaveable(card.id) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (card.refreshPendingAt != null) Text("本次待检查", color = DockColors.Muted, fontSize = 12.sp)
        Box {
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Rounded.Settings, contentDescription = "任务卡设置", tint = DockColors.Text)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                shape = RoundedCornerShape(12.dp), containerColor = DockColors.Surface) {
                if (onCreationChat != null) DropdownMenuItem(text = { Text("建卡会话") }, onClick = {
                    expanded = false; onCreationChat()
                })
                DropdownMenuItem(text = {
                    Column {
                        Text("自动刷新", color = DockColors.Text)
                        val status = schedule?.let {
                            val frequency = if (it.days.isEmpty()) "每天"
                                else "每周" + it.days.sorted().joinToString("、") { day -> weekdays[day - 1].last().toString() }
                            "$frequency ${timeLabel(it.hour, it.minute)}"
                        } ?: "关闭"
                        Text(status, color = DockColors.Muted, fontSize = 13.sp)
                    }
                }, onClick = { expanded = false; editing = true })
            }
        }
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    Text(refreshConditionHint(card), color = DockColors.Muted, fontSize = 13.sp)
                }
            }
        }
    }
}

/** 按卡片实际执行路径说明定时刷新的前置条件，区分系统延后与来源限制。 */
private fun refreshConditionHint(card: CardRecord): String = when {
    card.phoneRoute -> "按手机本地时间在后台助手屏执行，需亮屏解锁且助手已连接；条件不足时保留上次结果，解锁后自动补查。"
    card.guidedComparison != null -> "按手机本地时间检查。到点时需亮屏解锁且目标页可见，否则保留上次结果，等待手动刷新。"
    card.rule?.sourceId == MEITUAN_PACKAGE || card.rule?.sourceId == LUNCH_SOURCE ->
        "按手机本地时间标记待检查。美团页面需手动打开核对，到点不抢占前台，保留上次结果。"
    else -> "按手机本地时间检查。到点时需亮屏解锁、页面读取已连接且来源页在前台，否则保留上次结果等待补查或手动刷新。"
}
