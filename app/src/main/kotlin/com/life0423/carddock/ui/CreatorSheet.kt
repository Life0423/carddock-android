package com.life0423.carddock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.MEITUAN_HISTORY
import com.life0423.carddock.MEITUAN_DELIVERY
import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.data.textReadings
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.core.session.CreationDraft
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.meituanOrderTemplate
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.CAINIAO_EMPTY_TARGET
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.LunchPreferences
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.MeituanOrderTarget
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockCheckCircle
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockSegmentedToggle
import com.life0423.carddock.ui.theme.DockSheetHeader
import kotlinx.coroutines.launch

/** 无法打开来源时允许单独浏览演示，选中具体模板前不改动草稿。 */
private enum class TemplateMenu { All, Examples }

/** 先试运行并核对来源结果，再命名、保存卡片。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CreatorSheet(
    draft: CreationDraft,
    templates: List<TemplateDefinition>,
    actions: PrototypeActions,
    initialMeituan: Boolean = false,
    onWidgetAdded: (String) -> Unit = {},
) {
    val busy = draft.phase.isBusy()
    val canSave = draft.phase == RunPhase.SUCCEEDED && draft.preview != null && draft.title.isNotBlank()
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf<TemplateMenu?>(null) }
    var revising by rememberSaveable { mutableStateOf(false) }
    val preview = draft.preview?.takeIf { !revising && (draft.phase == RunPhase.SUCCEEDED || busy) }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val fieldColors = pickerFieldColors()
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
    var invalidOrderField by rememberSaveable { mutableStateOf<MeituanOrderTarget.Field?>(null) }
    val source = draft.template?.rule?.sourceId
    val readiness = rememberTemplateReadiness()
    val app = if (meituanSelected) readiness?.source(MEITUAN_PACKAGE, manualOrder = route.isBlank())
        else readiness?.source(source)
    val needsApp = !busy && app?.instruction != null
    val installedSinceTrial = draft.phase == RunPhase.NEEDS_USER && app?.resolvesInstallRequest(draft.message) == true
    val widgets = LocalCoverWidgets.current
    val logistics = if (draft.canOfferLogisticsWidget && !meituanSelected && preview == null && !busy) {
        remember(widgets, widgets?.providerRevision, readiness) { widgets?.smallLogisticsProvider() }
    } else null
    // 只有新选模板默认走组件。试运行后即使安装返回才出现组件，也先保留明细，仍允许手动切换。
    val idle = draft.phase == RunPhase.IDLE
    var preferWidget by rememberSaveable(idle) { mutableStateOf(idle) }
    val widgetMode = logistics != null && preferWidget
    val lunchTemplate = draft.template?.takeIf { it.rule.sourceId == LUNCH_SOURCE }
    val waitingForMenu = lunchTemplate != null && draft.phase == RunPhase.RUNNING && draft.preview == null
    val savedLunch = remember(lunchTemplate?.rule?.targetKey) { lunchTemplate?.let { LunchPreferences.fromKey(it.rule.targetKey) } }
    var budget by rememberSaveable(savedLunch?.budget) { mutableStateOf(savedLunch?.budget.orEmpty()) }
    var taste by rememberSaveable(savedLunch?.taste) { mutableStateOf(savedLunch?.taste.orEmpty()) }
    var nearby by rememberSaveable(savedLunch?.nearby) { mutableStateOf(savedLunch?.nearby == true) }
    val preferences = LunchPreferences(budget, taste, nearby)
    val lunchReady = savedLunch == null || preferences.validBudget && preferences.validTaste
    val readingStep = draft.phase == RunPhase.NEEDS_USER && draft.requiresPageReading && lunchReady
    val needsReadingSettings = readingStep && CardDockAccessibilityService.instance == null
    fun editLunch(next: LunchPreferences) {
        budget = next.budget
        taste = next.taste
        nearby = next.nearby
        if (lunchTemplate == null || !next.validBudget || !next.validTaste) return
        val rule = lunchTemplate.rule
        actions.selectTemplate(lunchTemplate.copy(examplePrompt = next.prompt, rule = rule.copy(
            targetKey = next.key, steps = rule.steps.map { if (it is RuleStep.AssertTarget) it.copy(expectedKey = next.key) else it },
        )))
    }
    val cover = when {
        meituanSelected -> TemplateCover.Order
        source == LUNCH_SOURCE || (source == null && "午餐" in draft.prompt && "演示" !in draft.prompt) -> TemplateCover.Lunch
        source == FANQIE_PACKAGE || (source == null && "书架" in draft.prompt && "演示" !in draft.prompt) -> TemplateCover.Books
        source == CAINIAO_PACKAGE -> if (draft.template?.rule?.targetKey == CAINIAO_EMPTY_TARGET) TemplateCover.Empty else TemplateCover.Parcels
        else -> null
    }
    val taskTitle = when {
        meituanSelected -> if (preview == null) "美团订单" else orderType
        draft.template != null -> draft.template?.title
        cover == TemplateCover.Lunch -> cover.title
        cover == TemplateCover.Books -> cover.title
        else -> null
    }
    val subtitle = when {
        widgetMode -> "封面由菜鸟更新"
        preview != null -> "试运行通过"
        needsReadingSettings -> cover?.source
        needsApp -> null
        cover == TemplateCover.Lunch -> "选好菜单后点「读取此页」"
        cover == TemplateCover.Books -> "番茄小说 · 试运行后 25 秒内打开书架"
        cover == TemplateCover.Order -> if (route.isBlank()) "试运行后，1 分钟内展开美团「订单信息」" else "试运行时将按编号打开美团订单"
        cover == TemplateCover.Empty || cover == TemplateCover.Parcels -> "试运行后 20 秒内打开菜鸟「取包裹」"
        source?.startsWith("demo.") == true -> "模拟设备 · 演示数据"
        else -> null
    }
    ModalBottomSheet(
        modifier = Modifier.statusBarsPadding(),
        onDismissRequest = actions.closeCreator,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Surface,
        contentColor = DockColors.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        val focusManager = LocalFocusManager.current
        Column(
            Modifier.fillMaxWidth().heightIn(max = screenHeight * 0.88f).navigationBarsPadding().imePadding(),
        ) {
            CreatorHeader(
                title = taskTitle ?: if (draft.editingCardId == null) "创建任务卡" else "编辑规则",
                subtitle = subtitle, art = cover?.art ?: draft.template?.catalogArt ?: PaperArt.Checklist,
                selectorLabel = if (preview != null) null else if (taskTitle == null) "选择模板" else "更换模板",
                enabled = !busy, onSelect = { focusManager.clearFocus(); choosing = TemplateMenu.All }, onClose = actions.closeCreator,
            )
            HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .testTag("creator_sheet").padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (logistics != null) {
                    DockSegmentedToggle(
                        options = listOf("物流组件", "读取明细"),
                        selectedIndex = if (preferWidget) 0 else 1,
                        onSelect = { preferWidget = it == 0 },
                    )
                }
                if (preview == null && !widgetMode) {
                    if (app != null && (idle || installedSinceTrial)) {
                        Text(
                            app.notice,
                            modifier = Modifier.fillMaxWidth(),
                            color = if (app.instruction != null) DockColors.Text else DockColors.Muted,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (meituanSelected) {
                        DockSegmentedToggle(
                            options = listOf("历史订单", "配送进度"),
                            selectedIndex = if (delivery) 1 else 0,
                            enabled = !busy,
                            onSelect = { idx ->
                                val mode = idx == 1
                                if (delivery != mode) {
                                    delivery = mode
                                    actions.changePrompt(if (mode) MEITUAN_DELIVERY else MEITUAN_HISTORY)
                                }
                            },
                        )
                        TextField(orderNumber, { value ->
                            orderNumber = value.take(48)
                            if (invalidOrderField == MeituanOrderTarget.Field.ORDER_NUMBER) invalidOrderField = null
                            actions.changePrompt(orderType)
                        }, enabled = !busy, singleLine = true, label = { Text("订单号码") },
                            isError = invalidOrderField == MeituanOrderTarget.Field.ORDER_NUMBER,
                            supportingText = if (invalidOrderField == MeituanOrderTarget.Field.ORDER_NUMBER)
                                { { Text("请填写订单详情里的 15 至 30 位数字") } } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors, shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("meituan_number"))
                        TextButton({ showRoute = !showRoute }, enabled = !busy) {
                            Text(if (showRoute) "收起路由编号" else if (route.isNotBlank()) "编辑路由编号" else "填写路由编号（选填）")
                        }
                        if (showRoute) {
                            TextField(route, { value ->
                                route = value.take(32)
                                if (invalidOrderField == MeituanOrderTarget.Field.ROUTE) invalidOrderField = null
                                actions.changePrompt(orderType)
                            }, enabled = !busy, singleLine = true, label = { Text("路由编号（选填）") },
                                isError = invalidOrderField == MeituanOrderTarget.Field.ROUTE,
                                supportingText = if (invalidOrderField == MeituanOrderTarget.Field.ROUTE)
                                    { { Text("请输入 19 位数字，或留空后手动打开订单") } } else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = fieldColors, shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().testTag("meituan_route"))
                        }
                    } else if (savedLunch != null) {
                        var budgetFocused by remember { mutableStateOf(false) }
                        val imeVisible = WindowInsets.isImeVisible
                        var budgetUsedIme by remember(budgetFocused) { mutableStateOf(false) }
                        LaunchedEffect(budgetFocused, imeVisible) {
                            if (budgetFocused && imeVisible) budgetUsedIme = true
                        }
                        val editingBudget = budgetFocused && (imeVisible || !budgetUsedIme)
                        val amount = preferences.budget
                        val budgetError = amount.isNotEmpty() && !preferences.validBudget &&
                            !(editingBudget && (amount == "0" || preferences.copy(budget = amount + "1").validBudget))
                        val groupColors = TextFieldDefaults.colors(
                            focusedContainerColor = DockColors.SurfaceSubtle, unfocusedContainerColor = DockColors.SurfaceSubtle,
                            disabledContainerColor = DockColors.SurfaceSubtle, errorContainerColor = DockColors.SurfaceSubtle,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
                        )
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DockColors.SurfaceSubtle,
                            border = BorderStroke(0.6.dp, DockColors.Outline),
                        ) {
                            Column {
                                TextField(budget, {
                                    budgetUsedIme = imeVisible
                                    editLunch(preferences.copy(budget = it))
                                },
                                    modifier = Modifier.fillMaxWidth().onFocusChanged { budgetFocused = it.isFocused }.testTag("lunch_budget"),
                                    enabled = !busy, singleLine = true, isError = budgetError,
                                    label = { Text("每餐预算", style = MaterialTheme.typography.bodyMedium) },
                                    prefix = { Text("¥", style = MaterialTheme.typography.titleLarge, color = DockColors.Muted) },
                                    textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                    supportingText = if (budgetError) { { Text("请输入 0.01 至 9999.99 元，最多两位小数") } } else null,
                                    colors = groupColors)
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = DockColors.Outline)
                                TextField(taste, { editLunch(preferences.copy(taste = it)) },
                                    modifier = Modifier.fillMaxWidth().testTag("lunch_taste"),
                                    enabled = !busy, singleLine = true, isError = !preferences.validTaste,
                                    label = { Text("口味（选填）", style = MaterialTheme.typography.bodyMedium) },
                                    placeholder = { Text("不限") }, textStyle = MaterialTheme.typography.bodyLarge,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    supportingText = if (!preferences.validTaste) { { Text("最多 30 个字符，不能含有 |") } } else null,
                                    colors = groupColors)
                            }
                        }
                        DockSegmentedToggle(
                            options = listOf("价格优先", "附近优先"),
                            selectedIndex = if (nearby) 1 else 0,
                            enabled = !busy,
                            onSelect = { idx ->
                                val near = idx == 1
                                if (near != nearby) editLunch(preferences.copy(nearby = near))
                            },
                        )
                    } else if (showOptions || draft.template?.id !in setOf("cainiao-empty", "cainiao-summary", "fanqie-finished-unread")) {
                        val promptLabel = when (cover) {
                            TemplateCover.Lunch -> "预算与口味"
                            TemplateCover.Books -> "筛选条件"
                            else -> "任务描述"
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(promptLabel, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
                            TextField(
                                value = draft.prompt,
                                onValueChange = actions.changePrompt,
                                enabled = !busy,
                                placeholder = { Text("例如，查看我的待取快递") },
                                minLines = 2,
                                maxLines = 4,
                                colors = fieldColors, shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().testTag("creator_prompt").semantics { contentDescription = promptLabel },
                            )
                        }
                    }
                    if (!meituanSelected && draft.prompt.isNotBlank()) {
                        Row(Modifier.fillMaxWidth()
                            .clickable(enabled = !busy, role = Role.Button) { showOptions = !showOptions }
                            .semantics { stateDescription = if (showOptions) "已展开" else "已收起" }
                            .heightIn(min = 48.dp).padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(if (draft.template != null) "读取字段与规则" else "规则选项", Modifier.weight(1f),
                                color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                            Icon(if (showOptions) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                null, Modifier.size(20.dp), tint = DockColors.Muted)
                        }
                        if (showOptions) {
                            draft.template?.let { template ->
                                Text("来源 · ${template.rule.sourceId}", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                val fields = template.rule.steps.filterIsInstance<RuleStep.ReadField>()
                                if (draft.editingCardId == null && fields.isNotEmpty()) {
                                    Text("读取字段 · ${fields.joinToString("、") { it.label }}", style = MaterialTheme.typography.bodyMedium)
                                }
                                if (draft.editingCardId != null) fields.forEach { field ->
                                    TextField(field.label, { actions.changeRuleFieldLabel(field.outputKey, it) },
                                        shape = RoundedCornerShape(16.dp),
                                        colors = fieldColors, enabled = !busy, singleLine = true, label = { Text("字段名 · ${field.sourceField}") },
                                        modifier = Modifier.fillMaxWidth().testTag("edit_field_${field.outputKey}"))
                                }
                            }
                            ModelRuleButton(draft, templates, !busy && lunchReady, actions.applyRule)
                        }
                    }
                }
                if (!widgetMode && !installedSinceTrial && lunchReady && !readingStep && !waitingForMenu &&
                    draft.message.isNotBlank() && preview == null) {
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
                    val lunch = draft.template?.rule?.sourceId == LUNCH_SOURCE
                    val fields = preview.textReadings(draft.template?.rule).filterNot { lunch && it.key == "reviewSummary" }
                    DockCardFrame(
                        shape = RoundedCornerShape(16.dp),
                        containerColor = DockColors.SurfaceSubtle,
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            fields.firstOrNull()?.let { first ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(first.label, color = DockColors.Muted, style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = first.value.ifBlank { "未取得" },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DockColors.Text,
                                    )
                                }
                            }
                            if (fields.size > 1) SnapshotFields(fields.drop(1))
                            if (lunch) LunchSourceDetails(preview.fields, draft.template?.rule)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(preview.sourceLabel, color = DockColors.Muted, style = MaterialTheme.typography.labelMedium)
                                Text(formatTimestamp(preview.fetchedAt), color = DockColors.Muted, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "卡片名称",
                            modifier = Modifier.clearAndSetSemantics { },
                            style = MaterialTheme.typography.labelMedium,
                            color = DockColors.Muted,
                        )
                        TextField(
                            value = draft.title,
                            onValueChange = actions.changeTitle,
                            enabled = !busy,
                            placeholder = { Text("输入卡片名称", color = DockColors.Muted.copy(alpha = 0.7f)) },
                            singleLine = true,
                            colors = fieldColors,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("creator_title")
                                .semantics { contentDescription = "卡片名称" },
                        )
                    }
                    TextButton(onClick = { revising = true }, enabled = !busy) { Text("修改任务") }
                    if (draft.editingCardId != null) Text(
                        "确认更新前，卡片保留原规则与上次结果。",
                        color = DockColors.Muted, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val waitingSource = if (draft.phase == RunPhase.RUNNING && draft.preview == null) when (source) {
                    CAINIAO_PACKAGE -> CAINIAO_PACKAGE to "打开菜鸟"
                    FANQIE_PACKAGE -> FANQIE_PACKAGE to "打开番茄小说"
                    else -> null
                } else null
                if (widgetMode && widgets != null) {
                    val scope = rememberCoroutineScope()
                    var saving by remember { mutableStateOf(false) }
                    val add = rememberLogisticsWidgetRequest(widgets, logistics) { widgetId ->
                        saving = true
                        scope.launch {
                            val id = actions.saveWidgetCard(cainiaoSummaryTemplate.id)
                            if (id == null) {
                                widgets.host.deleteAppWidgetId(widgetId)
                                saving = false
                            } else {
                                widgets.bind(id, widgetId)
                                onWidgetAdded(id)
                            }
                        }
                    }
                    Button(
                        onClick = add,
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(if (saving) "正在添加…" else "添加物流组件到卡坞", fontWeight = FontWeight.SemiBold)
                    }
                } else if (needsReadingSettings) {
                    val context = LocalContext.current
                    Text(draft.message, style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
                    Button(
                        onClick = { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("打开无障碍设置", fontWeight = FontWeight.SemiBold) }
                } else if (waitingSource != null) {
                    val (packageName, label) = waitingSource
                    val context = LocalContext.current
                    Button(
                        onClick = { context.packageManager.getLaunchIntentForPackage(packageName)?.let(context::startActivity) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(label, fontWeight = FontWeight.SemiBold) }
                } else if (draft.needsModelApproval && !meituanSelected) {
                    TemplateMatchChoice(
                        onChoose = { focusManager.clearFocus(); choosing = TemplateMenu.All },
                        onConfirm = { focusManager.clearFocus(); actions.confirmTemplateMatch(draft.prompt) },
                    )
                } else if (preview == null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (needsApp && draft.editingCardId == null && draft.sourceKey == null &&
                            templates.any { it.rule.sourceId.startsWith("demo.") }) {
                            TextButton(
                                onClick = { focusManager.clearFocus(); choosing = TemplateMenu.Examples },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("missing_examples"),
                            ) { Text("演示模板") }
                        }
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                revising = false
                                if (meituanSelected) {
                                    val order = MeituanOrderTarget.parse(route, orderNumber, delivery) { field ->
                                        invalidOrderField = field
                                        if (field == MeituanOrderTarget.Field.ROUTE) showRoute = true
                                    } ?: return@Button
                                    val prepared = draft.template?.takeIf { template ->
                                        template.rule.sourceId == MEITUAN_PACKAGE && template.rule.targetKey == order.key
                                    } ?: meituanOrderTemplate(order)
                                    actions.trialPreparedTemplate(prepared)
                                } else actions.trialDraft()
                            },
                            enabled = !busy && lunchReady && (if (meituanSelected) orderNumber.isNotBlank() else draft.prompt.isNotBlank()),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("creator_trial"),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else if (!needsApp && lunchTemplate == null) Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                            Text(
                                when {
                                    waitingForMenu -> "等你选择菜单"
                                    busy -> "正在试运行…"
                                    needsApp -> "检查并试运行"
                                    lunchTemplate != null -> "去美团选菜单"
                                    lunchReady && draft.phase == RunPhase.NEEDS_USER && !readingStep && !installedSinceTrial -> "完成操作后重新试运行"
                                    else -> "试运行并预览"
                                },
                                if (!needsApp && (lunchTemplate == null || busy)) Modifier.padding(start = 8.dp) else Modifier,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (lunchTemplate != null && !busy && !needsApp) Icon(Icons.AutoMirrored.Rounded.ArrowForward, null,
                                Modifier.padding(start = 8.dp).size(18.dp))
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            actions.saveDraft()
                        },
                        enabled = canSave,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("creator_save"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(when {
                            busy -> "正在保存…"
                            draft.editingCardId == null -> "添加到卡坞"
                            else -> "保存修改"
                        }, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    val closePicker = { choosing = null }
    if (choosing != null) ModalBottomSheet(
        onDismissRequest = closePicker,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Surface,
        contentColor = DockColors.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = screenHeight * .78f).navigationBarsPadding().padding(horizontal = 20.dp)) {
            val examplesOnly = choosing == TemplateMenu.Examples
            DockSheetHeader(title = if (examplesOnly) "演示模板" else "选择模板", onClose = closePicker, closeLabel = "关闭模板选择")
            Spacer(Modifier.height(10.dp))
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (examplesOnly) {
                    Text("仅使用演示数据，不会读取你的应用。", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                } else DockCardFrame(shape = RoundedCornerShape(16.dp), containerColor = DockColors.SurfaceSubtle) {
                    TemplateChoice("自定义任务", PaperArt.Checklist, !meituanSelected && draft.template == null, onClose = closePicker) {
                        meituanSelected = false
                        actions.changePrompt("")
                    }
                }
                val (examples, sources) = templates.partition { it.rule.sourceId.startsWith("demo.") }
                val sections = if (examplesOnly) listOf("演示模板" to examples)
                    else listOf("应用模板" to sources, "演示模板" to examples)
                for ((label, group) in sections) {
                    if (label == "演示模板" && group.isEmpty()) continue
                    if (!examplesOnly) Text(label, Modifier.padding(start = 4.dp, top = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                    DockCardFrame(shape = RoundedCornerShape(16.dp), containerColor = DockColors.SurfaceSubtle) {
                        Column {
                            var rowIndex = 0
                            if (label == "应用模板") {
                                TemplateChoice("美团订单", TemplateCover.Order.art, meituanSelected,
                                    Modifier.testTag("creator_meituan"), closePicker,
                                    caption = readiness?.source(MEITUAN_PACKAGE)?.caption ?: TemplateCover.Order.source) {
                                    meituanSelected = true
                                    actions.changePrompt(orderType)
                                }
                                rowIndex++
                            }
                            group.forEach { template ->
                                if (rowIndex > 0) HorizontalDivider(Modifier.padding(start = 62.dp, end = 12.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                // 编辑字段和导入规则都可能保留模板 ID。重选原模板应能还原默认字段。
                                val selected = draft.template == template
                                TemplateChoice(template.title, template.catalogArt,
                                    !meituanSelected && selected, onClose = closePicker,
                                    caption = readiness?.source(template.rule.sourceId)?.caption ?: template.catalogCover?.source) {
                                    meituanSelected = false
                                    actions.selectTemplate(template)
                                }
                                rowIndex++
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateMatchChoice(onChoose: () -> Unit, onConfirm: () -> Unit) {
    val context = LocalContext.current
    var configured by remember { mutableStateOf<Boolean?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(context) {
        error = updateModelSettings { configured = ModelSettings(context).load() != null }
    }
    Text(
        error ?: when (configured) {
            true -> "本机没有完全匹配的模板。可将上面的任务描述和模板目录发送给已配置的模型，匹配后由你确认试运行。"
            false -> "本机没有完全匹配的模板。描述已保留，可手动选择模板，或在「我的」配置模型。"
            null -> "正在检查本机模型设置…"
        },
        style = MaterialTheme.typography.bodyMedium,
        color = if (error == null) DockColors.Muted else DockColors.Error,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (configured == true) {
            TextButton(onClick = onChoose, modifier = Modifier.heightIn(min = 48.dp)) { Text("手动选择") }
        }
        Button(
            onClick = if (configured == true) onConfirm else onChoose,
            enabled = configured != null || error != null,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("template_match_choice"),
            shape = RoundedCornerShape(12.dp),
        ) { Text(if (configured == true) "发送给模型匹配" else "选择本机模板", fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun TemplateChoice(title: String, art: PaperArt, selected: Boolean,
    modifier: Modifier = Modifier, onClose: () -> Unit, caption: String? = null, onSelect: () -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onClose(); if (!selected) onSelect() }
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaperPicture(art, Modifier.size(38.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = DockColors.Text)
            if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        }
        DockCheckCircle(checked = selected)
    }
}

@Composable
private fun CreatorHeader(
    title: String,
    subtitle: String?,
    art: PaperArt,
    selectorLabel: String?,
    enabled: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        Modifier.padding(start = 20.dp, end = 16.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PaperPicture(art, Modifier.size(44.dp))
        Box(Modifier.weight(1f)) {
            val trigger = if (selectorLabel == null) Modifier else Modifier.testTag("creator_templates")
                .clickable(enabled = enabled, role = Role.Button, onClickLabel = selectorLabel, onClick = onSelect)
            Column(trigger.heightIn(min = 44.dp), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = DockColors.Text,
                    )
                    if (selectorLabel != null) Icon(Icons.Rounded.ArrowDropDown, null,
                        tint = DockColors.Muted, modifier = Modifier.size(20.dp))
                }
                val detail = subtitle ?: selectorLabel
                if (detail != null) Text(detail, color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Surface(
            onClick = onClose,
            modifier = Modifier.size(34.dp).testTag("creator_close"),
            shape = CircleShape,
            color = DockColors.SurfaceSubtle,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭创建；正在试运行时会取消", Modifier.size(18.dp), tint = DockColors.Muted)
            }
        }
    }
}
