package com.life0423.carddock.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.ai.comparisonMetrics
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.CompareGroupField
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.platform.embedding.CardActivityHost
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.mika.NativeLiveCover
import com.life0423.carddock.platform.mika.nativePreviewUnavailableReason
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.ui.theme.DockMotion
import com.life0423.carddock.ui.theme.DockSegmentedToggle
import com.life0423.carddock.ui.theme.DockSheetHeader
import com.life0423.carddock.ui.theme.DockSwitch
import com.life0423.carddock.ui.theme.dockSharedContainer
import kotlinx.coroutines.launch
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
            Box(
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
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                .navigationBarsPadding()
                .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

/** 应用卡直接打开来源小窗；只有选择具体编辑操作时才显示相应工具。 */
@Composable
internal fun CardWindow(card: CardRecord, actions: PrototypeActions, onBack: () -> Unit, sharedKey: String? = null,
                        onCreationChat: (() -> Unit)? = null) {
    val page = card.page
    val context = LocalContext.current
    val target = remember(page) {
        (page?.controlActivity ?: page?.embeddedActivity)?.let(ComponentName::unflattenFromString)
            ?: page?.route?.packageName?.let { context.packageManager.getLaunchIntentForPackage(it)?.component }
    }
    if (target != null && card.rule == null && !card.phoneRoute) {
        val scope = rememberCoroutineScope()
        var launched by rememberSaveable(card.id) { mutableStateOf(false) }
        val record = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val encoded = result.data?.getStringExtra(PageRouteActivity.ROUTE)
            scope.launch {
                if (result.resultCode == Activity.RESULT_OK && encoded != null &&
                    !actions.setAppCardRoute(card.id, Json.decodeFromString<PageRoute>(encoded))) {
                    android.widget.Toast.makeText(context, "直达页面未保存", android.widget.Toast.LENGTH_SHORT).show()
                }
                launched = false
            }
        }
        val host = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            when (result.resultCode) {
                CardActivityHost.RESULT_RECORD_ROUTE -> record.launch(Intent(context, PageRouteActivity::class.java)
                    .putExtra(Intent.EXTRA_PACKAGE_NAME, target.packageName).putExtra(Intent.EXTRA_TITLE, card.title))
                else -> onBack()
            }
        }
        LaunchedEffect(card.id, launched) {
            if (!launched) {
                launched = true
                host.launch(CardActivityHost.openIntent(context, target, card.title, cardId = card.id, route = page?.route))
            }
        }
    } else {
        PreviewWindow(
            title = card.title, onBack = onBack, closeLabel = "收起", sharedKey = sharedKey,
            trailing = { TaskRefreshSettings(card, actions, onCreationChat) },
        ) { CardDetail(card, actions) }
    }
}

internal val CardRecord.reviewedPhoneResult: Boolean
    get() = PhoneTools.available && phoneRoute && latestPhase() == RunPhase.SUCCEEDED &&
        snapshot?.fields?.any { it.key == "result" } == true

internal val CardRecord.reviewedPhoneTitle: String
    get() {
        val target = snapshot?.fields?.firstOrNull { it.key == "target" }?.value
        return if (title == phoneDefaultTitle && target != null && target.take(40) == title) reviewedRouteTitle(target)
        else title
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CardDetail(card: CardRecord, actions: PrototypeActions) {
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

    if (page != null && page.controlActivity == null && page.embeddedActivity == null) {
        PageCardContent(card.id, page) { actions.setCover(card.id, it) }
    }
    if (card.comparisonReadings.isNotEmpty()) {
        CompareEvidenceTable(card.comparisonReadings.map { CompareGroupField(it.field) }, listOf(card))
    }
    if (card.reviewedPhoneResult) {
        val context = LocalContext.current
        val snapshot = requireNotNull(card.snapshot)
        val raw = snapshot.fields.first { it.key == "result" }.value
        val demand = snapshot.fields.firstOrNull { it.key == "target" }?.value ?: card.title
        ReviewedResult(
            raw = raw,
            goal = demand,
            sourcePackage = snapshot.sourceLabel.takeIf { '.' in it },
            at = snapshot.fetchedAt,
            title = if (card.refreshPendingAt != null) "上次核验结果" else null,
            numbered = true,
            originalLabel = "查看结果原文",
        )
        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                ReviewedLink("查看路线回执", { PhoneTools.receipt(context, card.id) })
            }
        }
        Button(
            onClick = { actions.refreshCard(card.id) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("refresh_${card.id}"),
            shape = RoundedCornerShape(12.dp),
        ) { Text("刷新卡片", fontWeight = FontWeight.SemiBold) }
    } else if (rule != null || card.phoneRoute) {
        FunctionCard(
            card = card,
            onRefresh = { actions.refreshCard(card.id) },
            onCancel = { actions.cancelCard(card.id) },
            onResume = { actions.resumeCard(card.id) },
        )
        if (card.phoneRoute && PhoneTools.available) {
            val context = LocalContext.current
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    ReviewedLink("查看路线回执", { PhoneTools.receipt(context, card.id) })
                }
            }
        }
    }

    DockCardFrame(shape = RoundedCornerShape(18.dp)) {
        val haptics = LocalHapticFeedback.current
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pin_${card.id}")
                    .toggleable(value = card.pinOrder != null, role = Role.Switch) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        actions.togglePin(card.id)
                    }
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
                        .semantics { stateDescription = if (showRule) "已展开" else "已收起" }
                        .clickable(role = Role.Button) { showRule = !showRule }
                        .testTag("toggle_rule")
                        .heightIn(min = 54.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("执行规则", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = DockColors.Text)
                    Icon(
                        imageVector = if (showRule) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (showRule) "收起规则" else "展开规则",
                        tint = DockColors.Muted,
                    )
                }
                if (showRule) {
                    val readableTarget = remember(rule.sourceId, rule.targetKey) {
                        when (rule.sourceId) {
                            MEITUAN_PACKAGE -> rule.targetKey.takeLast(4).takeIf { it.isNotBlank() }?.let { "美团订单 · 尾号 $it" }
                            com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE ->
                                runCatching { Json.decodeFromString<PageFieldTarget>(rule.targetKey).route.targetLabel }
                                    .getOrNull()?.takeIf { it.isNotBlank() }
                            else -> null
                        }
                    }
                    val fieldLabels = remember(rule.steps, card.snapshot) {
                        val fromRule = rule.steps.filterIsInstance<RuleStep.ReadField>()
                            .map { it.label.trim() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                        fromRule.ifEmpty {
                            card.snapshot?.fields.orEmpty()
                                .map { it.label.trim() }
                                .filter { it.isNotEmpty() }
                                .distinct()
                        }
                    }
                    Column(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
                        if (readableTarget != null) {
                            Text(
                                text = "目标：$readableTarget",
                                style = MaterialTheme.typography.bodySmall,
                                color = DockColors.Muted,
                            )
                        }
                        if (fieldLabels.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                fieldLabels.forEach { label ->
                                    Surface(
                                        color = DockColors.AccentSoft,
                                        shape = RoundedCornerShape(999.dp),
                                    ) {
                                        Text(
                                            text = label,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = DockColors.Accent,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { actions.editRule(card.id) }
                                .testTag("edit_rule")
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.Edit, null, Modifier.size(15.dp), tint = DockColors.Accent)
                            Text(
                                text = "编辑规则",
                                style = MaterialTheme.typography.labelLarge,
                                color = DockColors.Accent,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }

    if (editingCrop && cropStore != null) {
        InWindowFullScreenOverlay(
            onDismissRequest = { editingCrop = false },
            darkSystemBars = true,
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

    if (settings) CardMaterialsSheet(card, actions) { settings = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardMaterialsSheet(card: CardRecord, actions: PrototypeActions, onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = DockColors.Surface,
        contentColor = DockColors.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
            DockSheetHeader(
                title = "封面与资料",
                onClose = onClose,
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
                if (card.page != null) {
                    var confirmRemoval by rememberSaveable(card.id) { mutableStateOf(false) }
                    HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
                    OutlinedButton(
                        onClick = { confirmRemoval = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, DockColors.Error.copy(alpha = 0.45f)),
                    ) { Text("移除页面卡", color = DockColors.Error, fontWeight = FontWeight.Medium) }
                    if (confirmRemoval) {
                        DockDialog(
                            onDismissRequest = { confirmRemoval = false },
                            title = "移除这张页面卡？",
                            message = "「${card.title}」会从空间移除。",
                            confirmText = "移除",
                            confirmDestructive = true,
                            dismissText = "保留",
                            onConfirm = { actions.deleteCard(card.id); confirmRemoval = false },
                        )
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
        CardWindow(active, actions, { memberId = null })
    } else if (!managing) {
        pages.SaveableStateProvider("comparison") {
            PreviewWindow(
                title = group.name,
                onBack = onClose,
                sharedKey = sharedKey,
                trailing = {
                    Surface(
                        onClick = { managing = true },
                        modifier = Modifier.testTag("manage_group"),
                        shape = CircleShape,
                        color = DockColors.Surface,
                        border = BorderStroke(0.6.dp, DockColors.Outline),
                    ) {
                        Text(
                            text = "管理",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = DockColors.Text,
                        )
                    }
                },
            ) {
                if (group.fields.isNotEmpty()) {
                    SavedCompareTable(group, members)
                    MemberLinks(members) { memberId = it }
                } else {
                ComparePagePreviews(members)
                DockSegmentedToggle(
                    options = listOf("全部字段", "按目标对比"),
                    selectedIndex = if (assistant) 1 else 0,
                    onSelect = { assistant = it == 1 },
                )
                if (assistant) {
                    MemberLinks(members) { memberId = it }
                    comparisonState.SaveableStateProvider("assistant") { CompareWithAssistant(members, initiallyExpanded = true) }
                } else {
                    ComparisonFields(members) { memberId = it }
                }
                }
            }
        }
    } else {
        PreviewWindow("管理对比组", { managing = false }) {
            notice?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(group.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                    TextButton({ name = group.name; renaming = true }) { Text("重命名", color = DockColors.Mint) }
                }
            }
            Text("成员 · ${members.size} 张", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth()) {
                    members.forEachIndexed { index, member ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            KindIcon(member.kind, Modifier.size(34.dp))
                            Text(member.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = DockColors.Text)
                            TextButton({ actions.removeGroupMember(group.id, member.id) }, Modifier.testTag("ungroup_${member.id}")) {
                                Text("移出", color = DockColors.Error)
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
            OutlinedButton(
                onClick = { dissolving = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("dissolve_group"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, DockColors.Error.copy(alpha = 0.45f)),
            ) { Text("解散组", color = DockColors.Error, fontWeight = FontWeight.Medium) }
        }
    }
    if (renaming) {
        DockDialog(
            onDismissRequest = { renaming = false },
            title = "重命名对比组",
            confirmText = "保存",
            confirmEnabled = name.trim().length in 1..30,
            onConfirm = { if (name.trim() == group.name) renaming = false else actions.renameGroup(group.id, name) },
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("组名，最多30字") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = DockColors.SurfaceSubtle,
                    focusedContainerColor = DockColors.Surface,
                    unfocusedBorderColor = DockColors.Outline,
                    focusedBorderColor = DockColors.Text,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            notice?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (dissolving) {
        DockDialog(
            onDismissRequest = { dissolving = false },
            title = "解散「${group.name}」？",
            message = "全部 ${members.size} 张卡片会保留在空间中。",
            confirmText = "确认解散",
            confirmDestructive = true,
            confirmTag = "confirm_dissolve",
            dismissText = "保留",
            onConfirm = {
                dissolving = false
                actions.dissolveGroup(group.id)
            },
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
                Text(metric.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                members.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { card ->
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(card.title, color = DockColors.Muted, style = MaterialTheme.typography.labelMedium)
                                ComparisonValue(card, metric, Modifier.fillMaxWidth())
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
