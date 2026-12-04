package com.life0423.carddock.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.R
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateCategory
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.data.SkillFile
import com.life0423.carddock.ui.theme.DockColors
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 从系统文件选择器读取规则，导入成功后与内置模板共用建卡流程。 */
@Composable
internal fun TemplatesScreen(
    cards: List<CardRecord>,
    templates: List<TemplateDefinition>,
    onUseTemplate: (TemplateDefinition) -> Unit,
    focusRoute: String? = null,
    onUseOrder: () -> Unit,
) {
    val square = (LocalContext.current.applicationContext as? com.life0423.carddock.CardDockApplication)?.container?.square
    var showSquare by rememberSaveable { mutableStateOf(false) }
    val catalogScroll = rememberLazyListState()
    if (showSquare && square != null) {
        SquareMarket(square, templates, cards, onUseTemplate) { showSquare = false }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
    Column(Modifier.fillMaxSize()) {
        Text("模板", Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
            fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
        LazyColumn(
            state = catalogScroll,
            modifier = Modifier.fillMaxSize().testTag("templates_list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (square != null) item(key = "square") {
                Surface(onClick = { showSquare = true }, modifier = Modifier.fillMaxWidth().testTag("open_market"),
                    shape = RoundedCornerShape(16.dp), color = DockColors.Raised,
                    border = BorderStroke(1.dp, DockColors.Mint.copy(alpha = .42f))) {
                    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("模板广场", Modifier.weight(1f), fontSize = 17.sp, color = DockColors.Mint,
                            fontWeight = FontWeight.SemiBold)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DockColors.Mint)
                    }
                }
            }
            item {
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (PhoneTools.available) SpaceHeading("个人路线", Modifier.weight(1f))
                        else Spacer(Modifier.weight(1f))
                        RouteToolbarButton("导入规则", painterResource(R.drawable.ic_import_rule), Modifier.testTag("import_rule")) {
                            importFile.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                        }
                        if (PhoneTools.available) RouteToolbarButton("新建试查", rememberVectorPainter(Icons.Rounded.Add)) { PhoneTools.trial(context) }
                    }
                    message?.let { Text(it, color = DockColors.Error) }
                }
            }
            item {
                Column {
                    if (PhoneTools.available) PhoneTools.Library(focusRoute)
                    LegacyPersonalTemplates(templates, onUseTemplate)
                }
            }
            catalogEntries(templates, cards, onUseTemplate, onUseOrder, includeTools = true)
        }
    }
}

/** 模板页与空间选择器共用目录、参数入口和演示标识。 */
internal fun LazyListScope.catalogEntries(templates: List<TemplateDefinition>, cards: List<CardRecord>,
    onUseTemplate: (TemplateDefinition) -> Unit, onUseOrder: () -> Unit, includeTools: Boolean) {
    val (examples, deviceTemplates) = templates.partition { it.rule.sourceId.startsWith("demo.") }
    item { SpaceHeading("内置模板") }
    item { ReminderEntry(onUseTemplate) }
    item { MarketEntry(cards, onUseTemplate) }
    item { SpaceHeading("应用模板") }
    items(deviceTemplates.sortedByDescending { it.id == "cainiao-summary" }, key = { it.id }) { TemplateEntry(it, onUseTemplate) }
    item { TemplateListCard("美团外卖订单", "查看历史订单或配送进度", onUseOrder,
        Modifier.testTag("use_template_meituan"), TemplateCategory.BILL) }
    if (includeTools && PhoneTools.available) item { ShoppingTools() }
    if (examples.isNotEmpty()) item { SpaceHeading("演示模板") }
    items(examples, key = { it.id }) { TemplateEntry(it, onUseTemplate, demo = true) }
}

/** 两个路线入口使用同一尺寸和颜色，图标与文字共同形成一个触控区域。 */
@Composable
private fun RouteToolbarButton(label: String, icon: Painter, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier, shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DockColors.Mint.copy(alpha = .45f)),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = DockColors.Raised, contentColor = DockColors.Mint),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
        Icon(icon, null, Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** 模板目录共用双行布局；整行打开原入口，个人路线可在右侧放置状态和独立菜单。 */
@Composable
internal fun TemplateListCard(title: String, summary: String, onOpen: () -> Unit, modifier: Modifier = Modifier,
    category: TemplateCategory? = null,
    trailing: @Composable () -> Unit = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DockColors.Muted) }) {
    Surface(onClick = onOpen, modifier = modifier.fillMaxWidth(), color = DockColors.Surface,
        shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, DockColors.Outline)) {
        Row(Modifier.heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (category != null) TemplateCategoryIcon(category)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            trailing()
        }
    }
}

/** 已知模板使用简短用途；其他规则沿用自身说明中的第一句话。 */
@Composable
private fun TemplateEntry(template: TemplateDefinition, onUse: (TemplateDefinition) -> Unit, demo: Boolean = false) {
    val summary = when (template.id) {
        "cainiao-summary" -> "菜鸟 · 查看待取件数"
        "cainiao-empty" -> "菜鸟 · 确认是否还有待取包裹"
        "fanqie-finished-unread" -> "番茄小说 · 查看书架"
        "meituan-lunch" -> "美团外卖 · 查看午餐搭配"
        "meituan-latest-total" -> "美团外卖 · 查看订单金额"
        "apple-display-rank" -> "Apple 官网 · 查看各型号价格"
        else -> template.description.substringBefore('。').ifBlank { template.examplePrompt }
    }
    TemplateListCard(if (template.id == "cainiao-summary") "待取快递" else template.title, if (demo) "演示 · $summary" else summary,
        { onUse(template) }, Modifier.testTag("use_template_${template.id}"), template.catalogCategory)
}
