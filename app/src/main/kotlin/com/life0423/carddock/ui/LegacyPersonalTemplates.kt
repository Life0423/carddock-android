package com.life0423.carddock.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.data.LegacyTemplateView
import com.life0423.carddock.data.readLegacyTemplates
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.IOException

/** 老版本个人模板采用原定义试运行，编辑草稿的原始提示只在本机应用户操作展开。 */
@Composable
internal fun LegacyPersonalTemplates(catalog: List<TemplateDefinition>, onUse: (TemplateDefinition) -> Unit) {
    val directory = LocalContext.current.filesDir
    var entries by remember { mutableStateOf(emptyList<LegacyTemplateView>()) }
    var issue by remember { mutableStateOf(false) }
    LaunchedEffect(directory, catalog) {
        try {
            entries = withContext(Dispatchers.IO) { readLegacyTemplates(directory, catalog) }
        } catch (_: IOException) {
            issue = true
        } catch (_: SerializationException) {
            issue = true
        }
    }
    if (issue) Text("旧版个人模板暂时无法读取，原文件已保留。", color = DockColors.Muted)
    if (entries.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        OutlinedButton({ expanded = !expanded }) { Text("旧版个人模板和草稿 · ${entries.size}") }
        if (expanded) entries.forEach { entry ->
            Text(entry.title, style = MaterialTheme.typography.titleMedium)
            Text(entry.version, color = DockColors.Muted)
            if (entry.description.isNotBlank()) Text(entry.description)
            entry.prompt?.takeIf { it.isNotBlank() }?.let { Text(it) }
            val candidate = entry.runnable
            if (candidate != null) OutlinedButton({ onUse(candidate) }) { Text("重新试运行") }
            else Text("仅本机查看", color = DockColors.Muted)
        }
    }
}
