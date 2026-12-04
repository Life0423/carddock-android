package com.life0423.carddock.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.life0423.carddock.phone.business.*
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.model.TemplateDefinition
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 选购工具只由用户打开。菜单核对、保存固定搭配和写入官方购物车各有独立入口。 */
@Composable
internal fun ShoppingTools() {
    var open by rememberSaveable { mutableStateOf(false) }
    TemplateListCard("选购工具", "选搭配、找书或对比商品", { open = true }, category = com.life0423.carddock.core.model.TemplateCategory.PRICE)
    if (!open) return
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("fixed-meal", 0) }
    var saved by remember { mutableStateOf(preferences.getString("selection", null)?.let { Json.decodeFromString<MealQuote>(it) }) }
    var quote by remember { mutableStateOf<MealQuote?>(null) }
    var confirm by remember { mutableStateOf<MealQuote?>(null) }
    var books by remember { mutableStateOf(emptyList<String>()) }
    var selectedBook by remember { mutableStateOf<Pair<String, String>?>(null) }
    var shareText by remember { mutableStateOf("") }
    val bookmarks = remember { context.getSharedPreferences("verified-book-links", 0) }
    var verifiedBooks by remember { mutableStateOf(bookmarks.all.mapNotNull { (title, link) ->
        (link as? String)?.let { title to it }
    }.toMap()) }
    var keyword by rememberSaveable { mutableStateOf("悬疑小说") }
    var count by rememberSaveable { mutableStateOf("2") }
    var section by rememberSaveable { mutableStateOf("固定搭配") }
    var monitorKey by rememberSaveable { mutableStateOf(MONITOR_PAIR) }
    var note by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    val idle = job == null

    fun start(pkg: String, query: String? = null, work: suspend CardDockAccessibilityService.() -> String) {
        if (job != null) return
        val reader = CardDockAccessibilityService.instance
        if (reader == null) { note = "请先在系统无障碍设置启用卡坞页面读取。"; return }
        if (!context.openShoppingSource(pkg, query)) { note = "无法打开已选择的官方应用。"; return }
        job = scope.launch {
            try { note = reader.work() } finally { job = null }
        }
    }
    fun close() { job?.cancel(); open = false }
    fun clearBooks() {
        books = emptyList()
        selectedBook = null
        shareText = ""
    }

    AlertDialog(onDismissRequest = ::close, title = { Text("选购工具") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                for (name in listOf("固定搭配", "淘宝找书", "京东对比")) {
                    TextButton({ section = name; note = "" }, enabled = idle && section != name) { Text(name) }
                }
            }
            if (section == "京东对比") {
                Text("海信 GX · 华硕 ROG", style = MaterialTheme.typography.titleMedium)
                val plan = requireNotNull(monitorConditions(monitorKey))
                MonitorConditions(plan, idle) { monitorKey = it.key; note = "" }
                OutlinedButton({
                    job = scope.launch {
                        try {
                            note = when (val answer = compareMonitors(context, plan)) {
                                is DeviceResponse.Ready -> answer.snapshot.fields.values.joinToString("\n\n")
                                is DeviceResponse.NeedsUser -> answer.message
                                is DeviceResponse.Failed -> answer.message
                            }
                        } finally { job = null }
                    }
                }, enabled = idle) { Text("核对两款规格与选购建议") }
            } else if (section == "淘宝找书") {
                OutlinedTextField(keyword, { keyword = it; clearBooks() }, label = { Text("书名或题材") }, singleLine = true, enabled = idle)
                OutlinedTextField(count, { count = it; clearBooks() }, label = { Text("查找数量（1 至 5 本）") }, singleLine = true, enabled = idle)
                val n = count.toIntOrNull()
                Text("在淘宝搜索相同关键词，卡坞会读取当前可见的商品。", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({
                    clearBooks()
                    start(SHOP_BOOKS, keyword.trim()) { readShoppingBooks(keyword.trim(), requireNotNull(n), null) { books = it } }
                }, enabled = idle && n != null && n in 1..5 && keyword.trim().length in 1..40) { Text("查找图书") }
                for (title in books) {
                    TextButton({
                        selectedBook = null
                        shareText = ""
                        start(SHOP_BOOKS, keyword.trim()) {
                            readShoppingBooks(keyword.trim(), books.size, title, onDetail = { selectedBook = title to it }) {}
                        }
                    }, enabled = idle) { Text("核对商品 · $title") }
                }
                selectedBook?.let { (listing, title) ->
                    Text(title, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(shareText, { shareText = it }, label = { Text("粘贴淘宝商品分享链接") }, enabled = idle)
                    val link = bookShareCandidate(shareText)
                    OutlinedButton({
                        if (link != null) start(SHOP_BOOKS, keyword.trim()) {
                            verifyBookLink(keyword.trim(), title, link) {
                                bookmarks.edit().putString(listing, link).apply()
                                verifiedBooks = verifiedBooks + (listing to link)
                                selectedBook = null
                                shareText = ""
                            }
                        }
                    }, enabled = idle && link != null) { Text("复开核验并收藏") }
                }
                if (verifiedBooks.isNotEmpty()) {
                    Text("已核验的商品链接", style = MaterialTheme.typography.titleSmall)
                    for ((title, link) in verifiedBooks) TextButton({
                        if (!context.openBookLink(link)) note = "无法打开淘宝商品。"
                    }, enabled = idle) { Text(title) }
                }
            } else {
                saved?.let { Text("已保存 · ${it.store}\n${it.product} · ${it.choices.joinToString(" + ")}") }
                Text("从麦当劳到店取餐菜单打开商品，选好一份搭配后，从最近任务切回卡坞。", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({
                    quote = null
                    start(SHOP_MEAL) { readShoppingMeal(null) { quote = it } }
                }, enabled = idle) { Text("核对官方搭配") }
                quote?.let { meal ->
                    Text("${meal.store}\n${meal.product} × 1\n${meal.choices.joinToString(" + ")} · ¥${meal.price}")
                    val same = saved?.let { it.store == meal.store && it.product == meal.product && it.choices == meal.choices } == true
                    if (!same) TextButton({
                        preferences.edit().putString("selection", Json.encodeToString(meal)).apply()
                        saved = meal
                    }, enabled = idle) { Text(if (saved == null) "保存固定搭配" else "替换已保存搭配") }
                    if (same) OutlinedButton({ confirm = meal }, enabled = idle) { Text("加入官方购物车") }
                }
            }
            if (!idle) TextButton({ job?.cancel(); note = "已停止核对。" }) { Text("停止核对") }
            if (note.isNotBlank()) Text(note)
        }
    }, confirmButton = { TextButton(::close) { Text("关闭") } })

    confirm?.let { meal -> AlertDialog(onDismissRequest = { confirm = null }, title = { Text("确认加入 1 份？") },
        text = { Text("${meal.store}\n${meal.product} · ${meal.choices.joinToString(" + ")}\n¥${meal.price}\n请从该店到店取餐菜单重新打开同一搭配，核对一致时会加入购物车。") },
        confirmButton = { TextButton({
            confirm = null
            quote = null
            start(SHOP_MEAL) { readShoppingMeal(meal) {} }
        }) { Text("确认加购 1 份") } }, dismissButton = { TextButton({ confirm = null }) { Text("取消") } }) }
}

/** 已选条件直接写入模板自身，保留字段改名、显示顺序与卡片标题。 */
@Composable
internal fun ShoppingRuleOptions(template: TemplateDefinition, enabled: Boolean, apply: (TemplateDefinition) -> Unit) {
    if (template.rule.sourceId != JD_PACKAGE) return
    val plan = monitorConditions(template.rule.targetKey) ?: return
    MonitorConditions(plan, enabled) { next -> apply(template.withMonitorConditions(next)) }
}

/** 同一个条件编辑器用于临时对比与可保存、重跑的普通模板。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonitorConditions(plan: MonitorComparison, enabled: Boolean, change: (MonitorComparison) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (use in MonitorUse.entries) FilterChip(selected = plan.use == use, enabled = enabled,
            onClick = { change(plan.copy(use = use, focus = null)) }, label = { Text(use.label) })
    }
    val choices = MonitorFocus.entries.filter { it.use == plan.use }
    if (choices.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (focus in choices) FilterChip(selected = plan.focus == focus, enabled = enabled,
            onClick = { change(plan.copy(focus = if (plan.focus == focus) null else focus)) }, label = { Text(focus.label) })
    }
    OutlinedTextField(plan.budgetYuan?.toString().orEmpty(), { value ->
        if (value.isEmpty()) change(plan.copy(budgetYuan = null))
        else value.toIntOrNull()?.takeIf { it > 0 }?.let { change(plan.copy(budgetYuan = it)) }
    }, label = { Text("预算上限（元，可选）") }, singleLine = true, enabled = enabled)
}
