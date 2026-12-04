package com.life0423.carddock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockColors

/** 流程页的主次操作共用圆角和描边，底色区分操作优先级。 */
@Composable
internal fun WorkflowButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    primary: Boolean = false, enabled: Boolean = true, showAdd: Boolean = false, destructive: Boolean = false) {
    val edge = if (destructive) DockColors.Error.copy(alpha = .4f) else if (enabled && primary) DockColors.Mint else DockColors.Outline
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled,
        shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, edge),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (destructive) DockColors.Error.copy(alpha = .08f) else if (primary) DockColors.Mint else DockColors.Raised,
            contentColor = if (destructive) DockColors.Error else if (primary) DockColors.Surface else DockColors.Mint,
            disabledContainerColor = DockColors.Background, disabledContentColor = DockColors.Muted),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        if (showAdd) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, fontWeight = FontWeight.Medium)
    }
}

/** 卡片按资料顺序排版，序号取自用户点选的顺序；底部操作独立于滚动区域。 */
@Composable
internal fun WorkflowEditor(name: String, onNameChange: (String) -> Unit, cards: List<CardRecord>, steps: List<String>,
    onToggle: (String) -> Unit, onCancel: () -> Unit, onSave: () -> Unit) {
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("创建流程", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(name, onNameChange, Modifier.fillMaxWidth(), singleLine = true, label = { Text("流程名称") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = DockColors.Surface,
                    focusedContainerColor = DockColors.Surface))
            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("选择任务卡", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("按点选顺序执行", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
            }
            cards.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { card ->
                        val order = steps.indexOf(card.id) + 1
                        val selected = order > 0
                        Surface(checked = selected, onCheckedChange = { onToggle(card.id) },
                            modifier = Modifier.weight(1f).fillMaxHeight().semantics {
                                if (selected) stateDescription = "已选，第 ${order} 步"
                            }, shape = RoundedCornerShape(14.dp),
                            color = if (selected) DockColors.Raised else DockColors.Surface,
                            border = BorderStroke(1.dp, if (selected) DockColors.Mint else DockColors.Outline)) {
                            Row(Modifier.heightIn(min = 58.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (selected) Surface(shape = CircleShape, color = DockColors.Mint) {
                                    Box(Modifier.defaultMinSize(24.dp, 24.dp), contentAlignment = Alignment.Center) {
                                        Text(order.toString(), color = DockColors.Surface, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                Text(card.title, style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WorkflowButton("取消", onCancel, Modifier.weight(1f))
            WorkflowButton("保存流程", onSave, Modifier.weight(1f), primary = true, enabled = name.isNotBlank() && steps.size >= 2)
        }
    }
}
