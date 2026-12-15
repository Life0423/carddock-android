package com.life0423.carddock.ui

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.ai.ModelSummary
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.ui.theme.DockSheetHeader
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import kotlinx.coroutines.launch

/** 配置只在使用助手时生效。界面只回填地址和模型名，保存时重新输入密钥。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelSettingsScreen(
    initiallyEditing: Boolean = false,
    inSheet: Boolean = !initiallyEditing,
    onClose: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings = remember(context) { ModelSettings(context) }
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf<ModelSummary?>(null) }
    var editing by remember { mutableStateOf(initiallyEditing) }
    var confirmClear by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var readError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var endpoint by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }

    // 读取失败不等于未配置。表单的修改或取消只能清除本次输入错误。
    suspend fun readSaved() {
        busy = true
        readError = updateModelSettings {
            summary = settings.load()?.let { ModelSummary(it.endpoint, it.model) }
        }
        if (readError == null && editing) {
            endpoint = summary?.endpoint.orEmpty()
            model = summary?.model.orEmpty()
            key = ""
            error = null
        }
        busy = false
    }
    LaunchedEffect(settings) { readSaved() }
    fun close() {
        confirmClear = false
        editing = false
        error = null
        key = ""
        if (initiallyEditing) onClose()
    }
    if (!initiallyEditing) {
        // 名称可能很长，放在副标题中，避免大字号下把“模型配置”挤成竖排。
        val status = when {
            summary != null -> null
            busy -> "正在读取"
            readError != null -> "读取失败"
            else -> "未配置"
        }
        ProfileSettingRow(PaperArt.Messenger, "模型配置", status, "edit_model", {
            endpoint = summary?.endpoint.orEmpty()
            model = summary?.model.orEmpty()
            key = ""
            editing = true
        }, enabled = !busy, subtitle = summary?.model ?: "问答与对比")
    }
    if (editing) {
        val form: @Composable () -> Unit = {
            val focus = LocalFocusManager.current
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (inSheet) {
                    DockSheetHeader(title = "模型配置", onClose = { if (!busy) close() }, closeLabel = "关闭模型配置")
                }
                if (readError != null) {
                    Text("暂时无法读取原配置。重新保存会覆盖本机配置。", color = DockColors.Error,
                        style = MaterialTheme.typography.bodySmall)
                    TextButton({ scope.launch { readSaved() } }, enabled = !busy) { Text("重试读取") }
                } else {
                    Text(if (summary == null) "本机查卡无需模型。密钥只在当前身份下使用，保存时不会发送问题。"
                        else "修改配置需重新输入密钥。保存后，下一次提问会使用新的配置。",
                        color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
                SettingsField("OpenAI 兼容服务地址", endpoint, { endpoint = it; error = null }, "model_endpoint", KeyboardType.Uri,
                    !busy, hint = "https://api.openai.com/v1", imeAction = ImeAction.Next)
                SettingsField("模型名称", model, { model = it; error = null }, "model_name", KeyboardType.Text, !busy,
                    imeAction = ImeAction.Next)
                SettingsField("API 密钥", key, { key = it; error = null }, "model_key", KeyboardType.Password, !busy,
                    imeAction = ImeAction.Done, onDone = { focus.clearFocus() })
                error?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
                Button(
                    onClick = {
                        focus.clearFocus()
                        busy = true
                        scope.launch {
                            error = updateModelSettings {
                                summary = settings.save(endpoint, model, key)
                                readError = null
                                close()
                            }
                            busy = false
                        }
                    },
                    enabled = !busy && endpoint.isNotBlank() && model.isNotBlank() && key.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_model"),
                ) { Text("保存", fontWeight = FontWeight.SemiBold) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ close() }, enabled = !busy) { Text("取消", color = DockColors.Muted) }
                    if (summary != null) TextButton({
                        focus.clearFocus()
                        confirmClear = true
                    }, enabled = !busy) { Text("清除配置", color = DockColors.Error) }
                }
            }
        }
        if (!inSheet) form() else ModalBottomSheet(
            onDismissRequest = { if (!busy) close() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = DockColors.Surface,
            contentColor = DockColors.Text,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) { form() }
        }
        if (confirmClear) DockDialog(
            onDismissRequest = { confirmClear = false },
            title = "清除模型配置？",
            message = "将移除当前空间的服务地址、模型名称和密钥。已有卡片、对话和其他空间的配置会保留。",
            dismissText = "保留", confirmText = "清除", confirmDestructive = true, confirmTag = "clear_model_confirm",
            onConfirm = {
                confirmClear = false
                busy = true
                scope.launch {
                    error = updateModelSettings {
                        settings.clear()
                        summary = null
                        close()
                    }
                    busy = false
                }
            },
        )
    } else readError?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = DockColors.Error) }
}

/** 配置操作失败时使用本地提示。服务地址、密码和异常正文保持在界面之外。 */
internal suspend fun updateModelSettings(action: suspend () -> Unit): String? = try {
    action()
    null
} catch (_: IOException) {
    "模型配置无法读写，请稍后重试。"
} catch (_: IllegalArgumentException) {
    "请检查 HTTPS 服务地址、模型名称和密钥。"
} catch (_: GeneralSecurityException) {
    "设备密钥不可用，请重试。"
} catch (_: ProviderException) {
    "设备密钥不可用，请重试。"
}
