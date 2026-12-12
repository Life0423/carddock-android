package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.life0423.carddock.ui.theme.DockDialog

/** 管理本机账号、连接和模型。版本和演示操作放在关于页。 */
@Composable
internal fun ProfileScreen(scenario: DemoScenario, actions: PrototypeActions, openAccessibilitySettings: () -> Unit = {}, onDetail: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val square = (context.applicationContext as? com.life0423.carddock.CardDockApplication)?.container?.square
    var showSquare by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var permission by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(showSquare, showAbout, advanced) { onDetail(showSquare || showAbout || advanced) }
    if (showSquare && square != null) {
        SquareAccount(square) { showSquare = false }
        return
    }
    if (showAbout || advanced) {
        ProfileAbout(scenario, actions, advanced, onBack = { showAbout = false; advanced = false })
        return
    }

    val connected = CardDockAccessibilityService.instance != null
    if (permission) ReadingPermission(connected, { permission = false }, openAccessibilitySettings)
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding().testTag("profile_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                "我的",
                Modifier.padding(start = 2.dp, top = 4.dp, bottom = 6.dp),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = DockColors.Text,
            )
        }
        if (square != null) item {
            val identity by square.state.collectAsState()
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().clickable { showSquare = true }.testTag("square_account").padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(identity.accountName ?: "本机空间", style = MaterialTheme.typography.headlineMedium, color = DockColors.Text)
                        Text(when {
                            identity.endpoint.isBlank() -> "连接服务器 →"
                            identity.accountName == null -> "登录账号 →"
                            else -> "管理账号 →"
                        }, color = DockColors.Accent, style = MaterialTheme.typography.titleMedium)
                    }
                    androidx.compose.foundation.Image(
                        androidx.compose.ui.res.painterResource(com.life0423.carddock.R.drawable.ic_launcher_foreground),
                        null, Modifier.size(88.dp).clip(CircleShape).background(DockColors.AccentSoft))
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("连接", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleSmall, color = DockColors.Muted)
                DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                    Column {
                        ProfileSettingRow(
                            DockIcons.AccessibilityEye, "应用页面读取", if (connected) "已连接" else "未连接",
                            "accessibility_settings", { permission = true }, actionLabel = "查看页面读取设置",
                        )
                        if (PhoneTools.available) {
                            HorizontalDivider(Modifier.padding(start = 62.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            ProfileSettingRow(DockIcons.Smartphone, "手机操作", PhoneTools.readyLabel(), "phone_helper", { PhoneTools.settings(context) })
                        }
                        if (context.hasLivePreviewExperiment()) {
                            HorizontalDivider(Modifier.padding(start = 62.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            ProfileSettingRow(
                                DockIcons.AppWindow, "应用内预览",
                                if (nativePreviewUnavailableReason() == null) "已连接" else "未连接",
                                "live_preview_experiment", { context.startActivity(context.livePreviewIntent()) },
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("设置", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleSmall, color = DockColors.Muted)
                DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                    Column {
                        ProfileSettingRow(Icons.Rounded.Settings, "进阶设置", null, "profile_advanced", { advanced = true })
                        HorizontalDivider(Modifier.padding(start = 62.dp), thickness = 0.5.dp, color = DockColors.Outline)
                        ProfileSettingRow(Icons.Rounded.Info, "关于卡坞", null, "profile_about", { showAbout = true })
                    }
                }
            }
        }
    }
}

/** 在进入系统无障碍列表前显示服务注册名称，避免误选页面导航。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ReadingPermission(connected: Boolean, close: () -> Unit, open: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = close, containerColor = DockColors.Surface) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(androidx.compose.ui.res.stringResource(com.life0423.carddock.R.string.accessibility_label),
                style = MaterialTheme.typography.headlineSmall)
            Text(if (connected) "试运行或刷新时，按模板读取当前页面。可在系统无障碍设置中关闭。"
                else "请在系统「无障碍」中开启此服务。仅在试运行或刷新时读取所选内容。")
            androidx.compose.material3.Button({ close(); open() }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)) {
                Text("前往无障碍设置")
            }
        }
    }
}

/** 进阶配置与关于页共用二级页导航。 */
@Composable
private fun ProfileAbout(scenario: DemoScenario, actions: PrototypeActions, advanced: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    // 对外仅呈现正式主版本号，剥离 -prototype / -routes 等内部构建变体后缀。
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName?.substringBefore('-')
    }
    var showDemo by rememberSaveable { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding().testTag("profile_about_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回我的", tint = DockColors.Text) }
                Text(if (advanced) "进阶设置" else "关于卡坞", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
            }
        }
        if (!advanced) item {
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.foundation.Image(
                        androidx.compose.ui.res.painterResource(com.life0423.carddock.R.drawable.ic_launcher_foreground),
                        null, Modifier.size(96.dp).clip(CircleShape).background(DockColors.AccentSoft))
                    Text("CardDock", style = MaterialTheme.typography.headlineSmall, color = DockColors.Text)
                    version?.let { Text("版本 $it", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted) }
                }
            }
        }
        if (!advanced) return@LazyColumn
        item { DockCardFrame(shape = RoundedCornerShape(16.dp)) { ModelSettingsScreen() } }
        item { Text("测试", color = DockColors.Muted, style = MaterialTheme.typography.titleSmall) }
        item {
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                ProfileSettingRow(
                    DockIcons.Layers, "演示场景",
                    scenario.takeUnless { showDemo }?.title(),
                    "demo_settings", { showDemo = !showDemo }, expanded = showDemo,
                )
            }
        }
        if (showDemo) item { ScenarioSelector(scenario, actions.changeScenario) }
        item {
            OutlinedButton(
                onClick = { confirmReset = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("reset_demo"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, DockColors.Error.copy(alpha = 0.45f)),
            ) { Text("重置本机卡片", color = DockColors.Error, fontWeight = FontWeight.Medium) }
        }
    }
    if (confirmReset) {
        DockDialog(
            onDismissRequest = { confirmReset = false },
            title = "重置本机卡片？",
            message = "你添加的本机卡片和对比组将被移除，只保留初始演示卡片。正在运行的卡片任务也会停止。",
            confirmText = "重置",
            confirmDestructive = true,
            confirmTag = "confirm_reset",
            onConfirm = { confirmReset = false; actions.resetDemo() },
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
    expanded: Boolean? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = actionLabel, onClick = onClick)
            .semantics { if (expanded != null) stateDescription = if (expanded) "已展开" else "已收起" }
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
            val isConnected = value == "已连接" || value == "已就绪"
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
        Icon(
            if (expanded == null) Icons.AutoMirrored.Rounded.KeyboardArrowRight else Icons.Rounded.KeyboardArrowDown,
            null, Modifier.size(17.dp).rotate(if (expanded == true) 180f else 0f), tint = DockColors.Muted,
        )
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
                    Text(scenario.title(), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = DockColors.Text)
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
