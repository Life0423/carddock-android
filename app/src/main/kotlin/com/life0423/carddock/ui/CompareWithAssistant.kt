package com.life0423.carddock.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ai.WorkspaceModelException
import com.life0423.carddock.ai.comparisonMetrics
import com.life0423.carddock.ai.decodeMetricSelection
import com.life0423.carddock.ai.modelText
import com.life0423.carddock.ai.requestWorkspaceModel
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockSelectablePill
import kotlinx.coroutines.launch
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** 模型只挑选用户任务所需的指标。对比读数、来源与时间都取各卡的上一次核验结果。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CompareWithAssistant(members: List<CardRecord>, initiallyExpanded: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    var goal by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val metrics = comparisonMetrics(members)
    val visible = selected.mapNotNull { id -> metrics.firstOrNull { it.id == id } }
    val focus = LocalFocusManager.current
    var configuring by rememberSaveable { mutableStateOf(false) }
    // 沿用「我的」设置面板。关闭后保留目标和手选结果，重新读取当前空间的模型设置。
    if (configuring) {
        ModelSettingsScreen(initiallyEditing = true, inSheet = true, onClose = { configuring = false })
    }
    val model = if (!configuring && goal.isNotBlank() && metrics.isNotEmpty()) creationModel({ configuring = true },
        "目标和已选内容已保留。点选上方指标即可直接对比，使用助手推荐时才需要模型。") else null
    DockCardFrame(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaperPicture(PaperArt.Messenger, Modifier.size(32.dp))
                Text("助手对比", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                if (!initiallyExpanded) TextButton({ expanded = !expanded }, Modifier.testTag("compare_with_assistant")) {
                    Text(if (expanded) "收起" else "选择指标", color = DockColors.Accent)
                } else if (visible.isNotEmpty()) TextButton({ selected = emptyList() }, enabled = !busy) {
                    Text("清空已选")
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (metrics.isEmpty()) Text(
                        "打开任务卡完成核验后，就能在这里对比结果。",
                        color = DockColors.Muted, style = MaterialTheme.typography.bodySmall,
                    ) else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        metrics.forEach { metric ->
                            val duplicateLabel = metrics.count { it.label == metric.label } > 1
                            DockSelectablePill(
                                label = if (duplicateLabel) "${metric.label} · ${metric.key}" else metric.label,
                                selected = metric.id in selected,
                                enabled = !busy,
                                onClick = {
                                    focus.clearFocus()
                                    message = null
                                    selected = if (metric.id in selected) selected - metric.id else selected + metric.id
                                },
                            )
                        }
                    }
                    if (metrics.isNotEmpty()) OutlinedTextField(
                        goal, { goal = it.take(800); message = null },
                        modifier = Modifier.fillMaxWidth().testTag("compare_goal"),
                        placeholder = { Text("也可以说说你最关心什么", color = DockColors.Muted) },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = DockColors.SurfaceSubtle,
                            focusedContainerColor = DockColors.Surface,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBorderColor = DockColors.Text,
                        ),
                        enabled = !busy, maxLines = 3,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    )
                    if (model != null) {
                        if (model.configured == true) Text("推荐时将目标和指标名称发给模型，卡片读数保留在本机。",
                            style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                        Button(
                            onClick = {
                                focus.clearFocus()
                                if (!model.readyToSend()) return@Button
                                busy = true
                                message = null
                                scope.launch {
                                    val input = buildJsonObject {
                                        put("task", modelText(goal))
                                        putJsonArray("metrics") {
                                            metrics.forEachIndexed { index, metric ->
                                                addJsonObject {
                                                    put("id", index + 1)
                                                    put("label", modelText(metric.label).take(90))
                                                }
                                            }
                                        }
                                    }
                                    try {
                                        val reply = requestWorkspaceModel(context, """
                                            为用户的选择目标推荐有用指标，按重要程度排序，最多八项。
                                            只使用输入列出的指标序号，只输出 JSON，例如 {"metrics":[2,1]}。
                                            没有匹配项时返回空数组。
                                        """.trimIndent(), input.toString())
                                        val next = decodeMetricSelection(reply, metrics)
                                        if (next.isEmpty()) message = "没有合适的推荐，可以直接点选上方指标。"
                                        else selected = next
                                    } catch (error: WorkspaceModelException) {
                                        message = error.message
                                    } catch (_: IllegalArgumentException) {
                                        message = "模型回复格式无效，请重试。"
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy && model.configured != null,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("compare_suggest"),
                        ) { Text(when {
                            busy -> "正在推荐"
                            model.configured == false -> "配置模型"
                            else -> "推荐指标"
                        }, fontWeight = FontWeight.SemiBold) }
                        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DockColors.Error) }
                    }
                    if (visible.isNotEmpty()) members.forEach { card ->
                        MemberReadings(card, visible)
                    }
                }
            }
        }
    }
}
