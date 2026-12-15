package com.life0423.carddock.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.R
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockMotion

/** 横屏全键盘往往只留下约 100dp。编辑期间优先留给输入、发送和数据使用提示。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun compactChatInput(): Boolean =
    LocalConfiguration.current.screenHeightDp < 480 && WindowInsets.isImeVisible

/**
 * 主对话、建卡和对比共用的输入栏。草稿与发送时机由页面管理，等待期间仍可编辑下一条。
 * [leading] 放会话快捷操作，[disclosure] 说明当前流程会发给模型的内容。
 */
@Composable
internal fun AssistantComposer(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    busy: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
    sendLabel: String = "发送给模型",
    disclosure: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val compact = compactChatInput()
    val canSend = !busy && value.isNotBlank()
    val rim by animateColorAsState(
        if (focused) DockColors.Accent.copy(alpha = .58f) else DockColors.Outline,
        DockMotion.ColorTween, label = "输入焦点",
    )
    // 页面已避让键盘，底栏隐藏时只补尚未被父布局消耗的系统导航栏间距。
    Column(modifier.fillMaxWidth().navigationBarsPadding()
        .padding(horizontal = 16.dp, vertical = if (compact) 3.dp else 10.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = DockColors.Surface,
            border = BorderStroke(1.dp, rim),
            shadowElevation = if (DockColors.isDark) 0.dp else 2.dp,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = if (leading == null) 16.dp else 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                leading?.invoke()
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.weight(1f).then(fieldModifier)
                        .onFocusChanged { focused = it.isFocused }
                        .semantics { contentDescription = hint },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = DockColors.Text),
                    cursorBrush = SolidColor(DockColors.Accent),
                    maxLines = if (compact) 1 else 4,
                    decorationBox = { inner ->
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 116.dp).padding(horizontal = 4.dp, vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (value.isEmpty()) Text(
                                hint, style = MaterialTheme.typography.bodyLarge, color = DockColors.Muted,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            inner()
                        }
                    },
                )
                FilledIconButton(
                    onClick = onSend,
                    enabled = canSend,
                    modifier = Modifier.semantics {
                        contentDescription = sendLabel
                        if (busy) stateDescription = "处理中"
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = DockColors.Accent, contentColor = DockColors.OnAccent,
                        disabledContainerColor = DockColors.AccentSoft, disabledContentColor = DockColors.Accent.copy(alpha = .66f),
                    ),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = DockColors.Accent, strokeWidth = 2.dp)
                    else Icon(painterResource(R.drawable.ic_send_up), null, Modifier.size(23.dp))
                }
            }
        }
        if (disclosure != null) Text(
            disclosure, Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
            style = MaterialTheme.typography.bodySmall, color = DockColors.Muted,
        )
    }
}
