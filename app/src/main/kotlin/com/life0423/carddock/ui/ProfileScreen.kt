package com.life0423.carddock.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.life0423.carddock.platform.CardDockAccessibilityService
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.core.session.DemoScenario
import com.life0423.carddock.core.session.PrototypeActions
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
    val (_, accountError, restoreAccount) = squareAction()
    androidx.compose.runtime.LaunchedEffect(square) { if (square != null) restoreAccount { square.restore() } }
    if (showSquare && square != null) { SquareAccount(square) { showSquare = false }; return }
    val context = LocalContext.current
    var connected by remember { mutableStateOf(CardDockAccessibilityService.instance != null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { connected = CardDockAccessibilityService.instance != null }
    var showDemo by rememberSaveable { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(DockColors.Background).testTag("profile_list"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Text("我的", fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, color = DockColors.Text) }
        if (square != null) item {
            val identity by square.state.collectAsState()
            Surface(onClick = { showSquare = true }, modifier = Modifier.fillMaxWidth().testTag("square_account"),
                color = DockColors.Text, contentColor = DockColors.Surface, shape = RoundedCornerShape(24.dp)) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 24.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(52.dp).background(DockColors.Surface.copy(alpha = .13f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(DockIcons.PersonOutline, null, Modifier.size(29.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(identity.accountName ?: "登录卡坞", style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (accountError != null || identity.accountId != null) Text(accountError ?: "账号管理", fontSize = 14.sp, lineHeight = 20.sp,
                            color = DockColors.Surface.copy(alpha = .75f))
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp))
                }
            }
        }
        item {
            Surface(color = DockColors.Surface, shape = RoundedCornerShape(20.dp)) {
                Column {
                    ProfileSettingRow(DockIcons.Layers, "应用页面读取", if (connected) "已连接" else "未连接",
                        "accessibility_settings", openAccessibilitySettings,
                        actionLabel = "打开无障碍设置")
                    HorizontalDivider(Modifier.padding(start = 62.dp), color = DockColors.Outline.copy(alpha = .65f))
                    ModelSettingsScreen()
                    if (PhoneTools.available) {
                        HorizontalDivider(Modifier.padding(start = 62.dp), color = DockColors.Outline.copy(alpha = .65f))
                        ProfileSettingRow(DockIcons.Layers, "视觉模型", null, "vision_settings", { PhoneTools.vision(context) })
                        ProfileSettingRow(DockIcons.Layers, "手机助手", "连接与配对", "phone_settings", { PhoneTools.settings(context) })
                    }
                    if (context.livePreviewAvailable()) {
                        HorizontalDivider(Modifier.padding(start = 62.dp), color = DockColors.Outline.copy(alpha = .65f))
                        ProfileSettingRow(DockIcons.AutoAwesomeMosaic, "应用内预览", null, "live_preview_experiment",
                            { context.startActivity(context.livePreviewIntent()) })
                    }
                }
            }
        }
        item {
            Surface(color = DockColors.Surface, shape = RoundedCornerShape(20.dp)) {
                ProfileSettingRow(Icons.Rounded.Settings, "演示场景", if (showDemo) "收起" else scenario.title(),
                    "demo_settings", { showDemo = !showDemo })
            }
        }
        if (showDemo) item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ScenarioSelector(scenario, actions.changeScenario)
            }
        }
        if (showDemo) item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { confirmReset = true },
                    modifier = Modifier.fillMaxWidth().testTag("reset_demo"),
                ) { Text("重置演示内容") }
            }
        }
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("恢复初始演示内容？") },
            text = { Text("将清除普通空间卡片并停止它们的运行。手机路线和回执会保留。") },
            confirmButton = {
                TextButton(
                    onClick = { confirmReset = false; actions.resetDemo() },
                    modifier = Modifier.testTag("confirm_reset"),
                ) { Text("重置") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("取消") } },
        )
    }
}

@Composable
internal fun ProfileSettingRow(icon: ImageVector, title: String, value: String?, tag: String,
                              onClick: () -> Unit, actionLabel: String? = null, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClickLabel = actionLabel, onClick = onClick)
        .testTag(tag).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(DockColors.Background, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = DockColors.Text)
        }
        Text(title, Modifier.weight(1f), fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium)
        if (value != null) Text(value, modifier = Modifier.widthIn(max = 92.dp), fontSize = 14.sp, lineHeight = 20.sp,
            color = DockColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = DockColors.Muted)
    }
}

@Composable
private fun ScenarioSelector(selected: DemoScenario, onSelect: (DemoScenario) -> Unit) {
    Surface(color = DockColors.Surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, DockColors.Outline)) {
        Column(Modifier.selectableGroup()) {
            DemoScenario.entries.forEachIndexed { index, scenario ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .selectable(selected = scenario == selected, onClick = { onSelect(scenario) }, role = Role.RadioButton)
                        .testTag("scenario_${scenario.name}")
                        .background(if (scenario == selected) DockColors.Raised.copy(alpha = 0.42f) else DockColors.Surface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(scenario.title(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(scenario.description(), style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                    }
                    RadioButton(selected = scenario == selected, onClick = null)
                }
                if (index < DemoScenario.entries.lastIndex) {
                    HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = DockColors.Outline.copy(alpha = 0.45f))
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
