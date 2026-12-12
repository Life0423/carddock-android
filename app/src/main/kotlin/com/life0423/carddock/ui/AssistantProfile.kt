package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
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

/** 会话资料沿用列表中的角色，仅展示当前会话能够执行的操作。 */
@Composable
internal fun AssistantProfile(
    card: CardRecord?, onBack: () -> Unit, onOpen: () -> Unit,
    onSettings: () -> Unit, onRename: (String, String) -> Unit,
) {
    var name by rememberSaveable(card?.id) { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onBack,
            modifier = Modifier.align(Alignment.Start).size(36.dp),
            shape = CircleShape,
            color = DockColors.Surface,
            border = BorderStroke(0.6.dp, DockColors.Outline),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回对话", Modifier.size(18.dp), tint = DockColors.Text)
            }
        }
        Spacer(Modifier.height(22.dp))
        BotAvatar(card?.id ?: "carddock:main", Modifier.size(92.dp), active = true)
        Spacer(Modifier.height(14.dp))
        Text(card?.title ?: "主对话", fontSize = 22.sp, lineHeight = 28.sp,
            color = DockColors.Text, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (card != null) {
            val subtitle = card.cardMetaSubtitle()
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                onClick = { name = card.title },
                shape = CircleShape,
                color = DockColors.Surface,
                border = BorderStroke(0.6.dp, DockColors.OutlineStrong),
            ) {
                Text("编辑名称", Modifier.padding(horizontal = 14.dp, vertical = 6.dp), fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = DockColors.Text)
            }
        }
        Spacer(Modifier.height(24.dp))
        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
            Column {
                ProfileAction(if (card == null) DockIcons.Layers else DockIcons.Folder,
                    if (card == null) "跨卡整理" else "卡片详情", onOpen)
            }
        }
    }
    name?.let { value ->
        val trimmed = value.trim()
        DockDialog(
            onDismissRequest = { name = null },
            title = "重命名卡片",
            confirmText = "保存",
            confirmEnabled = trimmed.length in 1..40,
            onConfirm = {
                card?.let { onRename(it.id, trimmed) }
                name = null
            },
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = { name = it },
                label = { Text("卡片名称") },
                singleLine = true,
                isError = trimmed.length > 40,
                supportingText = if (trimmed.length > 40) ({ Text("卡片名称最多 40 个字符") }) else null,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = DockColors.SurfaceSubtle,
                    focusedContainerColor = DockColors.Surface,
                    unfocusedBorderColor = DockColors.Outline,
                    focusedBorderColor = DockColors.Text,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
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
