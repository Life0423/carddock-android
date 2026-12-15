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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.life0423.carddock.platform.AccessibilityServiceState
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.platform.accessibilityServiceState
import com.life0423.carddock.platform.routes.PageRouteService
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

/**
 * 演示场景从下一次读取开始生效，不追溯已经在延时里的那次。
 * 重置会先停掉当时表里的运行。界面上的种子只在提交被确认后才发布。
 * 提交前失败时磁盘仍是旧内容。提交后若读回失败，replace 返回 false：磁盘上可能已是种子，内存仍是旧卡，并暂停后续写入。
 */
@Composable
internal fun ProfileScreen(
    scenario: DemoScenario,
    actions: PrototypeActions,
    openAccessibilitySettings: () -> Unit = {},
    replayGuide: (() -> Unit)? = null,
    openShared: (() -> Unit)? = null,
    collection: (@Composable () -> Unit)? = null,
    afterReset: (Set<String>) -> Unit = {},
    onUseLocal: () -> Unit = {},
) {
    val square = (LocalContext.current.applicationContext as? com.life0423.carddock.CardDockApplication)?.container?.square
    var showSquare by rememberSaveable { mutableStateOf(false) }
    if (showSquare && square != null) {
        SquareAccount(square, onUseLocal) { showSquare = false }
        return
    }
    val context = LocalContext.current
    var restoreFailed by remember(square) { mutableStateOf(false) }
    LaunchedEffect(square) {
        try { square?.restore() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { restoreFailed = true }
    }
    // 从系统无障碍设置返回前台时重新读取 Settings.Secure，避免“异常未运行”状态滞后。
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumeTick++
        onPauseOrDispose {}
    }
    val reading = CardDockAccessibilityService.instance != null
    val navigation = PageRouteService.instance != null
    val readingState = remember(reading, resumeTick) { accessibilityServiceState(context, CardDockAccessibilityService::class.java, reading) }
    val navigationState = remember(navigation, resumeTick) { accessibilityServiceState(context, PageRouteService::class.java, navigation) }
    val readingStale = readingState == AccessibilityServiceState.ENABLED_NOT_BOUND
    val navigationStale = navigationState == AccessibilityServiceState.ENABLED_NOT_BOUND
    var capability by rememberSaveable { mutableStateOf<Capability?>(null) }
    var showDemo by rememberSaveable { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().spaceBackdrop().statusBarsPadding().testTag("profile_list"),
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
                    Modifier.fillMaxWidth().paperWash(PaperArt.Books.ink).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val letter = identity.accountName?.takeIf { it.isNotEmpty() }
                    if (letter == null) PaperPicture(if (identity.endpoint.isBlank()) PaperArt.Books else PaperArt.Letter, Modifier.size(52.dp))
                    else Box(Modifier.size(52.dp).background(DockColors.AccentSoft, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center) {
                        Text(letter.substring(0, letter.offsetByCodePoints(0, 1)).uppercase(),
                            color = DockColors.Accent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            identity.accountName ?: if (identity.endpoint.isBlank()) "本机空间" else "登录 / 注册",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = DockColors.Text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(when {
                            restoreFailed -> "无法恢复登录，点按重试"
                            identity.accountId != null -> "已登录 · 管理账号"
                            identity.endpoint.isBlank() -> "卡片保存在这台设备上"
                            else -> "游客空间 · 仅存本机"
                        }, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                }
            }
        }
        if (collection != null) item { collection() }
        if (square != null && openShared != null) item {
            DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                ProfileSettingRow(PaperArt.Globe, "共享空间", tag = "shared_spaces", onClick = openShared,
                    subtitle = "与他人共享选定的卡片")
            }
        }
        if (replayGuide != null) item {
            DockCardFrame(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = replayGuide)
                .testTag("replay_guide"), shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PaperPicture(PaperArt.Meal, Modifier.size(52.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("试试卡组手势", style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                        Text("用示例练习切换和比价", style = MaterialTheme.typography.bodySmall,
                            color = DockColors.Muted)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "可选能力",
                    modifier = Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = DockColors.Muted,
                )
                DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                    Column {
                        ProfileSettingRow(
                            PaperArt.Notes,
                            "页面服务",
                            when {
                                readingStale || navigationStale -> "需重新开关"
                                reading && navigation -> "已连接"
                                reading -> "已连接读取"
                                navigation -> "已连接导航"
                                else -> null
                            },
                            "page_access",
                            { capability = Capability.Pages },
                            actionLabel = "查看页面服务与权限",
                            subtitle = "任务卡读取与页面直达",
                        )
                        HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = DockColors.Outline)
                        ModelSettingsScreen()
                        if (PhoneTools.available) {
                            HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            ProfileSettingRow(
                                PaperArt.Apps,
                                "手机助手",
                                null,
                                "phone_helper",
                                { capability = Capability.Phone },
                                subtitle = "自动试查 · 需调试连接",
                            )
                        }
                        if (context.hasLivePreviewExperiment()) {
                            HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            ProfileSettingRow(
                                PaperArt.Widgets,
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
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_carddock_mark),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    alpha = 0.55f,
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.labelMedium,
                    color = DockColors.Muted.copy(alpha = 0.65f),
                )
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { showDemo = !showDemo }
                    .semantics { stateDescription = if (showDemo) "已展开" else "已收起" }
                    .testTag("demo_settings")
                    .heightIn(min = 42.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("演示与重置", style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                if (!showDemo && scenario != DemoScenario.NORMAL) {
                    Text("·", style = MaterialTheme.typography.labelMedium, color = DockColors.Muted.copy(alpha = 0.6f))
                    Text(scenario.title(), style = MaterialTheme.typography.labelMedium, color = DockColors.Amber)
                }
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    null,
                    Modifier.size(15.dp).rotate(if (showDemo) 180f else 0f),
                    tint = DockColors.Muted.copy(alpha = 0.65f),
                )
            }
        }
        if (showDemo) item {
            Text("以下场景仅用于演示模板。", Modifier.padding(start = 4.dp, bottom = 8.dp),
                color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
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
    }
    capability?.let { item ->
        CapabilitySheet(item, reading, navigation, readingStale = readingStale, navigationStale = navigationStale, onDismiss = { capability = null }) {
            if (item == Capability.Pages) {
                openAccessibilitySettings()
            } else {
                capability = null
                PhoneTools.settings(context)
            }
        }
    }
    if (confirmReset) {
        DockDialog(
            onDismissRequest = { confirmReset = false },
            title = "重置本机卡片？",
            message = "将停止当前空间的任务，移除本机添加的卡片、相关对话、建卡会话和卡面进度，清空卡组和手动记录的价格，恢复演示卡。\n\n保留个人路线和流程，流程中缺少的卡需重新选择。其他空间不受影响。此操作无法撤销。",
            confirmText = "重置",
            confirmDestructive = true,
            confirmTag = "confirm_reset",
            onConfirm = { confirmReset = false; actions.resetDemo(afterReset) },
        )
    }
}

@Composable
internal fun ProfileSettingRow(
    art: PaperArt,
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
        PaperPicture(art, Modifier.size(40.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = DockColors.Text)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
