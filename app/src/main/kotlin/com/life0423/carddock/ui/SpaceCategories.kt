package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 普通卡片直接沿用卡片上的分类；其他空间在本机按条目 ID 保存归类关系。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpaceCategories(
    scope: String,
    items: Map<String, String>,
    assignments: Map<String, String> = emptyMap(),
    onAssign: ((String, String?) -> Unit)? = null,
    retainedItemId: String? = null,
    categoryToolbar: (@Composable (categoryMenu: @Composable () -> Unit) -> Unit)? = null,
    content: @Composable (Set<String>?) -> Unit,
) = key(scope) {
    val prefs = LocalContext.current.getSharedPreferences("space-categories", Context.MODE_PRIVATE)
    var stored by remember { mutableStateOf(Json.decodeFromString<Map<String, List<String>>>(
        prefs.getString(scope, "{}") ?: "{}")) }
    // 撤销期间保留该流程的归类；退出任务页或移除另一条流程后清理失效的关联。
    if (scope == "tasks") LaunchedEffect(items.keys, retainedItemId) {
        val live = stored.mapValues { (_, ids) -> ids.filter { it in items || it == retainedItemId } }
        if (live != stored) {
            stored = live
            prefs.edit().putString(scope, Json.encodeToString(live)).apply()
        }
    }
    val names = (stored.keys + assignments.values).toList()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val current = selected?.takeIf { it in names }
    fun members(name: String): Set<String> = if (onAssign != null)
        assignments.filterValues { it == name }.keys else stored[name].orEmpty().toSet()

    var managing by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var original by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf(arrayListOf<String>()) }

    fun edit(name: String?) {
        original = name
        draft = name.orEmpty()
        chosen = ArrayList(name?.let(::members).orEmpty())
        editing = true
        managing = false
    }

    fun save(name: String?) {
        val previous = original
        val ids = if (name == null) emptySet() else chosen.toSet()
        val updated = stored.toMutableMap()
        if (previous != null && previous != name) updated.remove(previous)
        if (onAssign != null) {
            assignments.forEach { (id, category) ->
                if (previous == category && id !in ids) onAssign(id, null)
            }
            if (name != null) ids.filter { assignments[it] != name }.forEach { onAssign(it, name) }
        } else if (name != null) {
            // 与卡片分类一致，一个条目只归属一个分类。
            updated.replaceAll { _, existing -> existing.filterNot { it in ids } }
        }
        if (name != null) updated[name] = if (onAssign == null) ids.toList() else emptyList()
        stored = updated
        prefs.edit().putString(scope, Json.encodeToString(stored)).apply()
        selected = name
        editing = false
    }

    if (categoryToolbar != null) {
        categoryToolbar {
            CardCategoryMenu(names, current, outlined = scope == "tasks" || scope == "compare", onSelect = { selected = it },
                onManage = { if (names.isEmpty()) edit(null) else managing = true })
        }
    } else Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (listOf<String?>(null) + names).forEach { name ->
                val active = current == name
                Surface(color = if (active) DockColors.Raised else DockColors.Background, shape = CircleShape) {
                    Text(name ?: "全部", Modifier.selectable(active, role = Role.Tab) { selected = name }
                        .padding(horizontal = 12.dp, vertical = 7.dp), maxLines = 1,
                        color = if (active) DockColors.Mint else DockColors.Muted,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        IconButton({ if (names.isEmpty()) edit(null) else managing = true }, Modifier.testTag("manage_categories")) {
            Icon(Icons.Rounded.MoreVert, "管理分类", tint = DockColors.Muted)
        }
    }
    content(current?.let(::members))

    if (managing || editing) {
        val name = draft.trim()
        val duplicate = name != original && (name in names || name == "全部")
        val close = { managing = false; editing = false }
        ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = DockColors.Surface, contentColor = DockColors.Text,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 22.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(when {
                        !editing -> "管理分类"
                        original == null -> "新建分类"
                        else -> "编辑分类"
                    }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold)
                    IconButton(close) {
                        Icon(Icons.Rounded.Close, if (editing) "取消" else "关闭", Modifier.size(20.dp),
                            tint = DockColors.Muted)
                    }
                }
                Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (editing) {
                        BasicTextField(draft, { draft = it.take(30) },
                            Modifier.fillMaxWidth().testTag("category_name").semantics { contentDescription = "分类名称" },
                            singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            textStyle = MaterialTheme.typography.headlineSmall.copy(color = DockColors.Text,
                                fontWeight = FontWeight.Medium),
                            cursorBrush = SolidColor(DockColors.Mint),
                            decorationBox = { field ->
                                Box(Modifier.fillMaxWidth().heightIn(min = 66.dp), contentAlignment = Alignment.CenterStart) {
                                    if (draft.isEmpty()) Text("分类名称", style = MaterialTheme.typography.headlineSmall,
                                        color = DockColors.Muted)
                                    field()
                                }
                            })
                        HorizontalDivider(color = if (duplicate) DockColors.Error else DockColors.Outline)
                        if (duplicate) Text("名称已使用", Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodySmall, color = DockColors.Error)
                        if (items.isNotEmpty()) {
                            Spacer(Modifier.height(22.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("分类内容", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold)
                                Text("已选 ${chosen.count { it in items }}", style = MaterialTheme.typography.labelMedium,
                                    color = DockColors.Muted)
                            }
                            Spacer(Modifier.height(5.dp))
                        }
                        items.forEach { (id, label) ->
                            val checked = id in chosen
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                                chosen = ArrayList(if (it) chosen + id else chosen - id)
                            }.heightIn(min = 50.dp).padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Surface(Modifier.padding(start = 12.dp).size(22.dp), shape = CircleShape,
                                    color = if (checked) DockColors.Text else DockColors.Surface,
                                    border = if (checked) null else BorderStroke(1.dp, DockColors.Outline)) {
                                    if (checked) Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = DockColors.Surface)
                                    }
                                }
                            }
                            HorizontalDivider(color = DockColors.Outline.copy(alpha = .6f))
                        }
                        if (original != null) TextButton({ save(null) }) { Text("删除分类", color = DockColors.Error) }
                    } else {
                        names.forEach { entry ->
                            Row(Modifier.fillMaxWidth().clickable { edit(entry) }.heightIn(min = 52.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(entry, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                Text(members(entry).count { it in items }.toString(), color = DockColors.Muted,
                                    style = MaterialTheme.typography.labelMedium)
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DockColors.Muted)
                            }
                            HorizontalDivider(color = DockColors.Outline.copy(alpha = .6f))
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Button(onClick = { if (editing) save(name) else edit(null) },
                    enabled = !editing || (name.isNotEmpty() && !duplicate),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DockColors.Text)) {
                    Text(if (editing) "保存" else "新建分类", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/** 卡片工具栏的分类入口。选择项过滤卡片，底部操作沿用已有的分类编辑面板。 */
@Composable
private fun CardCategoryMenu(names: List<String>, current: String?, outlined: Boolean, onSelect: (String?) -> Unit, onManage: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    // 分类名可由卡片详情录入；遇到与汇总入口同名的旧分类时，保留名称并标出它是具体分类。
    fun label(name: String?) = when (name) {
        null -> if (names.isEmpty()) "分类" else "全部分类"
        "全部分类" -> "分类「全部分类」"
        else -> name
    }
    Box {
        Surface(shape = RoundedCornerShape(12.dp), color = if (outlined) DockColors.Raised else androidx.compose.ui.graphics.Color.Transparent,
            border = if (outlined) BorderStroke(1.dp, DockColors.Outline) else null) {
        Row(Modifier.testTag("category_filter").clickable(role = Role.DropdownList, onClickLabel = "选择分类") {
            expanded = true
        }.heightIn(min = 48.dp).padding(horizontal = if (outlined) 12.dp else 0.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label(current), Modifier.weight(1f, fill = false),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(20.dp))
        }
        }
        DropdownMenu(expanded, { expanded = false }) {
            if (names.isNotEmpty()) {
                (listOf<String?>(null) + names).forEach { name ->
                    DropdownMenuItem(text = { Text(label(name)) }, onClick = {
                        expanded = false
                        onSelect(name)
                    }, trailingIcon = { if (name == current) Icon(Icons.Rounded.Check, "已选中") })
                }
                HorizontalDivider()
            }
            DropdownMenuItem(text = { Text(if (names.isEmpty()) "新建分类" else "管理分类") },
                onClick = { expanded = false; onManage() }, modifier = Modifier.testTag("manage_categories"))
        }
    }
}
