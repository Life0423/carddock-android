package com.life0423.carddock.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import com.life0423.carddock.R
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.platform.mika.nativePreviewUnavailableReason
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.core.session.DemoScenario
import com.life0423.carddock.core.session.PrototypeActions
import androidx.compose.foundation.layout.statusBarsPadding
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors

/**
 * 演示场景从下一次读取开始生效，不追溯已经在延时里的那次。
 * 重置会先停掉当时表里的运行。界面上的种子只在提交被确认后才发布。
 * 提交前失败时磁盘仍是旧内容。提交后若读回失败，replace 返回 false：磁盘上可能已是种子，内存仍是旧卡，并暂停后续写入。
 */
@Composable
internal fun ProfileScreen(scenario: DemoScenario, actions: PrototypeActions, openAccessibilitySettings: () -> Unit = {}) {
    val square = (LocalContext.current.applicationContext as? com.life0423.carddock.CardDockApplication)?.container?.square
    var showSquare by rememberSaveable { mutableStateOf(false) }
    if (showSquare && square != null) { SquareAccount(square) { showSquare = false }; return }
    val context = LocalContext.current
    val connected = CardDockAccessibilityService.instance != null
    var showDemo by rememberSaveable { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding().testTag("profile_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "我的",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = DockColors.Text,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
        if (square != null) item {
            val identity by square.state.collectAsState()
            DockCardFrame(
                modifier = Modifier.fillMaxWidth().testTag("square_account").clickable { showSquare = true },
                shape = RoundedCornerShape(18.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(DockColors.SurfaceSubtle),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(DockIcons.PersonOutline, null, Modifier.size(22.dp), tint = DockColors.Text)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            identity.accountName ?: "本机空间",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = DockColors.Text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text("账号与服务器", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "连接与能力",
                    modifier = Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = DockColors.Muted,
                )
                DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                    Column {
                        ProfileSettingRow(
                            DockIcons.AccessibilityEye,
                            "应用页面读取",
                            if (connected) "已连接" else "未连接",
                            "accessibility_settings",
                            openAccessibilitySettings,
                            actionLabel = "打开无障碍设置",
                        )
                        HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = DockColors.Outline)
                        ModelSettingsScreen()
                        if (PhoneTools.available) {
                            HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            ProfileSettingRow(DockIcons.Smartphone, "手机助手", null, "phone_helper",
                                { PhoneTools.settings(context) })
                        }
                        if (context.hasLivePreviewExperiment()) {
                            HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            ProfileSettingRow(
                                DockIcons.AppWindow,
                                "应用内预览",
                                if (nativePreviewUnavailableReason() == null) "已连接" else "未连接",
                                "live_preview_experiment",
                                { context.startActivity(context.livePreviewIntent()) },
                            )
                        }
                    }
                }
            }
        }
        item {
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { showDemo = !showDemo }
                        .semantics { stateDescription = if (showDemo) "已展开" else "已收起" }
                        .testTag("demo_settings")
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("演示场景", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = DockColors.Text)
                    if (!showDemo && scenario != DemoScenario.NORMAL) {
                        Text(scenario.title(), style = MaterialTheme.typography.bodySmall, color = DockColors.Amber)
                    }
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        null,
                        Modifier.size(18.dp).rotate(if (showDemo) 180f else 0f),
                        tint = DockColors.Muted,
                    )
                }
            }
        }
        if (showDemo) item {
            ScenarioSelector(scenario, actions.changeScenario)
        }
        if (showDemo) item {
            OutlinedButton(
                onClick = { confirmReset = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("reset_demo"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, DockColors.Error.copy(alpha = 0.45f)),
            ) { Text("重置本机卡片", color = DockColors.Error, fontWeight = FontWeight.Medium) }
        }
        item {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_carddock_mark),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    alpha = 0.55f,
                )
                Text(
                    text = "  卡坞 · CardDock · v0.1.3",
                    style = MaterialTheme.typography.labelMedium,
                    color = DockColors.Muted.copy(alpha = 0.65f),
                )
            }
        }
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = DockColors.Surface, tonalElevation = 0.dp,
            title = { Text("重置本机卡片？") },
            text = { Text("你添加的本机卡片和对比组将被移除，只保留初始演示卡片。正在运行的卡片任务也会停止。") },
            confirmButton = {
                TextButton(
                    onClick = { confirmReset = false; actions.resetDemo() },
                    modifier = Modifier.testTag("confirm_reset"),
                ) { Text("重置", color = DockColors.Error) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("取消") } },
        )
    }
}

@Composable
internal fun ProfileSettingRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    tag: String,
    onClick: () -> Unit,
    actionLabel: String? = null,
    enabled: Boolean = true,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = actionLabel, onClick = onClick)
            .testTag(tag)
            .heightIn(min = 58.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(34.dp).background(DockColors.SurfaceSubtle, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(18.dp), tint = DockColors.Text)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = DockColors.Text)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (value != null) {
            val isConnected = value == "已连接"
            val isDisconnected = value == "未连接" || value == "未配置"
            if (isConnected || isDisconnected) {
                Surface(
                    shape = CircleShape,
                    color = if (isConnected) DockColors.SuccessSoft else DockColors.SurfaceSubtle,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isConnected) DockColors.Success else DockColors.OutlineStrong),
                        )
                        Text(
                            text = value,
                            modifier = Modifier.widthIn(max = 96.dp),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = if (isConnected) DockColors.Success else DockColors.Muted,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Text(
                    text = value,
                    modifier = Modifier.widthIn(max = 100.dp),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = DockColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(17.dp), tint = DockColors.Muted)
    }
}

@Composable
private fun ScenarioSelector(selected: DemoScenario, onSelect: (DemoScenario) -> Unit) {
    DockCardFrame(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.selectableGroup()) {
            DemoScenario.entries.forEachIndexed { index, scenario ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .selectable(selected = scenario == selected, onClick = { onSelect(scenario) }, role = Role.RadioButton)
                        .testTag("scenario_${scenario.name}")
                        .background(if (scenario == selected) DockColors.SurfaceSubtle else DockColors.Surface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(scenario.title(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = DockColors.Text)
                        Text(scenario.description(), style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                    }
                    RadioButton(selected = scenario == selected, onClick = null)
                }
                if (index < DemoScenario.entries.lastIndex) {
                    HorizontalDivider(Modifier.padding(start = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                }
            }
        }
    }
}

private fun DemoScenario.title(): String = when (this) {
    DemoScenario.NORMAL -> "正常获取"
    DemoScenario.NEEDS_USER -> "需要接管"
    DemoScenario.READ_FAILURE -> "读取失败"
    DemoScenario.WRONG_TARGET -> "对象不匹配"
}

private fun DemoScenario.description(): String = when (this) {
    DemoScenario.NORMAL -> "通过核验，更新卡片与获取时间"
    DemoScenario.NEEDS_USER -> "暂停运行，体验手动接管后继续"
    DemoScenario.READ_FAILURE -> "提示失败，保留上次有效结果"
    DemoScenario.WRONG_TARGET -> "阻止错误对象的数据覆盖卡片"
}
