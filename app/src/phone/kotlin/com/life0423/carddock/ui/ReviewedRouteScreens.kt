package com.life0423.carddock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.wangzan101.mika.core.remote.RemoteTaskService
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoute.Phase
import com.wangzan101.mika.ui.MarkdownText

/** 个人路线统一页面骨架：单层顶栏（圆形返回 + 标题 + 可选状态/更多）、单一滚动内容区、独立底部操作区。 */
@Composable
internal fun ReviewedRoutePage(
    backLabel: String,
    close: () -> Unit,
    title: String,
    stage: String? = null,
    stageColor: Color = DockColors.Accent,
    stageBackground: Color = DockColors.AccentSoft,
    trailing: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(color = DockColors.Background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    onClick = close,
                    shape = CircleShape,
                    color = DockColors.Surface,
                    border = BorderStroke(0.6.dp, DockColors.Outline),
                    modifier = Modifier.size(40.dp).semantics { contentDescription = "返回$backLabel" },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(19.dp), tint = DockColors.Text)
                    }
                }
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DockColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                stage?.let { ReviewedStage(it, stageColor, stageBackground) }
                trailing?.invoke()
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                content()
            }
            footer?.let {
                Box(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 14.dp),
                ) { it() }
            }
        }
    }
}

/** 通用个人路线状态胶囊：仅真实复验通过显示绿色「复验通过」，其余按真实阶段呈现语义色。 */
@Composable
internal fun RouteStatusPill(row: DockRoute) {
    val templateVerified = row.isTemplate && row.phase == Phase.Ready &&
        row.route != null && (row.resultAt > 0L || row.result.isNotBlank())
    val label = when {
        row.stopping -> "正在停止"
        row.phase == Phase.Ready -> when {
            templateVerified -> "复验通过"
            row.isTemplate -> "已保存"
            row.saved && row.resultAt > 0 -> "查询完成"
            row.saved -> "待运行"
            else -> "复验通过"
        }
        row.phase == Phase.Running -> "查询中"
        row.phase == Phase.Trial -> "试查中"
        row.phase == Phase.Checking -> "复验中"
        row.phase == Phase.Failed -> "查询失败"
        row.phase == Phase.Stopped -> "已停止"
        row.phase == Phase.Scope -> "待确认"
        else -> "待试查"
    }
    val (ink, bg, showDot, showSpin) = when {
        row.stopping || row.phase in setOf(Phase.Running, Phase.Trial, Phase.Checking) ->
            Quad(DockColors.Accent, DockColors.AccentSoft, false, true)
        row.phase == Phase.Ready && (templateVerified || !row.saved || row.resultAt > 0L) ->
            Quad(DockColors.Success, DockColors.SuccessSoft, true, false)
        row.phase == Phase.Ready ->
            Quad(DockColors.Muted, DockColors.SurfaceSubtle, false, false)
        else ->
            Quad(DockColors.Amber, DockColors.AmberSoft, false, false)
    }
    Surface(color = bg, shape = CircleShape) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showDot) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(ink))
            } else if (showSpin) {
                Icon(Icons.Rounded.Refresh, null, Modifier.size(14.dp), tint = ink)
            }
            Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

/** 通用个人路线顶部主信息卡：展示真实状态、固定/可变参数概况、真实需求及运行进度或失败原因。 */
@Composable
internal fun RouteHeroCard(
    row: DockRoute,
    issueText: String = "",
    liveContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    DockCardFrame(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RouteStatusPill(row)
                Spacer(Modifier.weight(1f))
                if (row.saved) {
                    Text(
                        text = if (row.slots.isEmpty()) "固定路线" else "${row.slots.size} 个参数",
                        fontSize = 13.sp,
                        color = DockColors.Muted,
                    )
                }
            }
            Text(
                text = row.demand(),
                fontSize = 20.sp,
                lineHeight = 29.sp,
                fontWeight = FontWeight.Bold,
                color = DockColors.Text,
            )
            if (row.busy) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = DockColors.Accent,
                    trackColor = DockColors.AccentSoft,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(DockIcons.Route, null, Modifier.size(16.dp), tint = DockColors.Muted)
                    Text(
                        text = when {
                            row.stopping -> "正在停止本次查询…"
                            row.openPageOnRun -> "正在定位目标页"
                            row.phase == Phase.Checking -> "正在独立复验路线"
                            row.phase == Phase.Trial -> "正在执行首次试查"
                            else -> "正在执行已保存的路线"
                        },
                        fontSize = 14.sp,
                        color = DockColors.Muted,
                    )
                }
            }
            if (issueText.isNotBlank()) {
                Text(
                    text = issueText,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = if (row.phase == Phase.Failed) DockColors.Muted else DockColors.Error,
                )
            }
            if (liveContent != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = liveContent)
            }
        }
    }
}

/**
 * 通用个人路线结果卡：
 * - 完整保留原始 Markdown 内容、真实来源、核验时间与历史查询对象；
 * - 超过 6 行自动提供「展开全文 / 收起全文」，切换路线或结果后自动重置展开态；
 * - 展开后全文直接进入页面主滚动区，不做内嵌滚动。
 */
@Composable
internal fun RouteResultCard(
    key: String,
    title: String,
    sourcePackage: String?,
    timestamp: Long,
    rawText: String,
    resultGoal: String = "",
    currentGoal: String = "",
    scopeNote: String = "",
) {
    val sourceName = reviewedSourceName(sourcePackage)
    var expanded by rememberSaveable(key, rawText) { mutableStateOf(false) }
    var overflows by remember(key, rawText) { mutableStateOf(false) }
    // 仅用于自然文本预览与溢出检测，不改写原始 Markdown 数据。
    val previewPlain = remember(rawText) {
        rawText.replace("**", "").replace("__", "").trim()
    }
    DockCardFrame(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                if (timestamp > 0L) {
                    Text(formatShortTimestamp(timestamp), fontSize = 13.sp, color = DockColors.Muted)
                }
            }
            Text(sourceName, fontSize = 13.5.sp, color = DockColors.Muted)
            if (resultGoal.isNotBlank() && currentGoal.isNotBlank() && resultGoal.trim() != currentGoal.trim()) {
                Text(
                    text = "查询对象：$resultGoal",
                    fontSize = 13.sp,
                    color = DockColors.Muted,
                )
            }
            HorizontalDivider(thickness = 0.6.dp, color = DockColors.Outline)
            if (expanded) {
                MarkdownText(rawText, MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp))
                if (scopeNote.isNotBlank() && scopeNote.trim() != currentGoal.trim() && !rawText.contains(scopeNote.trim())) {
                    Text(
                        text = "查询范围：$scopeNote",
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = DockColors.Muted,
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { expanded = false }
                        .semantics { stateDescription = "已展开" }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("收起全文", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DockColors.Accent)
                    Icon(Icons.Rounded.KeyboardArrowUp, null, Modifier.size(17.dp), tint = DockColors.Accent)
                }
            } else {
                // 先按自然 6 行测量是否溢出；若未溢出则直接渲染完整 MarkdownText 保留格式。
                if (overflows) {
                    Text(
                        text = previewPlain,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                        color = DockColors.Text,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { expanded = true }
                            .semantics { stateDescription = "已收起" }
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("展开全文", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DockColors.Accent)
                        Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(17.dp), tint = DockColors.Accent)
                    }
                } else {
                    // 短内容用隐藏单次测量确认行数，超过 6 行自动切换为可折叠预览；移出无障碍树避免重复朗读。
                    Box {
                        Text(
                            text = previewPlain,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                            color = Color.Transparent,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { layout -> if (layout.hasVisualOverflow) overflows = true },
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                        MarkdownText(rawText, MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp))
                    }
                    if (scopeNote.isNotBlank() && scopeNote.trim() != currentGoal.trim() && !rawText.contains(scopeNote.trim())) {
                        Text(
                            text = "查询范围：$scopeNote",
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = DockColors.Muted,
                        )
                    }
                }
            }
        }
    }
}

/** 通用个人路线白色操作组卡片内的整行操作项（56–60dp，左图标右箭头，全行可点）。 */
internal data class RouteMenuRow(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
)

@Composable
internal fun RouteActionCard(rows: List<RouteMenuRow>) {
    if (rows.isEmpty()) return
    DockCardFrame(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            rows.forEachIndexed { idx, item ->
                if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = item.onClick)
                        .heightIn(min = 58.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(item.icon, null, Modifier.size(20.dp), tint = DockColors.Text.copy(alpha = 0.78f))
                    Text(
                        text = item.label,
                        modifier = Modifier.weight(1f),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = DockColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                }
            }
        }
    }
}

/** 底部主按钮（最低 52dp，支持前置图标，如「＋ 创建并运行」「↻ 重新查询」）。 */
@Composable
internal fun RoutePrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(15.dp),
        modifier = modifier.heightIn(min = 52.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 底部次按钮（白底细描边，最低 52dp，如「停止查询」）。 */
@Composable
internal fun RouteSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, if (enabled) DockColors.OutlineStrong else DockColors.Outline),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (enabled) DockColors.Surface else Color.Transparent,
            contentColor = DockColors.Text,
        ),
        modifier = modifier.heightIn(min = 52.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ReviewedStage(label: String, color: Color, background: Color) {
    Surface(color = background, shape = RoundedCornerShape(7.dp)) {
        Text(label, Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = color,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun ReviewedSecondary(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    editIcon: Boolean = false,
) {
    OutlinedButton(
        onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = DockButtonShape,
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 8.dp),
        border = BorderStroke(1.dp, when {
            !enabled -> DockColors.Outline
            destructive -> DockColors.Error.copy(alpha = .5f)
            else -> DockColors.OutlineStrong
        }),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (enabled) DockColors.Surface else Color.Transparent,
            contentColor = if (destructive) DockColors.Error else DockColors.Text,
        ),
    ) {
        if (editIcon) {
            Icon(Icons.Rounded.Edit, null, Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun ReviewedPrimary(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = DockButtonShape,
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun ReviewedNewTrial(goal: String, change: (String) -> Unit, close: () -> Unit, save: () -> Unit, start: () -> Unit) {
    val ready = goal.trim().length in 1..RemoteTaskService.MAX_GOAL
    ReviewedRoutePage("个人路线", close, "新建查询", footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ReviewedSecondary("存草稿", save, Modifier.weight(1f), enabled = ready)
            ReviewedPrimary("开始试查", start, Modifier.weight(1f), enabled = ready)
        }
    }) {
        OutlinedTextField(goal, change, Modifier.fillMaxWidth(), minLines = 4, maxLines = 7, shape = DockButtonShape,
            label = { Text("想查什么？") },
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = DockColors.Surface,
                focusedContainerColor = DockColors.Surface))
        val sampleGoal = "打开系统时钟，列出当前标签。"
        if (goal.isBlank()) Surface(
            onClick = { change(sampleGoal) },
            shape = RoundedCornerShape(10.dp),
            color = DockColors.SurfaceSubtle,
            border = BorderStroke(0.6.dp, DockColors.Outline),
        ) {
            Text(
                text = "试试「列出系统时钟的标签」",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = DockColors.Muted,
            )
        }
    }
}

@Composable
internal fun ReviewedDraft(row: DockRoute, close: () -> Unit, start: () -> Unit, edit: () -> Unit, delete: () -> Unit) {
    ReviewedRoutePage("个人路线", close, "需求草稿", "待试查", DockColors.Amber, DockColors.AmberSoft) {
        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(reviewedRouteTitle(row.demand()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(row.demand(), style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                HorizontalDivider(color = DockColors.Outline)
                ReviewedPrimary("让 Mika 试查", start, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReviewedSecondary("编辑需求草稿", edit, Modifier.weight(1f), editIcon = true)
                    ReviewedSecondary("删除草稿", delete, Modifier.weight(1f), destructive = true)
                }
            }
        }
    }
}

@Composable
internal fun ReviewedProgress(
    row: DockRoute,
    close: () -> Unit,
    showLog: () -> Unit,
    cancel: () -> Unit,
    delete: () -> Unit,
    liveContent: @Composable () -> Unit,
) {
    val verifying = row.phase == Phase.Checking
    val source = row.sourcePackage ?: row.route?.packages?.lastOrNull()
    ReviewedRoutePage("个人路线", close, "后台试查",
        if (row.stopping) "正在停止" else if (verifying) "正在独立复验" else "正在试查",
        footer = { ReviewedSecondary("返回模板草稿", close, Modifier.fillMaxWidth()) }) {
        Text(reviewedRouteTitle(row.demand()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(if (verifying) "按照已确认的范围重新验证。" else row.demand(),
            style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("执行进度", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                ReviewedProgressStep("需求已提交", "Mika 已接收本次需求", completed = true, current = false)
                ReviewedProgressStep("首次试查", if (verifying) "已读取当前页面" else "正在读取目标页面",
                    completed = verifying, current = !verifying)
                ReviewedProgressStep("独立复验", if (verifying) "正在从应用入口重新验证" else "确认查询范围后开始",
                    completed = false, current = verifying)
            }
        }
        liveContent()
        if (verifying && row.sample.isNotBlank()) ReviewedHistory(row.sample, source, row.sampleAt, row.sampleVerified)
        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("本次任务", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
                if (row.taskId.isNotBlank()) ReviewedLink("查看执行过程", showLog)
                Row(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReviewedSecondary("取消任务", cancel, Modifier.weight(1f), enabled = !row.stopping)
                    ReviewedSecondary("停止并删除", delete, Modifier.weight(1f), destructive = true)
                }
            }
        }
    }
}

@Composable
private fun ReviewedProgressStep(title: String, subtitle: String, completed: Boolean, current: Boolean) {
    val ink = when {
        completed -> DockColors.Success
        current -> DockColors.Accent
        else -> DockColors.Muted
    }
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(color = when {
            completed -> DockColors.SuccessSoft
            current -> DockColors.AccentSoft
            else -> DockColors.SurfaceSubtle
        }, shape = CircleShape, modifier = Modifier.size(24.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(if (completed) "✓" else if (current) "●" else "○", color = ink,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
        Column {
            Text(title, color = if (current) ink else DockColors.Text, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun ReviewedDecision(
    row: DockRoute,
    close: () -> Unit,
    scopeText: String,
    changeScope: (String) -> Unit,
    confirm: () -> Unit,
    saving: Boolean,
    save: () -> Unit,
    more: @Composable () -> Unit,
) {
    val scope = row.phase == Phase.Scope
    val source = row.sourcePackage ?: row.route?.packages?.lastOrNull()
    val footer: (@Composable () -> Unit)? = if (scope) {
        { ReviewedPrimary("确认并复验", confirm, Modifier.fillMaxWidth(),
            enabled = scopeText.isNotBlank() && scopeText.length <= 800) }
    } else {
        { ReviewedPrimary("保存为路线", save, Modifier.fillMaxWidth(), enabled = !saving) }
    }
    ReviewedRoutePage("个人路线", close, if (scope) "首次结果" else "查询结果",
        if (scope) "待确认" else "复验通过",
        if (scope) DockColors.Amber else DockColors.Success,
        if (scope) DockColors.AmberSoft else DockColors.SuccessSoft,
        footer = footer,
    ) {
        if (scope) {
            if (row.sample.isNotBlank()) {
                ReviewedResult(
                    row.sample,
                    row.demand(),
                    source,
                    row.sampleAt,
                    badge = if (row.sampleVerified) "已核实" else "未核对",
                    badgeVerified = row.sampleVerified,
                    originalLabel = "查看原文",
                    verified = row.sampleVerified,
                    expand = { MarkdownText(it, MaterialTheme.typography.bodyMedium) },
                )
            }
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("每次查询的内容", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        scopeText,
                        changeScope,
                        Modifier.fillMaxWidth().semantics { contentDescription = "每次查询的内容" },
                        minLines = 2,
                        maxLines = 7,
                        shape = DockButtonShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = DockColors.SurfaceSubtle,
                            focusedContainerColor = DockColors.Surface,
                            unfocusedBorderColor = DockColors.Outline,
                            focusedBorderColor = DockColors.Text,
                        ),
                    )
                }
            }
        } else {
            ReviewedResult(row.result, row.resultGoal, source, row.resultAt, numbered = true,
                expand = { MarkdownText(it, MaterialTheme.typography.bodyMedium) })
            if (row.scope.isNotBlank()) {
                Text(row.scope, style = MaterialTheme.typography.bodyMedium)
            }
            if (row.sample.isNotBlank()) ReviewedHistory(row.sample, source, row.sampleAt, row.sampleVerified)
        }
        more()
    }
}

@Composable
private fun ReviewedHistory(raw: String, sourcePackage: String?, at: Long, verified: Boolean) {
    val sourceName = reviewedSourceName(sourcePackage)
    var open by rememberSaveable(raw) { mutableStateOf(false) }
    Column {
        HorizontalDivider(color = DockColors.Outline)
        val label = if (verified) "首次结果" else "首次答复 · 未核对"
        ReviewedLink(label, { open = !open },
            if (at > 0) "$sourceName · ${formatTimestamp(at)}" else sourceName)
        if (open) MarkdownText(raw, MaterialTheme.typography.bodyMedium)
    }
}

/** 未完成与已停止草稿使用卡片化结构：顶层突出可读原因与主操作，样本结果去重展示，低频恢复项统一折叠。 */
@Composable
internal fun ReviewedFailed(
    row: DockRoute,
    errorText: String,
    close: () -> Unit,
    editDemand: () -> Unit,
    showLog: (() -> Unit)?,
    retry: () -> Unit,
    more: @Composable () -> Unit,
) {
    val stopped = row.phase == Phase.Stopped
    val source = row.sourcePackage ?: row.route?.packages?.lastOrNull()
    val sourceName = reviewedSourceName(source)
    ReviewedRoutePage(
        backLabel = "个人路线",
        close = close,
        title = "试查结果",
        stage = if (stopped) "已停止" else "本次未完成",
        stageColor = if (stopped) DockColors.Amber else DockColors.Error,
        stageBackground = if (stopped) DockColors.AmberSoft else DockColors.ErrorSoft,
        footer = { ReviewedPrimary("重新试查", retry, Modifier.fillMaxWidth()) },
    ) {
        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(row.demand(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (errorText.isNotBlank()) {
                    Surface(
                        color = DockColors.ErrorSoft,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, DockColors.Error.copy(alpha = 0.22f)),
                    ) {
                        Text(
                            errorText,
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            color = DockColors.Error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReviewedSecondary("编辑需求", editDemand, Modifier.weight(1f), editIcon = true)
                    if (showLog != null) {
                        ReviewedSecondary("查看执行过程", showLog, Modifier.weight(1f))
                    }
                }
            }
        }
        if (row.lastAnswer.isNotBlank()) {
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(sourceName, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            color = DockColors.Muted, fontWeight = FontWeight.Medium)
                        ReviewedStage("未通过复验", DockColors.Amber, DockColors.AmberSoft)
                    }
                    HorizontalDivider(color = DockColors.Outline)
                    MarkdownText(row.lastAnswer, MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (row.sample.isNotBlank()) {
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (row.sampleAt > 0) "$sourceName · ${formatTimestamp(row.sampleAt)}" else sourceName,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = DockColors.Muted,
                            fontWeight = FontWeight.Medium,
                        )
                        ReviewedStage(
                            if (row.sampleVerified) "已核实" else "未核对",
                            if (row.sampleVerified) DockColors.Success else DockColors.Amber,
                            if (row.sampleVerified) DockColors.SuccessSoft else DockColors.AmberSoft,
                        )
                    }
                    HorizontalDivider(color = DockColors.Outline)
                    MarkdownText(row.sample, MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (row.scope.isNotBlank() && row.scope.trim() != row.demand().trim()) {
            DockCardFrame(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("每次查询的内容", style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                    Text(row.scope, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        more()
    }
}

/** 将次要与恢复类操作收敛进一张折叠列表卡片，避免多个不同样式的按钮裸铺在页面下半屏。 */
@Composable
internal fun ReviewedActionGroup(
    key: Any,
    title: String = "更多操作",
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(key) { mutableStateOf(false) }
    DockCardFrame(shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Icon(
                    if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = DockColors.Muted,
                )
            }
            if (expanded) {
                Column(Modifier.fillMaxWidth(), content = content)
            }
        }
    }
}

/** 折叠操作卡内的标准单行操作项，支持普通跳转与危险红色动作。 */
@Composable
internal fun ReviewedActionItem(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
    showChevron: Boolean = !destructive,
) {
    HorizontalDivider(color = DockColors.Outline)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 46.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = when {
                !enabled -> DockColors.Muted.copy(alpha = 0.5f)
                destructive -> DockColors.Error
                else -> DockColors.Text
            },
        )
        if (showChevron) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
        }
    }
}
