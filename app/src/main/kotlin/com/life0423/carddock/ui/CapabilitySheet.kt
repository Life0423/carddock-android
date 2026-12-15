package com.life0423.carddock.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.life0423.carddock.R
import com.life0423.carddock.platform.AccessibilityServiceState
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockSheetHeader

/** 页面服务在系统中分别开启。高级手机助手另有配对流程，打开说明不会启动它。 */
internal enum class Capability { Pages, Phone }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CapabilitySheet(
    capability: Capability,
    reading: AccessibilityServiceState,
    navigation: AccessibilityServiceState,
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
) {
    val pages = capability == Capability.Pages
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Background,
        contentColor = DockColors.Text,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, bottom = 12.dp)) {
            DockSheetHeader(if (pages) "页面服务" else "手机助手", onClose = onDismiss)
            Text(
                if (pages) "添加应用、记价和使用组件都可以跳过这一步。"
                else "仅在需要助手替你操作应用时设置。日常用卡、组件和系统分屏都可以跳过。",
                style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted,
            )
            Spacer(Modifier.height(16.dp))
            DockCardFrame {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (pages) {
                        CapabilityDetail("卡坞 · 页面导航", navigation,
                            "重放你选过的入口并核对目标页。分屏操控时，可读取另一侧的控件供你点选。")
                        HorizontalDivider(thickness = .5.dp, color = DockColors.Outline)
                        CapabilityDetail(stringResource(R.string.accessibility_label), reading,
                            "运行任务卡时，读取菜鸟的待取信息、美团的订单或菜单、番茄小说的书架。")
                    } else {
                        CapabilityDetail("高级设置", null,
                            "接下来会进入 Mika 手机助手。自动操作需调试连接。")
                        HorizontalDivider(thickness = .5.dp, color = DockColors.Outline)
                        CapabilityDetail("使用前请留意", null,
                            "试查时，应用页面可能会发给你配置的模型。涉及私人信息时，建议亲自操作。")
                    }
                }
            }
            if (pages) Text("在系统设置中按需选择对应名称，随时可以关闭。",
                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onDismiss, Modifier.weight(.38f).heightIn(min = 48.dp)) {
                    Text("暂不设置", color = DockColors.Muted)
                }
                Button(onContinue, Modifier.weight(.62f).heightIn(min = 48.dp)
                    .testTag(if (pages) "accessibility_settings" else "phone_helper_continue"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(14.dp)) {
                    Text(if (pages) "打开无障碍设置" else "继续设置", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** 只有两个页面服务显示实时连接状态，不用是否完成设置来推断连接。 */
@Composable
private fun CapabilityDetail(title: String, state: AccessibilityServiceState?, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                color = DockColors.Text, fontWeight = FontWeight.SemiBold)
            if (state != null) Text(
                when (state) {
                    AccessibilityServiceState.CONNECTED -> "已连接"
                    AccessibilityServiceState.ENABLED_NOT_BOUND -> "已开启，未连接"
                    AccessibilityServiceState.UNAVAILABLE -> "状态未知"
                    AccessibilityServiceState.DISABLED -> "未开启"
                },
                style = MaterialTheme.typography.labelMedium,
                color = when (state) {
                    AccessibilityServiceState.CONNECTED -> DockColors.Success
                    AccessibilityServiceState.ENABLED_NOT_BOUND -> DockColors.Amber
                    else -> DockColors.Muted
                },
            )
        }
        Text(if (state == AccessibilityServiceState.ENABLED_NOT_BOUND)
            "请稍等片刻。若仍未连接，请在系统无障碍设置中关闭后重新开启这项服务。" else description,
            style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
    }
}
