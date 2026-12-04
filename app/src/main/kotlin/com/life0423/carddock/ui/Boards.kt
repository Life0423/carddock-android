package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.comparisonMetrics
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.ui.theme.DockColors

/** 摘要使用原卡最后一次核验的读数。页面卡直接展示可打开的页面名称。 */
private fun CardRecord.boardValue() = snapshot?.fields?.firstOrNull { it.value.isNotBlank() }?.value
    ?: page?.route?.targetLabel ?: page?.url ?: "暂无数据"

@Composable
internal fun BoardHome(state: PrototypeState, onCreate: () -> Unit, open: (String) -> Unit) {
    val cards = state.cards.associateBy { it.id }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("我的看板", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            WorkflowButton("新建看板", onCreate, primary = true, showAdd = true)
        }
        if (state.groups.isEmpty()) {
            Surface(shape = RoundedCornerShape(16.dp), color = DockColors.Surface, border = BorderStroke(1.dp, DockColors.Outline)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("还没有看板", style = MaterialTheme.typography.titleMedium)
                    Text("选两张或更多卡片一起看，想留用时再保存。", color = DockColors.Muted)
                }
            }
        } else SpaceCategories("compare", state.groups.associate { it.id to it.name }, categoryToolbar = { it() }) { visible ->
            val boards = state.groups.filter { visible == null || it.id in visible }
            if (boards.isEmpty()) Text("这个分类还没有看板", color = DockColors.Muted)
            boards.forEach { board ->
                Surface(onClick = { open(board.id) }, modifier = Modifier.fillMaxWidth().testTag("board_${board.id}"),
                    shape = RoundedCornerShape(17.dp), color = DockColors.Surface, border = BorderStroke(1.dp, DockColors.Outline)) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(board.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${board.memberCardIds.size} 张卡", style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                        }
                        board.memberCardIds.take(3).mapNotNull(cards::get).forEach { card ->
                            HorizontalDivider(color = DockColors.Outline)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(card.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(card.boardValue(), Modifier.weight(1f, fill = false), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 选卡和调整共用此面板。即使卡片已在其他看板里，仍能勾选其原始 ID。 */
@Composable
internal fun BoardPicker(cards: List<CardRecord>, selected: List<String>, onChange: (List<String>) -> Unit,
    editing: Boolean, cancel: () -> Unit, confirm: () -> Unit, notice: String? = null) {
    Column(Modifier.fillMaxSize().imePadding().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (editing) "调整卡片" else "选择卡片", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("已选 ${selected.size} 张", style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
        }
        if (cards.size < 2) Text("先在空间添加至少两张卡片，就能一起查看。", color = DockColors.Muted)
        notice?.let { Text(it, color = DockColors.Error) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cards.forEach { card ->
                val checked = card.id in selected
                Surface(checked = checked, onCheckedChange = { onChange(if (it) selected + card.id else selected - card.id) },
                    modifier = Modifier.fillMaxWidth().testTag("select_${card.id}"),
                    color = if (checked) DockColors.Raised else DockColors.Surface, shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (checked) DockColors.Mint else DockColors.Outline)) {
                    Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(card.title, Modifier.weight(1f))
                        Checkbox(checked, null)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkflowButton("取消", cancel, Modifier.weight(1f))
            WorkflowButton(if (editing) "保存调整" else "一起看", confirm, Modifier.weight(1f).testTag("compare_selected"),
                primary = true, enabled = selected.size >= 2)
        }
    }
}

/** 临时看板在点保存前只持有选择；控制器确认保存后才打开正式看板。 */
@Composable
internal fun GroupEditor(state: PrototypeState, actions: PrototypeActions, open: (String) -> Unit, close: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var viewing by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val draftId = rememberSaveable { java.util.UUID.randomUUID().toString() }
    var member by rememberSaveable { mutableStateOf<String?>(null) }
    val pages = rememberSaveableStateHolder()
    val byId = state.cards.associateBy { it.id }
    val members = selected.mapNotNull(byId::get)
    val ids = members.map { it.id }
    LaunchedEffect(state.groups, draftId) {
        if (state.groups.any { it.id == draftId }) { close(); open(draftId) }
    }
    val back = {
        when { naming -> naming = false; member != null -> member = null; viewing -> viewing = false; else -> close() }
    }
    BackHandler(onBack = back)
    val active = byId[member]
    when {
        naming -> Column(Modifier.fillMaxSize().imePadding().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("保存为看板", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth().testTag("group_name"), singleLine = true, label = { Text("看板名称") })
            Text(members.joinToString(" · ") { it.title }, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            state.notice?.let { Text(it, color = DockColors.Error) }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkflowButton("取消", { naming = false }, Modifier.weight(1f))
                WorkflowButton("保存看板", { actions.createBoard(draftId, name.trim(), ids) },
                    Modifier.weight(1f).testTag("save_group"), primary = true, enabled = name.isNotBlank() && ids.size >= 2)
            }
        }
        active != null -> PreviewWindow(active.title, { member = null }) { CardDetail(active, actions, state.templates) }
        viewing -> PreviewWindow("临时看板", { viewing = false }, trailing = {
            WorkflowButton("保存为看板", { naming = true }, enabled = ids.size >= 2)
        }) {
            pages.SaveableStateProvider("selection") { BoardContents(members) { member = it } }
        }
        else -> BoardPicker(state.cards, ids, { selected = it; pages.removeState("selection") }, false, close, { viewing = true })
    }
}

/** 默认同看卡面；至少两张卡有同义且已取得的字段时才显示比较入口。 */
@Composable
internal fun BoardContents(members: List<CardRecord>, open: (String) -> Unit) {
    val common = comparisonMetrics(members).filter { metric -> members.count { metric.value(it) != null } >= 2 }
    val comparable = members.filter { card -> common.any { it.value(card) != null } }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var goal by rememberSaveable { mutableStateOf(false) }
    if (comparable.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WorkflowButton("卡片概览", { comparing = false }, Modifier.weight(1f), primary = !comparing)
        WorkflowButton("字段对比", { comparing = true }, Modifier.weight(1f), primary = comparing)
    }
    if (comparing && comparable.isNotEmpty()) {
        Surface(shape = RoundedCornerShape(14.dp), color = DockColors.Surface, border = BorderStroke(1.dp, DockColors.Outline)) {
            Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("字段", Modifier.width(78.dp), color = DockColors.Muted)
                    comparable.forEach { c -> WorkflowButton(c.title, { open(c.id) }, Modifier.width(116.dp)) }
                }
                comparisonMetrics(comparable).forEach { metric ->
                    HorizontalDivider(color = DockColors.Outline)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(metric.label, Modifier.width(78.dp).padding(4.dp), style = MaterialTheme.typography.bodySmall)
                        comparable.forEach { ComparisonValue(it, metric, Modifier.width(116.dp).padding(4.dp)) }
                    }
                }
            }
        }
        WorkflowButton(if (goal) "收起目标对比" else "按目标对比", { goal = !goal })
        if (goal) CompareWithAssistant(comparable, initiallyExpanded = true)
    } else {
        members.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { card ->
                    Surface(onClick = { open(card.id) }, modifier = Modifier.weight(1f).fillMaxHeight().testTag("member_${card.id}"),
                        shape = RoundedCornerShape(16.dp), color = DockColors.Surface, border = BorderStroke(1.dp, DockColors.Outline)) {
                        Column(Modifier.heightIn(min = 106.dp).padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(card.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp))
                            }
                            Text(card.boardValue(), maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            card.snapshot?.fields?.firstOrNull { it.value.isNotBlank() }?.let { Text(it.label, style = MaterialTheme.typography.labelSmall, color = DockColors.Muted) }
                        }
                    }
                }
            }
        }
        ComparePagePreviews(members)
    }
}

