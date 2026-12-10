package com.life0423.carddock.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.life0423.carddock.ai.comparisonMetrics
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.mika.NativeLiveCover
import com.life0423.carddock.platform.mika.nativePreviewUnavailableReason
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockMotion
import com.life0423.carddock.ui.theme.DockSheetHeader
import com.life0423.carddock.ui.theme.DockSwitch
import com.life0423.carddock.ui.theme.dockSharedContainer
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 卡片 / 对比组全屏详情容器：
 * - 支持 `sharedBounds` 共享元素边界衔接首页卡片；
 * - 顶部握把与标题栏支持顺滑下拉手势收起（跟手缩放 + 超过阈值关闭，否则物理弹簧回弹）。
 */
@Composable
internal fun PreviewWindow(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {},
    closeLabel: String = "返回",
    sharedKey: String? = null,
    compactHeader: Boolean = false,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onBack)
    val dragOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val dismissThresholdPx = with(LocalDensity.current) { 112.dp.toPx() }
    val sharedMod = if (sharedKey != null) Modifier.dockSharedContainer(sharedKey) else Modifier

    val dragScale = (1f - (dragOffset.value / 1600f).coerceIn(0f, 0.08f))
    val dragCorner = (dragOffset.value / 12f).coerceIn(0f, 28f).dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(sharedMod)
            .graphicsLayer {
                translationY = dragOffset.value
                scaleX = dragScale
                scaleY = dragScale
            }
            .clip(RoundedCornerShape(dragCorner))
            .background(DockColors.Background)
            .statusBarsPadding(),
    ) {
        // 顶部下拉手势区（极简握把 + 标题栏）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(onBack) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { _, amount ->
                            val next = (dragOffset.value + amount).coerceAtLeast(0f)
                            scope.launch { dragOffset.snapTo(next) }
                        },
                        onDragEnd = {
                            if (dragOffset.value >= dismissThresholdPx) {
                                onBack()
                            } else {
                                scope.launch { dragOffset.animateTo(0f, DockMotion.DismissSpring) }
                            }
                        },
                        onDragCancel = {
                            scope.launch { dragOffset.animateTo(0f, DockMotion.DismissSpring) }
                        },
                    )
                },
        ) {
            if (!compactHeader) Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(DockColors.OutlineStrong),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compactHeader) 18.dp else 14.dp, vertical = if (compactHeader) 5.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (compactHeader) {
                    IconButton(onBack, Modifier.size(44.dp).testTag("preview_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, closeLabel, Modifier.size(20.dp), tint = DockColors.Text)
                    }
                } else {
                    Surface(
                        onClick = onBack,
                        modifier = Modifier.size(36.dp).testTag("preview_back"),
                        shape = CircleShape,
                        color = DockColors.Surface,
                        border = BorderStroke(0.6.dp, DockColors.Outline),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, closeLabel, Modifier.size(18.dp), tint = DockColors.Text)
                        }
                    }
                }
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = DockColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                trailing()
            }
            HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline.copy(alpha = 0.65f))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .then(if (footer == null) Modifier.navigationBarsPadding() else Modifier)
                .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = if (footer == null) 28.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
        footer?.let {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp)) {
                HorizontalDivider(color = DockColors.Outline)
                Box(Modifier.padding(vertical = 10.dp)) { it() }
            }
        }
    }
}

internal val CardRecord.reviewedPhoneResult: Boolean
    get() = PhoneTools.available && phoneRoute && latestPhase() == RunPhase.SUCCEEDED && snapshot?.fields?.any { it.key == "result" } == true

internal val CardRecord.reviewedPhoneTitle: String
    get() {
        val target = snapshot?.fields?.firstOrNull { it.key == "target" }?.value
        return if (title == phoneDefaultTitle && target != null && target.take(40) == title) reviewedRouteTitle(target)
        else title
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardDetail(
    card: CardRecord,
    actions: PrototypeActions,
    reviewedResult: Boolean = false,
    showManagement: Boolean = false,
) {
    var showRule by rememberSaveable(card.id) { mutableStateOf(false) }
    val rule = card.rule
    val page = card.page
    var settings by rememberSaveable(card.id) { mutableStateOf(false) }
    var editingCrop by rememberSaveable(card.id) { mutableStateOf(false) }
    val cropStore = LocalViewportCrops.current
    val currentCrop = cropStore?.get(card.id)
    val route = remember(card.page, card.rule) { card.sourceRoute() }
    val appPackage = route?.packageName ?: card.livePackage()
    val nativeUnavailable = nativePreviewUnavailableReason()
    val canCropViewport = card.coverUri != null ||
        card.page?.url != null ||
        (nativeUnavailable == null && appPackage != null) ||
        card.rule?.sourceId?.startsWith("demo.") == true

    if (page != null) {
        PageCardContent(card.id, page, card.title) { actions.setCover(card.id, it) }
        page.route?.let { savedRoute ->
            val context = LocalContext.current
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    result.data?.getStringExtra(PageRouteActivity.FIELD_ID)?.let { resourceId ->
                        actions.openCreator(PageFieldTarget(savedRoute, resourceId).template())
                    }
                }
            }
            OutlinedButton(
                onClick = {
                    picker.launch(
                        Intent(context, PageRouteActivity::class.java)
                            .putExtra(PageRouteActivity.ROUTE, Json.encodeToString(savedRoute))
                            .putExtra(PageRouteActivity.PICK_FIELD, true),
                    )
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
            ) { Text("从这页建读取任务", color = DockColors.Text, fontWeight = FontWeight.Medium) }
            Text(
                text = "在来源页面选择一个可见、能唯一识别的字段，再回卡坞试运行。",
                style = MaterialTheme.typography.bodySmall,
                color = DockColors.Muted,
            )
        }
    }
    if (reviewedResult) {
        val snapshot = requireNotNull(card.snapshot)
        val result = snapshot.fields.first { it.key == "result" }
        val demand = snapshot.fields.firstOrNull { it.key == "target" }?.value.orEmpty()
        val context = LocalContext.current
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(card.reviewedPhoneTitle, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            StatusBadge(RunPhase.SUCCEEDED)
        }
        if (demand.isNotBlank() && card.phoneDefaultTitle != null && demand.take(40) != card.phoneDefaultTitle) {
            Text("本次查询对象", style = MaterialTheme.typography.titleSmall, color = DockColors.Muted)
            Text(demand, style = MaterialTheme.typography.bodyMedium)
        }
        ReviewedResult(result.value, demand, snapshot.sourceLabel, snapshot.fetchedAt, numbered = true)
        ReviewedLink("查看路线回执", { PhoneTools.receipt(context, card.id) })
        if (!showManagement) return
    } else if (rule != null || card.phoneRoute) {
        FunctionCard(
            card = card,
            onRefresh = { actions.refreshCard(card.id) },
            onCancel = { actions.cancelCard(card.id) },
            onResume = { actions.resumeCard(card.id) },
            onDelete = { actions.deleteCard(card.id) },
        )
        if (card.phoneRoute && PhoneTools.available) {
            val context = LocalContext.current
            TextButton({ PhoneTools.receipt(context, card.id) }) { Text("查看路线回执") }
        }
    }

    DockCardFrame(shape = RoundedCornerShape(18.dp)) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pin_${card.id}")
                    .toggleable(value = card.pinOrder != null, role = Role.Switch) { actions.togglePin(card.id) }
                    .heightIn(min = 54.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("置顶", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = DockColors.Text)
                DockSwitch(checked = card.pinOrder != null)
            }
            if (canCropViewport && cropStore != null) {
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = DockColors.Outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { editingCrop = true }
                        .testTag("crop_viewport_${card.id}")
                        .heightIn(min = 54.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("框选实时显示区", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = DockColors.Text)
                    Text(
                        text = if (currentCrop != null) "已自定义" else "全图",
                        color = if (currentCrop != null) DockColors.Accent else DockColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                }
            }
            HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = DockColors.Outline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { settings = true }
                    .testTag("card_materials")
                    .heightIn(min = 54.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("封面与资料", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = DockColors.Text)
                if (card.attachments.isNotEmpty()) {
                    Text("${card.attachments.size} 份资料", color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
            }
            if (rule != null) {
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = DockColors.Outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { showRule = !showRule }
                        .testTag("toggle_rule")
                        .heightIn(min = 54.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("查看执行规则", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = DockColors.Text)
                    Icon(
                        imageVector = if (showRule) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (showRule) "收起规则" else "展开规则",
                        tint = DockColors.Muted,
                    )
                }
                AnimatedVisibility(visible = showRule) {
                    Column(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
                        val target = when (rule.sourceId) {
                            MEITUAN_PACKAGE -> "美团订单 · 尾号 ${rule.targetKey.takeLast(4)}"
                            com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE ->
                                Json.decodeFromString<PageFieldTarget>(rule.targetKey).route.targetLabel
                            else -> rule.targetKey
                        }
                        if (card.originalPrompt.isNotBlank()) Text(card.originalPrompt, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "规则 v${rule.schemaVersion} · ${rule.sourceId}\n目标：$target",
                            style = MaterialTheme.typography.bodySmall,
                            color = DockColors.Muted,
                        )
                        TextButton({ actions.editRule(card.id) }, Modifier.testTag("edit_rule")) { Text("编辑规则") }
                        rule.steps.forEach { step ->
                            Text(
                                text = when (step) {
                                    is RuleStep.AssertTarget -> "核对指定来源对象"
                                    is RuleStep.ReadField -> "读取${step.label}"
                                    is RuleStep.RequireField -> "核验必需结果非空"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = DockColors.Muted,
                            )
                        }
                    }
                }
            }
        }
    }

    if (reviewedResult) {
        var confirmDelete by rememberSaveable(card.id) { mutableStateOf(false) }
        TextButton({ confirmDelete = true }, Modifier.testTag("remove_${card.id}")) {
            Text("移除卡片", color = DockColors.Error)
        }
        if (confirmDelete) ConfirmRemoveCard(card, { confirmDelete = false }) { actions.deleteCard(card.id) }
    }

    if (editingCrop && cropStore != null) {
        Dialog(
            onDismissRequest = { editingCrop = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            LiveCropEditorOverlay(
                initialCrop = currentCrop,
                onCancel = { editingCrop = false },
                onApply = { updated ->
                    cropStore.set(card.id, updated)
                    editingCrop = false
                },
            ) {
                when {
                    card.coverUri == null && nativeUnavailable == null && appPackage != null ->
                        NativeLiveCover(card.id, route, Modifier.fillMaxSize(), appPackage, expanded = true)
                    card.coverUri == null && card.page?.url != null ->
                        WebLiveCover(card.page!!.url!!, Modifier.fillMaxSize(), scrollPage = false)
                    else -> CardFace(card)
                }
            }
        }
    }

    if (settings) {
        ModalBottomSheet(
            onDismissRequest = { settings = false },
            containerColor = DockColors.Surface,
            contentColor = DockColors.Text,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
                DockSheetHeader(
                    title = "封面与资料",
                    onClose = { settings = false },
                    closeLabel = "关闭封面与资料",
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(top = 14.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CardCoverSettings(card) { actions.setCover(card.id, it) }
                    HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
                    CardCategorySetting(card, actions)
                    CardAttachments(card, actions)
                    if (page != null) {
                        var confirmRemoval by rememberSaveable(card.id) { mutableStateOf(false) }
                        HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
                        OutlinedButton(
                            onClick = { confirmRemoval = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, DockColors.Error.copy(alpha = 0.45f)),
                        ) { Text("移除页面卡", color = DockColors.Error, fontWeight = FontWeight.Medium) }
                        if (confirmRemoval) {
                            AlertDialog(
                                onDismissRequest = { confirmRemoval = false },
                                containerColor = DockColors.Surface,
                                title = { Text("移除这张页面卡？") },
                                text = { Text("「${card.title}」会从空间移除。") },
                                confirmButton = {
                                    TextButton({ actions.deleteCard(card.id); confirmRemoval = false }) {
                                        Text("移除", color = DockColors.Error)
                                    }
                                },
                                dismissButton = { TextButton({ confirmRemoval = false }) { Text("保留") } },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 阅读、查看成员与组管理是独立页面，返回阅读页时保留字段和滚动位置。 */
@Composable
internal fun GroupPreview(
    group: CompareGroup,
    cards: List<CardRecord>,
    notice: String?,
    actions: PrototypeActions,
    sharedKey: String? = null,
    onClose: () -> Unit,
) {
    val members = group.memberCardIds.map(cards.associateBy { it.id }::getValue)
    var assistant by rememberSaveable(group.id) { mutableStateOf(false) }
    val comparisonState = rememberSaveableStateHolder()
    var memberId by rememberSaveable(group.id) { mutableStateOf<String?>(null) }
    var managing by rememberSaveable(group.id) { mutableStateOf(false) }
    var renaming by rememberSaveable(group.name) { mutableStateOf(false) }
    var dissolving by rememberSaveable(group.id) { mutableStateOf(false) }
    var name by rememberSaveable(group.name) { mutableStateOf(group.name) }
    val pages = rememberSaveableStateHolder()
    val active = members.firstOrNull { it.id == memberId }
    if (active != null) {
        PreviewWindow(active.title, { memberId = null }) { CardDetail(active, actions) }
    } else if (!managing) {
        pages.SaveableStateProvider("comparison") {
            PreviewWindow(
                title = group.name,
                onBack = onClose,
                sharedKey = sharedKey,
                trailing = {
                    TextButton({ managing = true }, Modifier.testTag("manage_group")) { Text("管理") }
                },
            ) {
                ComparePagePreviews(members)
                TextButton({ assistant = !assistant }) { Text(if (assistant) "全部字段" else "按目标对比") }
                if (assistant) {
                    MemberLinks(members) { memberId = it }
                    comparisonState.SaveableStateProvider("assistant") { CompareWithAssistant(members, initiallyExpanded = true) }
                } else {
                    ComparisonFields(members) { memberId = it }
                }
            }
        }
    } else {
        PreviewWindow("管理对比组", { managing = false }) {
            notice?.let { Text(it, color = DockColors.Error) }
            DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(group.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton({ name = group.name; renaming = true }) { Text("重命名") }
                }
            }
            Text("成员 · ${members.size} 张", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                    members.forEachIndexed { index, member ->
                        if (index > 0) HorizontalDivider(color = DockColors.Outline)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(member.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton({ actions.removeGroupMember(group.id, member.id) }, Modifier.testTag("ungroup_${member.id}")) {
                                Text("移出")
                            }
                        }
                    }
                }
            }
            if (members.size == 2) {
                Text(
                    text = "移出任一卡片会解散此组，两张卡片都将留在空间里。",
                    color = DockColors.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton({ dissolving = true }, Modifier.testTag("dissolve_group")) { Text("解散组", color = DockColors.Error) }
        }
    }
    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            containerColor = DockColors.Surface,
            title = { Text("重命名对比组") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("组名，最多30字") }, singleLine = true)
                    notice?.let { Text(it, color = DockColors.Error) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { if (name.trim() == group.name) renaming = false else actions.renameGroup(group.id, name) },
                    enabled = name.trim().length in 1..30,
                ) { Text("保存") }
            },
            dismissButton = { TextButton({ renaming = false }) { Text("取消") } },
        )
    }
    if (dissolving) {
        AlertDialog(
            onDismissRequest = { dissolving = false },
            containerColor = DockColors.Surface,
            title = { Text("解散「${group.name}」？") },
            text = { Text("全部 ${members.size} 张卡片会保留在空间中。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        dissolving = false
                        actions.dissolveGroup(group.id)
                    },
                    modifier = Modifier.testTag("confirm_dissolve"),
                ) { Text("确认解散", color = DockColors.Error) }
            },
            dismissButton = { TextButton({ dissolving = false }) { Text("保留") } },
        )
    }
}

/** 指标按键和含义共同匹配。缺值保留空缺，点成员可以查看该卡的来源和刷新。 */
@Composable
private fun ComparisonFields(members: List<CardRecord>, onOpen: (String) -> Unit) {
    val metrics = comparisonMetrics(members)
    MemberLinks(members, onOpen)
    if (metrics.isEmpty()) Text("暂无已核验字段", color = DockColors.Muted)
    metrics.forEach { metric ->
        DockCardFrame(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(metric.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                members.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { card ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = DockColors.SurfaceSubtle,
                                border = BorderStroke(0.5.dp, DockColors.Outline),
                            ) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (card.phoneRoute && card.title == card.phoneDefaultTitle) card.reviewedPhoneTitle else card.title,
                                        color = DockColors.Muted,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    ComparisonValue(card, metric, Modifier.fillMaxWidth())
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberLinks(members: List<CardRecord>, onOpen: (String) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        members.forEach { card ->
            OutlinedButton(
                onClick = { onOpen(card.id) },
                modifier = Modifier.testTag("member_${card.id}"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
            ) {
                Text(card.title, color = DockColors.Text, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.padding(start = 4.dp).size(15.dp), tint = DockColors.Muted)
            }
        }
    }
}
