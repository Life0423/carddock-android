package com.life0423.carddock.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.canEditApps
import com.life0423.carddock.core.session.plainAppEntries
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import kotlinx.coroutines.launch

/** 管理页只改当前组的成员引用。可选应用沿用建组时的本机入口和命名规则。 */
@Composable
internal fun GroupMemberTools(group: CompareGroup, members: List<CardRecord>, cards: List<CardRecord>, actions: PrototypeActions) {
    val editable = group.canEditApps(members)
    var adding by rememberSaveable(group.id) { mutableStateOf(false) }
    var sorting by rememberSaveable(group.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("成员 · ${members.size} 张", Modifier.weight(1f).padding(start = 4.dp),
            style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
        if (editable) {
            TextButton({ sorting = true }, Modifier.testTag("sort_members")) { Text("排序") }
            TextButton({ adding = true }, Modifier.testTag("add_group_apps")) { Text("添加应用") }
        }
    }
    if (!editable) return
    if (adding) {
        AppGroupPicker(
            suggestedName = group.name,
            existingMembers = remember(members) { members.plainAppEntries().keys },
            savedTitles = remember(cards) { cards.plainAppEntries().mapValues { it.value.title } },
            save = { _, apps -> actions.addGroupApps(group.id, apps) },
            onSaved = { adding = false }, onClose = { adding = false }, onExisting = null,
        )
    }
    if (sorting) GroupOrderDialog(group, members, actions, close = { sorting = false })
}

/** 只保存 ID 的排列。退出放弃草稿，写入失败时保留这次排好的顺序。 */
@Composable
private fun GroupOrderDialog(group: CompareGroup, members: List<CardRecord>, actions: PrototypeActions, close: () -> Unit) {
    val byId = remember(members) { members.associateBy { it.id } }
    var order by rememberSaveable(group.memberCardIds) { mutableStateOf(group.memberCardIds) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun move(from: Int, to: Int) {
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        failed = false
    }
    DockDialog(
        title = "调整顺序", onDismissRequest = { if (!busy) close() },
        confirmText = if (busy) "保存中" else "保存", confirmTag = "save_group_order",
        confirmEnabled = !busy && order != group.memberCardIds,
        onConfirm = {
            busy = true
            scope.launch {
                failed = !actions.reorderGroup(group.id, order)
                busy = false
                if (!failed) close()
            }
        },
    ) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            itemsIndexed(order, key = { _, id -> id }) { index, id ->
                val card = byId.getValue(id)
                Row(Modifier.fillMaxWidth().animateItem().heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CardSourceIcon(card, 32.dp)
                    Text(card.spaceTitle, Modifier.weight(1f).padding(start = 10.dp),
                        style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    IconButton({ move(index, index - 1) }, enabled = !busy && index > 0) {
                        Icon(Icons.Rounded.KeyboardArrowUp, "上移${card.spaceTitle}")
                    }
                    IconButton({ move(index, index + 1) }, enabled = !busy && index < order.lastIndex) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "下移${card.spaceTitle}")
                    }
                }
            }
        }
        if (failed) Text("顺序未保存，请重试", style = MaterialTheme.typography.bodySmall, color = DockColors.Error)
    }
}
