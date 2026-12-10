package com.life0423.carddock.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import com.life0423.carddock.ui.theme.DockSegmentedToggle
import com.life0423.carddock.ui.theme.DockSheetHeader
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
    ModalBottomSheet(
        onDismissRequest = onClose,
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Surface,
        contentColor = DockColors.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DockSheetHeader(title = "规划路线", subtitle = "生成实时导航网页卡", onClose = onClose)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DockSegmentedToggle(
                    options = listOf("高德地图", "Google 地图"),
                    selectedIndex = if (amap) 0 else 1,
                    onSelect = { amap = it == 0 },
                )
                Text(
                    text = if (amap) "输入高德坐标「经度,纬度」，可在后面加逗号和地点名。" else "输入地点名称、地址或经纬度。",
                    style = MaterialTheme.typography.bodySmall,
                    color = DockColors.Muted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(origin, { origin = it }, label = { Text("起点（可用当前位置）") }, singleLine = true,
                            shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(end, { end = it }, label = { Text("终点") }, singleLine = true,
                            shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth())
                    }
                    Surface(
                        onClick = {
                            val previous = origin
                            origin = end
                            end = previous
                        },
                        enabled = origin.isNotBlank() || end.isNotBlank(),
                        shape = CircleShape,
                        color = DockColors.SurfaceSubtle,
                        border = BorderStroke(0.6.dp, DockColors.OutlineStrong),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                DockIcons.SwapVert,
                                contentDescription = "互换起点和终点",
                                modifier = Modifier.size(18.dp),
                                tint = if (origin.isNotBlank() || end.isNotBlank()) DockColors.Text else DockColors.Muted.copy(alpha = 0.5f),
                            )
                        }
                    }
                }
                DockSegmentedToggle(
                    options = listOf("步行", "驾车"),
                    selectedIndex = if (walking) 0 else 1,
                    onSelect = { walking = it == 0 },
                )
                AnimatedVisibility(
                    visible = !amap || !walking,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    OutlinedTextField(via, { via = it }, label = { Text("途经点（可选）") }, singleLine = true,
                        shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth())
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onClose,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("取消", color = DockColors.Text) }
                Button(
                    onClick = { url?.let { onDraft(("去 " + end).take(40), it) } },
                    enabled = url != null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("核对路线并建卡", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
