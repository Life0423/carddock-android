package com.life0423.carddock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.life0423.carddock.platform.CardDockAccessibilityService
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
import com.life0423.carddock.platform.LunchPreferences
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.MeituanOrderTarget
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockCheckCircle
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockSegmentedToggle
import com.life0423.carddock.ui.theme.DockSheetHeader
import kotlinx.coroutines.launch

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
    var readingGuide by remember { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var revising by rememberSaveable { mutableStateOf(false) }
    val preview = draft.preview?.takeIf { !revising && (draft.phase == RunPhase.SUCCEEDED || busy) }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = DockColors.SurfaceSubtle,
        unfocusedBorderColor = DockColors.Outline,
        focusedContainerColor = DockColors.Surface,
        focusedBorderColor = DockColors.Text,
        cursorColor = DockColors.Text,
        focusedLabelColor = DockColors.Text,
        unfocusedLabelColor = DockColors.Muted,
    )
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
    val widgets = LocalCoverWidgets.current
    val parcelTemplate = draft.template?.takeIf { it.id == "cainiao-summary" && !meituanSelected &&
        draft.editingCardId == null && draft.sourceKey == null && preview == null && !busy }
    val logistics = if (parcelTemplate != null) remember(widgets, widgets?.providerRevision) { widgets?.smallLogisticsProvider() } else null
    var preferWidget by rememberSaveable { mutableStateOf(true) }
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
        meituanSelected -> if (preview == null) "外卖订单" else orderType
        draft.template != null -> draft.template?.title
        cover == TemplateCover.Lunch -> cover.title
        cover == TemplateCover.Books -> cover.title
        else -> null
    }
    val subtitle = when {
        widgetMode -> "封面由菜鸟更新"
        preview != null -> null
        needsReadingSettings -> cover?.source
        waitingForMenu -> "选好菜单后点「读取此页」"
        cover == TemplateCover.Books -> "番茄小说 · 试运行后 25 秒内打开书架"
        cover == TemplateCover.Order -> if (route.isBlank()) "试运行后，1 分钟内展开美团「订单信息」" else "试运行时将按编号打开美团订单"
        cover == TemplateCover.Empty || cover == TemplateCover.Parcels -> "试运行后 20 秒内打开菜鸟「取包裹」"
        source?.startsWith("demo.") == true -> "演示数据"
        else -> null
    }
    val context = LocalContext.current
    if (readingGuide) ReadingPermission(false, { readingGuide = false }) {
        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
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
                title = if (preview != null) "卡片预览" else taskTitle ?: if (draft.editingCardId == null) "自定义建卡" else "编辑规则",
                subtitle = subtitle, cover = cover, kind = draft.template?.kind,
                selectorLabel = if (preview != null) null else if (taskTitle == null) "选择模板" else "更换模板",
                enabled = !busy, onSelect = { focusManager.clearFocus(); choosing = true }, onClose = actions.closeCreator,
            )
            HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline.copy(alpha = 0.7f))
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
                                    if (draft.title == orderType) actions.changeTitle("")
                                }
                            },
                        )
                        OutlinedTextField(orderNumber, { value ->
                            orderNumber = value.take(48)
                            if (invalidOrderField == MeituanOrderTarget.Field.ORDER_NUMBER) invalidOrderField = null
                            actions.changePrompt(orderType)
                        }, enabled = !busy, singleLine = true, label = { Text("订单号码") },
                            isError = invalidOrderField == MeituanOrderTarget.Field.ORDER_NUMBER,
                            supportingText = if (invalidOrderField == MeituanOrderTarget.Field.ORDER_NUMBER)
                                { { Text("请填写订单详情里的 15 至 30 位数字") } } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors, shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("meituan_number"))
                        TextButton({ showRoute = !showRoute }, enabled = !busy) {
                            Text(if (showRoute) "收起路由编号" else if (route.isNotBlank()) "编辑路由编号" else "填写路由编号（选填）")
                        }
                        if (showRoute) {
                            OutlinedTextField(route, { value ->
                                route = value.take(32)
                                if (invalidOrderField == MeituanOrderTarget.Field.ROUTE) invalidOrderField = null
                                actions.changePrompt(orderType)
                            }, enabled = !busy, singleLine = true, label = { Text("路由编号（选填）") },
                                isError = invalidOrderField == MeituanOrderTarget.Field.ROUTE,
                                supportingText = if (invalidOrderField == MeituanOrderTarget.Field.ROUTE)
                                    { { Text("请输入 19 位数字，或留空后手动打开订单") } } else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = fieldColors, shape = RoundedCornerShape(12.dp),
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
                            Row {
                                TextField(budget, {
                                    budgetUsedIme = imeVisible
                                    editLunch(preferences.copy(budget = it))
                                },
                                    modifier = Modifier.weight(1f).onFocusChanged { budgetFocused = it.isFocused }.testTag("lunch_budget"),
                                    enabled = !busy, singleLine = true, isError = budgetError,
                                    label = { Text("每餐预算", style = MaterialTheme.typography.bodyMedium) },
                                    prefix = { Text("¥", style = MaterialTheme.typography.titleLarge, color = DockColors.Muted) },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                    supportingText = if (budgetError) { { Text("请输入 0.01 至 9999.99 元，最多两位小数") } } else null,
                                    colors = groupColors)
                                TextField(taste, { editLunch(preferences.copy(taste = it)) },
                                    modifier = Modifier.weight(1f).testTag("lunch_taste"),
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
                            else -> if (draft.template == null) "想查什么？" else "查询内容"
                        }
                        // 演示模板头部已标明演示数据，仅在选中演示模板时剥离重复的「演示：」前缀，避免用户手动键入时被误清。
                        val demoPrompt = source?.startsWith("demo.") == true
                        val shownPrompt = if (demoPrompt) draft.prompt.removePrefix("演示：") else draft.prompt
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(promptLabel, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
                            OutlinedTextField(
                                value = shownPrompt,
                                onValueChange = { next ->
                                    actions.changePrompt(if (demoPrompt && next.isNotBlank()) "演示：${next.removePrefix("演示：")}" else next)
                                },
                                enabled = !busy,
                                placeholder = { Text("例如，查看我的待取快递") },
                                minLines = 2,
                                maxLines = 4,
                                colors = fieldColors, shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("creator_prompt").semantics { contentDescription = promptLabel },
                            )
                        }
                    }
                    if (!meituanSelected && draft.prompt.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DockColors.SurfaceSubtle,
                            border = BorderStroke(0.6.dp, DockColors.Outline),
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable(enabled = !busy, role = Role.Button) { showOptions = !showOptions }
                                        .semantics { stateDescription = if (showOptions) "已展开" else "已收起" }
                                        .heightIn(min = 46.dp).padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (draft.template != null) "读取内容" else "规则选项",
                                        Modifier.weight(1f),
                                        color = DockColors.Text,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Icon(
                                        if (showOptions) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        null, Modifier.size(20.dp), tint = DockColors.Muted,
                                    )
                                }
                                if (showOptions) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        draft.template?.let { template ->
                                            val fields = template.rule.steps.filterIsInstance<RuleStep.ReadField>()
                                            val required = template.rule.steps.filterIsInstance<RuleStep.RequireField>()
                                                .mapTo(mutableSetOf()) { it.outputKey }
                                            if (draft.editingCardId == null && fields.isNotEmpty()) {
                                                // 读取项只读，按规则要求分组展示，避免看起来像多选按钮。
                                                val groups = fields.groupBy { it.outputKey in required }
                                                for (mandatory in listOf(true, false)) {
                                                    val group = groups[mandatory] ?: continue
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                                        Text(if (mandatory) "必读" else "可选", color = DockColors.Muted,
                                                            style = MaterialTheme.typography.bodyMedium)
                                                        Text(group.joinToString("、") { it.label }, Modifier.weight(1f),
                                                            style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
                                                    }
                                                }
                                            }
                                            if (draft.editingCardId != null) fields.forEach { field ->
                                                OutlinedTextField(
                                                    field.label,
                                                    { actions.changeRuleFieldLabel(field.outputKey, it) },
                                                    colors = fieldColors,
                                                    enabled = !busy,
                                                    singleLine = true,
                                                    label = { Text("显示名称") },
                                                    modifier = Modifier.fillMaxWidth().testTag("edit_field_${field.outputKey}"),
                                                )
                                            }
                                        }
                                        ModelRuleButton(draft, templates, !busy && lunchReady, actions.applyRule)
                                    }
                                }
                            }
                        }
                    }
                }
                if (!widgetMode && lunchReady && !readingStep && !waitingForMenu && draft.message.isNotBlank() && preview == null) {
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
                    val fields = if (lunch) preview.fields.filterNot { it.key == "photo" || it.key == "reviewSummary" } else preview.fields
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
                                        style = MaterialTheme.typography.headlineMedium,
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
                    OutlinedTextField(
                        value = draft.title,
                        onValueChange = actions.changeTitle,
                        enabled = !busy,
                        label = { Text("卡片名称") },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("creator_title")
                            .semantics { contentDescription = "卡片名称" },
                    )
                    if (draft.editingCardId != null) Text(
                        "确认更新前，卡片保留原规则与上次结果。",
                        color = DockColors.Muted, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline.copy(alpha = 0.7f))
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val waitingSource = if (draft.phase == RunPhase.RUNNING && draft.preview == null) when (source) {
                    CAINIAO_PACKAGE -> CAINIAO_PACKAGE to "打开菜鸟"
                    FANQIE_PACKAGE -> FANQIE_PACKAGE to "打开番茄小说"
                    else -> null
                } else null
                if (widgetMode && widgets != null && logistics != null && parcelTemplate != null) {
                    val scope = rememberCoroutineScope()
                    var saving by remember { mutableStateOf(false) }
                    val add = rememberLogisticsWidgetRequest(widgets, logistics) { widgetId ->
                        saving = true
                        scope.launch {
                            val id = actions.saveWidgetCard(parcelTemplate.id)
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
                        Text(if (saving) "正在添加…" else "添加物流组件到空间", fontWeight = FontWeight.SemiBold)
                    }
                } else if (needsReadingSettings) {
                    Text(draft.message, style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
                    Button(
                        onClick = { readingGuide = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("开启页面读取", fontWeight = FontWeight.SemiBold) }
                } else if (waitingSource != null) {
                    val (packageName, label) = waitingSource
                    Button(
                        onClick = { context.packageManager.getLaunchIntentForPackage(packageName)?.let(context::startActivity) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(label, fontWeight = FontWeight.SemiBold) }
                } else if (preview == null) {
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
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("creator_trial"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else if (lunchTemplate == null) Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                        Text(
                            when {
                                waitingForMenu -> "等你选择菜单"
                                busy -> "正在试运行…"
                                lunchTemplate != null -> "去美团选菜单"
                                lunchReady && draft.phase == RunPhase.NEEDS_USER && !readingStep -> "完成操作后重新试运行"
                                else -> "试运行并预览"
                            },
                            if (lunchTemplate == null || busy) Modifier.padding(start = 8.dp) else Modifier,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (lunchTemplate != null && !busy) Icon(Icons.AutoMirrored.Rounded.ArrowForward, null,
                            Modifier.padding(start = 8.dp).size(18.dp))
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { revising = true },
                            enabled = !busy,
                            modifier = Modifier.weight(0.7f).heightIn(min = 52.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                        ) {
                            Text("修改", color = DockColors.Text, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                actions.saveDraft()
                            },
                            enabled = canSave,
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("creator_save"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(when {
                                busy -> "正在保存…"
                                draft.editingCardId == null -> "保存到空间"
                                else -> "保存修改"
                            }, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
    val closePicker = { choosing = false }
    if (choosing) ModalBottomSheet(
        onDismissRequest = closePicker,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Surface,
        contentColor = DockColors.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = screenHeight * .78f).navigationBarsPadding().padding(horizontal = 20.dp)) {
            DockSheetHeader(title = "选择模板", onClose = closePicker, closeLabel = "关闭模板选择")
            Spacer(Modifier.height(10.dp))
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DockCardFrame(shape = RoundedCornerShape(16.dp), containerColor = DockColors.SurfaceSubtle) {
                    TemplateChoice("自定义建卡", null, null, !meituanSelected && draft.template == null, Modifier.testTag("creator_custom"), onClose = closePicker) {
                        meituanSelected = false
                        actions.changePrompt("")
                        if (draft.title == draft.template?.title || draft.title == orderType) actions.changeTitle("")
                    }
                }
                val (examples, sources) = templates.partition { it.rule.sourceId.startsWith("demo.") }
                var demoOpen by rememberSaveable { mutableStateOf(source?.startsWith("demo.") == true) }
                for ((label, group) in listOf("应用模板" to sources, "演示模板" to examples)) {
                    if (label == "演示模板") {
                        if (group.isEmpty()) continue
                        Row(Modifier.fillMaxWidth().clickable { demoOpen = !demoOpen }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(if (demoOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                if (demoOpen) "收起" else "展开")
                        }
                        if (!demoOpen) continue
                    }
                    DockCardFrame(shape = RoundedCornerShape(16.dp), containerColor = DockColors.SurfaceSubtle) {
                        Column {
                            var rowIndex = 0
                            if (label == "应用模板") {
                                TemplateChoice("外卖订单", TemplateCover.Order, null, meituanSelected,
                                    Modifier.testTag("creator_meituan"), closePicker) {
                                    meituanSelected = true
                                    actions.changePrompt(orderType)
                                    if (draft.title == draft.template?.title) actions.changeTitle("")
                                }
                                rowIndex++
                            }
                            group.forEach { template ->
                                if (rowIndex > 0) HorizontalDivider(Modifier.padding(start = 62.dp, end = 12.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                TemplateChoice(template.title, template.catalogCover, template.kind,
                                    !meituanSelected && draft.template?.id == template.id, onClose = closePicker) {
                                    meituanSelected = false
                                    if (draft.title == draft.template?.title || draft.title == orderType) actions.changeTitle("")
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
private fun TemplateChoice(title: String, cover: TemplateCover?, kind: TemplateKind?, selected: Boolean,
    modifier: Modifier = Modifier, onClose: () -> Unit, onSelect: () -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onClose(); if (!selected) onSelect() }
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (cover == null) KindIcon(kind, Modifier.size(38.dp)) else Surface(shape = RoundedCornerShape(10.dp), color = cover.paper) {
            TemplateIllustration(cover, Modifier.size(38.dp).padding(5.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = DockColors.Text)
            if (cover != null) Text(cover.source, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
        }
        if (selected) DockCheckCircle(checked = true)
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
) {
    Row(
        Modifier.padding(start = 20.dp, end = 16.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (cover != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = cover.paper,
                border = BorderStroke(0.6.dp, DockColors.Outline),
            ) {
                TemplateIllustration(cover, Modifier.size(44.dp).padding(5.dp))
            }
        } else KindIcon(kind, Modifier.size(40.dp))
        Box(Modifier.weight(1f)) {
            val trigger = if (selectorLabel == null) Modifier else Modifier.testTag("creator_templates")
                .clickable(enabled = enabled, role = Role.Button, onClickLabel = selectorLabel, onClick = onSelect)
            Column(trigger.heightIn(min = 44.dp), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = DockColors.Text,
                    )
                    if (selectorLabel != null) Icon(Icons.Rounded.ArrowDropDown, null,
                        tint = DockColors.Muted, modifier = Modifier.size(20.dp))
                }
                if (subtitle != null) Text(subtitle, color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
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
