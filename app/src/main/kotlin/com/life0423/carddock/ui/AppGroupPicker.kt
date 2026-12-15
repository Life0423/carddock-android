package com.life0423.carddock.ui

import android.content.ComponentName
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.session.AppShortcut
import com.life0423.carddock.core.session.groupAppPackage
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockSheetHeader
import com.life0423.carddock.ui.theme.dockPressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 选择桌面入口，确认后才保存。existingMembers 传入组内普通入口的组件全名时，
 * 即使是空集也按原组名 suggestedName 增补应用，savedTitles 仅用于展示复用卡的名称。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AppGroupPicker(
    suggestedName: String,
    save: suspend (String, List<AppShortcut>) -> String?,
    onSaved: (String) -> Unit,
    onExisting: (() -> Unit)?,
    onClose: () -> Unit,
    starter: Starter? = null,
    savedTitles: Map<String, String> = emptyMap(),
    onActivate: ((String) -> Unit)? = null,
    existingMembers: Set<String>? = null,
    startingCard: CardRecord? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by rememberLauncherRevision()
    var loadedApps by remember(attempt, existingMembers) { mutableStateOf<List<Pair<ComponentName, String>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val single = starter?.group == false
    val appending = existingMembers != null
    val startingPackage = startingCard?.groupAppPackage()
    val minimum = if (single || appending) 1 else 2
    var suggested by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var name by rememberSaveable { mutableStateOf(suggestedName) }
    var editedName by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    LaunchedEffect(attempt, existingMembers, startingPackage) {
        if (attempt == 0) return@LaunchedEffect
        failed = false
        try {
            val loaded = withContext(Dispatchers.IO) { context.launcherEntries() }
            val targets = loaded.associate { it.first.packageName to it.first.flattenToString() }
            // 仅在首次加载时匹配桌面入口，旋转屏幕后尊重用户的勾选与取消。
            val available = if (startingPackage != null && !suggested) {
                suggested = true
                listOfNotNull(targets[startingPackage])
            } else if (starter != null && !suggested) {
                suggested = true
                val matches = starter.packages.mapNotNull(targets::get)
                if (single) matches.take(1) else matches
            } else selected.filter { it in targets.values && it !in existingMembers.orEmpty() }
            // 入口失效或已加入卡组时，剩下的选择需要重新确认。
            if (available != selected || available.size < minimum) naming = false
            selected = available
            loadedApps = loaded.sortedBy { starter?.packages?.indexOf(it.first.packageName)?.takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }
        } catch (_: SecurityException) {
            failed = true
            naming = false
        }
    }
    // 弹层独立重组时也须使用和 labels 同一份入口列表，不能先读到新列表、再用旧索引查名称。
    val apps = loadedApps
    val labels = remember(apps) { apps.orEmpty().associate { it.first.flattenToString() to it.second } }
    fun original(id: String) = startingCard?.takeIf { id.substringBefore('/') == startingPackage }
    fun displayName(id: String) = original(id)?.title ?: labels.getValue(id)
    val recommended = remember(apps, starter) {
        apps.orEmpty().filter { it.first.packageName in starter?.packages.orEmpty() }
            .associate { it.first.packageName to it.first.flattenToString() }
    }
    val fixedName = when {
        appending -> suggestedName
        single -> selected.singleOrNull()?.let(savedTitles::get)
        else -> null
    }
    val customSelection = starter != null && selected.any { it !in recommended.values }
    var linkCustom by rememberSaveable(selected) { mutableStateOf(false) }
    val term = query.trim()
    // 推荐入口不够成组时，直接列出本机应用。保持已匹配项在前，其余由用户选择。
    val showSuggestions = starter != null && !showAll && term.isEmpty()
    val onlyRecommended = showSuggestions && recommended.size >= minimum
    val listState = key(term, onlyRecommended) { rememberLazyListState() }
    val visible = remember(apps, term, onlyRecommended, recommended) {
        apps.orEmpty().filter { (target, label) ->
            if (onlyRecommended) target.packageName in recommended else label.contains(term, ignoreCase = true)
        }
    }
    val short = LocalConfiguration.current.screenHeightDp < 420
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onClose() },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = {
            !busy || it != SheetValue.Hidden
        }),
        dragHandle = {
            when {
                short -> Spacer(Modifier.statusBarsPadding().height(8.dp))
                WindowInsets.isImeVisible -> Spacer(Modifier.height(12.dp))
                else -> BottomSheetDefaults.DragHandle()
            }
        },
        containerColor = DockColors.Surface, contentColor = DockColors.Text,
    ) {
        val focus = LocalFocusManager.current
        fun back() {
            if (busy) return
            focus.clearFocus()
            when {
                naming -> { naming = false; saveFailed = false }
                query.isNotEmpty() -> query = ""
                showAll -> showAll = false
                else -> onClose()
            }
        }
        BackHandler { back() }
        val typing = WindowInsets.isImeVisible && !naming
        val compact = short || typing
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().heightIn(max = 590.dp)
            .padding(start = 20.dp, end = 20.dp, bottom = if (compact) 6.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 10.dp)) {
            if (!short || !typing) PickerSheetHeader(
                title = when {
                    appending -> "添加应用"
                    naming -> if (single) "确认应用卡" else "确认卡组"
                    starter == null -> "新建卡组"
                    showSuggestions -> starter.title
                    else -> "选择应用"
                },
                art = starter?.art ?: if (single) PaperArt.Apps else PaperArt.Deck,
                onBack = if (naming || showAll) ::back else null, onClose = onClose, enabled = !busy,
            )
            if (naming && apps == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (naming) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (appending) {
                        Text("添加到「$suggestedName」", style = MaterialTheme.typography.titleMedium)
                    } else if (fixedName != null) {
                        Text("复用已收录的「$fixedName」，保留原名称和使用记录。", color = DockColors.Text,
                            style = MaterialTheme.typography.bodyLarge)
                    } else TextField(name, { name = it; editedName = true; saveFailed = false },
                        Modifier.fillMaxWidth().testTag("quick_group_name"), singleLine = true, enabled = !busy,
                        label = { Text(if (single) "卡片名称" else "卡组名称") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        isError = name.trim().length > 30, shape = RoundedCornerShape(16.dp), colors = pickerFieldColors())
                    if (fixedName == null && name.trim().length > 30) Text("名称最多 30 个字", color = DockColors.Error)
                    if (saveFailed) Text("没有保存成功，请重试。", color = DockColors.Error)
                    if (starter != null) Text(when {
                        starter == Starter.Sports && selected.any { it == recommended["com.tencent.mm"] } ->
                            "仅保存应用入口。之后可在微信卡片中设置直达「南望体育」。"
                        starter == Starter.Campus && selected.any { it == recommended["com.chaoxing.mobile"] } ->
                            "仅保存应用入口。之后可在学习通卡片中设置直达页面。"
                        else -> "保存的是应用入口，打开卡片后再选择操作。"
                    }, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                    if (starter != null && onActivate != null && customSelection) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("link_starter")
                            .toggleable(linkCustom, enabled = !busy, role = Role.Checkbox) { linkCustom = it },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Checkbox(checked = linkCustom, onCheckedChange = null, enabled = !busy)
                            Text("同时激活卡包里的「${starter.title}」", color = DockColors.Text,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    selected.forEachIndexed { index, id ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text((index + 1).toString(), color = DockColors.Muted, style = MaterialTheme.typography.labelLarge)
                            LauncherIcon(remember(id) { requireNotNull(ComponentName.unflattenFromString(id)) })
                            val label = labels[id].orEmpty()
                            val savedTitle = if (appending) savedTitles[id] else original(id)?.title
                            Column {
                                Text(label, style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (savedTitle != null && savedTitle != label) {
                                    Text("复用「$savedTitle」", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                }
                            }
                        }
                    }
                }
            } else {
                DockSearch(query, { query = it }, "搜索本机应用", "quick_group_search")
                val selection: @Composable () -> Unit = {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (selected.isEmpty() || apps == null) {
                            Text(if (single) "选 1 个应用" else "至少选 $minimum 个应用", Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                        } else {
                            // 搜索结果只显示匹配项，仍可按原顺序查看并移除其他已选入口。
                            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("已选 ${selected.size}", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                                selected.forEachIndexed { index, id ->
                                    val label = displayName(id)
                                    TextButton({
                                        selected = selected - id
                                        focus.clearFocus()
                                    }, Modifier.testTag("quick_selected_${id.substringBefore('/')}"),
                                        shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 10.dp),
                                        colors = ButtonDefaults.textButtonColors(containerColor = DockColors.AccentSoft,
                                            contentColor = DockColors.Accent)) {
                                        Text("${index + 1} · $label", maxLines = 1)
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.Rounded.Close, "取消选择$label", Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        if (onExisting != null && (selected.isEmpty() || starter != null)) {
                            TextButton(onExisting, Modifier.testTag("quick_group_existing")) { Text("从已有卡片选", color = DockColors.Accent) }
                        }
                    }
                }
                if (!compact) selection()
                // 短屏把已选项放进滚动区，避免横屏大字时固定栏占满应用列表。
                LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("quick_group_list"), state = listState,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (short && !typing) item { selection() }
                    if (startingCard != null && startingPackage != null && apps != null &&
                        apps.none { it.first.packageName == startingPackage }) item {
                        Text("未找到「${startingCard.title}」的应用入口，可选择其他应用。", color = DockColors.Muted)
                    }
                    if (starter != null && showSuggestions && apps != null) item {
                        RecommendationSummary(starter, recommended.keys)
                    }
                    when {
                        failed -> item { TextButton({ attempt++ }) { Text("无法读取应用列表，点此重试") } }
                        apps == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        labels.isEmpty() || (!onlyRecommended && visible.isEmpty()) ->
                            item { Text("没有找到应用", color = DockColors.Muted) }
                        else -> items(visible, key = { it.first.flattenToString() }) { (target, label) ->
                            val id = target.flattenToString()
                            val member = id in existingMembers.orEmpty()
                            val position = selected.indexOf(id)
                            val press = remember { MutableInteractionSource() }
                            AppPickerRow(
                                target, label,
                                modifier = Modifier.dockPressable(press).clip(RoundedCornerShape(16.dp))
                                    .background(if (position >= 0) DockColors.AccentSoft else Color.Transparent)
                                    .toggleable(position >= 0, interactionSource = press, indication = LocalIndication.current,
                                        enabled = !member, role = Role.Checkbox) { checked ->
                                        selected = if (!checked) selected - id else if (single) listOf(id) else selected + id
                                        focus.clearFocus()
                                    }.testTag("quick_app_${target.packageName}"),
                                hint = if (!onlyRecommended && target.packageName in recommended) "推荐" else null,
                            ) {
                                if (member) {
                                    Text("已在组内", color = DockColors.Muted, style = MaterialTheme.typography.labelMedium)
                                } else PickerPosition(position)
                            }
                        }
                    }
                    if (onlyRecommended && labels.size > recommended.size) item {
                        FilledTonalButton({ focus.clearFocus(); showAll = true },
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("quick_group_other"),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = DockColors.AccentSoft, contentColor = DockColors.Accent),
                            shape = RoundedCornerShape(14.dp)) { Text("选择其他应用") }
                    }
                }
            }
            Button(
                enabled = !busy && apps != null && selected.size >= minimum && (!naming || fixedName != null || name.trim().length in 1..30),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("quick_group_next"),
                shape = RoundedCornerShape(16.dp),
                onClick = {
                    focus.clearFocus()
                    if (!naming) {
                        // 返回重选后更新自动名称，用户手动改过的名称保持不变。
                        if (!appending && !editedName) name = when {
                            !customSelection && suggestedName.isNotBlank() -> suggestedName
                            single -> labels.getValue(selected.single()).take(30)
                            else -> selected.joinToString(" · ", transform = ::displayName).takeIf { it.length <= 30 }.orEmpty()
                        }
                        naming = true
                    } else {
                        busy = true
                        scope.launch {
                            val saved = save(fixedName ?: name.trim(), selected.map {
                                AppShortcut(it, labels.getValue(it), original(it)?.id)
                            })
                            busy = false
                            if (saved == null) saveFailed = true else {
                                if (!customSelection || linkCustom) onActivate?.invoke(saved)
                                onSaved(saved)
                            }
                        }
                    }
                },
            ) {
                Text(when {
                    busy -> "正在保存…"
                    !naming && selected.isNotEmpty() && selected.size < minimum -> "再选 1 个应用"
                    !naming -> "下一步"
                    appending -> "确认添加"
                    single -> "添加到卡坞"
                    else -> "保存卡组"
                }, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** 只报告系统能返回的入口。两个日历包名可以满足同一项推荐，缺少时也只提示一次。 */
@Composable
private fun RecommendationSummary(starter: Starter, available: Set<String>) {
    val missing = remember(starter, available) {
        val found = available.map(::recommendedAppName).toSet()
        starter.packages.map(::recommendedAppName).distinct().filterNot { it in found }
    }
    DockCardFrame(Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = RoundedCornerShape(14.dp),
        containerColor = DockColors.SurfaceSubtle, elevation = 0.dp) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (available.isEmpty()) "未找到推荐应用" else "推荐应用 · 本机可用 ${available.size} 个",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (missing.isNotEmpty()) Text(missing.joinToString("、", prefix = if (available.isEmpty()) "" else "未找到 "),
                style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
        }
    }
}

/** 缺失项用应用名，不能把应用内的外卖服务或小程序当成已安装的应用。 */
private fun recommendedAppName(pkg: String) = when (pkg) {
    "com.sankuai.meituan" -> "美团"
    "com.jingdong.app.mall" -> "京东"
    "com.taobao.taobao" -> "淘宝"
    "com.cainiao.wireless" -> "菜鸟"
    "com.tencent.mm" -> "微信"
    "com.tencent.mobileqq" -> "QQ"
    "com.xunmeng.pinduoduo" -> "拼多多"
    "com.autonavi.minimap" -> "高德地图"
    "com.android.calendar", "com.google.android.calendar" -> "日历"
    "com.chaoxing.mobile" -> "学习通"
    else -> pkg
}

/** 将入口插图放在标题行内。大字和有返回键的页面优先给标题留宽度。 */
@Composable
internal fun PickerSheetHeader(
    title: String,
    art: PaperArt?,
    enabled: Boolean,
    onClose: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (art != null && onBack == null && LocalDensity.current.fontScale <= 1.3f) {
            PaperPicture(art, Modifier.padding(bottom = 8.dp).size(42.dp))
        }
        DockSheetHeader(title = title, onBack = onBack, onClose = onClose, enabled = enabled)
    }
}

/** 搜索和网页表单以纸面底色区分焦点和错误，保留原生输入与读屏行为。 */
@Composable
internal fun pickerFieldColors() = TextFieldDefaults.colors(
    unfocusedContainerColor = DockColors.SurfaceSubtle, focusedContainerColor = DockColors.AccentSoft,
    disabledContainerColor = DockColors.SurfaceSubtle, errorContainerColor = DockColors.ErrorSoft,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
    focusedTextColor = DockColors.Text, unfocusedTextColor = DockColors.Text, cursorColor = DockColors.Accent,
)

/** 首页和选卡共用搜索框，保留各自的搜索名称、焦点策略和测试标记。 */
@Composable
internal fun DockSearch(query: String, update: (String) -> Unit, label: String, tag: String,
    modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    TextField(
        value = query, onValueChange = update, singleLine = true,
        modifier = modifier.fillMaxWidth().testTag(tag).semantics { contentDescription = label },
        placeholder = { Text(label, color = DockColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(21.dp), tint = DockColors.Muted) },
        trailingIcon = if (query.isEmpty()) null else {
            { IconButton({ update("") }) { Icon(Icons.Rounded.Close, "清空搜索", Modifier.size(19.dp), tint = DockColors.Muted) } }
        },
        shape = RoundedCornerShape(18.dp), colors = pickerFieldColors(),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}

/** 选应用和选已建卡都用圆圈内的数字表示成组后的顺序。 */
@Composable
internal fun PickerPosition(position: Int) {
    if (position >= 0) {
        Box(Modifier.sizeIn(minWidth = 24.dp, minHeight = 24.dp)
            .background(DockColors.Accent, CircleShape).padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center) {
            Text((position + 1).toString(), color = DockColors.OnAccent, style = MaterialTheme.typography.labelLarge)
        }
    } else {
        Spacer(Modifier.size(24.dp).border(1.5.dp, DockColors.Muted.copy(alpha = .72f), CircleShape))
    }
}

/** 行末的操作和整行的点击语义由各选择器提供，辅助信息放在应用名下方，避免挤占名称宽度。 */
@Composable
internal fun AppPickerRow(
    target: ComponentName,
    label: String,
    modifier: Modifier,
    hint: String?,
    trailing: @Composable () -> Unit,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LauncherIcon(target)
        Column(Modifier.weight(1f)) {
            Text(label, color = DockColors.Text, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (hint != null) Text(hint, color = DockColors.Muted, style = MaterialTheme.typography.labelMedium)
        }
        trailing()
    }
}

/** 只为可见的应用行加载桌面图标。 */
@Composable
private fun LauncherIcon(target: ComponentName) {
    val icon = rememberActivityIcon(target)
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(DockColors.SurfaceSubtle),
        contentAlignment = Alignment.Center) {
        if (icon != null) Image(icon, null, Modifier.fillMaxSize())
        else Icon(DockIcons.AppWindow, null, Modifier.size(22.dp), tint = DockColors.Muted)
    }
}
