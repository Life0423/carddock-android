package com.life0423.carddock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.R
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockColors

/** 独立的手机任务收件入口，不依赖组合流程的数量或筛选结果。 */
@Composable
internal fun PhoneReceiptEntry(onOpen: () -> Unit) {
    Surface(onClick = onOpen, modifier = Modifier.fillMaxWidth(),
        color = DockColors.Surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, DockColors.Outline)) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(painterResource(R.drawable.ic_task_receipt), null, Modifier.size(22.dp), tint = DockColors.Mint)
            Text("手机任务与回执", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DockColors.Muted)
        }
    }
}

/** 各种列表状态下，创建入口都留在组合流程标题右侧。 */
@Composable
internal fun WorkflowHeading(canCreate: Boolean, enabled: Boolean, create: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("组合流程", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        WorkflowButton(if (canCreate) "创建流程" else "去选任务卡", create, primary = true, enabled = enabled, showAdd = canCreate)
    }
}

/** 仅说明顺序执行的含义；示例卡不进入用户空间，也不参与执行。 */
@Composable
internal fun WorkflowExample(canCreate: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(Modifier.fillMaxWidth(), color = DockColors.Raised, shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("示例", style = MaterialTheme.typography.labelMedium, color = DockColors.Mint)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExampleStep("待取快递", rememberVectorPainter(DockIcons.Inventory2), Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(22.dp), tint = DockColors.Mint)
                    ExampleStep("外卖进度", painterResource(R.drawable.ic_task_meal), Modifier.weight(1f))
                }
                Text(if (canCreate) "选择两张或更多任务卡，按顺序执行。" else "先从模板添加任务卡，两张即可组合。",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** 示例中的单个步骤保持静态，以免与可以打开的真实任务卡混淆。 */
@Composable
private fun ExampleStep(label: String, icon: Painter, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = DockColors.Surface, border = BorderStroke(1.dp, DockColors.Outline)) {
        Column(Modifier.heightIn(min = 86.dp).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            Icon(icon, null, Modifier.size(28.dp), tint = DockColors.Mint)
            Text(label, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** 从已保存的步骤和回执显示执行进度；按钮回调交回任务页原有的执行与接管逻辑。 */
@Composable
internal fun WorkflowCard(flow: CardWorkflow, cards: Map<String, CardRecord>, active: String?, openCard: (String) -> Unit,
    onRun: () -> Unit, onPause: () -> Unit, onCancel: () -> Unit, onRemove: () -> Unit) {
    val pending = flow.next
    val running = active == flow.id
    val completed = flow.message == "全部 ${flow.steps.size} 张卡已核验"
    val badge = when {
        running -> "执行中"
        // 回执在任务发起时就已分配，只有收到请求用户接管的结果才显示待接管。
        pending != null && flow.message.startsWith("请打开「") -> "待接管"
        pending != null && flow.message.startsWith("停在「") -> "未完成"
        pending != null -> "已暂停"
        completed -> "已核验"
        flow.message == "流程已取消" -> "已取消"
        else -> "待执行"
    }
    val tone = when {
        running || completed -> DockColors.Mint
        pending != null -> DockColors.Amber
        else -> DockColors.Muted
    }
    var menu by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), color = DockColors.Surface, shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, DockColors.Outline)) {
        Column(Modifier.padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(flow.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(6.dp))
                    Surface(shape = CircleShape, color = tone.copy(alpha = .10f)) {
                        Text(badge, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), color = tone,
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                Box {
                    OutlinedIconButton({ menu = true }, enabled = active == null, shape = RoundedCornerShape(12.dp),
                        colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = DockColors.Background),
                        border = BorderStroke(1.dp, DockColors.Outline)) {
                        Icon(Icons.Rounded.MoreVert, "${flow.name}的更多操作", tint = DockColors.Muted)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        Surface(onClick = { menu = false; if (pending == null) onRemove() else onCancel() },
                            modifier = Modifier.padding(horizontal = 8.dp), shape = RoundedCornerShape(12.dp),
                            color = DockColors.Error.copy(alpha = .07f), border = BorderStroke(1.dp, DockColors.Error.copy(alpha = .35f))) {
                            Column(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                                Text(if (pending == null) "移除流程" else "取消流程", color = DockColors.Error)
                                if (pending == null) Text("仅移除组合，保留任务卡", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    flow.steps.forEachIndexed { index, id ->
                        val card = cards[id]
                        val done = completed || (pending != null && index < pending)
                        val current = pending == index
                        Row(Modifier.fillMaxWidth().clickable(enabled = active == null && card != null, role = Role.Button) { openCard(id) },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.width(22.dp).height(44.dp), contentAlignment = Alignment.Center) {
                                if (index > 0) Spacer(Modifier.align(Alignment.TopCenter).width(1.dp).height(12.dp).background(DockColors.Outline))
                                if (index < flow.steps.lastIndex) Spacer(Modifier.align(Alignment.BottomCenter).width(1.dp).height(12.dp).background(DockColors.Outline))
                                Box(Modifier.size(21.dp).background(if (current) DockColors.Mint else DockColors.Raised, CircleShape),
                                    contentAlignment = Alignment.Center) {
                                    if (done) Icon(Icons.Rounded.Check, "已核验", Modifier.size(14.dp), tint = DockColors.Mint)
                                    else Text("${index + 1}", color = if (current) Color.White else DockColors.Muted,
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Text(card?.title ?: "此卡已移除", maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = if (done || card == null) DockColors.Muted else DockColors.Text,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                when {
                    running -> WorkflowButton("暂停流程", onPause)
                    pending != null -> WorkflowButton("继续执行", onRun, primary = true, enabled = active == null && flow.steps.all(cards::containsKey))
                    else -> WorkflowButton("执行流程", onRun, enabled = active == null && flow.steps.all(cards::containsKey))
                }
            }
            val detail = if (pending != null && (running || flow.message.isBlank())) {
                val title = cards[flow.steps[pending]]?.title ?: "此卡已移除"
                if (running) "正在核验第 ${pending + 1} 步 · $title" else "已暂停在第 ${pending + 1} 步 · $title"
            } else flow.message
            if (detail.isNotBlank()) Text(detail, Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        }
    }
}
