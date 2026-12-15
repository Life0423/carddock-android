package com.life0423.carddock.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockMotion
import com.life0423.carddock.ui.theme.DockSheetHeader
import com.life0423.carddock.ui.theme.dockPressable

/** 首页加号仅保留一个建组入口。助手对比从卡组页或组内开始。 */
internal enum class CreateAction(val title: String, val hint: String, val art: PaperArt, val tag: String) {
    App("添加应用", "选一个本机应用", PaperArt.Apps, "create_app"),
    AppGroup("新建卡组", "多张卡滑动切换", PaperArt.Deck, "create_app_group"),
    Web("添加网页", "保存网址或网页选区", PaperArt.Globe, "create_web"),
    Widget("添加小组件", "把桌面组件放进卡坞", PaperArt.Widgets, "create_widget"),
    Task("创建任务卡", "告诉助手要查什么", PaperArt.Checklist, "create_card"),
}

/** 常用入口直接展示卡面。大字号时改用横向条目，避免把标题挤到多行。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddToDockSheet(canPickWidget: Boolean, onDismiss: () -> Unit, onSelect: (CreateAction) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        containerColor = DockColors.Background,
        contentColor = DockColors.Text,
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 13.dp).size(34.dp, 4.dp)
                .background(DockColors.OutlineStrong, RoundedCornerShape(4.dp)))
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val pair = maxWidth >= with(LocalDensity.current) { 12.sp.toDp() * 14 } + 70.dp &&
                LocalDensity.current.fontScale <= 1.3f
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                Box(Modifier.padding(horizontal = 3.dp)) {
                    DockSheetHeader("添加到卡坞", onClose = onDismiss)
                }
                if (pair) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (action in listOf(CreateAction.App, CreateAction.AppGroup)) {
                            PaperActionTile(action.title, action.art,
                                modifier = Modifier.weight(1f).fillMaxHeight().testTag(action.tag),
                                hint = action.hint, onClick = { onSelect(action) })
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                DockCardFrame(shape = RoundedCornerShape(20.dp)) {
                    Column {
                        val rows = if (pair) listOf(CreateAction.Web, CreateAction.Widget, CreateAction.Task) else CreateAction.entries
                        rows.forEachIndexed { index, action ->
                            if (index > 0) HorizontalDivider(Modifier.padding(start = 74.dp, end = 16.dp),
                                thickness = 0.5.dp, color = DockColors.Outline)
                            val enabled = action != CreateAction.Widget || canPickWidget
                            val press = remember { MutableInteractionSource() }
                            Row(
                                Modifier.fillMaxWidth().testTag(action.tag)
                                    .dockPressable(press)
                                    .clickable(press, indication = null, enabled = enabled, role = Role.Button) { onSelect(action) }
                                    .heightIn(min = 70.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PaperPicture(action.art, Modifier.size(48.dp).alpha(if (enabled) 1f else .5f))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(action.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                        color = if (enabled) DockColors.Text else DockColors.Muted)
                                    Text(if (enabled) action.hint else "当前设备不支持小组件",
                                        style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                }
                                if (enabled) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
                                    Modifier.size(19.dp), tint = DockColors.Muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 加号和助手的快捷卡共用首页纸面。按下时外框略收，纸艺图轻轻抬起，不改变相邻卡的位置。 */
@Composable
internal fun PaperActionTile(title: String, art: PaperArt, modifier: Modifier = Modifier, hint: String? = null,
    onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val down by press.collectIsPressedAsState()
    val lift = animateFloatAsState(if (down) 1f else 0f, DockMotion.PressSpring, label = "纸艺抬起")
    DockCardFrame(
        modifier = modifier.dockPressable(press, pressedScale = .966f)
            .clickable(press, indication = null, role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.fillMaxWidth().paperWash(art.ink).padding(horizontal = 15.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                PaperPicture(art, Modifier.size(if (hint == null) 48.dp else 67.dp).graphicsLayer {
                    val value = lift.value
                    translationY = -size.height * .06f * value
                    rotationZ = -4f * value
                    scaleX = 1f + .1f * value
                    scaleY = scaleX
                })
                Spacer(Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.padding(top = 3.dp).size(18.dp),
                    tint = DockColors.Muted)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        }
    }
}
