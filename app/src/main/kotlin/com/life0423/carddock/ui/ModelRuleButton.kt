package com.life0423.carddock.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.ai.WorkspaceModelException
import com.life0423.carddock.ai.generateRule
import com.life0423.carddock.ai.requestWorkspaceModel
import com.life0423.carddock.data.SkillFile
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.LunchPreferences
import com.life0423.carddock.platform.lunchTemplate
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.core.session.CreationDraft
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

@Composable
internal fun ModelRuleButton(draft: CreationDraft, catalog: List<TemplateDefinition>, enabled: Boolean, apply: (TemplateDefinition) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var proposed by remember(draft) { mutableStateOf<TemplateDefinition?>(null) }
    var error by remember(draft) { mutableStateOf<String?>(null) }
    val current by rememberUpdatedState(draft)
    val repair = draft.template != null && draft.phase in listOf(RunPhase.FAILED, RunPhase.NEEDS_USER)
    var correction by remember(draft) { mutableStateOf("") }
    if (repair) OutlinedTextField(
        value = correction,
        onValueChange = { correction = it.take(500) },
        enabled = enabled && !busy,
        label = { Text("希望修复哪个字段？") },
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = DockColors.SurfaceSubtle,
            focusedContainerColor = DockColors.Surface,
            unfocusedBorderColor = DockColors.Outline,
            focusedBorderColor = DockColors.Text,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    TextButton({
        busy = true; error = null
        scope.launch {
            try {
                val original = draft.template
                val options = if (original == null)
                    catalog.filter { it.rule.sourceId != LUNCH_SOURCE && (!it.rule.sourceId.startsWith("demo.") || "演示" in draft.prompt) } +
                        listOfNotNull(LunchPreferences.fromDemand(draft.prompt)?.takeIf { catalog.any { t -> t.rule.sourceId == LUNCH_SOURCE } }?.let(::lunchTemplate))
                else listOf(original)
                val requested = if (repair) "${draft.prompt}\n修复要求：$correction\n当前显示字段：" +
                    original?.rule?.steps.orEmpty().filterIsInstance<RuleStep.ReadField>().joinToString("、") { it.label }
                else draft.prompt
                val available = original?.let { SkillFile.portableTemplate(it.rule, catalog) }
                val result = generateRule(requested, options, repair, available) { instruction, input ->
                    requestWorkspaceModel(context, instruction, input)
                }
                if (current == draft) proposed = result
            } catch (e: WorkspaceModelException) { error = e.message }
            catch (_: SerializationException) { error = "模型返回的规则格式无法读取。" }
            catch (e: IllegalArgumentException) { error = e.message }
            finally { busy = false }
        }
    }, enabled = enabled && !busy && draft.prompt.isNotBlank()) {
        Text(if (busy) "模型正在编排…" else if (repair) "用模型修复规则" else "用模型编排字段")
    }
    error?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
    proposed?.let { template ->
        val required = template.rule.steps.filterIsInstance<RuleStep.RequireField>().map { it.outputKey }
        val fields = template.rule.steps.filterIsInstance<RuleStep.ReadField>().joinToString("\n") {
            "${it.label} ← ${it.sourceField}" + if (it.outputKey in required) " · 必填" else ""
        }
        DockDialog(
            onDismissRequest = { proposed = null },
            title = "核对模型规则",
            message = "${template.title}\n$fields",
            confirmText = "采用到草稿",
            dismissText = "放弃",
            onConfirm = { proposed = null; apply(template) },
        )
    }
}
