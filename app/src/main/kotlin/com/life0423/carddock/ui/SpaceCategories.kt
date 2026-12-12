package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockCheckCircle
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockMotion
import com.life0423.carddock.ui.theme.DockSheetHeader
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 空间分类过滤栏：
 * 支持通过 [inlineHeader] 把分类管理图标嵌入上层导航行右侧，无自定义分类时彻底消除孤立空行；
 * 有自定义分类时以极轻无边框标签行横向展示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpaceCategories(
    scope: String,
    items: Map<String, String>,
    assignments: Map<String, String> = emptyMap(),
    cards: Map<String, CardRecord> = emptyMap(),
    onAssign: ((String, String?) -> Unit)? = null,
    inlineHeader: (@Composable (manageButton: @Composable () -> Unit) -> Unit)? = null,
    content: @Composable (Set<String>?) -> Unit,
) = key(scope) {
    val prefs = LocalContext.current.getSharedPreferences("space-categories", Context.MODE_PRIVATE)
    var stored by remember {
        mutableStateOf(
            Json.decodeFromString<Map<String, List<String>>>(
                prefs.getString(scope, "{}") ?: "{}",
            ),
        )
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
            updated.replaceAll { _, existing -> existing.filterNot { it in ids } }
        }
        if (name != null) updated[name] = if (onAssign == null) ids.toList() else emptyList()
        stored = updated
        prefs.edit().putString(scope, Json.encodeToString(stored)).apply()
        selected = name
        editing = false
    }

    val manageButton: @Composable () -> Unit = {
        IconButton(
            onClick = { if (names.isEmpty()) edit(null) else managing = true },
            modifier = Modifier
                .size(34.dp)
                .testTag("manage_categories"),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "管理分类",
                tint = DockColors.Muted.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp),
            )
        }
    }

    if (inlineHeader != null) {
        inlineHeader(manageButton)
        if (names.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                (listOf<String?>(null) + names).forEach { name ->
                    val active = current == name
                    val chipBg by animateColorAsState(if (active) DockColors.AccentSoft else DockColors.Background.copy(alpha = 0f), DockMotion.ColorTween, label = "cat_bg")
                    val chipFg by animateColorAsState(if (active) DockColors.Mint else DockColors.Muted, DockMotion.ColorTween, label = "cat_fg")
                    Surface(
                        color = chipBg,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = name ?: "全部",
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .selectable(active, role = Role.Tab) { selected = name }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            maxLines = 1,
                            color = chipFg,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (names.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    (listOf<String?>(null) + names).forEach { name ->
                        val active = current == name
                        val chipBg by animateColorAsState(if (active) DockColors.AccentSoft else DockColors.Background.copy(alpha = 0f), DockMotion.ColorTween, label = "cat_bg2")
                        val chipFg by animateColorAsState(if (active) DockColors.Mint else DockColors.Muted, DockMotion.ColorTween, label = "cat_fg2")
                        Surface(
                            color = chipBg,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = name ?: "全部",
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .selectable(active, role = Role.Tab) { selected = name }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                maxLines = 1,
                                color = chipFg,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            manageButton()
        }
    }
    content(current?.let(::members))

    if (managing || editing) {
        val name = draft.trim()
        val duplicate = name != original && (name in names || name == "全部")
        val close = { managing = false; editing = false }
        ModalBottomSheet(
            onDismissRequest = close,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = DockColors.Surface,
            contentColor = DockColors.Text,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
                DockSheetHeader(
                    title = when {
                        !editing -> "管理分类"
                        original == null -> "新建分类"
                        else -> "编辑分类"
                    },
                    onClose = close,
                    closeLabel = if (editing) "取消" else "关闭",
                )
                val listScroll = key(editing) { rememberScrollState() }
                Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(listScroll)) {
                    if (editing) {
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it.take(30) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("category_name")
                                .semantics { contentDescription = "分类名称" },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            textStyle = MaterialTheme.typography.headlineSmall.copy(
                                color = DockColors.Text,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(DockColors.Mint),
                            decorationBox = { field ->
                                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp), contentAlignment = Alignment.CenterStart) {
                                    if (draft.isEmpty()) {
                                        Text("分类名称", style = MaterialTheme.typography.headlineSmall, color = DockColors.Muted)
                                    }
                                    field()
                                }
                            },
                        )
                        HorizontalDivider(color = if (duplicate) DockColors.Error else DockColors.OutlineStrong)
                        if (duplicate) {
                            Text(
                                text = "名称已使用",
                                modifier = Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = DockColors.Error,
                            )
                        }
                        if (items.isNotEmpty()) {
                            Spacer(Modifier.height(18.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("分类内容", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
                                Text("已选 ${chosen.count { it in items }}", style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                            }
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = DockColors.SurfaceSubtle,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.6.dp, DockColors.Outline),
                            ) {
                                Column {
                                    items.entries.forEachIndexed { index, (id, title) ->
                                        val entryCard = cards[id]
                                        if (index > 0) HorizontalDivider(
                                            Modifier.padding(start = if (entryCard != null) 62.dp else 14.dp, end = 14.dp),
                                            color = DockColors.Outline,
                                        )
                                        val checked = id in chosen
                                        val subtitle = entryCard?.cardMetaSubtitle()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .toggleable(checked, role = Role.Checkbox) {
                                                    chosen = ArrayList(if (it) chosen + id else chosen - id)
                                                }
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            if (entryCard != null) {
                                                CardRowLeadingIcon(entryCard)
                                            }
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                Text(
                                                    text = title,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Medium,
                                                    color = DockColors.Text,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (!subtitle.isNullOrBlank()) {
                                                    Text(
                                                        text = subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = DockColors.Muted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            DockCheckCircle(checked = checked)
                                        }
                                    }
                                }
                            }
                        }
                        if (original != null) {
                            Spacer(Modifier.height(10.dp))
                            TextButton({ save(null) }) { Text("删除分类", color = DockColors.Error) }
                        }
                    } else {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            color = DockColors.SurfaceSubtle,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.6.dp, DockColors.Outline),
                        ) {
                            Column {
                                names.forEachIndexed { index, entry ->
                                    if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = DockColors.Outline)
                                    val count = members(entry).count { it in items }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(role = Role.Button) { edit(entry) }
                                            .heightIn(min = 52.dp)
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(entry, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text("$count", style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = DockColors.Muted)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { if (editing) save(name) else edit(null) },
                    enabled = !editing || (name.isNotEmpty() && !duplicate),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    if (editing) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(17.dp))
                        Spacer(Modifier.size(4.dp))
                    }
                    Text(if (editing) "保存" else "新建分类", fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}
