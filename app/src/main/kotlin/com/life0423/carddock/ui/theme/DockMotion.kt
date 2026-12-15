package com.life0423.carddock.ui.theme

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.input.pointer.pointerInput
import com.life0423.carddock.ui.FullScreenDialog
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 卡坞物理动效规范：克制、利落、无拖沓回弹。
 */
object DockMotion {
    val PressSpring = spring<Float>(dampingRatio = 0.80f, stiffness = 560f)
    val ExpandSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 400f)
    val DismissSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 440f)
    val SwitchSpring = spring<Dp>(dampingRatio = 0.82f, stiffness = 540f)
    val ColorTween = tween<Color>(durationMillis = 160, easing = FastOutSlowInEasing)
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** 安全附加 `sharedBounds` 共享元素修饰符，脱离转场上下文时静默降级。 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.dockSharedContainer(key: String?, deck: Boolean = false): Modifier {
    val shared = LocalSharedTransitionScope.current
    val animated = LocalAnimatedVisibilityScope.current
    if (key == null || shared == null || animated == null) return this
    return with(shared) {
        val state = rememberSharedContentState(key = key)
        if (deck) {
            // 翻页器和图标栏保持最终布局，转场只缩放图层。短暂交叠，避免两张纸同时消失。
            this@dockSharedContainer.sharedBounds(
                sharedContentState = state,
                animatedVisibilityScope = animated,
                resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
                boundsTransform = { _, _ -> tween(272, easing = FastOutSlowInEasing) },
                enter = fadeIn(tween(148, delayMillis = 24)),
                exit = fadeOut(tween(156)),
            )
        } else {
            this@dockSharedContainer.sharedBounds(
                sharedContentState = state,
                animatedVisibilityScope = animated,
                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            )
        }
    }
}

/** 实体按压微缩反馈。 */
fun Modifier.dockPressable(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.98f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = DockMotion.PressSpring,
        label = "dock_press_scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 精密实体卡片外壳（18dp 利落圆角 + 细腻 0.6dp 柔边 + 极轻环境影，杜绝厚重脏阴影与巨圆角泡泡感）。
 */
@Composable
fun DockCardFrame(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    containerColor: Color = DockColors.Surface,
    elevation: Dp = if (DockColors.isDark) 0.dp else 2.dp,
    content: @Composable () -> Unit,
) {
    val hw = LocalView.current.isHardwareAccelerated
    val shadowMod = if (hw && !DockColors.isDark && elevation > 0.dp) {
        Modifier.shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color(0x0E14161A),
            spotColor = Color(0x0B14161A),
        )
    } else Modifier
    Surface(
        modifier = modifier.then(shadowMod),
        shape = shape,
        color = containerColor,
        contentColor = DockColors.Text,
        border = BorderStroke(0.6.dp, DockColors.Outline),
        content = content,
    )
}

/** 6dp 极简实时流呼吸点。 */
@Composable
fun LiveBreathDot(
    color: Color = DockColors.Success,
    modifier: Modifier = Modifier,
    size: Dp = 6.dp,
) {
    val transition = rememberInfiniteTransition(label = "live_breath")
    val alpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "live_dot_alpha",
    )
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha)),
    )
}

/**
 * 现代精致拨动开关（44×26dp），替代笨重发灰的默认 Material 3 Switch。
 * 默认不消费点击，交由父级 `toggleable` 统一提供整行触控热区与无障碍状态。
 */
@Composable
fun DockSwitch(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) DockColors.Mint else DockColors.Raised,
        animationSpec = DockMotion.ColorTween,
        label = "dock_switch_track",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = DockMotion.SwitchSpring,
        label = "dock_switch_thumb",
    )
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(CircleShape)
            .background(trackColor),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .shadow(1.5.dp, CircleShape, ambientColor = Color(0x28000000), spotColor = Color(0x24000000))
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/** 精致动画圆形选择框（22dp），替代笨重方正的默认 Material Checkbox。 */
@Composable
fun DockCheckCircle(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (checked) DockColors.Text else Color.Transparent,
        animationSpec = DockMotion.ColorTween,
        label = "dock_check_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) DockColors.Text else DockColors.OutlineStrong,
        animationSpec = DockMotion.ColorTween,
        label = "dock_check_border",
    )
    val checkScale by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = DockMotion.PressSpring,
        label = "dock_check_scale",
    )
    Surface(
        modifier = modifier.size(22.dp),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.5.dp, borderColor),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (checkScale > 0.02f) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = DockColors.Background,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer {
                            scaleX = checkScale
                            scaleY = checkScale
                            alpha = checkScale.coerceIn(0f, 1f)
                        },
                )
            }
        }
    }
}

/** 统一的可选分段/筛选胶囊（带色值平滑过渡与微缩触感反馈）。 */
@Composable
fun DockSelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) DockColors.Text else DockColors.Surface,
        animationSpec = DockMotion.ColorTween,
        label = "dock_pill_bg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) DockColors.OnAccent else DockColors.Muted,
        animationSpec = DockMotion.ColorTween,
        label = "dock_pill_fg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) Color.Transparent else DockColors.Outline,
        animationSpec = DockMotion.ColorTween,
        label = "dock_pill_border",
    )
    val interaction = remember { MutableInteractionSource() }
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.dockPressable(interaction, pressedScale = 0.96f),
        shape = RoundedCornerShape(10.dp),
        color = bg,
        contentColor = fg,
        border = BorderStroke(0.6.dp, border),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            maxLines = 1,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

/**
 * 统一的底部弹窗顶栏：干净利落的字阶 + 可选返回按钮 + 精致圆形轻底关闭按钮。
 */
@Composable
fun DockSheetHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backLabel: String = "返回",
    onClose: () -> Unit,
    closeLabel: String = "关闭",
    closeTag: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (onBack != null) {
            Surface(
                onClick = onBack,
                enabled = enabled,
                shape = CircleShape,
                color = DockColors.SurfaceSubtle,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = backLabel,
                        tint = DockColors.Text,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = DockColors.Text,
                maxLines = 1,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DockColors.Muted,
                    maxLines = 1,
                )
            }
        }
        Surface(
            onClick = onClose,
            enabled = enabled,
            shape = CircleShape,
            color = DockColors.SurfaceSubtle,
            modifier = Modifier
                .size(34.dp)
                .then(if (closeTag != null) Modifier.testTag(closeTag) else Modifier),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = closeLabel,
                    tint = DockColors.Muted,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

/**
 * 编辑式无边框分段导航（卡片 / 流程 / 对比 / 云空间），支持右侧挂载紧凑操作（如分类管理图标），
 * 消除下方孤立的一整行空条。
 */
@Composable
fun DockEditorialSubNav(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 2.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, title ->
                val active = index == selectedIndex
                val color by animateColorAsState(
                    targetValue = if (active) DockColors.Text else DockColors.Text.copy(alpha = 0.32f),
                    animationSpec = DockMotion.ColorTween,
                    label = "editorial_nav_color",
                )
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Tab) { onSelect(index) }
                        .semantics { selected = active }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = title,
                        color = color,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(if (active) 16.dp else 0.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(if (active) DockColors.Text else Color.Transparent),
                    )
                }
            }
        }
        trailing?.invoke()
    }
}

/** 底栏与系统手势区域相接，选中图标轻轻上浮。 */

@Composable
fun DockFloatingBottomBar(
    items: List<DockNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = DockColors.FloatingDock,
        contentColor = DockColors.Text,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            HorizontalDivider(thickness = 0.5.dp, color = DockColors.OutlineStrong)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 62.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val haptics = LocalHapticFeedback.current
                items.forEachIndexed { index, item ->
                    val active = index == selectedIndex
                    val tint by animateColorAsState(
                        targetValue = if (active) DockColors.Accent else DockColors.Muted,
                        animationSpec = DockMotion.ColorTween,
                        label = "dock_tab_tint",
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (active) 1.12f else 1f,
                        animationSpec = DockMotion.PressSpring,
                        label = "dock_tab_icon_scale",
                    )

                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .dockPressable(interaction, pressedScale = 0.94f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    if (!active) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(index)
                                },
                            )
                            .semantics { selected = active }
                            .testTag("tab_${item.tag}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier.height(26.dp),
                            contentAlignment = Alignment.Center,
                        ) {

                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        translationY = (1f - iconScale) * 12.dp.toPx()
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.label,
                            color = tint,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Immutable
data class DockNavItem(
    val label: String,
    val tag: String,
    val icon: ImageVector,
)

/** 系统对话框在打孔屏横屏下会偏移并遮挡底部按钮。沿用全屏窗口，只在安全区内放内容。 */
@Composable
private fun CenteredDialog(onDismiss: () -> Unit, content: @Composable (compact: Boolean) -> Unit) {
    FullScreenDialog(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.34f))
                .pointerInput(onDismiss) { detectTapGestures { onDismiss() } })
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                // 横屏键盘开启后可用高度可能只剩一行输入框和一行操作。
                content(maxHeight < 200.dp)
            }
        }
    }
}

/**
 * 短屏和大字号时只滚动正文，确认与取消保持可达。
 * 内容槽由外层统一滚动；需要懒加载的列表要单独约束最大高度。
 */
@Composable
fun DockDialog(
    onDismissRequest: () -> Unit,
    title: String? = null,
    message: String? = null,
    confirmText: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    confirmDestructive: Boolean = false,
    confirmTag: String? = null,
    dismissText: String? = "取消",
    onDismiss: (() -> Unit)? = onDismissRequest,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    CenteredDialog(onDismissRequest) { compact ->
        Surface(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = if (compact) 2.dp else 16.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = DockColors.Surface,
            contentColor = DockColors.Text,
            border = BorderStroke(0.6.dp, DockColors.OutlineStrong),
            shadowElevation = if (DockColors.isDark) 0.dp else 10.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = if (compact) 4.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 12.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DockColors.Text,
                        )
                    }
                    if (!message.isNullOrBlank()) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DockColors.Muted,
                        )
                    }
                    content?.invoke(this)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (dismissText != null && onDismiss != null) {
                        val cancelInteraction = remember { MutableInteractionSource() }
                        Surface(
                            onClick = onDismiss,
                            interactionSource = cancelInteraction,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .dockPressable(cancelInteraction, pressedScale = 0.97f),
                            shape = RoundedCornerShape(12.dp),
                            color = DockColors.SurfaceSubtle,
                            contentColor = DockColors.Text,
                            border = BorderStroke(0.6.dp, DockColors.Outline),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(dismissText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    val confirmInteraction = remember { MutableInteractionSource() }
                    val confirmBg = when {
                        !confirmEnabled -> DockColors.Raised
                        confirmDestructive -> DockColors.Error
                        else -> DockColors.Text
                    }
                    val confirmFg = when {
                        !confirmEnabled -> DockColors.Muted
                        confirmDestructive -> Color.White
                        else -> DockColors.OnAccent
                    }
                    Button(
                        onClick = onConfirm,
                        enabled = confirmEnabled,
                        interactionSource = confirmInteraction,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .dockPressable(confirmInteraction, pressedScale = 0.97f)
                            .then(if (confirmTag != null) Modifier.testTag(confirmTag) else Modifier),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = confirmBg,
                            contentColor = confirmFg,
                            disabledContainerColor = DockColors.Raised,
                            disabledContentColor = DockColors.Muted,
                        ),
                    ) {
                        Text(confirmText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/**
 * 精致现代分段切换器（柔和轨道 + 浮起选中胶囊 + 顺滑过渡），取代笨重的默认 Material SegmentedButton。
 */
@Composable
fun DockSegmentedToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = DockColors.SurfaceSubtle,
        border = BorderStroke(0.6.dp, DockColors.Outline),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            options.forEachIndexed { index, label ->
                val active = index == selectedIndex
                val bg by animateColorAsState(
                    targetValue = if (active) DockColors.Surface else Color.Transparent,
                    animationSpec = DockMotion.ColorTween,
                    label = "seg_bg",
                )
                val fg by animateColorAsState(
                    targetValue = if (active) DockColors.Text else DockColors.Muted,
                    animationSpec = DockMotion.ColorTween,
                    label = "seg_fg",
                )
                val border by animateColorAsState(
                    targetValue = if (active) DockColors.Outline else Color.Transparent,
                    animationSpec = DockMotion.ColorTween,
                    label = "seg_border",
                )
                val interaction = remember { MutableInteractionSource() }
                Surface(
                    selected = active,
                    onClick = {
                        if (!active) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(index)
                    },
                    enabled = enabled,
                    interactionSource = interaction,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .dockPressable(interaction, pressedScale = 0.98f),
                    shape = RoundedCornerShape(9.dp),
                    color = bg,
                    contentColor = fg,
                    border = BorderStroke(0.5.dp, border),
                    shadowElevation = if (active && !DockColors.isDark) 1.dp else 0.dp,
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** 统一空态卡片：居中柔和图标瓦片 + 标题 + 可选主操作按钮，供个人路线/云空间/流程/对比等共用。 */
@Composable
fun DockEmptyCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    accentColor: Color = DockColors.Accent,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    DockCardFrame(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = accentColor.copy(alpha = if (DockColors.isDark) 0.18f else 0.10f),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = DockColors.Text,
                fontWeight = FontWeight.SemiBold,
            )
            if (actionLabel != null && onAction != null) {
                val interaction = remember { MutableInteractionSource() }
                Surface(
                    onClick = onAction,
                    interactionSource = interaction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .dockPressable(interaction, pressedScale = 0.98f),
                    shape = RoundedCornerShape(12.dp),
                    color = DockColors.Text,
                    contentColor = DockColors.Surface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(actionLabel, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
