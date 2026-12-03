package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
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
import com.life0423.carddock.ui.theme.DockColors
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
) {
    val square = (LocalContext.current.applicationContext as? com.life0423.carddock.CardDockApplication)?.container?.square
    var showSquare by rememberSaveable { mutableStateOf(false) }
    val catalogScroll = rememberLazyGridState()
    val filesScroll = rememberLazyGridState()
    if (showSquare && square != null) {
        SquareMarket(square, templates, cards, onUseTemplate) { showSquare = false }
        return
    }
    var files by rememberSaveable { mutableStateOf(false) }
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
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = if (files) 8.dp else 20.dp, end = 16.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (files) IconButton({ files = false }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回卡片模板")
            }
            Text(if (files) "规则文件" else "模板", Modifier.weight(1f),
                fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
            if (!files) TextButton({ files = true }) {
                Icon(DockIcons.Folder, null, Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text("规则文件")
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = if (files) filesScroll else catalogScroll,
            modifier = Modifier.fillMaxSize().testTag("templates_list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!files) {
                if (PhoneTools.available) item(span = { GridItemSpan(maxLineSpan) }) { PhoneTools.Library() }
                item(span = { GridItemSpan(maxLineSpan) }) { ReminderEntry(onUseTemplate) }
                item(span = { GridItemSpan(maxLineSpan) }) { MarketEntry(cards, onUseTemplate) }
                item(span = { GridItemSpan(maxLineSpan) }) { LegacyPersonalTemplates(templates, onUseTemplate) }
                if (square != null) item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(onClick = { showSquare = true }, modifier = Modifier.fillMaxWidth().testTag("open_market"),
                        shape = RoundedCornerShape(16.dp), color = DockColors.Raised) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(DockIcons.Layers, null, tint = DockColors.Mint, modifier = Modifier.size(22.dp))
                            Text("模板广场", Modifier.weight(1f), fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = DockColors.Mint, modifier = Modifier.size(19.dp))
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("应用模板") }
                items(deviceTemplates, key = { it.id }) { TemplateEntry(it, false, onUseTemplate) }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val order = TemplateCover.Order
                    Surface(onClick = onUseOrder, modifier = Modifier.fillMaxWidth().testTag("use_template_meituan"),
                        color = DockColors.Surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, DockColors.Outline)) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(54.dp).background(order.paper, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                TemplateIllustration(order, Modifier.size(45.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(order.title, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = DockColors.Muted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (examples.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { SpaceHeading("演示模板") }
                items(examples, key = { it.id }) { TemplateEntry(it, true, onUseTemplate) }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("导出包含卡片名称和规则。运行结果保存在本机。", Modifier.padding(vertical = 8.dp),
                        color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedButton({ importFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                        modifier = Modifier.testTag("import_rule")) { Text("导入规则文件") }
                }
                message?.let { item(span = { GridItemSpan(maxLineSpan) }) { Text(it) } }
                if (cards.none { it.rule != null }) item(span = { GridItemSpan(maxLineSpan) }) { Text("还没有可导出的卡片", color = DockColors.Muted) }
                items(cards.filter { it.rule != null }, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { card ->
                    val rule = requireNotNull(card.rule)
                    Surface(color = DockColors.Surface, shape = RoundedCornerShape(18.dp)) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(DockIcons.Folder, null, tint = DockColors.Mint, modifier = Modifier.size(23.dp))
                            Column(Modifier.weight(1f)) {
                                Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("JSON · 规则 v${rule.schemaVersion}", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                            }
                            if (SkillFile.portableTemplate(rule, templates) == null || rule.sourceId in setOf(MEITUAN_PACKAGE, com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE)) {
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

@Composable
private fun TemplateEntry(template: TemplateDefinition, demo: Boolean, onUse: (TemplateDefinition) -> Unit) {
    val cover = when (template.id) {
        "cainiao-empty" -> TemplateCover.Empty
        "cainiao-summary" -> TemplateCover.Parcels
        "meituan-lunch" -> TemplateCover.Lunch
        "fanqie-finished-unread" -> TemplateCover.Books
        else -> null
    }
    val photo = if (demo) when (template.kind) {
        TemplateKind.EXPRESS -> R.drawable.demo_parcels
        TemplateKind.DELIVERY -> R.drawable.demo_meal
        TemplateKind.TRAVEL -> R.drawable.demo_canal
        else -> null
    } else null
    Surface(onClick = { onUse(template) }, modifier = Modifier.fillMaxWidth().testTag("use_template_${template.id}"),
        color = DockColors.Surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, DockColors.Outline)) {
        Column {
            if (cover != null) {
                Box(Modifier.fillMaxWidth().height(72.dp).background(cover.paper)) {
                    Text(cover.source, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 8.dp),
                        style = MaterialTheme.typography.labelMedium, color = cover.ink, fontWeight = FontWeight.Bold)
                    TemplateIllustration(cover, Modifier.align(Alignment.BottomEnd).padding(end = 6.dp).size(64.dp))
                }
            } else if (photo != null) {
                Box(Modifier.fillMaxWidth().height(80.dp)) {
                    Image(painterResource(photo), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Surface(Modifier.padding(7.dp), color = DockColors.Surface, shape = RoundedCornerShape(5.dp)) {
                        Text("演示", Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall, color = DockColors.Text)
                    }
                }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(template.title, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
