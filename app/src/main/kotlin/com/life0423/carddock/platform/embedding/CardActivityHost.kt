package com.life0423.carddock.platform.embedding

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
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
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.routes.PageRouteService
import com.life0423.carddock.ui.CardMaterialsActivity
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

/** 系统嵌入的来源 Activity 自行接收触摸；卡坞只绘制工具栏与不可用状态。 */
class CardActivityHost : ComponentActivity() {
    private var rule: SplitPairRule? = null
    private var failure by mutableStateOf<String?>(null)
    private var verified = false
    private var visibleSplit by mutableStateOf<SplitInfo?>(null)
    private var expanded by mutableStateOf(false)
    private var inlineMenu by mutableStateOf(false)
    private var routeStatus by mutableStateOf<String?>(null)
    private var routeJob: Job? = null

    @Suppress("DEPRECATION") // finishActivity(requestCode) lets us close a launch the system failed to embed.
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
        val controller = cardId?.let { (application as CardDockApplication).container.controller }
        val encodedRoute = intent.getStringExtra(PageRouteActivity.ROUTE)
        val route = encodedRoute?.let { Json.decodeFromString<PageRoute>(it) }
        expanded = savedInstanceState?.getBoolean("expanded") == true
        routeStatus = savedInstanceState?.getString("routeStatus")
        val materials = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == Activity.RESULT_OK) finish() // 卡片已删除。
        }
        fun selectMenuItem(result: Int) {
            when (result) {
                CardActivityHost.TOGGLE_PIN -> if (cardId != null) controller?.actions?.togglePin?.invoke(cardId)
                RESULT_RECORD_ROUTE -> { setResult(result); finish() }
                EDIT_MATERIALS -> {
                    val editor = ComponentName(this, CardMaterialsActivity::class.java)
                    if (rule != null) RuleController.getInstance(this).addRule(
                        ActivityRule.Builder(setOf(ActivityFilter(editor, null)))
                            .setTag("carddock-materials-editor").setAlwaysExpand(true).build())
                    materials.launch(Intent().setComponent(editor).putExtra(CARD_ID, cardId))
                }
            }
        }
        fun setInline(open: Boolean) {
            val split = visibleSplit ?: return
            inlineMenu = open
            SplitController.getInstance(this).updateSplitAttributes(split, splitAttributes(expanded))
        }
        fun launchOutside() {
            val external = if (encodedRoute != null) Intent(this, PageRouteActivity::class.java)
                .putExtra(PageRouteActivity.ROUTE, encodedRoute)
            else target?.let { Intent.makeMainActivity(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) } ?: return
            try {
                routeJob?.cancel()
                startActivity(external)
                finish()
            } catch (_: ActivityNotFoundException) {
                routeStatus = "来源入口已不可用"
            } catch (_: SecurityException) {
                routeStatus = "来源应用未允许打开此入口"
            }
        }
        setContent {
            CardDockTheme {
                val unavailable = failure
                BackHandler(inlineMenu) { setInline(false) }
                // 后备状态仅占一张卡片；嵌入成功时工具栏紧靠来源内容。
                // 部分系统给透明主窗口整屏坐标，工具栏仍须贴在系统分配给来源的实际分界上。
                val frameHeight = if (appCard && unavailable == null) Modifier.heightIn(max = (toolbarHeight(expanded) + if (inlineMenu) 160f else 0f).dp) else Modifier
                Box(frameHeight.fillMaxSize().background(if (appCard) androidx.compose.ui.graphics.Color.Black.copy(alpha = .32f) else DockColors.Background).statusBarsPadding(),
                    contentAlignment = if (unavailable == null) Alignment.BottomCenter else Alignment.Center) {
                    val frame = if (unavailable != null) Modifier.widthIn(max = 440.dp).padding(16.dp) else Modifier
                    Surface(frame.fillMaxWidth(), color = DockColors.Surface,
                        shape = when {
                            unavailable != null -> RoundedCornerShape(20.dp)
                            appCard -> RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
                            else -> RoundedCornerShape(0.dp)
                        },
                        border = if (unavailable != null) BorderStroke(0.6.dp, DockColors.Outline) else null) {
                        Column {
                            val state = controller?.state?.collectAsState()?.value
                            val pinned = state?.cards?.find { it.id == cardId }?.pinOrder != null
                            SourceToolbar(
                                title = if (route != null && verified && routeStatus == null) "$title · ${route.targetLabel}" else title,
                                status = routeStatus, appCard = appCard,
                                expanded = expanded,
                                canResize = unavailable == null && visibleSplit != null &&
                                    WindowSdkExtensions.getInstance().extensionVersion >= 3,
                                onClose = ::finish,
                                onResize = {
                                    visibleSplit?.let { split ->
                                        inlineMenu = false
                                        expanded = !expanded
                                        SplitController.getInstance(this@CardActivityHost)
                                            .updateSplitAttributes(split, splitAttributes(expanded))
                                    }
                                },
                                fallbackMenu = unavailable != null, pinned = pinned, hasRoute = route != null,
                                onSelect = ::selectMenuItem,
                                onSettings = { setInline(!inlineMenu) },
                            )
                            if (inlineMenu && unavailable == null) {
                                Box(Modifier.fillMaxWidth().heightIn(max = 160.dp), contentAlignment = Alignment.TopEnd) {
                                    Box(Modifier.matchParentSize().clickable(indication = null,
                                        interactionSource = remember { MutableInteractionSource() },
                                        onClickLabel = "关闭菜单", onClick = { setInline(false) }))
                                    Surface(Modifier.padding(end = 4.dp).width(176.dp), shape = RoundedCornerShape(14.dp),
                                        color = DockColors.Surface, border = BorderStroke(.6.dp, DockColors.Outline)) {
                                        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                                            CardMenuItems(pinned, route != null) {
                                                setInline(false)
                                                selectMenuItem(it)
                                            }
                                        }
                                    }
                                }
                            }
                            if (unavailable != null) {
                                Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(unavailable, style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                                    if (appCard && target != null) Button(onClick = ::launchOutside) {
                                        Text(if (route == null) "在原应用中打开" else "在原应用中打开 · ${route.targetLabel}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (failure != null) return
        if (target == null || !supportsCardActivityEmbedding() || !canEmbedActivity(target) ||
            (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID && !isCardWidgetEditor(target, widgetId))) {
            failure = "当前设备或来源页面不支持在卡坞内打开。"
            return
        }
        val attrs = splitAttributes(expanded)
        val pair = SplitPairRule.Builder(setOf(SplitPairFilter(componentName, target, null)))
            .setTag("carddock-source-" + target.flattenToString())
            .setMinWidthDp(0).setMinHeightDp(0).setMinSmallestWidthDp(0)
            .setMaxAspectRatioInPortrait(EmbeddingAspectRatio.ALWAYS_ALLOW)
            .setMaxAspectRatioInLandscape(EmbeddingAspectRatio.ALWAYS_ALLOW)
            .setFinishSecondaryWithPrimary(SplitRule.FinishBehavior.ALWAYS)
            .setDefaultSplitAttributes(attrs).build()
        RuleController.getInstance(this).addRule(pair)
        rule = pair
        if (savedInstanceState == null) {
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
            if (isFinishing) return@launch
            if (embedded != null && failure == null) {
                visibleSplit = embedded
                setResult(Activity.RESULT_OK)
                if (route != null && !verified) {
                    routeStatus = "正在前往 · ${route.targetLabel}"
                    routeJob = lifecycleScope.launch {
                        val service = PageRouteService.instance
                        routeStatus = when {
                            !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) -> "目标页导航已中断"
                            service == null -> "未到达目标页 · 页面导航未开启"
                            !service.beginControls(route.packageName) -> "未到达目标页 · 页面导航正在使用"
                            else -> {
                                // 同一个嵌入 Activity 换页时，缓存可能仍是点击前的列表。
                                val cached = service.isCacheEnabled
                                if (cached) service.setCacheEnabled(false)
                                try {
                                    service.follow(route, display?.displayId ?: android.view.Display.DEFAULT_DISPLAY)
                                        ?.let { "未到达目标页 · $it" }
                                } finally {
                                    if (cached) service.setCacheEnabled(true)
                                    service.endControls(route.packageName)
                                }
                            }
                        }
                    }
                }
                verified = true
            } else if (failure == null && !isFinishing) {
                failure = "系统没有在卡坞内显示这个页面。"
                setResult(Activity.RESULT_CANCELED)
                finishActivity(SOURCE_REQUEST)
            }
        }
    }

    @Deprecated("Use the source request code to finish an unembedded launch")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SOURCE_REQUEST && failure == null) {
            if (verified) finish() else failure = "来源页面已关闭。"
        }
    }

    /** 使用任务完整高度换算工具栏所需空间，展开时保留关闭与收起。 */
    private fun splitAttributes(expanded: Boolean): SplitAttributes {
        val taskHeightDp = androidx.window.layout.WindowMetricsCalculator.getOrCreate()
            .computeMaximumWindowMetrics(this).bounds.height() / resources.displayMetrics.density
        val ratio = ((toolbarHeight(expanded) + if (inlineMenu) 160f else 0f) / taskHeightDp)
            .coerceIn(.05f, if (inlineMenu) .85f else .48f)
        return SplitAttributes.Builder().setLayoutDirection(SplitAttributes.LayoutDirection.TOP_TO_BOTTOM)
            .setSplitType(SplitAttributes.SplitType.ratio(ratio)).build()
    }

    private fun toolbarHeight(expanded: Boolean): Float {
        val top = androidx.core.view.ViewCompat.getRootWindowInsets(window.decorView)
            ?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.statusBars() or
                androidx.core.view.WindowInsetsCompat.Type.displayCutout())?.top
        val inset = top?.div(resources.displayMetrics.density) ?: 48f
        return inset + 48f + if (expanded) 2f else 56f
    }

    override fun finish() {
        routeJob?.cancel()
        super.finish()
    }

    override fun onStop() {
        if (routeJob?.isActive == true) {
            routeJob?.cancel()
            routeStatus = "目标页导航已中断"
        }
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("expanded", expanded)
        outState.putString("routeStatus", if (routeJob?.isActive == true) "目标页导航已中断" else routeStatus)
        outState.putBoolean("verified", verified)
        outState.putString("failure", failure)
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
    onSelect: (Int) -> Unit, onSettings: () -> Unit) {
    var popup by remember { mutableStateOf(false) }
    var legacyMenu by remember(canResize, fallbackMenu) { mutableStateOf(false) }
    BackHandler(legacyMenu) { legacyMenu = false }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) {
            Icon(if (appCard) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                if (appCard) "关闭窗口" else "返回卡坞", Modifier.size(20.dp))
        }
        if (legacyMenu) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                for ((label, action) in cardMenuOptions(pinned, hasRoute)) {
                    TextButton(onClick = { legacyMenu = false; onSelect(action) }) { Text(label, maxLines = 1) }
                }
            }
        } else Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
            status?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall, color = DockColors.Muted) }
        }
        if (appCard && canResize) IconButton(onClick = onResize) {
            Text(if (expanded) "↙" else "↗", Modifier.clearAndSetSemantics {
                contentDescription = if (expanded) "收起窗口" else "展开窗口"
            }, style = MaterialTheme.typography.titleLarge)
        }
        if (appCard) Box {
            IconButton(onClick = {
                when {
                    fallbackMenu -> popup = true
                    canResize -> onSettings()
                    else -> legacyMenu = !legacyMenu
                }
            }) { Icon(Icons.Rounded.Settings, "卡片设置", Modifier.size(21.dp)) }
            if (fallbackMenu) DropdownMenu(expanded = popup, onDismissRequest = { popup = false },
                shape = RoundedCornerShape(14.dp), containerColor = DockColors.Surface) {
                CardMenuItems(pinned, hasRoute) { popup = false; onSelect(it) }
            }
        }
    }
}

private fun cardMenuOptions(pinned: Boolean, hasRoute: Boolean) = listOf(
    (if (pinned) "取消置顶" else "置顶") to CardActivityHost.TOGGLE_PIN,
    (if (hasRoute) "更改直达页面" else "设置直达页面") to CardActivityHost.RESULT_RECORD_ROUTE,
    "封面与资料" to CardActivityHost.EDIT_MATERIALS,
)

@Composable
private fun CardMenuItems(pinned: Boolean, hasRoute: Boolean, onSelect: (Int) -> Unit) {
    for ((label, action) in cardMenuOptions(pinned, hasRoute)) {
        DropdownMenuItem(text = { Text(label) }, onClick = { onSelect(action) })
    }
}
