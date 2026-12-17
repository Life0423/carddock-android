package com.life0423.carddock.platform.embedding

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.life0423.carddock.ui.CardSignalDialog
import com.life0423.carddock.ui.formatShortTimestamp
import com.life0423.carddock.ui.rememberNoticeTime
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.window.WindowSdkExtensions
import androidx.window.embedding.ActivityFilter
import androidx.window.embedding.ActivityRule
import androidx.window.embedding.EmbeddingAspectRatio
import androidx.window.embedding.RuleController
import androidx.window.embedding.SplitAttributes
import androidx.window.embedding.SplitController
import androidx.window.embedding.SplitInfo
import androidx.window.embedding.SplitPairFilter
import androidx.window.embedding.SplitPairRule
import androidx.window.embedding.SplitRule
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.bindWorkspace
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.routes.PageRouteService
import com.life0423.carddock.ui.CardMaterialsActivity
import com.life0423.carddock.ui.DockIcons
import com.life0423.carddock.ui.WidgetCoverChoice
import com.life0423.carddock.ui.AppCoverPicture
import com.life0423.carddock.ui.CardPortrait
import com.life0423.carddock.ui.PaperIllustrations
import com.life0423.carddock.ui.paperWash
import com.life0423.carddock.ui.rememberAppCover
import com.life0423.carddock.platform.routes.AppControlActivity
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun Context.supportsCardActivityEmbedding(): Boolean =
    Build.VERSION.SDK_INT >= 33 && WindowSdkExtensions.getInstance().extensionVersion >= 2 &&
        SplitController.getInstance(this).splitSupportStatus == SplitController.SplitSupportStatus.SPLIT_AVAILABLE

private const val MENU_HEIGHT_DP = 256

/** 系统嵌入的来源 Activity 自行接收触摸，卡坞只绘制工具栏与不可用状态。 */
class CardActivityHost : ComponentActivity() {
    private var rule: SplitPairRule? = null
    private var failure by mutableStateOf<String?>(null)
    private var verified by mutableStateOf(false)
    private var visibleSplit by mutableStateOf<SplitInfo?>(null)
    private var expanded by mutableStateOf(false)
    private var inlineMenu by mutableStateOf(false)
    private var editingSignals by mutableStateOf(false)
    private var primaryHeightDp by mutableFloatStateOf(0f)
    private var appliedLayout: SplitAttributes? = null
    private var resizable = false
    private var routeStatus by mutableStateOf<String?>(null)
    private var routeJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        val target = intent.getStringExtra(TARGET)?.let(ComponentName::unflattenFromString)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val title = intent.getStringExtra(TITLE).orEmpty()
        failure = savedInstanceState?.getString("failure")
        verified = savedInstanceState?.getBoolean("verified") == true
        val cardId = intent.getStringExtra(CARD_ID)
        val appCard = cardId != null
        resizable = appCard && WindowSdkExtensions.getInstance().extensionVersion >= 3
        val active = if (application is CardDockApplication) bindWorkspace() ?: return else null
        val controller = active?.controller?.takeIf { appCard }
        val encodedRoute = intent.getStringExtra(PageRouteActivity.ROUTE)
        val route = encodedRoute?.let { Json.decodeFromString<PageRoute>(it) }
        val outsideLabel = route?.let { "在原应用中打开 · ${it.targetLabel}" } ?: "在原应用中打开"
        val splitIntent = if (appCard && route == null && target != null && Build.VERSION.SDK_INT >= 32)
            AppControlActivity.intent(this, target, title) else null
        expanded = savedInstanceState?.getBoolean("expanded") == true
        routeStatus = savedInstanceState?.getString("routeStatus")
        val materials = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == Activity.RESULT_OK) finish() // 卡片已删除。
        }
        editingSignals = savedInstanceState?.getBoolean("editingSignals") == true
        fun selectMenuItem(result: Int) {
            when (result) {
                EDIT_SIGNALS -> editingSignals = true
                CardActivityHost.TOGGLE_PIN -> if (cardId != null) controller?.actions?.togglePin?.invoke(cardId)
                RESULT_RECORD_ROUTE -> { setResult(result); finish() }
                EDIT_MATERIALS, DELETE_CARD -> {
                    // 让确认框和资料编辑器一样占满任务窗口，避免被分区裁切，取消后仍回到原应用。
                    val editor = ComponentName(this, CardMaterialsActivity::class.java)
                    if (rule != null) RuleController.getInstance(this).addRule(
                        ActivityRule.Builder(setOf(ActivityFilter(editor, null)))
                            .setTag("carddock-materials-editor").setAlwaysExpand(true).build())
                    materials.launch(Intent().setComponent(editor).putExtra(CARD_ID, cardId)
                        .putExtra(CardMaterialsActivity.CONFIRM_DELETE, result == DELETE_CARD))
                }
            }
        }
        fun updateWindow(openMenu: Boolean, expand: Boolean = expanded) {
            if (visibleSplit == null || !resizable) return
            inlineMenu = openMenu
            expanded = expand
            syncLayout()
        }
        fun launchSplit() {
            val panel = splitIntent ?: return
            // 未核验过来源时，由分屏面板回传结果。返回时不再多出一层旧的入口窗。
            if (!verified) panel.addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
            startActivity(panel)
            finish()
        }
        fun launchOutside() {
            val external = if (encodedRoute != null) Intent(this, PageRouteActivity::class.java)
                .putExtra(PageRouteActivity.ROUTE, encodedRoute).apply {
                    // 宿主先结束，尚未核验的路线由实际到达目标页的导航会话直接返回结果。
                    if (!verified) addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
                }
            else target?.let { Intent.makeMainActivity(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) } ?: return
            try {
                startActivity(external)
                // 只有普通入口可把明确的“在原应用中打开”算作使用。直达卡仍须核验目的页。
                if (encodedRoute == null) setResult(RESULT_OPENED_EXTERNALLY)
                finish()
            } catch (_: ActivityNotFoundException) {
                if (failure != null) failure = "来源入口已不可用，请确认应用已安装并启用。"
                else routeStatus = "来源入口已不可用"
            } catch (_: SecurityException) {
                if (failure != null) failure = "来源应用未允许打开此入口"
                else routeStatus = "来源应用未允许打开此入口"
            }
        }
        setContent {
            CardDockTheme {
                val unavailable = failure
                val scope = rememberCoroutineScope()
                // 系统对整个分区做纵向变形。在分区切换前淡出文字，避免把标题和图标拉长。
                val chrome = remember { Animatable(if (appCard && unavailable == null) 0f else 1f) }
                LaunchedEffect(unavailable) { chrome.animateTo(1f, tween(170)) }
                fun resize() {
                    if (chrome.isRunning) return
                    scope.launch {
                        chrome.animateTo(0f, tween(70))
                        updateWindow(false, !expanded)
                        chrome.animateTo(1f, tween(130, delayMillis = 145))
                    }
                }
                BackHandler(inlineMenu) { updateWindow(false) }
                // 部分系统给透明主窗口整屏坐标，工具栏仍须贴在系统分配给来源的实际分界上。
                val frameHeight = if (unavailable == null) Modifier.wrapContentHeight(Alignment.Top)
                    .heightIn(max = primaryHeightDp.dp) else Modifier
                val insets = if (unavailable != null) Modifier.safeDrawingPadding() else Modifier.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                Box(frameHeight.fillMaxSize().background(if (appCard) androidx.compose.ui.graphics.Color.Black.copy(alpha = .32f) else DockColors.Background).then(insets),
                    contentAlignment = if (unavailable != null) Alignment.Center else Alignment.BottomCenter) {
                    if (appCard) Box(Modifier.matchParentSize().clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                        onClickLabel = if (inlineMenu) "关闭菜单" else "收起应用卡",
                    ) { if (inlineMenu) updateWindow(false) else finish() })
                    val frame = if (unavailable != null) Modifier.widthIn(max = 440.dp).padding(16.dp) else Modifier
                    Surface(frame.fillMaxWidth(), color = DockColors.Surface,
                        shape = when {
                            unavailable != null -> RoundedCornerShape(24.dp)
                            appCard -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                            else -> RoundedCornerShape(0.dp)
                        },
                        border = BorderStroke(0.6.dp, DockColors.Outline)) {
                        Column {
                            val state = controller?.state?.collectAsState()?.value
                            val card = state?.cards?.find { it.id == cardId }
                            val pinned = card?.pinOrder != null
                            val signals = active?.signals
                            val noticeTime = if (card != null && signals != null) {
                                if (editingSignals) CardSignalDialog(card, signals) { editingSignals = false }
                                rememberNoticeTime(card, signals)
                            } else null
                            SourceToolbar(
                                title = if (route != null && verified && routeStatus == null) "$title · ${route.targetLabel}" else title,
                                status = routeStatus ?: noticeTime?.let {
                                    "来源通知 · ${formatShortTimestamp(it)} · 待核实"
                                }, appCard = appCard,
                                expanded = expanded,
                                canResize = unavailable == null && visibleSplit != null && resizable,
                                onClose = ::finish,
                                onResize = ::resize,
                                modifier = Modifier.graphicsLayer { alpha = chrome.value },
                                fallbackMenu = unavailable != null, pinned = pinned, hasRoute = route != null,
                                onSelect = ::selectMenuItem,
                                onSettings = { updateWindow(!inlineMenu) },
                                outsideLabel = outsideLabel,
                                onOutside = ::launchOutside,
                                onSplit = if (splitIntent != null) ::launchSplit else null,
                            )
                            if (inlineMenu && unavailable == null) {
                                Box(Modifier.fillMaxWidth().heightIn(max = MENU_HEIGHT_DP.dp), contentAlignment = Alignment.TopEnd) {
                                    Box(Modifier.matchParentSize().clickable(indication = null,
                                        interactionSource = remember { MutableInteractionSource() },
                                        onClickLabel = "关闭菜单", onClick = { updateWindow(false) }))
                                    Surface(Modifier.padding(end = 8.dp).width(216.dp), shape = RoundedCornerShape(14.dp),
                                        color = DockColors.Surface, border = BorderStroke(.6.dp, DockColors.Outline)) {
                                        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                                            CardMenuItems(pinned, route != null) {
                                                updateWindow(false)
                                                selectMenuItem(it)
                                            }
                                        }
                                    }
                                }
                            }
                            if (unavailable != null) {
                                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                                    .padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (appCard && target != null) {
                                        // 只在系统无法嵌入时复用卡面，正常的来源窗口不加载插图或重复挂载组件。
                                        PaperIllustrations {
                                            val cover = if (card != null) rememberAppCover(card)
                                                else rememberAppCover(target.flattenToString(), title)
                                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                                .paperWash(cover.ink).padding(start = 8.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(route?.targetLabel ?: "应用入口", color = DockColors.Text,
                                                        fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge)
                                                    Text(unavailable, style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                                                }
                                                if (card == null) AppCoverPicture(cover, Modifier.size(72.dp))
                                                else CardPortrait(card, cover, Modifier.size(72.dp))
                                            }
                                        }
                                        val button = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        val shape = RoundedCornerShape(14.dp)
                                        Button(onClick = ::launchOutside, modifier = button, shape = shape) { Text(outsideLabel) }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            val option = Modifier.weight(1f).heightIn(min = 48.dp)
                                            val padding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                            if (splitIntent != null) {
                                                OutlinedButton(onClick = ::launchSplit, modifier = option, shape = shape, contentPadding = padding) {
                                                    Icon(DockIcons.SplitScreen, null, Modifier.size(18.dp))
                                                    Text("分屏操控", Modifier.padding(start = 6.dp))
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = { selectMenuItem(RESULT_RECORD_ROUTE) },
                                                modifier = option, shape = shape, contentPadding = padding,
                                            ) {
                                                Icon(DockIcons.Route, null, Modifier.size(18.dp))
                                                Text(if (route == null) "设置直达" else "更改直达", Modifier.padding(start = 6.dp))
                                            }
                                        }
                                        if (card != null && card.coverUri == null && active != null) {
                                            WidgetCoverChoice(card, active.widgets,
                                                actionLabel = "把应用组件放到卡面", onBound = ::finish)
                                        }
                                    } else {
                                        Text(unavailable, style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (failure != null) return
        when {
            target == null -> failure = "来源入口已不可用"
            !supportsCardActivityEmbedding() -> failure = "当前设备不支持卡内窗口"
            !canEmbedActivity(target) -> failure = "此应用入口不支持卡内窗口"
            widgetId != AppWidgetManager.INVALID_APPWIDGET_ID && !isCardWidgetEditor(target, widgetId) ->
                failure = "此组件不支持在卡坞内编辑"
            route != null && !verified && PageRouteService.instance == null ->
                failure = "未到达目标页，请先开启页面导航"
            else -> embed(target, widgetId, route, launchSource = savedInstanceState == null)
        }
    }

    /** 重建时只恢复系统嵌入规则和观察者，避免再次启动来源。 */
    @Suppress("DEPRECATION")
    private fun embed(target: ComponentName, widgetId: Int, route: PageRoute?, launchSource: Boolean) {
        val attrs = splitAttributes()
        appliedLayout = attrs
        val pair = SplitPairRule.Builder(setOf(SplitPairFilter(componentName, target, null)))
            .setTag("carddock-source-" + target.flattenToString())
            .setMinWidthDp(0).setMinHeightDp(0).setMinSmallestWidthDp(0)
            .setMaxAspectRatioInPortrait(EmbeddingAspectRatio.ALWAYS_ALLOW)
            .setMaxAspectRatioInLandscape(EmbeddingAspectRatio.ALWAYS_ALLOW)
            .setFinishSecondaryWithPrimary(SplitRule.FinishBehavior.ALWAYS)
            .setDefaultSplitAttributes(attrs).build()
        RuleController.getInstance(this).addRule(pair)
        rule = pair
        if (launchSource) {
            val source = if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            } else Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            try {
                startActivityForResult(source.setComponent(target), SOURCE_REQUEST)
            } catch (_: ActivityNotFoundException) {
                failure = "来源页面已不可用。"
                return
            } catch (_: SecurityException) {
                failure = "来源应用未允许打开这个页面。"
                return
            }
        }
        lifecycleScope.launch {
            val embedded = withTimeoutOrNull(8000L) {
                SplitController.getInstance(this@CardActivityHost).splitInfoList(this@CardActivityHost)
                    .mapNotNull { splits -> splits.firstOrNull {
                        this@CardActivityHost in it.primaryActivityStack && !it.secondaryActivityStack.isEmpty &&
                            it.splitAttributes.layoutDirection == SplitAttributes.LayoutDirection.TOP_TO_BOTTOM &&
                            it.splitAttributes.splitType != SplitAttributes.SplitType.SPLIT_TYPE_EXPAND
                    } }.first()
            }
            if (isFinishing || failure != null) return@launch
            if (embedded == null) {
                showFallback("系统未能在卡坞内显示这个页面")
                return@launch
            }
            visibleSplit = embedded
            // 分区出现只证明来源已嵌入。保存了路线的卡还须由导航服务确认目标页。
            if (route == null || verified) {
                confirmWindow()
            } else {
                routeStatus = "正在前往 · ${route.targetLabel}"
                routeJob = lifecycleScope.launch {
                    val error = followRoute(route)
                    if (error == null) confirmWindow() else showFallback("未到达目标页 · $error")
                }
            }
        }
    }

    /** 返回空值表示页面特征已匹配，离开窗口时释放本次导航占用。 */
    private suspend fun followRoute(route: PageRoute): String? {
        val service = lifecycle.withStarted { PageRouteService.instance } ?: return "页面导航未开启"
        if (Build.VERSION.SDK_INT < 33 || !service.beginControls(route.packageName)) return "页面导航不可用"
        // 同一个嵌入 Activity 换页时，缓存可能仍是点击前的列表。
        val cached = service.isCacheEnabled
        if (cached) service.setCacheEnabled(false)
        return try {
            service.follow(route, window.decorView.display?.displayId ?: android.view.Display.DEFAULT_DISPLAY)
        } finally {
            if (cached) service.setCacheEnabled(true)
            service.endControls(route.packageName)
        }
    }

    private fun confirmWindow() {
        verified = true
        routeStatus = null
        setResult(Activity.RESULT_OK)
    }

    private fun showFallback(message: String) {
        failure = message
        visibleSplit = null
        inlineMenu = false
        verified = false
        routeStatus = null
        setResult(Activity.RESULT_CANCELED)
        finishActivity(SOURCE_REQUEST)
    }

    // 无法嵌入时要用同一请求码结束来源，避免兜底界面被它遮住。
    @Suppress("DEPRECATION")
    @Deprecated("Use the source request code to finish an unembedded launch")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SOURCE_REQUEST && failure == null && !isFinishing) {
            if (verified) finish() else {
                routeJob?.cancel()
                showFallback("来源页面已关闭")
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        syncLayout()
    }

    /** 旋转后系统会沿用原分区比例，工具栏的实际高度却不随之缩小。仅比例变化时再通知系统。 */
    private fun syncLayout() {
        val split = visibleSplit ?: return
        val next = splitAttributes()
        if (!resizable || next == appliedLayout) return
        appliedLayout = next
        SplitController.getInstance(this).updateSplitAttributes(split, next)
    }

    /** 收起时留出约四分之一的可用高度。旧系统不支持动态调整，按短边预留横屏工具栏。 */
    private fun splitAttributes(): SplitAttributes {
        val bounds = androidx.window.layout.WindowMetricsCalculator.getOrCreate()
            .computeMaximumWindowMetrics(this).bounds
        // 系统尚未给出最大窗口时，不能用零高分区裁掉工具栏。
        val taskHeightDp = if (bounds.height() > 0) bounds.height() / resources.displayMetrics.density
            else resources.configuration.screenHeightDp.toFloat()
        val top = androidx.core.view.ViewCompat.getRootWindowInsets(window.decorView)
            ?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.statusBars() or
                androidx.core.view.WindowInsetsCompat.Type.displayCutout())?.top
        val initialTop = if (top == null && Build.VERSION.SDK_INT >= 33) {
            // 初次布局前 View 尚未附着，直接使用系统公布的任务顶部安全区域。
            windowManager.maximumWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.displayCutout()).top
        } else top
        val inset = initialTop?.div(resources.displayMetrics.density) ?: 48f
        val toolbar = inset + maxOf(64f, 36f * resources.configuration.fontScale + 12f)
        val gap = if (resizable && !expanded) (taskHeightDp - toolbar) * .27f else 0f
        val menu = if (inlineMenu) MENU_HEIGHT_DP else 0
        val fixed = !resizable && intent.hasExtra(CARD_ID) && !bounds.isEmpty
        val extent = if (fixed) minOf(bounds.width(), bounds.height()) / resources.displayMetrics.density else taskHeightDp
        val ratio = ((toolbar + gap + menu) / extent).coerceIn(.05f, if (inlineMenu) .85f else .55f)
        primaryHeightDp = taskHeightDp * ratio
        return SplitAttributes.Builder().setLayoutDirection(SplitAttributes.LayoutDirection.TOP_TO_BOTTOM)
            .setSplitType(SplitAttributes.SplitType.ratio(ratio)).build()
    }

    override fun finish() {
        routeJob?.cancel()
        super.finish()
    }

    override fun onStop() {
        if (routeJob?.isActive == true) {
            routeJob?.cancel()
            showFallback("目标页导航已中断")
        }
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("editingSignals", editingSignals)
        outState.putBoolean("expanded", expanded)
        outState.putString("routeStatus", if (routeJob?.isActive == true) null else routeStatus)
        outState.putBoolean("verified", verified)
        outState.putString("failure", if (routeJob?.isActive == true) "目标页导航已中断" else failure)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) rule?.let { RuleController.getInstance(this).removeRule(it) }
        super.onDestroy()
    }

    companion object {
        internal const val TOGGLE_PIN = Activity.RESULT_FIRST_USER + 2
        internal const val EDIT_MATERIALS = Activity.RESULT_FIRST_USER
        const val RESULT_RECORD_ROUTE = Activity.RESULT_FIRST_USER + 1
        const val RESULT_OPENED_EXTERNALLY = Activity.RESULT_FIRST_USER + 3
        internal const val EDIT_SIGNALS = Activity.RESULT_FIRST_USER + 4
        internal const val DELETE_CARD = Activity.RESULT_FIRST_USER + 5
        internal const val CARD_ID = "cardId"
        private const val TARGET = "component"
        private const val TITLE = "title"
        private const val SOURCE_REQUEST = 611

        fun openIntent(context: Context, component: ComponentName, title: String, widgetId: Int? = null,
            cardId: String? = null, route: PageRoute? = null): Intent =
            Intent(context, CardActivityHost::class.java).putExtra(TARGET, component.flattenToString())
                .putExtra(TITLE, title).putExtra(CARD_ID, cardId).apply {
                    widgetId?.let { putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, it) }
                    route?.let { putExtra(PageRouteActivity.ROUTE, Json.encodeToString(it)) }
                }
    }
}

@Composable
internal fun SourceToolbar(title: String, status: String?, appCard: Boolean, expanded: Boolean,
    canResize: Boolean, onClose: () -> Unit, onResize: () -> Unit, fallbackMenu: Boolean, pinned: Boolean, hasRoute: Boolean,
    onSelect: (Int) -> Unit, onSettings: () -> Unit,
    modifier: Modifier = Modifier, outsideLabel: String = "在原应用中打开",
    onOutside: (() -> Unit)? = null, onSplit: (() -> Unit)? = null) {
    var popup by remember { mutableStateOf(false) }
    var legacyMenu by remember(canResize, fallbackMenu) { mutableStateOf(false) }
    BackHandler(legacyMenu) { legacyMenu = false }
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Box(Modifier.size(36.dp).background(DockColors.Raised, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (appCard) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                    if (appCard) "关闭窗口" else "返回卡坞", Modifier.size(20.dp), tint = DockColors.Text)
            }
        }
        if (legacyMenu) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                for ((label, action) in cardMenuOptions(pinned, hasRoute)) {
                    TextButton(onClick = { legacyMenu = false; onSelect(action) }) {
                        Text(label, maxLines = 1, color = if (action == CardActivityHost.DELETE_CARD) DockColors.Error else DockColors.Text)
                    }
                }
            }
        } else Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
            status?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium, color = DockColors.Muted) }
        }
        if (appCard && !fallbackMenu && !legacyMenu) {
            if (onOutside != null) WindowAction(DockIcons.Smartphone, "原应用", outsideLabel, onOutside)
            if (onSplit != null) WindowAction(DockIcons.SplitScreen, "分屏", "分屏操控", onSplit)
            if (canResize) {
                val label = if (expanded) "收起" else "展开"
                WindowAction(if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                    label, "${label}窗口", onResize, highlighted = true)
            }
        }
        if (appCard) Box {
            IconButton(modifier = Modifier.size(48.dp), onClick = {
                when {
                    fallbackMenu -> popup = true
                    canResize -> onSettings()
                    else -> legacyMenu = !legacyMenu
                }
            }) { Icon(Icons.Rounded.Settings, "卡片设置", Modifier.size(22.dp), tint = DockColors.Text) }
            if (fallbackMenu) DropdownMenu(expanded = popup, onDismissRequest = { popup = false },
                shape = RoundedCornerShape(14.dp), containerColor = DockColors.Surface) {
                CardMenuItems(pinned, hasRoute) { popup = false; onSelect(it) }
            }
        }
    }
}

/** 动作名称随系统字号增长，图标和文字共用整块点击区域。 */
@Composable
private fun WindowAction(icon: ImageVector, label: String, description: String, onClick: () -> Unit,
                         highlighted: Boolean = false) {
    val color = if (highlighted) DockColors.Accent else DockColors.Text
    Column(
        modifier = Modifier.clip(RoundedCornerShape(14.dp))
            .background(if (highlighted) DockColors.AccentSoft else DockColors.Surface)
            .clickable(role = Role.Button, onClick = onClick)
            .widthIn(min = 48.dp).heightIn(min = 48.dp).padding(horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, description, Modifier.size(20.dp), tint = color)
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, color = color)
    }
}

private fun cardMenuOptions(pinned: Boolean, hasRoute: Boolean) = listOf(
    (if (pinned) "取消置顶" else "置顶") to CardActivityHost.TOGGLE_PIN,
    (if (hasRoute) "更改直达页面" else "设置直达页面") to CardActivityHost.RESULT_RECORD_ROUTE,
    "卡面与提醒" to CardActivityHost.EDIT_SIGNALS,
    "封面与资料" to CardActivityHost.EDIT_MATERIALS,
    "删除卡片" to CardActivityHost.DELETE_CARD,
)

@Composable
private fun CardMenuItems(pinned: Boolean, hasRoute: Boolean, onSelect: (Int) -> Unit) {
    for ((label, action) in cardMenuOptions(pinned, hasRoute)) {
        DropdownMenuItem(text = {
            Text(label, color = if (action == CardActivityHost.DELETE_CARD) DockColors.Error else DockColors.Text)
        }, onClick = { onSelect(action) })
    }
}
