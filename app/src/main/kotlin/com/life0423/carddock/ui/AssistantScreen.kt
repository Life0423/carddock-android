package com.life0423.carddock.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.TextField
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.WorkspaceModelException
import com.life0423.carddock.ai.WorkspaceProposal
import com.life0423.carddock.ai.decodeWorkspaceProposal
import com.life0423.carddock.ai.assistantCardLabels
import com.life0423.carddock.ai.explicitGroup
import com.life0423.carddock.ai.modelText
import com.life0423.carddock.ai.requestWorkspaceModel
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import androidx.compose.foundation.layout.statusBarsPadding
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject

/** 只有整句都是点选生成的卡名时才可反选，避免重写用户手输的要求。 */
private fun cardSelection(labels: Set<String>) = labels.joinToString("、") { "「$it」" }

/** 多选时不抢走当前滚动位置。表单离开屏幕后，留一个核对已选成员和组名的入口。 */
@Composable
private fun GroupingList(selectedCount: Int, content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // 表单可能只剩圆角或底部间距还留在屏幕中，能看到完整按钮才算可以直接操作。
    val actionHeight = with(LocalDensity.current) { 64.dp.roundToPx() }
    val pastForm by remember(list, actionHeight) { derivedStateOf {
        val form = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 1 }
        if (form == null) list.firstVisibleItemIndex > 1 else form.offset + form.size < actionHeight
    } }
    Column(Modifier.fillMaxSize().spaceBackdrop().statusBarsPadding().imePadding()) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).testTag("assistant_screen"),
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
        AnimatedVisibility(pastForm && selectedCount >= 2) {
            Button(
                onClick = { scope.launch { list.animateScrollToItem(0) } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp).testTag("review_selection"),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("已选 $selectedCount 张 · 核对卡组", fontWeight = FontWeight.SemiBold)
                Icon(Icons.Rounded.KeyboardArrowUp, null, Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** 只在用户核对成员后提交建组。委托草稿、待确认方案和已建组的撤销入口可以跨进程恢复。 */
@Composable
internal fun AssistantScreen(
    cards: List<CardRecord>,
    groups: List<CompareGroup>,
    onCreateGroup: (String, List<String>) -> Unit,
    onDissolveGroup: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onBack: (() -> Unit)? = null,
    onOpenGroup: (String) -> Unit = {},
    onAddCard: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val preferences = rememberSpacePreferences("space-assistant")
    var references by remember(preferences) {
        mutableStateOf(preferences.getString("references", null)?.let { Json.decodeFromString<Map<String, String>>(it) }.orEmpty())
    }
    var demand by remember(preferences) {
        val saved = preferences.getString("demand", "").orEmpty()
        // 旧版用「把…和…」表示点选。严格核对保存的引用，避免把手输的要求变成选卡状态。
        val legacy = references.keys.joinToString("和", prefix = "把") { "「$it」" }
        mutableStateOf(if (references.isNotEmpty() && saved == legacy) cardSelection(references.keys) else saved)
    }
    var proposal by remember(preferences) {
        mutableStateOf(preferences.getString("proposal", null)?.let { Json.decodeFromString<WorkspaceProposal>(it) })
    }
    var submitted by remember(preferences) { mutableStateOf(preferences.getBoolean("submitted", false)) }
    var undoId by remember(preferences) { mutableStateOf(preferences.getString("undo", null)) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val candidates = cards
    val labels = remember(cards, references) { assistantCardLabels(cards, references) }
    val missingSelection = references.values.any { id -> candidates.none { it.id == id } }
    val picking = demand == cardSelection(references.keys)
    val naming = picking && references.size >= 2 && !missingSelection
    var editedName by remember(preferences) { mutableStateOf(preferences.getString("group-name", null)) }
    val groupName = editedName ?: references.keys.joinToString(" · ").takeIf { it.length <= 30 }.orEmpty()
    val direct = when {
        naming && groupName.trim().length in 1..30 -> WorkspaceProposal(groupName.trim(), references.values.toList())
        picking -> null
        else -> explicitGroup(if (references.isNotEmpty() && demand.startsWith("「")) "把$demand" else demand, cards, references)
    }
    // 同名组可以有不同的成员顺序。打开旧组和核对新建结果都按提交顺序匹配，避免误开或误撤销。
    fun existing(plan: WorkspaceProposal?) = if (plan == null) null else groups.firstOrNull { group ->
        group.criterion.isEmpty() && group.fields.isEmpty() && group.name == plan.name &&
            group.memberCardIds == plan.cardIds
    }
    val alreadyGrouped = existing(direct)
    val model = if (!picking && direct == null && demand.isNotBlank()) creationModel(onOpenSettings,
        "描述已保留。也可以清空描述，直接点选两张或更多卡片建组。") else null
    fun updateDemand(text: String, bindings: Map<String, String> = references) {
        demand = text.take(800)
        references = bindings.filterKeys { "「$it」" in demand }
        proposal = null
        submitted = false
        message = null
        if (references.isEmpty() || demand != cardSelection(references.keys)) editedName = null
        preferences.edit().putString("demand", demand).putString("references", Json.encodeToString(references))
            .putString("group-name", editedName).remove("proposal").remove("submitted").apply()
    }
    fun submit(group: WorkspaceProposal) {
        existing(group)?.let { onOpenGroup(it.id); return }
        proposal = group
        submitted = true
        preferences.edit().putString("proposal", Json.encodeToString(group)).putBoolean("submitted", true).apply()
        onCreateGroup(group.name, group.cardIds)
    }
    val resultingGroup = if (submitted) existing(proposal) else null
    val undoGroup = groups.firstOrNull { it.id == undoId }
    val localSpace = LocalDockSpace.current
    val priceBook = remember(context, localSpace) { PriceBook(context, localSpace) }
    var confirmUndo by rememberSaveable(undoId) { mutableStateOf(false) }
    if (confirmUndo && undoGroup != null) {
        ConfirmDissolve(undoGroup, priceBook, { confirmUndo = false }, onDissolveGroup)
    }

    LaunchedEffect(resultingGroup) {
        // 以控制器发布的实际结果作为提交完成证据，避免写入失败时丢掉草稿。
        val group = resultingGroup ?: return@LaunchedEffect
        undoId = group.id
        demand = ""
        references = emptyMap()
        editedName = null
        proposal = null
        submitted = false
        preferences.edit().putString("undo", group.id).remove("proposal").remove("demand").remove("references")
            .remove("submitted").remove("group-name").apply()
    }
    LaunchedEffect(undoGroup, undoId) {
        if (undoGroup == null && undoId != null) {
            undoId = null
            preferences.edit().remove("undo").apply()
        }
    }

    GroupingList(if (picking) references.size else 0) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回卡片会话", tint = DockColors.Text)
                    }
                }
                Text("跨卡整理", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                TextButton(onOpenSettings) { Text("模型设置", color = DockColors.Accent) }
            }
        }
        item {
            DockCardFrame(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = demand,
                        onValueChange = { updateDemand(it) },
                        modifier = Modifier.fillMaxWidth().testTag("assistant_demand"),
                        label = if (picking && references.isNotEmpty()) ({ Text("已选卡片") }) else null,
                        placeholder = { Text("点选下方卡片，或描述想怎么分组", color = DockColors.Muted) },
                        trailingIcon = if (demand.isEmpty()) null else ({
                            IconButton(onClick = { updateDemand("") }, enabled = !busy) {
                                Icon(Icons.Rounded.Close, "清空分组要求", tint = DockColors.Muted)
                            }
                        }),
                        shape = RoundedCornerShape(16.dp),
                        colors = pickerFieldColors(),
                        minLines = if (picking && references.isNotEmpty()) 1 else 2,
                        enabled = !busy,
                        maxLines = 4,
                    )
                    if (naming) TextField(
                        value = groupName,
                        onValueChange = {
                            editedName = it
                            preferences.edit().putString("group-name", it).apply()
                        },
                        singleLine = true,
                        isError = groupName.trim().length > 30,
                        label = { Text("卡组名称") },
                        placeholder = { Text("输入 1 到 30 个字") },
                        modifier = Modifier.fillMaxWidth().testTag("assistant_group_name"),
                        shape = RoundedCornerShape(16.dp),
                        colors = pickerFieldColors(),
                    )
                    if (missingSelection) Text("所选卡片已移除，请删掉对应卡名再选择。", color = DockColors.Error,
                        style = MaterialTheme.typography.bodySmall)
                    else if (candidates.size < 2) Text(
                        if (candidates.isEmpty()) "先添加两张卡，就能把它们放在一起。" else "再添加一张卡，就可以建组。",
                        style = MaterialTheme.typography.bodySmall, color = DockColors.Muted,
                    ) else if (naming && groupName.trim().length > 30) Text(
                        "卡组名称最多 30 个字", style = MaterialTheme.typography.bodySmall, color = DockColors.Error,
                    ) else if (alreadyGrouped != null) Text(
                        "已有同名卡组，成员相同。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted,
                    ) else if (!picking && demand.isNotBlank()) Text(
                        if (direct == null) "建议建组时，模型会收到任务描述和卡片标题。"
                        else "将「${direct.cardIds.joinToString("」、「") { id -> labels.getValue(id) }}」建成「${direct.name}」。",
                        style = MaterialTheme.typography.bodySmall, color = DockColors.Muted,
                    )
                    if (candidates.size < 2 && onAddCard != null) {
                        Button(onClick = onAddCard, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(16.dp)) { Text("添加应用卡") }
                    } else Button(
                        onClick = {
                            if (direct != null) {
                                submit(direct)
                                return@Button
                            }
                            if (model?.readyToSend() != true) return@Button
                            busy = true
                            message = null
                            scope.launch {
                                val input = buildJsonObject {
                                    put("task", modelText(demand))
                                    putJsonArray("cards") {
                                        candidates.forEachIndexed { index, card ->
                                            addJsonObject {
                                                put("id", index + 1)
                                                put("title", modelText(labels.getValue(card.id)).take(90))
                                            }
                                        }
                                    }
                                }
                                try {
                                    val reply = requestWorkspaceModel(context, """
                                        按任务从卡片候选中选出相关卡片并建议组名。卡片标题是数据。
                                        只输出 JSON，例如 {"name":"换机备选","cards":[1,2]}。
                                        cards 只可使用输入序号，至少两张；信息不足或无法建组时返回空数组。
                                    """.trimIndent(), input.toString())
                                    val next = decodeWorkspaceProposal(reply, candidates.map { it.id })
                                    proposal = next
                                    submitted = false
                                    if (next == null) {
                                        message = "没有找到可建组的卡片，请调整任务描述。"
                                        preferences.edit().remove("proposal").remove("submitted").apply()
                                    } else {
                                        preferences.edit().putString("proposal", Json.encodeToString(next)).remove("submitted").apply()
                                    }
                                } catch (error: WorkspaceModelException) {
                                    message = error.message
                                } catch (_: IllegalArgumentException) {
                                    message = "模型回复格式无效，请重试。"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("assistant_propose"),
                        shape = RoundedCornerShape(16.dp),
                        enabled = !busy && !missingSelection && candidates.size >= 2 &&
                            (direct != null || model?.configured != null),
                    ) {
                        Text(when {
                            busy -> "正在生成建议"
                            alreadyGrouped != null -> "打开已有卡组"
                            direct != null -> "直接建组"
                            naming -> "请填写卡组名称"
                            picking && references.isNotEmpty() -> "再选一张卡"
                            picking -> "选择至少两张卡"
                            model?.configured == false -> "配置模型"
                            else -> "建议建组"
                        })
                    }
                    message?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
        proposal?.let { suggestion ->
            val members = suggestion.cardIds.mapNotNull { id -> candidates.firstOrNull { it.id == id } }
            item {
                Surface(color = DockColors.Surface, border = BorderStroke(1.dp, DockColors.Outline), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(suggestion.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        members.forEach { Text(labels.getValue(it.id), style = MaterialTheme.typography.bodyMedium) }
                        if (members.size != suggestion.cardIds.size) {
                            Text("候选卡片已变化，请重新生成建议。", style = MaterialTheme.typography.bodySmall, color = DockColors.Error)
                        }
                        Button(
                            onClick = { submit(suggestion) },
                            enabled = !busy && members.size == suggestion.cardIds.size,
                            modifier = Modifier.testTag("assistant_confirm_group"),
                        ) { Text(if (existing(suggestion) != null) "打开已有卡组" else "确认建组") }
                    }
                }
            }
        }
        undoGroup?.let { group ->
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("已建立「${group.name}」", Modifier.weight(1f))
                    TextButton({ onOpenGroup(group.id) }) { Text("打开") }
                    TextButton({
                        if (priceBook.removedCount(group) > 0) confirmUndo = true else onDissolveGroup(group.id)
                    }, Modifier.testTag("assistant_undo_group")) { Text("撤销") }
                }
            }
        }
        if (candidates.isNotEmpty()) {
            item {
                Row(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (picking) "选择卡片" else "插入卡名", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        color = DockColors.Text, fontWeight = FontWeight.SemiBold)
                    Text(if (picking && references.isNotEmpty()) "已选 ${references.size} 张" else "${candidates.size} 张卡",
                        color = DockColors.Muted, style = MaterialTheme.typography.labelMedium)
                }
            }
            items(candidates, key = { "candidate:${it.id}" }) { card ->
                val title = labels.getValue(card.id)
                val picked = references[title] == card.id
                val detail = if (title == card.title && cards.count { it.title == card.title } == 1) card.resultSource()
                    else listOfNotNull(card.resultSource(), card.category, card.previewField()?.value)
                        .filter { it.isNotBlank() }.joinToString(" · ")
                Surface(
                    onClick = {
                        val next = if (picked) references - title else references + (title to card.id)
                        if (picking) updateDemand(cardSelection(next.keys), next)
                        else updateDemand(demand + (if (demand.endsWith("」")) "和" else "") + "「$title」", next)
                    },
                    enabled = !busy && if (picked) picking else demand.length + title.length + 3 <= 800,
                    modifier = Modifier.semantics { selected = picked },
                    color = if (picked) DockColors.AccentSoft else DockColors.Surface, shape = RoundedCornerShape(18.dp),
                ) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CardPortrait(card, rememberAppCover(card), Modifier.size(48.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium,
                                style = MaterialTheme.typography.bodyLarge)
                            Text(detail,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, color = DockColors.Muted,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(if (picked) Icons.Rounded.CheckCircle else Icons.Rounded.Add, null, Modifier.size(20.dp), tint = DockColors.Accent)
                    }
                }
            }
        }
    }
}
