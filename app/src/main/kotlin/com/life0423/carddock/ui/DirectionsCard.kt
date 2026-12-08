package com.life0423.carddock.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ui.theme.DockColors
import java.net.URLEncoder

/** 两个服务均使用官方 HTTPS 路线入口，路线与交通状况由用户打开的地图实时计算。 */
internal fun directionsUrl(amap: Boolean, origin: String, destination: String, via: String, walking: Boolean): String? {
    fun encode(value: String) = URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")
    val end = destination.trim()
    if (end.isEmpty()) return null
    if (amap) {
        fun point(value: String): Boolean {
            val parts = value.trim().split(',', limit = 3)
            return parts.size >= 2 && parts[0].trim().toDoubleOrNull()?.let { it in -180.0..180.0 } == true &&
                parts[1].trim().toDoubleOrNull()?.let { it in -90.0..90.0 } == true
        }
        if (!point(end) || (origin.isNotBlank() && !point(origin)) || (via.isNotBlank() && (walking || !point(via)))) return null
        return buildString {
            append("https://uri.amap.com/navigation?src=CardDock&mode=").append(if (walking) "walk" else "car")
            append("&to=").append(encode(end))
            if (origin.isNotBlank()) append("&from=").append(encode(origin))
            if (via.isNotBlank()) append("&via=").append(encode(via))
        }
    }
    return buildString {
        append("https://www.google.com/maps/dir/?api=1&travelmode=").append(if (walking) "walking" else "driving")
        append("&destination=").append(encode(end))
        if (origin.isNotBlank()) append("&origin=").append(encode(origin))
        if (via.isNotBlank()) append("&waypoints=").append(encode(via))
    }.takeIf { it.length <= 2048 }
}

@Composable
internal fun DirectionsCard(onDraft: (String, String) -> Unit, onClose: () -> Unit) {
    var amap by rememberSaveable { mutableStateOf(true) }
    var walking by rememberSaveable { mutableStateOf(true) }
    var origin by rememberSaveable { mutableStateOf("") }
    var end by rememberSaveable { mutableStateOf("") }
    var via by rememberSaveable { mutableStateOf("") }
    val waypoint = via.takeUnless { amap && walking }.orEmpty()
    val url = directionsUrl(amap, origin, end, waypoint, walking)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = DockColors.SurfaceSubtle,
        focusedContainerColor = DockColors.Surface,
        unfocusedBorderColor = Color.Transparent,
        focusedBorderColor = DockColors.Text,
        cursorColor = DockColors.Text,
    )
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = DockColors.Surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text("规划路线") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(amap, { amap = true }, { Text("高德地图") })
                    FilterChip(!amap, { amap = false }, { Text("Google 地图") })
                }
                Text(
                    text = if (amap) "输入高德坐标「经度,纬度」，可在后面加逗号和地点名。" else "输入地点名称、地址或经纬度。",
                    style = MaterialTheme.typography.bodySmall,
                    color = DockColors.Muted,
                )
                OutlinedTextField(origin, { origin = it }, label = { Text("起点（可用当前位置）") }, singleLine = true,
                    shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(end, { end = it }, label = { Text("终点") }, singleLine = true,
                    shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(walking, { walking = true }, { Text("步行") })
                    FilterChip(!walking, { walking = false }, { Text("驾车") })
                }
                if (!amap || !walking) {
                    OutlinedTextField(via, { via = it }, label = { Text("途经点（可选）") }, singleLine = true,
                        shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { TextButton({ url?.let { onDraft(("去 " + end).take(40), it) } }, enabled = url != null) { Text("核对路线并建卡") } },
        dismissButton = { TextButton(onClose) { Text("取消") } },
    )
}
