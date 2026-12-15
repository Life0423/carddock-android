package com.life0423.carddock.ui

import android.app.TimePickerDialog
import android.os.Build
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
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.signalSource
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
    val signals = LocalCardSignals.current?.takeIf { card.signalSource() != null }
    var editingSignals by rememberSaveable(card.id) { mutableStateOf(false) }
    if (editingSignals && signals != null) CardSignalDialog(card, signals) { editingSignals = false }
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
                if (signals != null) DropdownMenuItem(text = { Text("来源通知提醒") }, onClick = {
                    expanded = false
                    editingSignals = true
                })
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
                    Text(refreshExplanation(card), color = DockColors.Muted, fontSize = 13.sp)
                }
            }
        }
    }
}

/** 定时检查的能力按真实来源说明，避免用户把等待当成已在后台执行。 */
internal fun refreshExplanation(card: CardRecord): String = when {
    card.phoneRoute -> "已复验的路线可在解锁、助手连接后后台检查。需要填参或打开原页面的路线请手动刷新。"
    card.rule?.sourceId?.startsWith("demo.") == true -> "按手机本地时间更新演示数据，系统可能延后执行。"
    card.rule?.sourceId == LUNCH_SOURCE -> "选午餐需要手动操作，到点只标记待检查。"
    card.rule?.sourceId == PAGE_FIELD_SOURCE && Build.VERSION.SDK_INT < 33 ->
        "这台手机需要手动刷新页面字段。到点只标记待检查，保留上次结果。"
    card.rule?.sourceId == PAGE_FIELD_SOURCE -> "仅在已解锁且目标页可见时读取。解锁或服务恢复时会补查，无法核验时保留上次结果。"
    else -> "到点后在来源页面可见时补查，不会自动切换应用。未核验前保留上次结果。"
}
