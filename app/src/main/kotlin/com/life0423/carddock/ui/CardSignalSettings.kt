package com.life0423.carddock.ui

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.platform.CardNoticeListener
import com.life0423.carddock.platform.CardSignals
import com.life0423.carddock.platform.noticeAccess
import com.life0423.carddock.platform.signalSource
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.ui.theme.DockSwitch

/** 只向当前可见空间提供本机提醒。 */
internal val LocalCardSignals = staticCompositionLocalOf<CardSignals?> { null }

/** 同一来源的两张卡共用一条提示。仅在本次详情可见时记下未读时间，不把旧提醒反复当成新通知。 */
@Composable
internal fun rememberNoticeTime(card: CardRecord, signals: CardSignals, linked: CardRecord? = null): Long? {
    val first = signals.option(card)
    val second = linked?.let(signals::option)
    var viewed by rememberSaveable(card.id, linked?.id) { mutableStateOf<Long?>(null) }
    LifecycleResumeEffect(card.id, first, second) {
        if (first?.unread == true) {
            viewed = first.lastPost
            signals.seen(card)
        }
        if (linked != null && second?.unread == true) {
            viewed = maxOf(viewed ?: 0, second.lastPost)
            signals.seen(linked)
        }
        onPauseOrDispose { }
    }
    return viewed?.takeIf { it == first?.lastPost || it == second?.lastPost }
}

/** 只有详情可见时才确认已读。提示和下方读数共用同一判断，避免给待核实的通知挂上成功标签。 */
@Composable
internal fun CardReadReceipt(
    card: CardRecord,
    actions: PrototypeActions,
    linked: CardRecord? = null,
    content: @Composable (noticePending: Boolean) -> Unit,
) {
    val reading = linked ?: card
    val post = LocalCardSignals.current?.let { rememberNoticeTime(card, it, linked) }
    LifecycleResumeEffect(reading.id, reading.unreadResult) {
        if (reading.unreadResult) actions.markResultSeen(reading.id)
        onPauseOrDispose { }
    }
    val pending = post != null && reading.awaitingVerification(post)
    if (pending) Text("来源应用有通知 · ${formatShortTimestamp(post)} · 待核实",
        style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
    content(pending)
}

@Composable
internal fun CardSignalButton(card: CardRecord, signals: CardSignals) {
    var editing by rememberSaveable(card.id) { mutableStateOf(false) }
    IconButton(onClick = { editing = true }) {
        Icon(Icons.Rounded.Settings, contentDescription = "卡面与提醒", tint = DockColors.Text)
    }
    if (editing) CardSignalDialog(card, signals) { editing = false }
}

/** 关联现有核验结果和接收来源提醒互相独立。系统授权、单卡开关都需要用户主动操作。 */
@Composable
internal fun CardSignalDialog(card: CardRecord, signals: CardSignals, onDismiss: () -> Unit) {
    val source = card.signalSource() ?: return
    val context = LocalContext.current
    val label = remember(source) {
        val pm = context.packageManager
        try { pm.getApplicationLabel(pm.getApplicationInfo(source, 0)).toString() }
        catch (_: PackageManager.NameNotFoundException) { null }
    }
    val current = signals.option(card)
    var enabled by rememberSaveable(card.id, source) { mutableStateOf(current?.enabledAt != null) }
    var task by rememberSaveable(card.id, source) { mutableStateOf(current?.linkedTask) }
    var granted by remember { mutableStateOf(context.noticeAccess()) }
    var unavailable by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        granted = context.noticeAccess()
        onPauseOrDispose { }
    }
    val tasks = signals.candidates(card)
    val appCard = card.page != null && card.page?.widget == null
    DockDialog(onDismissRequest = onDismiss, title = if (appCard) "卡面与提醒" else "来源通知提醒",
        confirmText = "保存", confirmEnabled = !enabled || granted, onConfirm = {
            granted = context.noticeAccess()
            if (!enabled || granted) {
                signals.configure(card, enabled, task)
                onDismiss()
            }
        }) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label ?: source, style = MaterialTheme.typography.titleMedium)
            if (label != null && label != source) Text(source, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        }
        if (appCard) {
            HorizontalDivider(color = DockColors.Outline)
            Text("卡面摘要", style = MaterialTheme.typography.titleSmall)
            if (tasks.isEmpty()) {
                Text("创建并核验此应用的任务卡后，可在这里关联结果。", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
            } else {
                Column(Modifier.selectableGroup()) {
                    for (choice in listOf(null) + tasks) {
                        val selected = choice?.id == task
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected, role = Role.RadioButton) { task = choice?.id },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RadioButton(selected, onClick = null)
                            Column {
                                Text(choice?.title ?: "只显示入口")
                                if (choice != null) Text(choice.faceSummary(), color = DockColors.Muted,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = DockColors.Outline)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("notice_enabled")
            .toggleable(enabled, role = Role.Switch) { enabled = it },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("有新通知时显示红点", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            DockSwitch(enabled)
        }
        Text("系统通知使用权可接触其他应用的通知。卡坞仅在本机匹配你选的来源和发布时间，不读取或保存正文。红点不代表任务结果已更新。",
            style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        if (enabled || granted) {
            if (enabled) Text(when {
                !granted -> "需要先允许通知使用权，再回来保存。"
                CardNoticeListener.connected == null -> "已授权，等待系统连接通知服务。"
                else -> "通知服务已连接"
            }, color = if (granted) DockColors.Muted else DockColors.Amber, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { unavailable = !context.openNoticeSettings() }) {
                Text(if (granted) "管理系统通知使用权" else "前往系统授权")
            }
            if (unavailable) Text("无法打开设置。请在系统设置中搜索「通知使用权」。", color = DockColors.Error)
        }
    }
}

/** 部分系统只有通知使用权总列表，没有单个服务的详情页。 */
private fun Context.openNoticeSettings(): Boolean {
    val targets = buildList {
        if (Build.VERSION.SDK_INT >= 30) add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(this@openNoticeSettings, CardNoticeListener::class.java).flattenToString()))
        add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
    for (target in targets) {
        try {
            startActivity(target)
            return true
        } catch (_: ActivityNotFoundException) { continue }
        catch (_: SecurityException) { continue }
    }
    return false
}
