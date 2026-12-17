package com.life0423.carddock.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.dockPressable

/** 流程、对比和共享空间的首次入口。第一步直接使用对应的创建或设置界面。 */
@Composable
internal fun SpaceIntroduction(
    title: String,
    description: String,
    art: PaperArt,
    actionLabel: String,
    action: () -> Unit,
    actionEnabled: Boolean = true,
    secondary: (@Composable () -> Unit)? = null,
) {
    DockCardFrame(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                    Text(description, style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                }
                PaperPicture(art, Modifier.size(if (LocalDensity.current.fontScale > 1.25f) 68.dp else 92.dp))
            }
            Button(action, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = actionEnabled,
                shape = RoundedCornerShape(14.dp)) { Text(actionLabel, fontWeight = FontWeight.SemiBold) }
            secondary?.invoke()
        }
    }
}

/** 空间为空也能收起示例。只隐藏引导，保留建卡入口和「我的」里的练习。 */
@Composable
internal fun FirstGroupGuide(
    firstCardAdded: Boolean,
    onExample: (Int) -> Unit,
    onAdd: () -> Unit,
    onGroup: () -> Unit,
) {
    val preferences = rememberSpacePreferences("space-intro")
    var hidden by remember(preferences) { mutableStateOf(preferences.getBoolean("group-dismissed", false)) }
    if (hidden) {
        if (!firstCardAdded) FirstSpaceActions(false, onAdd, onGroup)
        return
    }
    if (firstCardAdded) {
        // 动作紧跟用户刚添加的卡片，避免「用这张建组」被误解为套用下方示例。
        FirstSpaceActions(true, onAdd, onGroup)
        Spacer(Modifier.height(12.dp))
    }
    Row(Modifier.fillMaxWidth().padding(start = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("试试卡组", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
            color = DockColors.Text, fontWeight = FontWeight.SemiBold)
        IconButton(
            onClick = {
                hidden = true
                preferences.edit().putBoolean("group-dismissed", true).apply()
            },
            modifier = Modifier.testTag("dismiss_group_hint"),
        ) { Icon(Icons.Rounded.Close, "收起卡组引导", Modifier.size(18.dp), tint = DockColors.Muted) }
    }
    PaperDeckCover("今天吃什么", lunchExample, "lunch_example", "example_deck",
        example = true, open = onExample)
    Spacer(Modifier.height(10.dp))
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Text("按住图标左右滑动，或轻点展开", Modifier.padding(top = 3.dp),
            color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
        if (!firstCardAdded) FirstSpaceActions(false, onAdd, onGroup)
    }
}

@Composable
private fun FirstSpaceActions(firstCardAdded: Boolean, onAdd: () -> Unit, onGroup: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = onAdd, modifier = Modifier.weight(1.25f).heightIn(min = 50.dp).testTag("first_page"),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Rounded.Add, null, Modifier.size(19.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (firstCardAdded) "再添一张卡片" else "添加第一张卡片", fontWeight = FontWeight.SemiBold)
        }
        FilledTonalButton(onClick = onGroup, modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("first_group"),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = DockColors.Surface, contentColor = DockColors.Text),
            shape = RoundedCornerShape(16.dp)) {
            Icon(DockIcons.Layers, null, Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (firstCardAdded) "用这张建组" else "新建卡组")
        }
    }
}

/** 第二张卡出现时再引出叠卡。点击这行也能选中两张，长按拖动不是必要步骤。 */
@Composable
internal fun FirstStackHint(onPair: () -> Unit) {
    val prefs = rememberSpacePreferences("space-intro")
    var hidden by remember { mutableStateOf(prefs.getBoolean("stack-dismissed", false)) }
    if (hidden) return
    DockCardFrame(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).testTag("stack_hint").clickable(role = Role.Button, onClick = onPair)
                .padding(start = 14.dp, top = 14.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(DockIcons.Layers, null, Modifier.size(24.dp), tint = DockColors.Accent)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("用这两张建组", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                    Text("也可以长按一张，拖到另一张上", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                }
            }
            IconButton({
                hidden = true
                prefs.edit().putBoolean("stack-dismissed", true).apply()
            }) { Icon(Icons.Rounded.Close, "收起叠卡提示", Modifier.size(18.dp), tint = DockColors.Muted) }
        }
    }
}

/** 用真实模板进入试运行。示例模板没有来源数据，必须单独标示。 */
@Composable
internal fun StarterTemplates(
    templates: List<TemplateDefinition>,
    browse: () -> Unit,
    choose: (TemplateDefinition) -> Unit,
) {
    val readiness = rememberTemplateReadiness()
    val starters = listOf(TemplateCover.Parcels, TemplateCover.Books, TemplateCover.Lunch)
        .mapNotNull { cover -> templates.find { it.catalogCover == cover } }
        .ifEmpty { templates.take(2) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("从模板开始", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                color = DockColors.Text, fontWeight = FontWeight.Bold)
            TextButton(browse, Modifier.testTag("browse_templates")) { Text("全部模板", color = DockColors.Accent) }
        }
        val single = LocalDensity.current.fontScale > 1.3f
        starters.take(2).chunked(if (single) 1 else 2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { template ->
                    val cover = template.catalogCover
                    val press = remember { MutableInteractionSource() }
                    DockCardFrame(
                        modifier = Modifier.weight(1f).fillMaxHeight().dockPressable(press)
                            .testTag("first_template_${template.id}")
                            .clickable(press, indication = null, role = Role.Button) { choose(template) },
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PaperPicture(template.catalogArt, Modifier.size(76.dp))
                            Text(template.title, color = DockColors.Text, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            val source = readiness?.source(template.rule.sourceId)?.caption ?: cover?.source
                                ?: if (template.rule.sourceId.startsWith("demo.")) "演示模板" else "应用模板"
                            Text(source, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                        }
                    }
                }
            }
        }
    }
}
