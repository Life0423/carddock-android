package com.life0423.carddock.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardAttachment
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 文档归属于卡片。保存系统选取的读取授权，移除引用时保留用户原文件。 */
@Composable
internal fun CardAttachments(card: CardRecord, actions: PrototypeActions) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val widgets = LocalCoverWidgets.current
    var current by rememberSaveable(card.id) { mutableStateOf<String?>(null) }
    var message by remember(card.id) { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val mime = resolver.getType(uri) ?: "application/octet-stream"
                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, Document.COLUMN_LAST_MODIFIED),
                        null, null, null)?.use { rows ->
                        if (!rows.moveToFirst()) return@use null
                        val name = rows.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val time = rows.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
                        CardAttachment(uri.toString(), if (name >= 0) rows.getString(name) ?: "文件" else "文件",
                            mime, System.currentTimeMillis(), if (time >= 0) rows.getLong(time).takeIf { it > 0 } else null)
                    }
                }
                if (file == null) message = "文件已不可用，请重新选择。"
                else { actions.addAttachment(card.id, file); message = null }
            } catch (_: SecurityException) {
                message = "未取得文件读取授权，请重新选择。"
            } catch (_: IllegalArgumentException) {
                message = "文件提供方未提供此文档，请重新选择。"
            }
        }
    }
    if (card.attachments.isNotEmpty()) {
        Text("关联资料", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, color = DockColors.Muted)
    }
    card.attachments.forEach { file ->
        ProfileSettingRow(
            art = PaperArt.Files,
            title = file.name,
            subtitle = file.mime.substringBefore('/'),
            tag = "attachment_file",
            onClick = { current = file.uri },
        )
    }
    ProfileSettingRow(PaperArt.Clip, "关联文件或截图", null, "attach_document", { pick.launch(arrayOf("*/*")) })
    message?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
    val file = card.attachments.firstOrNull { it.uri == current } ?: return
    val image = file.mime.startsWith("image/")
    var attempted by remember(file.uri) { mutableStateOf(false) }
    val bitmap = if (image) rememberCover(file.uri) else null
    var text by remember(file.uri) { mutableStateOf<String?>(null) }
    var failed by remember(file.uri) { mutableStateOf(false) }
    val isText = file.mime.startsWith("text/") || file.mime == "application/json"
    LaunchedEffect(file.uri) {
        if (isText) {
            text = withContext(Dispatchers.IO) {
                try {
                    resolver.openInputStream(Uri.parse(file.uri))?.bufferedReader()?.use { reader ->
                        val buffer = CharArray(8193)
                        var count = 0
                        while (count < buffer.size) {
                            val n = reader.read(buffer, count, buffer.size - count)
                            if (n < 0) break
                            count += n
                        }
                        String(buffer, 0, minOf(count, 8192)) + if (count > 8192) "\n…（预览前 8192 字）" else ""
                    }
                } catch (_: IOException) { null } catch (_: SecurityException) { null }
            }
            failed = text == null
        }
    }
    DockDialog(
        onDismissRequest = { current = null },
        title = file.name,
        confirmText = "收起",
        dismissText = null,
        onConfirm = { current = null },
    ) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("本机文件 · " + file.mime, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
            Text(file.modifiedAt?.let { "文件修改于 " + formatTimestamp(it) } ?: "关联于 " + formatTimestamp(file.addedAt),
                style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
            if (image && bitmap != null) Image(bitmap, "静态图片", Modifier.fillMaxWidth().heightIn(max = 280.dp), contentScale = ContentScale.Fit)
            if (isText && text != null) Text(text.orEmpty(), style = MaterialTheme.typography.bodySmall)
            if (failed || attempted) Text("文件无法打开，请确认原文件仍可读取。", color = DockColors.Error, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton({
                    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(file.uri), file.mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { attempted = true }
                    catch (_: SecurityException) { attempted = true }
                }) { Text("用其他应用打开", color = DockColors.Mint) }
                if (bitmap != null) TextButton({
                    scope.launch {
                        val saved = card.coverUri == file.uri || actions.saveCover(card.id, file.uri)
                        if (saved && card.page?.widget == null) widgets?.remove(card.id)
                        message = if (saved) null else "封面未保存，请重试。"
                        current = null
                    }
                }) { Text("用作封面", color = DockColors.Text) }
            }
            TextButton({ actions.removeAttachment(card.id, file.uri); current = null }) { Text("解除关联", color = DockColors.Error) }
        }
    }
}

/** 分类由用户命名，空值表示未分类。 */
@Composable
internal fun CardCategorySetting(card: CardRecord, actions: PrototypeActions) {
    var editing by rememberSaveable(card.id) { mutableStateOf(false) }
    var name by rememberSaveable(card.id) { mutableStateOf("") }
    ProfileSettingRow(PaperArt.Deck, "卡片分类", card.category ?: "未分类", "edit_category", {
        name = card.category.orEmpty()
        editing = true
    })
    if (editing) DockDialog(
        onDismissRequest = { editing = false },
        title = "卡片分类",
        confirmText = "保存",
        onConfirm = { actions.setCategory(card.id, name); editing = false },
    ) {
        SettingsField("分类名称", name, { name = it.take(30) }, "detail_category_name", KeyboardType.Text, true)
    }
}
