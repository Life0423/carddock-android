package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.data.SkillFile
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockEmptyCard
import com.life0423.carddock.ui.theme.DockSelectablePill
import com.life0423.carddock.ui.theme.dockPressable
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 模板通过既有创建流程试运行；规则文件通过系统文档选择器写入。 */
@Composable
internal fun TemplatesScreen(
    cards: List<CardRecord>,
    templates: List<TemplateDefinition>,
    onUseTemplate: (TemplateDefinition) -> Unit,
    onUseOrder: () -> Unit,
    onRoute: ((String, String) -> Unit)? = null,
    onCustom: () -> Unit = {},
    onDetail: (Boolean) -> Unit = {},
) {
    val square = (LocalContext.current.applicationContext as? com.life0423.carddock.CardDockApplication)?.container?.square
    var showSquare by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("应用模板") }
    var files by rememberSaveable { mutableStateOf(false) }
    var directions by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val catalogScroll = rememberLazyGridState()
    val filesScroll = rememberLazyGridState()
    var demo by rememberSaveable { mutableStateOf(false) }
    val detail = files || showSquare || demo || searching
    LaunchedEffect(detail) { onDetail(detail) }
    if (showSquare && square != null) {
        SquareMarket(square, templates, cards, onUseTemplate) { showSquare = false }
        return
    }
    fun closeSearch() {
        searching = false
        query = ""
        catalogScroll.requestScrollToItem(0)
    }
    BackHandler(enabled = files || searching || demo) {
        if (files) files = false else if (demo) demo = false else closeSearch()
    }
    val (examples, deviceTemplates) = templates.partition { it.rule.sourceId.startsWith("demo.") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val candidate = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                    input.use { SkillFile.import(it, templates) }
                }
                message = null
                onUseTemplate(candidate)
            } catch (failure: IllegalArgumentException) {
                message = failure.message
            } catch (_: IOException) { message = "无法读取所选文件" }
              catch (_: SecurityException) { message = "没有该文件的读取权限，请重新选择" }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = pending
        pending = null
        if (uri != null && text != null) scope.launch {
            message = try {
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri) ?: throw IOException("无法打开文件")
                    output.bufferedWriter().use { it.write(text) }
                }
                "规则已导出"
            } catch (_: IOException) { "导出失败，请重新选择保存位置" }
              catch (_: SecurityException) { "无法写入所选位置，请重新选择" }
        }
    }
    val filters = buildList {
        add("应用模板")
        if (PhoneTools.available) add("个人路线")
    }
    val term = query.trim()
    fun matches(title: String, source: String) =
        title.contains(term, ignoreCase = true) || source.contains(term, ignoreCase = true)
    // 高频查询先展示，核验无待取件排在其他业务之后。
    val visibleApps = deviceTemplates.filter { matches(it.title, it.catalogCover?.source.orEmpty()) }
    val visibleExamples = examples.filter { matches(it.title, "演示") }
    val showApps = !demo
    val showExamples = demo
    val showOrder = showApps && matches(TemplateCover.Order.title, TemplateCover.Order.source)
    val showDirections = showApps && onRoute != null && matches("出行路线", "地图导航")
    val hasApps = showApps && (visibleApps.isNotEmpty() || showOrder || showDirections)
    val hasExamples = showExamples && visibleExamples.isNotEmpty()

    Column(Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (files || searching || demo) 8.dp else 18.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (files || searching || demo) IconButton({ if (files) files = false else if (demo) demo = false else closeSearch() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = if (searching) "退出模板搜索" else "返回卡片模板", tint = DockColors.Text)
            }
            if (searching && !files) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(focus) { focus.requestFocus() }
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        catalogScroll.requestScrollToItem(0)
                    },
                    placeholder = { Text(if (filter == "个人路线") "搜索个人路线" else "搜索模板或应用") },
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp).focusRequester(focus).testTag("template_search"),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton({ query = ""; catalogScroll.requestScrollToItem(0) }) {
                            Icon(Icons.Rounded.Close, "清除模板搜索")
                        }
                    },
                )
            } else {
                Text(
                    if (files) "规则文件" else if (demo) "演示模板" else "模板",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DockColors.Text,
                )
                if (files) {
                    TextButton(
                        onClick = { importFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                        modifier = Modifier.testTag("import_rule"),
                    ) { Text("导入") }
                } else if (!demo) {
                    if (square != null) TextButton(
                        onClick = { showSquare = true },
                        modifier = Modifier.testTag("open_market"),
                    ) { Icon(DockIcons.Storefront, null, Modifier.size(18.dp)); Text(" 广场", color = DockColors.Text) }
                    IconButton({ searching = true }) {
                        Icon(Icons.Rounded.Search, if (filter == "个人路线") "搜索个人路线" else "搜索模板", tint = DockColors.Text)
                    }
                    Box {
                        IconButton({ menu = true }) { Icon(DockIcons.MoreHoriz, "模板操作", tint = DockColors.Text) }
                        DropdownMenu(menu, { menu = false }, containerColor = DockColors.Surface) {
                            if (examples.isNotEmpty()) DropdownMenuItem(
                                text = { Text("演示模板") }, onClick = { menu = false; demo = true },
                            )
                            DropdownMenuItem(text = { Text("规则文件") }, onClick = { menu = false; files = true })
                        }
                    }
                }
            }
        }
        if (!files && !demo && filters.size > 1) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (label in filters) DockSelectablePill(label, label == filter, onClick = {
                if (label != filter) {
                    filter = label
                    catalogScroll.requestScrollToItem(0)
                }
            })
        }
        Box(Modifier.weight(1f)) {
            if (!files && !demo && filter == "个人路线" && PhoneTools.available) {
                PhoneTools.Library(term)
            } else LazyVerticalGrid(
                columns = GridCells.Fixed(if (files || demo || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 1 else 2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                state = if (files || demo) filesScroll else catalogScroll,
                modifier = Modifier.fillMaxSize().testTag("templates_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (files) {
                    val rules = cards.filter { it.rule != null }
                    message?.let { item { Text(it, color = DockColors.Muted) } }
                    if (rules.isEmpty()) item {
                        DockEmptyCard(icon = DockIcons.FileCode, title = "暂无可导出的规则")
                    }
                    items(rules, key = { it.id }) { card ->
                        val rule = requireNotNull(card.rule)
                        DockCardFrame(shape = RoundedCornerShape(14.dp)) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 14.dp, end = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(DockIcons.FileCode, null, tint = DockColors.Text, modifier = Modifier.size(20.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    if (rules.count { it.title == card.title } > 1) {
                                        val hint = card.snapshot?.let { it.sourceLabel + " · " + formatTimestamp(it.fetchedAt) }
                                        Text(hint ?: card.id.takeLast(6), style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                    }
                                }
                                if (rule.sourceId in setOf(MEITUAN_PACKAGE, com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE)) {
                                    Text("仅本机", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                                } else TextButton({
                                    pending = SkillFile.export(card.title, rule)
                                    export.launch("carddock-skill.json")
                                }, enabled = pending == null) { Text("导出") }
                            }
                        }
                    }
                } else {
                    if (showApps) items(visibleApps.filterNot { it.catalogCover == TemplateCover.Empty }, key = { it.id }) { template ->
                        Box(Modifier.animateItem()) {
                            TemplateEntry(template.title, template.catalogCover, template.kind, "use_template_${template.id}") {
                                onUseTemplate(template)
                            }
                        }
                    }
                    if (showOrder) item(key = "order_setup") {
                        TemplateEntry(TemplateCover.Order.title, TemplateCover.Order, TemplateKind.DELIVERY, "use_template_meituan", onUse = onUseOrder)
                    }
                    if (showDirections) item(key = "directions_setup") {
                        TemplateEntry("出行路线", null, TemplateKind.TRAVEL, "use_template_directions", source = "地图导航") {
                            directions = true
                        }
                    }
                    if (showApps) items(visibleApps.filter { it.catalogCover == TemplateCover.Empty }, key = { it.id }) { template ->
                        TemplateEntry(template.title, template.catalogCover, template.kind, "use_template_${template.id}") {
                            onUseTemplate(template)
                        }
                    }
                    if (showExamples) items(visibleExamples, key = { it.id }) { template ->
                        Box(Modifier.animateItem()) {
                            TemplateEntry(template.title, template.catalogCover, template.kind, "use_template_${template.id}", source = null) {
                                onUseTemplate(template)
                            }
                        }
                    }
                    if (!hasApps && !hasExamples) item(span = { GridItemSpan(maxLineSpan) }) {
                        DockEmptyCard(icon = Icons.Rounded.Search, title = "没有匹配的模板")
                    }
                }
            }
        }
        if (!detail) {
            val routes = filter == "个人路线"
            Button(onClick = { if (routes) PhoneTools.trial(context) else onCustom() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 52.dp),
                shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (routes) "新建查询" else "自定义建卡", fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (directions && onRoute != null) {
        DirectionsCard(
            onDraft = { title, url ->
                directions = false
                onRoute(title, url)
            },
            onClose = { directions = false },
        )
    }
}

/** 应用采用双列卡面，演示模板保留紧凑单列。 */
@Composable
private fun TemplateEntry(
    title: String,
    cover: TemplateCover?,
    kind: TemplateKind,
    tag: String,
    source: String? = cover?.source,
    onUse: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    DockCardFrame(
        modifier = Modifier.fillMaxWidth().dockPressable(interaction, pressedScale = 0.98f).testTag(tag),
        shape = RoundedCornerShape(14.dp),
    ) {
        Surface(onClick = onUse, interactionSource = interaction, color = DockColors.Surface) {
            if (source == null) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    KindIcon(kind, Modifier.size(38.dp))
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DockColors.Muted)
                }
            } else Column(Modifier.fillMaxWidth().heightIn(min = 138.dp).padding(15.dp),
                verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (cover == null) KindIcon(kind, Modifier.size(46.dp)) else Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(cover.paper),
                        contentAlignment = Alignment.Center,
                    ) { TemplateIllustration(cover, Modifier.size(26.dp)) }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                }
                Column {
                    val name = when (cover) {
                        TemplateCover.Parcels -> "待取包裹"
                        TemplateCover.Books -> "完结未读书"
                        else -> title
                    }
                    Text(name, style = MaterialTheme.typography.titleLarge, color = DockColors.Text)
                    Text(source, style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                }
            }
        }
    }
}
