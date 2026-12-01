package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockColors

/** 会话资料沿用列表中的角色，仅展示当前会话能够执行的操作。 */
@Composable
internal fun AssistantProfile(
    card: CardRecord?, onBack: () -> Unit, onOpen: () -> Unit,
    onSettings: () -> Unit, onRename: (String, String) -> Unit,
) {
    var name by rememberSaveable(card?.id) { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(DockColors.Background)
        .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(modifier = Modifier.align(Alignment.Start), shape = CircleShape,
            color = DockColors.Surface, shadowElevation = 1.dp) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回对话") }
        }
        Spacer(Modifier.height(22.dp))
        BotAvatar(card?.id ?: "carddock:main", Modifier.size(108.dp), active = true)
        Spacer(Modifier.height(14.dp))
        Text(card?.title ?: "主对话", fontSize = 24.sp, lineHeight = 31.sp,
            color = DockColors.Text, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (card != null) {
            Spacer(Modifier.height(6.dp))
            FilledTonalButton(onClick = { name = card.title }, shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = DockColors.Outline.copy(alpha = .55f),
                    contentColor = DockColors.Text)) { Text("编辑名称", fontSize = 15.sp) }
        }
        Spacer(Modifier.height(26.dp))
        Surface(shape = RoundedCornerShape(19.dp), color = DockColors.Surface) {
            Column {
                ProfileAction(if (card == null) DockIcons.Layers else DockIcons.Folder,
                    if (card == null) "跨卡整理" else "卡片详情", onOpen)
                HorizontalDivider(Modifier.padding(start = 54.dp), color = DockColors.Outline.copy(alpha = .55f))
                ProfileAction(Icons.Rounded.Settings, "模型设置", onSettings)
            }
        }
    }
    name?.let { value ->
        val trimmed = value.trim()
        AlertDialog(onDismissRequest = { name = null }, containerColor = DockColors.Surface,
            title = { Text("重命名卡片") },
            text = { OutlinedTextField(value, { name = it }, label = { Text("卡片名称") },
                singleLine = true, isError = trimmed.length > 40,
                supportingText = if (trimmed.length > 40) ({ Text("卡片名称最多 40 个字符") }) else null) },
            dismissButton = { TextButton({ name = null }) { Text("取消") } },
            confirmButton = { Button(onClick = {
                card?.let { onRename(it.id, trimmed) }
                name = null
            }, enabled = trimmed.length in 1..40) { Text("保存") } })
    }
}

@Composable
private fun ProfileAction(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = DockColors.Muted, modifier = Modifier.size(22.dp))
        Text(title, Modifier.weight(1f).padding(start = 14.dp), color = DockColors.Text, fontSize = 18.sp)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DockColors.Muted, modifier = Modifier.size(21.dp))
    }
}
