package com.life0423.carddock.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.ai.ComparisonMetric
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
import com.life0423.carddock.platform.signalSource
import com.life0423.carddock.ui.theme.dockSharedContainer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * 卡片 / 对比组全屏详情容器：
 * - 支持 `sharedBounds` 共享元素边界衔接首页卡片；
 * - 顶部握把与标题栏支持顺滑下拉手势收起（跟手缩放 + 超过阈值关闭，否则物理弹簧回弹）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreviewWindow(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
    closeLabel: String = "返回",
    titleLines: Int = 1,
    content: @Composable ColumnScope.(Dp) -> Unit,
) {
    BackHandler(onBack = onBack)
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var rebound by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(onBack)
    val dismissThresholdPx = with(LocalDensity.current) { 112.dp.toPx() }
    fun springBack() {
        rebound = scope.launch {
            animate(dragOffset, 0f, animationSpec = DockMotion.DismissSpring) { value, _ ->
                dragOffset = value.coerceAtLeast(0f)
            }
        }
    }

    // 在图层读取位移，避免每个触摸事件都重排整页内容。
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(modifier)
            .graphicsLayer {
                val progress = (dragOffset / dismissThresholdPx).coerceIn(0f, 1f)
                translationY = dragOffset
                scaleX = 1f - .075f * progress
                scaleY = scaleX
                clip = progress > 0f
                shape = RoundedCornerShape(24.dp * progress)
            }
            .background(DockColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        val showHandle = maxHeight >= 168.dp || !WindowInsets.isImeVisible
        Column(Modifier.fillMaxSize()) {
            // 横屏输入时给当前编辑行留足空间，收起键盘后恢复下拉手柄。
            if (showHandle) Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("preview_handle")
                    .pointerInput(dismissThresholdPx) {
                        detectVerticalDragGestures(
                            onDragStart = { rebound?.cancel() },
                            onVerticalDrag = { _, amount -> dragOffset = (dragOffset + amount).coerceAtLeast(0f) },
                            onDragEnd = { if (dragOffset >= dismissThresholdPx) close() else springBack() },
                            onDragCancel = { springBack() },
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
                        maxLines = titleLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                    trailing()
                }
                HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val viewport = maxHeight
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) { content(viewport) }
            }
        }
    }
}

@Composable
internal fun rememberWindowTarget(card: CardRecord): ComponentName? {
    val context = LocalContext.current
    val page = card.page
    return remember(page, card.rule, card.phoneRoute, context) {
        if (card.rule != null || card.phoneRoute) null
        else (page?.controlActivity ?: page?.embeddedActivity)?.let(ComponentName::unflattenFromString)
            ?: page?.route?.packageName?.let { context.packageManager.getLaunchIntentForPackage(it)?.component }
    }
}

/**
 * 从卡片或卡组设置直达时固定来源和卡片 ID。验证器需排除应用的通用窗口标题，
 * 所以使用系统应用名，不把用户起的卡名当成页面特征。
 */
@Composable
private fun rememberRouteRecorder(
    actions: PrototypeActions,
    onFinished: () -> Unit = {},
): (String, ComponentName) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var recordingId by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = recordingId
        recordingId = null
        val encoded = result.data?.getStringExtra(PageRouteActivity.ROUTE)
        scope.launch {
            if (id != null && result.resultCode == Activity.RESULT_OK && encoded != null) {
                val saved = actions.setAppCardRoute(id, Json.decodeFromString<PageRoute>(encoded))
                if (!saved) android.widget.Toast.makeText(context, "直达页面未保存", android.widget.Toast.LENGTH_SHORT).show()
            }
            onFinished()
        }
    }
    return { id, target ->
        val pm = context.packageManager
        val label = try {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(target.packageName, 0).loadLabel(pm).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            target.packageName
        }
        recordingId = id
        launcher.launch(Intent(context, PageRouteActivity::class.java)
            .putExtra(Intent.EXTRA_PACKAGE_NAME, target.packageName).putExtra(Intent.EXTRA_TITLE, label))
    }
}

/** 只有透明的原生窗口需要保留下层页面。纸面摘要必须独占共享元素和返回键。 */
internal data class CardWindowState(val card: CardRecord, val target: ComponentName?, val summary: MutableState<Boolean>) {
    val keepBackground: Boolean get() = target != null && !summary.value
}

/** 只在打开时选择初始模式。在原生窗口中首次关联不能提前展示或签收摘要。 */
@Composable
internal fun rememberCardWindow(card: CardRecord): CardWindowState {
    val signals = LocalCardSignals.current
    val summary = rememberSaveable(card.id) { mutableStateOf(card.page?.widget == null && signals?.linked(card) != null) }
    return CardWindowState(card, rememberWindowTarget(card), summary)
}

/** 应用卡尝试进入原生小窗，已保存的直达路线随卡片传入。 */
@Composable
internal fun CardWindow(window: CardWindowState, actions: PrototypeActions, onBack: () -> Unit, sharedKey: String? = null,
                        onCreationChat: (() -> Unit)? = null) {
    val (card, target, summaryMode) = window
    val page = card.page
    val context = LocalContext.current
    val signals = LocalCardSignals.current
    val linked = signals?.linked(card)
    if (summaryMode.value && linked == null) {
        // 用户刚取消关联，收起详情，不能顺势启动外部应用窗口。
        LaunchedEffect(card.id) { onBack() }
    } else if (summaryMode.value && linked != null) {
        PreviewWindow(
            title = card.spaceTitle, onBack = onBack, closeLabel = "收起", modifier = Modifier.dockSharedContainer(sharedKey),
            trailing = {
                // 摘要展示的是关联任务，删除入口始终属于打开的应用卡。
                DeleteCardButton(card, actions.deleteCard)
                CardSignalButton(card, signals)
            },
        ) {
            CardReadReceipt(card, actions, linked) { noticePending ->
                if (linked.title != linked.resultSource() && linked.title != card.spaceTitle) {
                    Text(linked.title, style = MaterialTheme.typography.titleMedium, color = DockColors.Text)
                }
                // 刷新的是关联任务，不把移除任务、改名等操作放在应用卡里。
                FunctionCard(linked, onRefresh = { actions.refreshCard(linked.id) },
                    onCancel = { actions.cancelCard(linked.id) }, onResume = { actions.resumeCard(linked.id) },
                    onDelete = null, noticePending = noticePending)
            }
            if (target != null) OutlinedButton(onClick = { summaryMode.value = false },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(page?.route?.let { "打开${it.targetLabel.ifBlank { "直达页面" }}" } ?: "打开应用窗口",
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    } else if (target != null) {
        val album = LocalAlbum.current
        val origins = LocalCardOrigins.current
        val view = LocalView.current
        var launched by rememberSaveable(card.id) { mutableStateOf(false) }
        val record = rememberRouteRecorder(actions) { launched = false }
        androidx.compose.runtime.DisposableEffect(card.id) {
            onDispose { if (origins.active == card.id) origins.active = null }
        }
        val host = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            origins.active = null
            when (result.resultCode) {
                Activity.RESULT_OK, CardActivityHost.RESULT_OPENED_EXTERNALLY -> {
                    album?.used(card.id)
                    onBack()
                }
                CardActivityHost.RESULT_RECORD_ROUTE -> record(card.id, target)
                else -> onBack()
            }
        }
        LaunchedEffect(card.id, launched) {
            if (!launched) {
                launched = true
                origins.active = card.id
                host.launch(CardActivityHost.openIntent(context, target, card.title, cardId = card.id, route = page?.route),
                    origins.animation(card.id, view))
            }
        }
    } else {
        PreviewWindow(
            title = card.title, onBack = onBack, closeLabel = "收起", modifier = Modifier.dockSharedContainer(sharedKey),
            trailing = {
                DeleteCardButton(card, actions.deleteCard)
                if (card.rule != null || card.phoneRoute) TaskRefreshSettings(card, actions, onCreationChat)
                else if (signals != null && card.signalSource() != null) CardSignalButton(card, signals)
            },
        ) {
            CardReadReceipt(card, actions) { noticePending -> CardDetail(card, actions, noticePending) }
        }
    }
}

internal val CardRecord.reviewedPhoneResult: Boolean
    get() = PhoneTools.available && phoneRoute && latestPhase() == RunPhase.SUCCEEDED &&
        snapshot?.fields?.any { it.key == "result" } == true

/** 保留个人命名。仍沿用应用名的卡优先显示直达页面，避免几个入口看起来完全相同。 */
internal val CardRecord.spaceTitle: String
    get() {
        val route = page?.route
        return if (route != null && title == route.appName && route.targetLabel.isNotBlank()) route.targetLabel
        else reviewedPhoneTitle
    }

/** 首页和助手仅在本机按个人命名、来源应用和目标页匹配，查询不改变发给模型的字段。 */
internal fun CardRecord.matchesCardName(term: String): Boolean {
    val route = page?.route
    return title.contains(term, ignoreCase = true) || spaceTitle.contains(term, ignoreCase = true) ||
        route?.appName?.contains(term, ignoreCase = true) == true ||
        route?.targetLabel?.contains(term, ignoreCase = true) == true
}

internal val CardRecord.routeSubtitle: String?
    get() = page?.route?.let { route ->
        if (spaceTitle == route.targetLabel) route.appName else route.targetLabel
    }?.takeIf { it.isNotBlank() && it != spaceTitle }

internal val CardRecord.reviewedPhoneTitle: String
    get() {
        val target = snapshot?.fields?.firstOrNull { it.key == "target" }?.value
        return if (title == phoneDefaultTitle && target != null && target.take(40) == title) reviewedRouteTitle(target)
        else title
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardDetail(card: CardRecord, actions: PrototypeActions, noticePending: Boolean = false) {
    val album = LocalAlbum.current
    // 记录本次打开时是否已检查，即使打开时没有结果，旋屏也不能把后台刷新算作主动查看。
    var checkedOnEntry by rememberSaveable(card.id) { mutableStateOf(false) }
    var requestedAfter by rememberSaveable(card.id) { mutableStateOf<String?>(null) }
    var pendingAtRequest by rememberSaveable(card.id) { mutableStateOf<Long?>(null) }
    LaunchedEffect(card.id, card.run, card.refreshPendingAt) {
        val success = card.snapshot != null && card.latestPhase() == RunPhase.SUCCEEDED
        if (!checkedOnEntry) {
            checkedOnEntry = true
            if (success) album?.used(card.id)
        }
        val previous = requestedAfter ?: return@LaunchedEffect
        // 旧定时检查标记会一直保留到重新核验成功。只有新到期的检查才取消手动归因。
        if (card.refreshPendingAt != null && card.refreshPendingAt != pendingAtRequest) {
            requestedAfter = null
            return@LaunchedEffect
        }
        val run = card.run ?: return@LaunchedEffect
        if (run.id == previous || run.phase == RunPhase.QUEUED || run.phase == RunPhase.RUNNING) return@LaunchedEffect
        if (success && card.refreshPendingAt == null) album?.used(card.id)
        requestedAfter = null
    }
    fun request(action: (String) -> Unit) {
        requestedAfter = card.run?.id.orEmpty()
        pendingAtRequest = card.refreshPendingAt
        action(card.id)
    }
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
        card.page?.url != null && LocalPageSession.current.value != null ||
        (nativeUnavailable == null && appPackage != null) ||
        card.rule?.sourceId?.startsWith("demo.") == true

    if (page != null && page.controlActivity == null && page.embeddedActivity == null) {
        val scope = rememberCoroutineScope()
        PageCardContent(card.id, page, webCrop = currentCrop.takeIf { card.coverUri == null }) {
            scope.launch { actions.saveCover(card.id, it) }
        }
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
            title = if (noticePending || card.refreshPendingAt != null) "上次核验结果" else null,
            numbered = true,
            originalLabel = "查看结果原文",
        )
        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                ReviewedLink("查看路线回执", { PhoneTools.receipt(context, card.id) })
            }
        }
        Button(
            onClick = { request(actions.refreshCard) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("refresh_${card.id}"),
            shape = RoundedCornerShape(12.dp),
        ) { Text("刷新卡片", fontWeight = FontWeight.SemiBold) }
    } else if (rule != null || card.phoneRoute) {
        FunctionCard(
            card = card,
            noticePending = noticePending,
            onRefresh = { request(actions.refreshCard) },
            onCancel = { requestedAfter = null; actions.cancelCard(card.id) },
            onResume = { request(actions.resumeCard) },
            onDelete = { actions.deleteCard(card.id) },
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
                if (showRule) {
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

    if (editingCrop && cropStore != null) {
        val cropUrl = card.page?.url?.takeIf { card.coverUri == null }
        InWindowFullScreenOverlay(
            onDismissRequest = { editingCrop = false },
            darkSystemBars = true,
        ) {
            LiveCropEditorOverlay(
                initialCrop = currentCrop,
                webPage = cropUrl != null,
                onCancel = { editingCrop = false },
                onApply = { updated ->
                    cropStore.set(card.id, updated)
                    editingCrop = false
                },
            ) {
                when {
                    card.coverUri == null && nativeUnavailable == null && appPackage != null ->
                        NativeLiveCover(card.id, route, Modifier.fillMaxSize(), appPackage, expanded = true)
                    cropUrl != null ->
                        WebLiveCover(cropUrl, Modifier.fillMaxSize(), scrollPage = false,
                            cardPreview = true, crop = ViewportCrop.FULL)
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
                CardCoverSettings(card) { actions.saveCover(card.id, it) }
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
                    ) { Text("移除卡片", color = DockColors.Error, fontWeight = FontWeight.Medium) }
                    if (confirmRemoval) {
                        ConfirmCardDeletion(card, { confirmRemoval = false }) {
                            confirmRemoval = false
                            actions.deleteCard(card.id)
                        }
                    }
                }
            }
        }
    }
}

internal val LocalCardGroups = compositionLocalOf { emptyList<CompareGroup>() }

/** 卡册用文字区分收回与删除，详情工具栏给设置和标题留出空间。 */
@Composable
internal fun DeleteCardButton(card: CardRecord, onDelete: (String) -> Unit, compact: Boolean = true) {
    var confirming by rememberSaveable(card.id) { mutableStateOf(false) }
    if (compact) {
        IconButton({ confirming = true }, Modifier.testTag("delete_${card.id}")) {
            Icon(Icons.Rounded.Delete, "删除卡片", tint = DockColors.Error)
        }
    } else {
        TextButton({ confirming = true }, Modifier.testTag("album_delete_${card.id}")) {
            Text("删除卡片", color = DockColors.Error)
        }
    }
    if (confirming) ConfirmCardDeletion(card, { confirming = false }) {
        confirming = false
        onDelete(card.id)
    }
}

/** 所有入口按当前卡片、所在空间和卡组展示相同后果。取消不会更改卡片。 */
@Composable
internal fun ConfirmCardDeletion(
    card: CardRecord, onDismiss: () -> Unit, deleting: Boolean = false, failure: String? = null,
    shatter: Boolean = false, onConfirm: () -> Unit,
) {
    DockDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        title = if (shatter) "碎卡并永久删除" else "删除这张卡片？",
        message = failure ?: cardRemovalMessage(card),
        confirmText = if (deleting) "正在删除…" else if (shatter) "确认碎卡" else "删除",
        confirmEnabled = !deleting,
        confirmDestructive = true,
        confirmTag = "confirm_remove_${card.id}",
        dismissText = if (deleting) null else "保留",
        onConfirm = onConfirm,
    )
}

@Composable
internal fun cardRemovalMessage(card: CardRecord): String {
    val book = PriceBook(LocalContext.current, LocalDockSpace.current)
    val affected = LocalCardGroups.current.filter { card.id in it.memberCardIds }
    val dissolved = affected.filter { it.memberCardIds.size == 2 }
    val count = affected.sumOf { book.removedCount(it, card.id) }
    val workflows = workflowRemovalWarning(card)
    return buildString {
        append("「${card.spaceTitle}」")
        card.routeSubtitle?.let { append("（$it）") }
        append("将从卡坞和卡册移除，卡面进度也会清除。")
        if (dissolved.isNotEmpty()) {
            append(dissolved.take(2).joinToString("、") { "「${it.name}」" })
            if (dissolved.size > 2) append("等 ${dissolved.size} 个卡组")
            append("将解散，其他卡片保留。")
        }
        val remaining = affected.size - dissolved.size
        if (remaining > 0) append("这张卡片也会从 $remaining 个仍保留的卡组中移出。")
        append(priceRemovalWarning(count))
        append(workflows)
    }
}

private fun priceRemovalWarning(count: Int) = if (count > 0) "还会清除 $count 笔比价记录，无法恢复。" else ""

/** 阅读、查看成员与组管理是独立页面，返回阅读页时保留字段和滚动位置。 */
@Composable
internal fun GroupPreview(
    group: CompareGroup,
    priceBook: PriceBook,
    cards: List<CardRecord>,
    notice: String?,
    actions: PrototypeActions,
    sharedKey: String? = null,
    initialPage: Int = 0,
    readingState: SaveableStateHolder,
    initialPrices: Boolean?,
    onBuildComparison: (Int, Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val members = group.memberCardIds.map(cards.associateBy { it.id }::getValue)
    var focusedId by rememberSaveable(group.id) { mutableStateOf(members.getOrNull(initialPage)?.id) }
    val focused = members.indexOfFirst { it.id == focusedId }.coerceAtLeast(0)
    val context = LocalContext.current
    val plain = group.fields.isEmpty() && members.none { it.snapshot != null || it.rule != null }
    val compact = plain && context.findActivity()?.isInMultiWindowMode == true
    var prices by rememberSaveable(group.id) { mutableStateOf(plain && (initialPrices ?: priceBook.hasRound(group.id))) }
    val adjacent = if (plain) members.getOrNull(focused)?.adjacentTarget() else null

    var memberId by rememberSaveable(group.id) { mutableStateOf<String?>(null) }
    // 在卡组中切换来源也要同步封面、组件和后续并排操作。只在已分屏时接续另一侧。
    fun openSource(selected: CardRecord) {
        focusedId = selected.id
        val target = if (compact) selected.adjacentTarget() else null
        if (target != null) context.openAlongside(target) else memberId = selected.id
    }
    var managing by rememberSaveable(group.id) { mutableStateOf(false) }
    var renaming by rememberSaveable(group.name) { mutableStateOf(false) }
    var dissolving by rememberSaveable(group.id) { mutableStateOf(false) }
    var removing by rememberSaveable(group.id) { mutableStateOf<String?>(null) }
    var name by rememberSaveable(group.name) { mutableStateOf(group.name) }
    val pages = rememberSaveableStateHolder()
    val active = members.firstOrNull { it.id == memberId }
    // 来源窗口由透明 Activity 承载。保持其下方的组内页面和焦点，避免出现空白底。
    if (active != null) {
        val window = rememberCardWindow(active)
        CardWindow(window, actions, { memberId = null })
        if (!window.keepBackground) return
    }
    if (!managing) {
        pages.SaveableStateProvider("comparison") {
            PreviewWindow(
                title = group.name,
                onBack = onClose,
                // 大字下保留组名和操作文字。分屏时优先为组内卡片留出高度。
                titleLines = if (compact) 1 else 2,
                modifier = Modifier.dockSharedContainer(sharedKey, deck = true),
                trailing = {
                    if (compact && prices) {
                        TextButton({ prices = false }, Modifier.testTag("compact_close_prices")) { Text("收起比价") }
                    } else if (!compact && adjacent != null) {
                        TextButton({ context.openAlongside(adjacent) }, Modifier.testTag("group_alongside")) {
                            if (LocalDensity.current.fontScale <= 1.2f) {
                                Icon(DockIcons.SplitScreen, null, Modifier.size(17.dp))
                                Spacer(Modifier.width(5.dp))
                            }
                            Text("并排")
                        }
                    }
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
            ) { availableHeight ->
                val entries = members.map { DeckEntry(it.id, it.spaceTitle, it) }
                if (!compact) {
                    // Pager 会自行记住旧下标。成员变化时按同一张卡重新定位。
                    key(group.memberCardIds) {
                        DeckStage(entries, focused, onFocused = { focusedId = members[it].id }) { id ->
                            openSource(members.first { it.id == id })
                        }
                    }
                    // 从管理页恢复时，旧成员的放大状态只能回到原卡。
                    members.getOrNull(focused)?.let { selected ->
                        key(selected.id) { FocusedWidget(selected, availableHeight) }
                    }
                    ComparePagePreviews(members)
                } else if (!prices) {
                    // 分屏只留应用坞。拖动只改变焦点，明确点按才切换到另一侧的真实应用。
                    DeckRail(entries, focused, Modifier.padding(top = 8.dp),
                        onSelect = { focusedId = members[it].id }, onTap = { openSource(members[it]) })
                    Text(if (adjacent == null) "点按卡片，沿原来的方式打开。" else "轻点图标在另一侧打开，滑动只切换焦点。",
                        color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
                if (group.fields.isNotEmpty()) {
                    SavedCompareTable(group, members)
                } else {
                    if (!plain) {
                        // 仅保存阅读状态。再次点封面时，分页焦点由这次按下的成员决定。
                        readingState.SaveableStateProvider("comparison_${group.id}") {
                            var assistant by rememberSaveable { mutableStateOf(false) }
                            val modes = rememberSaveableStateHolder()
                            DockSegmentedToggle(
                                options = listOf("卡片概览", "按目标对比"),
                                selectedIndex = if (assistant) 1 else 0,
                                onSelect = { assistant = it == 1 },
                            )
                            if (assistant) {
                                modes.SaveableStateProvider("assistant") {
                                    CompareWithAssistant(members, initiallyExpanded = true)
                                }
                            } else {
                                ComparisonFields(members, focused, ::openSource)
                            }
                        }
                    } else {
                        GroupComparisonTools(
                            group, members, priceBook, focused,
                            revealInitially = initialPrices == true,
                            compact = compact, expanded = prices, togglePrices = { prices = !prices },
                            record = rememberRouteRecorder(actions),
                            openMember = ::openSource,
                            onPlan = { onBuildComparison(focused, prices) },
                        )
                    }
                }
            }
        }
    } else {
        PreviewWindow("管理卡组", { managing = false }) {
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
            GroupMemberTools(group, members, cards, actions)
            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth()) {
                    members.forEachIndexed { index, member ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CardSourceIcon(member, 34.dp)
                            Text(member.spaceTitle, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = DockColors.Text)
                            TextButton({
                                if (members.size == 2 || priceBook.removedCount(group, member.id) > 0) removing = member.id
                                else actions.removeGroupMember(group.id, member.id)
                            }, Modifier.testTag("ungroup_${member.id}")) {
                                Text("移出", color = DockColors.Error)
                            }
                        }
                    }
                }
            }
            if (members.size == 2) {
                Text(
                    text = "移出任一卡片会解散此组。两张卡片和卡面进度都会保留。",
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
            title = "重命名卡组",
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
    members.firstOrNull { it.id == removing }?.let { member ->
        DockDialog(
            onDismissRequest = { removing = null },
            title = "移出「${member.spaceTitle}」？",
            message = (if (members.size == 2) "移出后卡组会解散，两张卡片和卡面进度都会保留。" else "卡片和卡面进度都会保留。") +
                priceRemovalWarning(priceBook.removedCount(group, member.id)),
            confirmText = "确认移出",
            confirmDestructive = true,
            confirmTag = "confirm_ungroup",
            dismissText = "保留",
            onConfirm = {
                removing = null
                actions.removeGroupMember(group.id, member.id)
            },
        )
    }
    if (dissolving) {
        ConfirmDissolve(group, priceBook, { dissolving = false }, actions.dissolveGroup)
    }
}

@Composable
internal fun ConfirmDissolve(group: CompareGroup, book: PriceBook, dismiss: () -> Unit, dissolve: (String) -> Unit) {
    DockDialog(
        onDismissRequest = dismiss,
        title = "解散「${group.name}」？",
        message = "全部 ${group.memberCardIds.size} 张卡片和卡面进度都会保留。" +
            priceRemovalWarning(book.removedCount(group)),
        confirmText = "确认解散",
        confirmDestructive = true,
        confirmTag = "confirm_dissolve",
        dismissText = "保留",
        onConfirm = { dismiss(); dissolve(group.id) },
    )
}

/** 概览只并排展示多张卡共有的指标。各卡特有的信息随卡展示，保留原始读数的核验入口。 */
@Composable
private fun ComparisonFields(members: List<CardRecord>, focused: Int, open: (CardRecord) -> Unit) {
    val metrics = members.associate { it.id to comparisonMetrics(listOf(it)) }
    val shared = metrics.values.flatten().groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    shared.forEach { metric ->
        val sources = members.filter { metric in metrics.getValue(it.id) }
        key(metric.id) {
            DockCardFrame {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(metric.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    sources.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { card ->
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(card.spaceTitle, color = DockColors.Muted, style = MaterialTheme.typography.labelMedium)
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
    // 滑到哪张卡，先读哪张。没有快照的应用或尚未运行的任务也能从这里打开。
    members.sortedByDescending { it.id == members[focused].id }.forEach { card ->
        val all = metrics.getValue(card.id)
        val own = all - shared
        if (own.isNotEmpty() || all.isEmpty()) key(card.id) { MemberReadings(card, own, open) }
    }
}

/** 概览传入该成员的特有指标，按目标对比则传入统一的手选指标，包括需要保留的缺值。 */
@Composable
internal fun MemberReadings(card: CardRecord, metrics: List<ComparisonMetric>, open: ((CardRecord) -> Unit)? = null) {
    DockCardFrame(containerColor = if (open != null) DockColors.Surface else DockColors.SurfaceSubtle) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CardSourceIcon(card, 36.dp)
                Column(Modifier.weight(1f)) {
                    Text(card.spaceTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    val source = if (card.rule?.sourceId?.startsWith("demo.") == true) "演示" else card.resultSource()
                    val time = card.snapshot?.let { formatShortTimestamp(it.fetchedAt) }
                    val caption = listOfNotNull(source.takeIf { it.isNotBlank() }, time).joinToString(" · ")
                    if (caption.isNotEmpty()) Text(caption, style = MaterialTheme.typography.bodySmall,
                        color = DockColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (open != null) TextButton({ open(card) }, Modifier.testTag("overview_open_${card.id}")) { Text("打开") }
            }
            metrics.forEach { metric ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(metric.label, Modifier.weight(.37f), style = MaterialTheme.typography.bodyMedium,
                        color = DockColors.Muted)
                    ComparisonValue(card, metric, Modifier.weight(.63f).heightIn(min = 36.dp))
                }
            }
        }
    }
}
