package com.life0423.carddock.ui

import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** [selected] 表示这次选择，[current] 标记卡面正在使用的组件。整行只有一个单选动作。 */
@Composable
internal fun WidgetOptionRow(
    info: AppWidgetProviderInfo,
    title: String,
    selected: Boolean,
    current: Boolean,
    onSelect: () -> Unit,
) {
    val preview = rememberWidgetPreview(info)
    val stacked = LocalDensity.current.fontScale > 1.2f
    val picture: @Composable () -> Unit = {
        if (preview != null) {
            Image(preview, contentDescription = null, contentScale = ContentScale.Inside,
                modifier = Modifier.testTag("widget_option_preview"))
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (selected) DockColors.AccentSoft else DockColors.SurfaceSubtle)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RadioButton(selected = selected, onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = DockColors.Accent, unselectedColor = DockColors.Muted))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = DockColors.Text, style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (current) Text("当前", color = DockColors.Muted, style = MaterialTheme.typography.labelSmall)
            // 大字模式将预览移到下方，给名称、尺寸和样式编号留出完整的换行宽度。
            if (stacked) picture()
        }
        if (!stacked && preview != null) Box(Modifier.widthIn(max = 76.dp)) { picture() }
    }
}

/** 只读提供方声明的预览。没有可用图时返回空，换组件或配置时不沿用上一张图。 */
@Composable
private fun rememberWidgetPreview(info: AppWidgetProviderInfo): ImageBitmap? {
    val id = info.previewImage
    if (id == 0 || id == -1 || id == info.icon) return null
    if (Build.VERSION.SDK_INT >= 31) {
        val app = info.activityInfo?.applicationInfo ?: return null
        if (id == app.icon) return null
    }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val maxHeight = with(LocalDensity.current) { 56.dp.roundToPx() }
    val preview = remember(info, id, context, configuration, maxHeight) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(preview) {
        preview.value = withContext(Dispatchers.IO) {
            val drawable = try {
                info.loadPreviewImage(context, configuration.densityDpi)
            } catch (_: SecurityException) {
                null
            } ?: return@withContext null
            val width = drawable.intrinsicWidth
            val height = drawable.intrinsicHeight
            if (width <= 0 || height <= 0) return@withContext null
            // 按原比例缩到 112 × 56 dp 以内，小图保持原尺寸。
            val scale = minOf(1f, 2f * maxHeight / width, maxHeight.toFloat() / height)
            drawable.toBitmap(
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1),
            ).asImageBitmap()
        }
    }
    return preview.value
}
