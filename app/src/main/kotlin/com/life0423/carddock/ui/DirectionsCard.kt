package com.life0423.carddock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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

@OptIn(ExperimentalMaterial3Api::class)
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
        unfocusedBorderColor = DockColors.Outline,
        focusedBorderColor = DockColors.Text,
        cursorColor = DockColors.Text,
    )
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = DockColors.Surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text("规划路线", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("高德地图" to true, "Google 地图" to false).forEachIndexed { idx, (label, isAmap) ->
                        SegmentedButton(
                            selected = amap == isAmap,
                            onClick = { amap = isAmap },
                            shape = SegmentedButtonDefaults.itemShape(idx, 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = DockColors.Text,
                                activeContentColor = DockColors.Surface,
                                inactiveContainerColor = DockColors.SurfaceSubtle,
                                inactiveContentColor = DockColors.Muted,
                            ),
                            border = BorderStroke(0.6.dp, DockColors.Outline),
                        ) { Text(label, fontWeight = if (amap == isAmap) FontWeight.SemiBold else FontWeight.Medium) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = origin,
                            onValueChange = { origin = it },
                            label = { Text("起点（留空即当前位置）") },
                            placeholder = { Text(if (amap) "116.3974,39.9093,天安门" else "地点名或地址", color = DockColors.Muted.copy(alpha = 0.6f)) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = end,
                            onValueChange = { end = it },
                            label = { Text("终点") },
                            placeholder = { Text(if (amap) "经度,纬度（可加,地点名）" else "输入目的地", color = DockColors.Muted.copy(alpha = 0.6f)) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Surface(
                        onClick = { val tmp = origin; origin = end; end = tmp },
                        shape = CircleShape,
                        color = DockColors.SurfaceSubtle,
                        border = BorderStroke(0.6.dp, DockColors.Outline),
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(DockIcons.SwapVert, "互换起终点", tint = DockColors.Text, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("步行" to true, "驾车" to false).forEachIndexed { idx, (label, isWalk) ->
                        SegmentedButton(
                            selected = walking == isWalk,
                            onClick = { walking = isWalk },
                            shape = SegmentedButtonDefaults.itemShape(idx, 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = DockColors.AccentSoft,
                                activeContentColor = DockColors.Accent,
                                inactiveContainerColor = DockColors.SurfaceSubtle,
                                inactiveContentColor = DockColors.Muted,
                            ),
                            border = BorderStroke(0.6.dp, DockColors.Outline),
                        ) { Text(label, fontWeight = if (walking == isWalk) FontWeight.SemiBold else FontWeight.Medium) }
                    }
                }
                if (!amap || !walking) {
                    OutlinedTextField(
                        value = via,
                        onValueChange = { via = it },
                        label = { Text("途经点（可选）") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { url?.let { onDraft(("去 " + end).take(40), it) } },
                enabled = url != null,
                shape = RoundedCornerShape(12.dp),
            ) { Text("核对路线并建卡", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClose) { Text("取消", color = DockColors.Muted) }
        },
    )
}
