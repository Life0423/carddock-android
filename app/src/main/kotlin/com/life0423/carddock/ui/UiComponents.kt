package com.life0423.carddock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.ui.theme.DockColors
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun TemplateKind?.icon(): ImageVector = when (this) {
    TemplateKind.EXPRESS -> DockIcons.Inventory2
    TemplateKind.DELIVERY -> DockIcons.LocalShipping
    TemplateKind.TRAVEL -> DockIcons.Train
    TemplateKind.READING -> DockIcons.Bookmark
    TemplateKind.PAGE -> DockIcons.Globe
    null -> DockIcons.Route
}

@Composable
internal fun TemplateKind?.accent(): Color = when (this) {
    TemplateKind.EXPRESS -> DockColors.Amber
    TemplateKind.DELIVERY -> DockColors.Mint
    TemplateKind.TRAVEL -> DockColors.Blue
    TemplateKind.READING, TemplateKind.PAGE, null -> DockColors.Mint
}

@Composable
internal fun KindIcon(kind: TemplateKind?, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(38.dp),
        color = kind.accent().copy(alpha = if (DockColors.isDark) 0.18f else 0.11f),
        shape = RoundedCornerShape(11.dp),
    ) {
        Icon(
            imageVector = kind.icon(),
            contentDescription = null,
            tint = kind.accent(),
            modifier = Modifier.padding(9.dp),
        )
    }
}

internal fun RunPhase.label(): String = when (this) {
    RunPhase.IDLE -> "待运行"
    RunPhase.QUEUED -> "排队中"
    RunPhase.RUNNING -> "运行中"
    RunPhase.NEEDS_USER -> "需要接管"
    RunPhase.SUCCEEDED -> "已更新"
    RunPhase.FAILED -> "刷新失败"
    RunPhase.CANCELLED -> "已取消"
    RunPhase.INTERRUPTED -> "已中断"
}

/** 只有排队和运行中算忙碌。需要接管时设备协程已结束，界面要给接管和取消，不能只剩进度条。 */
internal fun RunPhase.isBusy(): Boolean = this == RunPhase.RUNNING || this == RunPhase.QUEUED

@Composable
internal fun StatusBadge(phase: RunPhase) {
    val color = when (phase) {
        RunPhase.SUCCEEDED -> DockColors.Success
        RunPhase.RUNNING, RunPhase.QUEUED, RunPhase.NEEDS_USER -> DockColors.Amber
        RunPhase.FAILED -> DockColors.Error
        else -> DockColors.Muted
    }
    TextPill(phase.label(), color)
}

@Composable
internal fun TextPill(text: String, color: Color = DockColors.Mint) {
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .background(color.copy(alpha = if (DockColors.isDark) 0.18f else 0.11f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SnapshotFields(fields: List<FieldValue>, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyMedium
    val measurer = rememberTextMeasurer()
    val widestLabel = fields.maxOfOrNull { measurer.measure(it.label, style, maxLines = 1).size.width } ?: 0
    val labelWidth = with(LocalDensity.current) { maxOf(76.dp, widestLabel.toDp()) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stacked = labelWidth > maxWidth * 0.4f
        val labelModifier = if (stacked) Modifier.fillMaxWidth() else Modifier.width(labelWidth)
        val valueModifier = if (stacked) Modifier.fillMaxWidth() else Modifier.width(maxWidth - labelWidth - 8.dp)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            fields.forEach { field ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(field.label, labelModifier, color = DockColors.Muted, style = style)
                    Text(field.value.ifBlank { "未取得" }, valueModifier, style = style, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** 用设备默认时区和简体中文格式显示。同一毫秒在不同时区会显示成不同的钟点。 */
internal fun formatTimestamp(epochMillis: Long): String =
    SimpleDateFormat("MM月dd日 HH:mm:ss", Locale.SIMPLIFIED_CHINESE).format(Date(epochMillis))

/** 卡面用短日期留出结果空间，详情保留精确到秒的成功时间。 */
internal fun formatShortTimestamp(epochMillis: Long): String =
    SimpleDateFormat("MM/dd HH:mm", Locale.SIMPLIFIED_CHINESE).format(Date(epochMillis))

/** 服务设置共用的单行输入框，柔和填充底色与细框聚焦态，同时提供可见标签与读屏名称。 */
@Composable
internal fun SettingsField(
    label: String,
    value: String,
    update: (String) -> Unit,
    tag: String,
    type: KeyboardType,
    enabled: Boolean,
    hint: String? = null,
) {
    val isPassword = type == KeyboardType.Password
    var revealPassword by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            modifier = Modifier.clearAndSetSemantics { },
            style = MaterialTheme.typography.labelMedium,
            color = DockColors.Muted,
        )
        OutlinedTextField(
            value = value,
            onValueChange = update,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .semantics { contentDescription = label },
            singleLine = true,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = DockColors.Text),
            placeholder = hint?.let { { Text(it, color = DockColors.Muted.copy(alpha = 0.72f)) } },
            trailingIcon = if (isPassword && value.isNotEmpty()) {
                {
                    TextButton(onClick = { revealPassword = !revealPassword }, enabled = enabled) {
                        Text(
                            text = if (revealPassword) "隐藏" else "显示",
                            style = MaterialTheme.typography.labelMedium,
                            color = DockColors.Muted,
                        )
                    }
                }
            } else null,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = DockColors.SurfaceSubtle,
                focusedContainerColor = DockColors.Surface,
                disabledContainerColor = DockColors.SurfaceSubtle.copy(alpha = 0.6f),
                unfocusedBorderColor = DockColors.Outline,
                focusedBorderColor = DockColors.Text,
                disabledBorderColor = DockColors.Outline,
                cursorColor = DockColors.Text,
            ),
            visualTransformation = if (isPassword && !revealPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = type),
        )
    }
}
