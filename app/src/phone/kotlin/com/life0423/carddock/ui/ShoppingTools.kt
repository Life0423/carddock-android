package com.life0423.carddock.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 选购工具只由用户打开。菜单核对、保存固定搭配和写入官方购物车各有独立入口。 */
@Composable
internal fun ShoppingTools() {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton({ open = true }) { Text("选购工具") }
    if (!open) return
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("fixed-meal", 0) }
    var saved by remember { mutableStateOf(preferences.getString("selection", null)?.let { Json.decodeFromString<MealQuote>(it) }) }
    var quote by remember { mutableStateOf<MealQuote?>(null) }
    var confirm by remember { mutableStateOf<MealQuote?>(null) }
    var books by remember { mutableStateOf(emptyList<String>()) }
    var keyword by rememberSaveable { mutableStateOf("悬疑小说") }
    var count by rememberSaveable { mutableStateOf("2") }
    var showBooks by rememberSaveable { mutableStateOf(false) }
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

    AlertDialog(onDismissRequest = ::close, title = { Text("选购工具") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                TextButton({ showBooks = false; note = "" }, enabled = idle && showBooks) { Text("固定搭配") }
                TextButton({ showBooks = true; note = "" }, enabled = idle && !showBooks) { Text("淘宝找书") }
            }
            if (showBooks) {
                OutlinedTextField(keyword, { keyword = it; books = emptyList() }, label = { Text("书名或题材") }, singleLine = true, enabled = idle)
                OutlinedTextField(count, { count = it; books = emptyList() }, label = { Text("查找数量（1 至 5 本）") }, singleLine = true, enabled = idle)
                val n = count.toIntOrNull()
                Text("在淘宝搜索相同关键词，卡坞会读取当前可见的商品。", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({
                    books = emptyList()
                    start(SHOP_BOOKS, keyword.trim()) { readShoppingBooks(keyword.trim(), requireNotNull(n), null) { books = it } }
                }, enabled = idle && n != null && n in 1..5 && keyword.trim().length in 1..40) { Text("查找图书") }
                for (title in books) TextButton({
                    start(SHOP_BOOKS, keyword.trim()) { readShoppingBooks(keyword.trim(), books.size, title) {} }
                }, enabled = idle) { Text("打开淘宝商品 · $title") }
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
