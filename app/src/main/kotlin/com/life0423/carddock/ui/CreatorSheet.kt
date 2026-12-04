package com.life0423.carddock.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.life0423.carddock.MEITUAN_HISTORY
import com.life0423.carddock.MEITUAN_DELIVERY
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.session.CreationDraft
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.meituanOrderTemplate
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.CAINIAO_EMPTY_TARGET
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.MeituanOrderTarget
import com.life0423.carddock.ui.theme.DockColors

/** 先试运行并核对来源结果，再命名、保存卡片。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreatorSheet(
    draft: CreationDraft,
    templates: List<TemplateDefinition>,
    actions: PrototypeActions,
    initialMeituan: Boolean = false,
    onCardCreated: (String) -> Unit = {},
) {
    val busy = draft.phase.isBusy()
    val canSave = draft.phase == RunPhase.SUCCEEDED && draft.preview != null && draft.title.isNotBlank()
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var revising by rememberSaveable { mutableStateOf(false) }
    val preview = draft.preview?.takeIf { !revising && (draft.phase == RunPhase.SUCCEEDED || busy) }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val focusManager = LocalFocusManager.current
    val savedOrder = remember {
        draft.template?.rule?.takeIf { it.sourceId == MEITUAN_PACKAGE }
            ?.let { MeituanOrderTarget.fromKey(it.targetKey) }
    }
    var meituanSelected by rememberSaveable { mutableStateOf(initialMeituan || savedOrder != null) }
    var route by rememberSaveable { mutableStateOf(savedOrder?.route.orEmpty()) }
    var orderNumber by rememberSaveable { mutableStateOf(savedOrder?.orderNumber.orEmpty()) }
    var delivery by rememberSaveable { mutableStateOf(savedOrder?.delivery == true) }
    var showRoute by rememberSaveable { mutableStateOf(route.isNotEmpty()) }
    val orderType = if (delivery) MEITUAN_DELIVERY else MEITUAN_HISTORY
    val order = if (meituanSelected) MeituanOrderTarget.parse(route, orderNumber, delivery) else null
    val source = draft.template?.rule?.sourceId
    val cover = when {
        meituanSelected -> TemplateCover.Order
        source == LUNCH_SOURCE || (source == null && "午餐" in draft.prompt && "演示" !in draft.prompt) -> TemplateCover.Lunch
        source == FANQIE_PACKAGE || (source == null && "书架" in draft.prompt && "演示" !in draft.prompt) -> TemplateCover.Books
        source == CAINIAO_PACKAGE -> if (draft.template?.rule?.targetKey == CAINIAO_EMPTY_TARGET) TemplateCover.Empty else TemplateCover.Parcels
        else -> null
    }
    val taskTitle = when {
        meituanSelected -> orderType
        draft.template != null -> draft.template?.title
        cover == TemplateCover.Lunch -> cover.title
        cover == TemplateCover.Books -> cover.title
        else -> null
    }
    val directCreate = draft.fromSpacePicker
    val runHint = if (directCreate) "开始运行" else "试运行"
    val subtitle = when {
        preview != null -> "试运行通过"
        cover == TemplateCover.Lunch -> "美团外卖 · ${runHint}后 25 秒内打开菜单"
        cover == TemplateCover.Books -> "番茄小说 · ${runHint}后 25 秒内打开书架"
        cover == TemplateCover.Order -> if (delivery) "读取订单状态、预计送达和骑手距离" else "读取这笔订单的状态"
        cover == TemplateCover.Empty || cover == TemplateCover.Parcels -> "${runHint}后 20 秒内打开菜鸟「取包裹」"
        source?.startsWith("demo.") == true -> "模拟设备 · 演示数据"
        else -> null
    }
    ModalBottomSheet(
        onDismissRequest = actions.closeCreator,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Surface,
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = screenHeight * 0.87f).imePadding(),
        ) {
            CreatorHeader(
                title = taskTitle ?: if (draft.editingCardId == null) "创建任务卡" else "编辑规则",
                subtitle = subtitle, cover = cover, kind = draft.template?.kind,
                selectorLabel = if (preview != null) null else if (taskTitle == null) "选择模板" else "更换模板",
                enabled = !busy, onSelect = { choosing = true }, onClose = actions.closeCreator,
            ) {
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    DropdownMenuItem(text = { Text("自定义任务") }, onClick = {
                        choosing = false
                        meituanSelected = false
                        actions.changePrompt("")
                        if (draft.title == draft.template?.title || draft.title == orderType) actions.changeTitle("")
                    })
                    DropdownMenuItem(text = { Text("美团订单") }, modifier = Modifier.testTag("creator_meituan"), onClick = {
                        choosing = false
                        meituanSelected = true
                        actions.changePrompt(orderType)
                        if (draft.title == draft.template?.title) actions.changeTitle("")
                    })
                    templates.forEach { template ->
                        DropdownMenuItem(text = {
                            Text(if (template.rule.sourceId.startsWith("demo.")) "${template.title} · 演示" else template.title)
                        }, onClick = {
                            choosing = false
                            meituanSelected = false
                            if (draft.title == draft.template?.title || draft.title == orderType) actions.changeTitle("")
                            actions.changePrompt(template.examplePrompt)
                            actions.applyRule(template)
                        })
                    }
                }
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .testTag("creator_sheet").padding(horizontal = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (preview == null) {
                    if (meituanSelected) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (mode in listOf(false, true)) {
                                val title = if (mode) MEITUAN_DELIVERY else MEITUAN_HISTORY
                                FilterChip(delivery == mode, {
                                    if (delivery != mode) {
                                        delivery = mode
                                        actions.changePrompt(title)
                                        if (draft.title == orderType) actions.changeTitle("")
                                    }
                                }, label = { Text(title) }, enabled = !busy)
                            }
                        }
                        Text("试运行会打开美团。没有路由编号时，请在一分钟内打开该笔订单并展开「订单信息」。", color = DockColors.Muted,
                            style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(orderNumber, { value ->
                            orderNumber = value.take(48)
                            actions.changePrompt(orderType)
                        }, enabled = !busy, singleLine = true, label = { Text("订单详情中的完整订单号码") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("meituan_number"))
                        TextButton({ showRoute = !showRoute }, enabled = !busy) {
                            Text(if (showRoute) "收起路由编号" else "填写路由编号（选填）")
                        }
                        if (showRoute) {
                            OutlinedTextField(route, { value ->
                                route = value.take(32)
                                actions.changePrompt(orderType)
                            }, enabled = !busy, singleLine = true, label = { Text("路由编号（选填，19 位 oid）") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().testTag("meituan_route"))
                        }
                    } else if (showOptions || draft.template?.id !in setOf("cainiao-empty", "cainiao-summary", "fanqie-finished-unread")) {
                        OutlinedTextField(
                            value = draft.prompt,
                            onValueChange = actions.changePrompt,
                            enabled = !busy,
                            label = { Text(when (cover) {
                                TemplateCover.Lunch -> "预算与口味"
                                TemplateCover.Books -> "筛选条件"
                                else -> "任务描述"
                            }) },
                            placeholder = { Text("例如：查看我的待取快递") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("creator_prompt"),
                        )
                    }
                    draft.template?.let { ShoppingRuleOptions(it, !busy, actions.applyRule) }
                    if (!busy && (showOptions || draft.prompt.startsWith("打开"))) LocalAppPicker { selected ->
                        actions.changePrompt(selected.examplePrompt)
                        actions.applyRule(selected)
                    }
                    if (draft.phase == RunPhase.NEEDS_USER && cover != null &&
                        com.life0423.carddock.platform.CardDockAccessibilityService.instance == null) {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        TextButton({ context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                            Text("打开无障碍设置")
                        }
                    }
                    if (!meituanSelected && draft.prompt.isNotBlank()) {
                        TextButton({ showOptions = !showOptions }, enabled = !busy) {
                            Text(if (showOptions) "收起" else if (draft.template != null) "读取字段与规则" else "规则选项")
                        }
                        if (showOptions) {
                            draft.template?.let { template ->
                                Text("来源 · ${template.rule.sourceId}", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                val fields = template.rule.steps.filterIsInstance<RuleStep.ReadField>()
                                if (draft.editingCardId == null && fields.isNotEmpty()) {
                                    Text("读取字段 · ${fields.joinToString("、") { it.label }}", style = MaterialTheme.typography.bodyMedium)
                                }
                                if (draft.editingCardId != null) fields.forEach { field ->
                                    OutlinedTextField(field.label, { actions.changeRuleFieldLabel(field.outputKey, it) },
                                        enabled = !busy, singleLine = true, label = { Text("字段名 · ${field.sourceField}") },
                                        modifier = Modifier.fillMaxWidth().testTag("edit_field_${field.outputKey}"))
                                }
                            }
                            ModelRuleButton(draft, templates, !busy, actions.applyRule)
                        }
                    }
                }
                if (draft.message.isNotBlank() && preview == null) {
                    Text(
                        draft.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when (draft.phase) {
                            RunPhase.FAILED -> DockColors.Error
                            RunPhase.SUCCEEDED -> DockColors.Mint
                            else -> DockColors.Amber
                        },
                        modifier = Modifier.testTag("creator_message"),
                    )
                }
                if (preview != null) {
                    Surface(color = DockColors.Background, shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = DockColors.Mint, modifier = Modifier.size(20.dp))
                                Text("卡片预览", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            if (draft.template?.rule?.sourceId == LUNCH_SOURCE) {
                                SnapshotFields(preview.fields.filterNot { it.key == "photo" || it.key == "reviewSummary" })
                                LunchSourceDetails(preview.fields, draft.template?.rule)
                            } else SnapshotFields(preview.fields)
                            Text("采集于 ${formatTimestamp(preview.fetchedAt)}", style = MaterialTheme.typography.labelSmall)
                            Text(preview.sourceLabel, color = DockColors.Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    OutlinedTextField(
                        value = draft.title,
                        onValueChange = actions.changeTitle,
                        enabled = !busy,
                        label = { Text("卡片名称") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("creator_title"),
                    )
                    TextButton(onClick = { revising = true }, enabled = !busy) { Text("修改任务") }
                    Text(
                        if (draft.editingCardId != null) "确认更新前，卡片保留原规则与上次结果。"
                        else "保存后，刷新会直接运行已核验的规则。",
                        color = DockColors.Muted, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp)) {
                if (preview == null) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            revising = false
                            if (meituanSelected) order?.let {
                                val prepared = draft.template?.takeIf { template ->
                                    template.rule.sourceId == MEITUAN_PACKAGE && template.rule.targetKey == it.key
                                } ?: meituanOrderTemplate(it)
                                if (directCreate) actions.createAndRunTemplate(prepared, onCardCreated)
                                else actions.trialPreparedTemplate(prepared)
                            }
                            else if (directCreate) actions.createAndRunTemplate(draft.template, onCardCreated)
                            else actions.trialDraft()
                        },
                        enabled = !busy && (if (meituanSelected) order != null else draft.prompt.isNotBlank()),
                        modifier = Modifier.fillMaxWidth().testTag("creator_trial"),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                        Text(
                            when {
                                busy && directCreate -> "正在创建…"
                                directCreate -> "创建并运行"
                                busy -> "正在试运行…"
                                draft.phase == RunPhase.NEEDS_USER -> "完成操作后重新试运行"
                                else -> "试运行并预览"
                            },
                            Modifier.padding(start = 8.dp),
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            actions.saveDraft()
                        },
                        enabled = canSave,
                        modifier = Modifier.fillMaxWidth().testTag("creator_save"),
                    ) {
                        Text(if (draft.editingCardId == null) "确认，保存到空间" else "确认，更新这张卡")
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatorHeader(
    title: String,
    subtitle: String?,
    cover: TemplateCover?,
    kind: TemplateKind?,
    selectorLabel: String?,
    enabled: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    menu: @Composable () -> Unit,
) {
    Row(
        Modifier.padding(start = 22.dp, end = 12.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (cover != null) {
            Surface(shape = RoundedCornerShape(14.dp), color = cover.paper) {
                TemplateIllustration(cover, Modifier.size(46.dp).padding(5.dp))
            }
        } else KindIcon(kind)
        Box(Modifier.weight(1f)) {
            val trigger = if (selectorLabel == null) Modifier else Modifier.testTag("creator_templates")
                .clickable(enabled = enabled, role = Role.Button, onClickLabel = selectorLabel, onClick = onSelect)
            Column(trigger.heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f, fill = false), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (selectorLabel != null) Icon(Icons.Rounded.ArrowDropDown, selectorLabel,
                        tint = DockColors.Muted, modifier = Modifier.size(22.dp))
                }
                val detail = subtitle ?: selectorLabel
                if (detail != null) Text(detail, color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            menu()
        }
        IconButton(onClick = onClose, modifier = Modifier.testTag("creator_close")) {
            Icon(Icons.Rounded.Close, contentDescription = "关闭创建")
        }
    }
}
