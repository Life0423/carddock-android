package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.R
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.data.SkillFile
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.statusBarsPadding
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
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
) {
    val square = (LocalContext.current.applicationContext as? com.life0423.carddock.CardDockApplication)?.container?.square
    var showSquare by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("全部") }
    var files by rememberSaveable { mutableStateOf(false) }
    var directions by rememberSaveable { mutableStateOf(false) }
    val catalogScroll = rememberLazyGridState()
    val filesScroll = rememberLazyGridState()
    if (showSquare && square != null) {
        SquareMarket(square, templates, cards, onUseTemplate) { showSquare = false }
        return
    }
    BackHandler(enabled = files) { files = false }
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
    Column(Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = if (files) 8.dp else 18.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (files) IconButton({ files = false }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回卡片模板", tint = DockColors.Text)
            }
            Text(
                text = if (files) "规则文件" else "模板",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = DockColors.Text,
            )
            if (!files) {
                if (PhoneTools.available) {
                    TextButton({ PhoneTools.trial(context) }) { Text("新建试查", color = DockColors.Accent, style = MaterialTheme.typography.labelLarge) }
                }
                TextButton({ files = true }) { Text("规则文件", color = DockColors.Muted, style = MaterialTheme.typography.labelLarge) }
                if (square != null) {
                    Surface(
                        onClick = { showSquare = true },
                        modifier = Modifier.testTag("open_market"),
                        shape = RoundedCornerShape(10.dp),
                        color = DockColors.Surface,
                        border = BorderStroke(0.7.dp, DockColors.OutlineStrong),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(DockIcons.Storefront, null, Modifier.size(14.dp), tint = DockColors.Text)
                            Text(
                                text = "模板广场",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = DockColors.Text,
                            )
                        }
                    }
                }
            }
        }
        val filters = buildList {
            add("全部")
            add("应用模板")
            if (examples.isNotEmpty()) add("演示模板")
            if (PhoneTools.available) add("个人路线")
        }
        if (!files && filters.size > 2) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (label in filters) {
                val active = label == filter
                DockSelectablePill(
                    label = label,
                    selected = active,
                    onClick = {
                        if (!active) {
                            filter = label
                            catalogScroll.requestScrollToItem(0)
                        }
                    },
                )
            }
        }
        if (!files && filter == "个人路线" && PhoneTools.available) {
            Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
                PhoneTools.Library()
            }
        } else {
        // 两列扣除边距和内距后，标题应能单行容纳六个汉字。
        val tileWidth = (LocalConfiguration.current.screenWidthDp.dp - 48.dp) / 2
        val singleColumn = tileWidth - 24.dp < with(LocalDensity.current) { 16.sp.toDp() * 6 }
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (singleColumn) 1 else 2),
            state = if (files) filesScroll else catalogScroll,
            modifier = Modifier.fillMaxSize().testTag("templates_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!files) {
                if (filter != "演示模板" || examples.isEmpty()) {
                    items(deviceTemplates, key = { it.id }) { template ->
                        Box(Modifier.animateItem()) {
                            TemplateEntry(template.title, template.catalogCover, template.kind, singleColumn, "use_template_${template.id}") { onUseTemplate(template) }
                        }
                    }
                    item(key = "order_setup") {
                        Box(Modifier.animateItem()) {
                            TemplateEntry(TemplateCover.Order.title, TemplateCover.Order, TemplateKind.DELIVERY, singleColumn, "use_template_meituan", onUse = onUseOrder)
                        }
                    }
                    if (onRoute != null) {
                        item(key = "directions_setup") {
                            Box(Modifier.animateItem()) {
                                TemplateEntry(
                                    title = "出行路线",
                                    cover = null,
                                    kind = TemplateKind.TRAVEL,
                                    singleColumn = singleColumn,
                                    tag = "use_template_directions",
                                    sourceOverride = "地图导航",
                                    onUse = { directions = true },
                                )
                            }
                        }
                    }
                }
                if (filter != "应用模板") items(examples, key = { it.id }) { template ->
                    Box(Modifier.animateItem()) {
                        TemplateEntry(
                            title = template.title,
                            cover = template.catalogCover,
                            kind = template.kind,
                            singleColumn = singleColumn,
                            tag = "use_template_${template.id}",
                        ) { onUseTemplate(template) }
                    }
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("导出包含卡片名称和规则。运行结果保存在本机。", Modifier.padding(vertical = 8.dp),
                        color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedButton(
                        onClick = { importFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("import_rule"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                    ) { Text("导入规则文件", color = DockColors.Text, fontWeight = FontWeight.Medium) }
                }
                message?.let { item(span = { GridItemSpan(maxLineSpan) }) { Text(it) } }
                if (cards.none { it.rule != null }) item(span = { GridItemSpan(maxLineSpan) }) { Text("还没有可导出的卡片", color = DockColors.Muted) }
                items(cards.filter { it.rule != null }, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { card ->
                    val rule = requireNotNull(card.rule)
                    DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(DockIcons.FileCode, null, tint = DockColors.Text, modifier = Modifier.size(20.dp))
                            Column(Modifier.weight(1f)) {
                                Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("JSON · 规则 v${rule.schemaVersion}", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                            }
                            if (rule.sourceId in setOf(MEITUAN_PACKAGE, com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE)) {
                                Text("仅本机", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                            } else {
                                TextButton({
                                    pending = SkillFile.export(card.title, rule)
                                    export.launch("carddock-skill.json")
                                }, enabled = pending == null) { Text("导出") }
                            }
                        }
                    }
                }
            }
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

@Composable
internal fun TemplateEntry(
    title: String,
    cover: TemplateCover?,
    kind: TemplateKind? = null,
    singleColumn: Boolean,
    tag: String,
    sourceOverride: String? = null,
    onUse: () -> Unit,
) {
    val source = sourceOverride ?: cover?.source ?: "演示"
    val interaction = remember { MutableInteractionSource() }
    DockCardFrame(
        modifier = Modifier
            .fillMaxWidth()
            .dockPressable(interaction, pressedScale = 0.97f)
            .testTag(tag),
        shape = RoundedCornerShape(14.dp),
    ) {
        Surface(
            onClick = onUse,
            interactionSource = interaction,
            color = DockColors.Surface,
            contentColor = DockColors.Text,
        ) {
            if (singleColumn) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (cover != null) {
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(cover.paper),
                            contentAlignment = Alignment.Center,
                        ) {
                            TemplateIllustration(cover, Modifier.size(26.dp))
                        }
                    } else {
                        KindIcon(kind, Modifier.size(40.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                        Text(source, style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (cover != null) {
                            Box(
                                Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(cover.paper),
                                contentAlignment = Alignment.Center,
                            ) {
                                TemplateIllustration(cover, Modifier.size(24.dp))
                            }
                        } else {
                            KindIcon(kind, Modifier.size(38.dp))
                        }
                        Text(
                            text = source,
                            style = MaterialTheme.typography.labelSmall,
                            color = DockColors.Muted,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DockColors.Text,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
