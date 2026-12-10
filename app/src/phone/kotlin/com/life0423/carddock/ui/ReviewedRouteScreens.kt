package com.life0423.carddock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.LiveBreathDot
import com.wangzan101.mika.core.remote.RemoteTaskService
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoute.Phase
import com.wangzan101.mika.ui.MarkdownText

/** 已审的路线页面使用统一的标题区、内容边距和独立的底部操作区。 */
@Composable
internal fun ReviewedRoutePage(
    backLabel: String,
    close: () -> Unit,
    title: String,
    stage: String? = null,
    stageColor: Color = DockColors.Accent,
    stageBackground: Color = DockColors.AccentSoft,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(color = DockColors.Background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = close,
                    shape = CircleShape,
                    color = DockColors.Surface,
                    border = BorderStroke(0.6.dp, DockColors.Outline),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, backLabel, Modifier.size(18.dp), tint = DockColors.Text)
                    }
                }
                Text(backLabel, style = MaterialTheme.typography.titleMedium, color = DockColors.Text, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = CircleShape,
                    color = DockColors.Surface,
                    border = BorderStroke(0.6.dp, DockColors.Outline),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        LiveBreathDot(color = DockColors.Success, size = 6.dp)
                        Text("Mika", style = MaterialTheme.typography.labelMedium, color = DockColors.Text, fontWeight = FontWeight.Medium)
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold)
                    stage?.let { ReviewedStage(it, stageColor, stageBackground) }
                }
                content()
            }
            footer?.let {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                    HorizontalDivider(color = DockColors.Outline)
                    Box(Modifier.padding(top = 10.dp, bottom = 10.dp)) { it() }
                }
            }
        }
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
    ReviewedRoutePage("模板", close, "新建试查") {
        Text("描述你希望 Mika 从应用里查到什么。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        Text("查询需求", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
        OutlinedTextField(goal, change, Modifier.fillMaxWidth().semantics { contentDescription = "查询需求" }, minLines = 4, maxLines = 7, shape = DockButtonShape,
            placeholder = { Text("输入要查找的内容") },
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = DockColors.Surface,
                focusedContainerColor = DockColors.Surface))
        val sampleGoal = "打开系统时钟，列出当前标签。"
        Surface(
            onClick = { if (goal.isBlank()) change(sampleGoal) },
            shape = RoundedCornerShape(10.dp),
            color = DockColors.SurfaceSubtle,
            border = BorderStroke(0.6.dp, DockColors.Outline),
        ) {
            Text(
                text = "例：$sampleGoal",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = DockColors.Muted,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ReviewedSecondary("保存需求草稿", save, Modifier.weight(1f), enabled = ready)
            ReviewedPrimary("让 Mika 试查", start, Modifier.weight(1f), enabled = ready)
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
    val footer: (@Composable () -> Unit)? = if (scope) null else {
        { ReviewedPrimary("保存路线模板", save, Modifier.fillMaxWidth(), enabled = !saving) }
    }
    ReviewedRoutePage("个人路线", close, "试查结果",
        if (scope) "待确认范围" else "复验通过",
        if (scope) DockColors.Amber else DockColors.Success,
        if (scope) DockColors.AmberSoft else DockColors.SuccessSoft,
        footer = footer,
    ) {
        if (scope) {
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("每次要查什么", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        scopeText, changeScope, Modifier.fillMaxWidth(), minLines = 2, maxLines = 7, shape = DockButtonShape,
                        label = { Text("查询范围") },
                    )
                    Text("按这个范围从应用入口重新验证。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                    ReviewedPrimary("确认范围并复验", confirm, Modifier.fillMaxWidth(),
                        enabled = scopeText.isNotBlank() && scopeText.length <= 800)
                }
            }
            if (row.sample.isNotBlank()) {
                ReviewedResult(row.sample, row.demand(), source, row.sampleAt,
                    title = if (row.sampleVerified) "首次试查结果" else "首次试查答复 · 未核对",
                    originalLabel = "查看试查原文", verified = row.sampleVerified, expand = { MarkdownText(it, MaterialTheme.typography.bodyMedium) })
            }
        } else {
            ReviewedResult(row.result, row.resultGoal, source, row.resultAt, numbered = true,
                expand = { MarkdownText(it, MaterialTheme.typography.bodyMedium) })
            if (row.scope.isNotBlank()) {
                Text("查询范围", style = MaterialTheme.typography.titleSmall, color = DockColors.Muted)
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
        val label = if (verified) "首次试查结果" else "首次试查答复 · 未核对"
        ReviewedLink((if (open) "收起" else "查看") + label, { open = !open },
            if (at > 0) "$sourceName · ${formatTimestamp(at)}" else sourceName)
        if (open) MarkdownText(raw, MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ReviewedReceipt(
    row: DockRoute,
    close: () -> Unit,
    edit: () -> Unit,
    query: () -> Unit,
    more: @Composable () -> Unit,
) {
    val source = row.sourcePackage ?: row.route?.packages?.lastOrNull()
    val goal = row.demand()
    ReviewedRoutePage("卡片详情", close, "路线回执", footer = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ReviewedSecondary("编辑需求草稿", edit, Modifier.weight(1f), editIcon = true)
            ReviewedPrimary(if (row.openPageOnRun) "运行并打开目标页" else "重新查询", query, Modifier.weight(1f))
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(reviewedRouteTitle(goal), Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            ReviewedStage("查询完成", DockColors.Success, DockColors.SuccessSoft)
        }
        Text("v${row.version} · " + if (row.slots.isEmpty()) "固定路线" else "${row.slots.size} 个查询参数",
            style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        if (row.resultGoal.isNotBlank() && row.resultGoal != goal) {
            Text("上次成功的查询对象", style = MaterialTheme.typography.titleSmall, color = DockColors.Muted)
            Text(row.resultGoal, style = MaterialTheme.typography.bodyMedium)
        }
        ReviewedResult(row.result, row.resultGoal, source, row.resultAt,
            title = if (row.resultGoal == goal) "本次结果" else "上次成功结果",
            originalLabel = "查看完整回执", expand = { MarkdownText(it, MaterialTheme.typography.bodyMedium) })
        val scopeText = row.scope.ifBlank { row.resultGoal }
        if (scopeText.isNotBlank()) {
            Text("复查口径", style = MaterialTheme.typography.titleSmall, color = DockColors.Muted)
            Text(scopeText, style = MaterialTheme.typography.bodyMedium)
        }
        more()
    }
}
