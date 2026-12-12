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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
internal fun ModelSettingsScreen(initiallyEditing: Boolean = false, onClose: () -> Unit = {}) {
    val context = LocalContext.current
    val settings = remember(context) { ModelSettings(context) }
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf<ModelSummary?>(null) }
    var editing by remember { mutableStateOf(initiallyEditing) }
    var confirmClear by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var endpoint by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }

    LaunchedEffect(settings) {
        error = updateModelSettings {
            summary = settings.load()?.let { ModelSummary(it.endpoint, it.model) }
        }
        if (initiallyEditing) {
            endpoint = summary?.endpoint.orEmpty()
            model = summary?.model.orEmpty()
        }
        busy = false
    }
    fun close() {
        editing = false
        key = ""
        if (initiallyEditing) onClose()
    }
    if (!initiallyEditing) {
        ProfileSettingRow(DockIcons.Conversation, "模型配置", summary?.model ?: if (busy) "正在读取" else "未配置", "edit_model", {
            endpoint = summary?.endpoint.orEmpty()
            model = summary?.model.orEmpty()
            key = ""
            editing = true
        }, enabled = !busy)
    }
    if (editing) {
        val form: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!initiallyEditing) {
                    DockSheetHeader(title = "模型配置", onClose = { if (!busy) close() }, closeLabel = "关闭模型配置")
                }
                SettingsField("OpenAI 兼容服务地址", endpoint, { endpoint = it }, "model_endpoint", KeyboardType.Uri,
                    !busy, hint = "https://api.openai.com/v1")
                SettingsField("模型名称", model, { model = it }, "model_name", KeyboardType.Text, !busy)
                SettingsField(if (summary == null) "API 密钥" else "新 API 密钥", key, { key = it },
                    "model_key", KeyboardType.Password, !busy)
                error?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            error = updateModelSettings {
                                summary = settings.save(endpoint, model, key)
                                close()
                            }
                            busy = false
                        }
                    },
                    enabled = !busy && endpoint.isNotBlank() && model.isNotBlank() && key.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_model"),
                ) { Text("保存", fontWeight = FontWeight.SemiBold) }
                if (summary != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton({ confirmClear = true }, enabled = !busy) { Text("清除配置", color = DockColors.Error) }
                }
                if (confirmClear) DockDialog(
                    onDismissRequest = { confirmClear = false },
                    title = "清除模型配置？",
                    message = "会移除已保存的模型地址和密钥。重新配置后才能使用需要模型的功能。",
                    confirmText = "清除",
                    confirmDestructive = true,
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
            }
        }
        if (initiallyEditing) form() else ModalBottomSheet(
            onDismissRequest = { if (!busy) close() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = DockColors.Surface,
            contentColor = DockColors.Text,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) { form() }
        }
    } else error?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = DockColors.Error) }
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
