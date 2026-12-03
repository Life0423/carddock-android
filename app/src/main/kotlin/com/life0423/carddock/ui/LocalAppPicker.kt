package com.life0423.carddock.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.life0423.carddock.*
import com.life0423.carddock.core.model.TemplateDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 重名应用列出组件标识，让用户选定持久化目标。 */
@Composable internal fun LocalAppPicker(use: (TemplateDefinition) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton({ open = true }) { Text("选择本机应用") }
    if (!open) return
    val context = LocalContext.current
    val apps by produceState(emptyList<LocalApp>(), context) {
        value = withContext(Dispatchers.IO) { context.launchableApps() }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val shown = if (query.isBlank()) apps else apps.byAppName(query)
    AlertDialog(onDismissRequest = { open = false }, title = { Text("选择本机应用") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("应用名称") })
            LazyColumn(Modifier.heightIn(max = 340.dp)) {
                items(shown, key = { it.key }) { app ->
                    TextButton({ open = false; use(app.template("打开" + app.label)) }) {
                        Column {
                            Text(app.label)
                            if (apps.count { it.label == app.label } > 1) Text(app.key, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }, confirmButton = { TextButton({ open = false }) { Text("取消") } })
}
