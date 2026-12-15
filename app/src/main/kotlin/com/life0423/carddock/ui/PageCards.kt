package com.life0423.carddock.ui

import android.app.Activity
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.mika.nativePreviewUnavailableReason
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.embedding.CardActivityHost
import com.life0423.carddock.platform.embedding.canEmbedActivity
import com.life0423.carddock.platform.embedding.isCardWidgetEditor
import com.life0423.carddock.platform.embedding.supportsCardActivityEmbedding
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockCheckCircle
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.ui.theme.dockPressable
import java.io.IOException
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 同一入口解析粘贴或分享来的 HTTPS 链接。仅打开链接，由用户核对抵达的页面。 */
internal fun pageLink(text: String): URI? {
    val candidate = Regex("""https://[^\s<>"「」【】]+""").find(text)?.value?.trimEnd('。', '，', '）') ?: return null
    val link = try { URI(candidate) } catch (_: java.net.URISyntaxException) { return null }
    return link.takeIf { it.host != null && it.userInfo == null }
}

private fun openPage(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

internal fun Context.hasLivePreviewExperiment(): Boolean =
    Build.VERSION.SDK_INT >= 34 && applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

/** 仅 Debug Manifest 注册预览入口。页面卡可把原始链接交给调试实验。 */
internal fun Context.livePreviewIntent(url: String? = null) =
    Intent().setComponent(ComponentName(packageName, "com.life0423.carddock.platform.mika.LivePreviewActivity"))
        .putExtra("target_url", url)

internal enum class PageEntry { Web, Application }

internal class SavedApplication(val title: String, val visible: Boolean, val reveal: () -> Unit)

/** 网页核对后才可保存，应用只确认桌面入口。两种入口共用保存状态和失败提示。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PageCreator(initialUrl: String, save: suspend (String, PageTarget) -> Boolean, onClose: () -> Unit,
                         initialTitle: String = "", entry: PageEntry = PageEntry.Web,
                         savedApplication: (String) -> SavedApplication? = { null }) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    var visited by rememberSaveable { mutableStateOf<String?>(null) }
    var previewing by rememberSaveable { mutableStateOf(false) }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val destination = remember(url) { pageLink(url) }
    val link = destination?.toASCIIString()
    val suggestedTitle = destination?.host.orEmpty().take(40)
    val review = confirmed || visited != null
    fun submit(name: String, target: PageTarget) {
        saving = true
        message = null
        scope.launch {
            if (save(name, target)) onClose() else message = "卡片未保存，请重试。"
            saving = false
        }
    }
    if (!previewing) ModalBottomSheet(
        onDismissRequest = { if (!saving) onClose() },
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !saving },
        ),
        // 应用选择器在弹层内处理返回，避免系统返回手势直接关掉确认页。
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = entry != PageEntry.Application),
        dragHandle = {
            // 键盘占用下半屏时为结果和表单腾出空间，仍保留顶栏关闭按钮。
            if (WindowInsets.isImeVisible) Spacer(Modifier.height(12.dp)) else BottomSheetDefaults.DragHandle()
        },
        containerColor = DockColors.Surface,
        contentColor = DockColors.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        val focus = LocalFocusManager.current
        val preview = {
            focus.clearFocus()
            visited = null
            confirmed = false
            message = null
            previewing = true
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp),
        ) {
            if (entry == PageEntry.Application) {
                ActivityPagePicker(
                    saving = saving,
                    savedApplication = savedApplication,
                    onAdd = ::submit,
                    onReselect = { message = null },
                    onClose = onClose,
                )
            } else {
                PickerSheetHeader("保存网页", PaperArt.Globe, enabled = !saving, onClose = { if (!saving) onClose() })
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val invalidLink = url.isNotBlank() && link == null
                    PageInput(
                        label = "网页链接",
                        value = url,
                        update = {
                            url = it
                            visited = null
                            confirmed = false
                            message = null
                        },
                        tag = "page_link",
                        type = KeyboardType.Uri,
                        enabled = !saving,
                        hint = "https://…",
                        isError = invalidLink,
                    )
                    if (invalidLink) {
                        Text("请输入有效的 HTTPS 网页链接", color = DockColors.Error, style = MaterialTheme.typography.bodySmall)
                    }
                    if (review) {
                        FilledTonalButton(
                            onClick = preview,
                            modifier = Modifier.testTag("page_trial"),
                            enabled = !saving,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = DockColors.AccentSoft, contentColor = DockColors.Accent),
                        ) {
                            Text("重新预览")
                        }
                    }
                    if (review || title.isNotBlank()) {
                        PageInput(
                            label = "卡片名称（选填）",
                            value = title,
                            update = { title = it.take(40) },
                            tag = "page_title",
                            type = KeyboardType.Text,
                            enabled = !saving,
                            hint = suggestedTitle,
                        )
                    }
                    if (link != null && visited == link) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .testTag("page_confirm")
                                .toggleable(confirmed, enabled = !saving, role = Role.Checkbox) { confirmed = it },
                            shape = RoundedCornerShape(16.dp),
                            color = if (confirmed) DockColors.AccentSoft else DockColors.SurfaceSubtle,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DockCheckCircle(checked = confirmed)
                                Text("我已看到要保存的页面", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (review) {
                    Button(
                        onClick = {
                            focus.clearFocus()
                            submit(title.ifBlank { suggestedTitle }, PageTarget(link, System.currentTimeMillis()))
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("page_save"),
                        enabled = !saving && confirmed,
                        shape = RoundedCornerShape(16.dp),
                    ) { Text(if (saving) "保存中…" else "添加到卡坞", fontWeight = FontWeight.SemiBold) }
                } else {
                    Button(
                        onClick = preview,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("page_trial"),
                        enabled = !saving && link != null,
                        shape = RoundedCornerShape(16.dp),
                    ) { Text("预览网页", fontWeight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(16.dp))
            }
            message?.let { Text(it, Modifier.padding(bottom = 12.dp), color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (previewing && link != null) WebPageDialog(suggestedTitle, link, onUsePage = { selected ->
        url = selected
        visited = null
        confirmed = true
        previewing = false
    }, onExternal = {
        previewing = false
        if (openPage(context, link)) visited = link else message = "设备无法打开该链接。"
    }) { previewing = false }
}

/** 链接与卡片名称的标签常驻，读屏时只由输入框播报一次。 */
@Composable
private fun PageInput(
    label: String, value: String, update: (String) -> Unit, tag: String,
    type: KeyboardType, enabled: Boolean, hint: String, isError: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelLarge, color = DockColors.Muted)
        TextField(
            value = value, onValueChange = update, enabled = enabled, isError = isError, singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag(tag).semantics { contentDescription = label },
            placeholder = { Text(hint, color = DockColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            keyboardOptions = KeyboardOptions(keyboardType = type),
            shape = RoundedCornerShape(16.dp), colors = pickerFieldColors(),
        )
    }
}

/** 从安装或停用应用的系统页面返回时，单选和多选都重新核对可启动的入口。 */
@Composable
internal fun rememberLauncherRevision(): MutableIntState {
    val revision = remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision.intValue++ }
    return revision
}

/** 单张卡与卡组只接受系统默认、可从外部启动的桌面入口。由调用方在 IO 线程查询。 */
internal fun Context.launcherEntries(): List<Pair<ComponentName, String>> {
    val manager = packageManager
    @Suppress("DEPRECATION")
    val entries = manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    return entries.map { it.activityInfo.packageName }.distinct().filter { it != packageName }.mapNotNull { pkg ->
        val launch = manager.getLaunchIntentForPackage(pkg) ?: return@mapNotNull null
        val component = launch.component ?: return@mapNotNull null
        val info = launch.resolveActivityInfo(manager, 0) ?: return@mapNotNull null
        if (info.exported) component to info.loadLabel(manager).toString().ifBlank { pkg } else null
    }.sortedBy { it.second }
}

/** 只在点“添加”时回传应用入口。重选保留原搜索和滚动位置，启动方式与路径留到卡片详情。 */
@Composable
private fun ActivityPagePicker(
    saving: Boolean,
    savedApplication: (String) -> SavedApplication?,
    onAdd: (String, PageTarget) -> Unit,
    onReselect: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var attempt by rememberLauncherRevision()
    var apps by remember(context, attempt) { mutableStateOf<List<Pair<ComponentName, String>>?>(null) }
    var loadFailed by remember(context, attempt) { mutableStateOf(false) }
    val widgets = LocalCoverWidgets.current
    // 与桌面入口并行，只查当前用户一次，不在滚动时逐行访问系统组件服务。
    var widgetPackages by remember(widgets, attempt) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(widgets, widgets?.providerRevision, attempt) {
        if (widgets == null || attempt == 0) return@LaunchedEffect
        widgetPackages = withContext(Dispatchers.IO) {
            try {
                widgets.manager.getInstalledProvidersForProfile(android.os.Process.myUserHandle())
                    .asSequence().filter { it.visibleOnHome }.map { it.provider.packageName }.toSet()
            } catch (_: SecurityException) {
                // 系统不允许枚举组件时只隐藏提示，仍可以添加应用入口。
                emptySet()
            }
        }
    }
    LaunchedEffect(context, attempt) {
        if (attempt == 0) return@LaunchedEffect
        try {
            apps = withContext(Dispatchers.IO) { context.launcherEntries() }
        } catch (_: SecurityException) {
            loadFailed = true
        }
    }
    var component by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    // 关键词改变时回到首项；确认页暂时移除列表时仍保留同一份滚动状态。
    val listState = key(term) { rememberLazyListState() }
    fun reselect() {
        component = null
        onReselect()
    }
    BackHandler {
        when {
            saving -> Unit
            component != null -> reselect()
            query.isNotEmpty() -> {
                focus.clearFocus()
                query = ""
            }
            else -> onClose()
        }
    }
    val chosen = apps?.firstOrNull { it.first.flattenToString() == component }
    PickerSheetHeader("添加应用", if (chosen == null) PaperArt.Apps else null,
        enabled = !saving, onClose = { if (!saving) onClose() })
    Spacer(Modifier.height(6.dp))
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = if (chosen == null) 520.dp else 460.dp).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (chosen != null) {
            val (selectedTarget, title) = chosen
            val picked = selectedTarget.flattenToString()
            val existing = savedApplication(picked)
            val subtitle = when {
                existing != null -> if (existing.title == title) "已有这张应用卡" else "已有「${existing.title}」"
                selectedTarget.packageName in widgetPackages -> "添加后可选组件做封面"
                else -> null
            }
            DockCardFrame(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                shape = RoundedCornerShape(19.dp),
            ) {
                AppCoverFace(rememberAppCover(picked, title), title, subtitle, wide = true)
            }
            val add = { onAdd(title, PageTarget(null, 0L, controlActivity = picked)) }
            val shape = RoundedCornerShape(12.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(::reselect, Modifier.heightIn(min = 48.dp), enabled = !saving, shape = shape) { Text("重选") }
                val button = Modifier.weight(1f).heightIn(min = 48.dp)
                if (existing == null) {
                    Button(add, button.testTag("save_control_page"), enabled = !saving, shape = shape) {
                        Text(if (saving) "添加中…" else "添加", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Button({ existing.reveal(); onClose() },
                        button.testTag("reveal_control_page"), enabled = !saving, shape = shape) {
                        Text(if (existing.visible) "定位已有卡片" else "将已有卡片放回首页", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (existing != null) {
                TextButton(add, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_control_page"), enabled = !saving) {
                    Text(if (saving) "添加中…" else "另建一张")
                }
            }
        } else {
            if (component != null && apps != null) {
                Text("原应用入口已不可用，请重新选择。", color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
            }
            DockSearch(query, { query = it }, "搜索应用名称", "control_app_search")
            val choices = remember(apps, term) {
                if (term.isEmpty()) apps else apps?.filter { it.second.contains(term, ignoreCase = true) }
            }
            if (choices.isNullOrEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val status = when {
                        loadFailed -> "无法读取应用列表，请重试。"
                        choices == null -> "正在查找可用的应用…"
                        apps.isNullOrEmpty() -> "没有找到可选择的应用。"
                        else -> "没有找到匹配的应用"
                    }
                    Text(status, color = if (loadFailed) DockColors.Error else DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    if (loadFailed || apps?.isEmpty() == true) {
                        TextButton(onClick = { attempt++ }) { Text("重试") }
                    } else if (choices == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = DockColors.Accent, trackColor = DockColors.Outline)
                    }
                }
            } else {
                // 只让结果列表滚动；图标随可见行加载，键盘弹出时搜索框仍留在上方。
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), state = listState,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(choices, key = { it.first.flattenToString() }) { (target, label) ->
                        val press = remember { MutableInteractionSource() }
                        AppPickerRow(
                            target, label,
                            modifier = Modifier.dockPressable(press).clip(RoundedCornerShape(16.dp))
                                .clickable(press, indication = LocalIndication.current, role = Role.Button,
                                    onClickLabel = "选择应用") {
                                    focus.clearFocus()
                                    component = target.flattenToString()
                                }.testTag("control_" + target.flattenToString()),
                            hint = if (target.packageName in widgetPackages) "有小组件" else null,
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                        }
                    }
                }
            }
        }
    }
}

internal fun Context.openSavedPage(page: PageTarget): Boolean {
    val route = page.route ?: return page.url?.let { openPage(this, it) } == true
    openRecordedRoute(route)
    return true
}

/** 从卡面和详情进入同一条已保存的应用内导航路线。 */
internal fun Context.openRecordedRoute(route: PageRoute) {
    startActivity(Intent(this, PageRouteActivity::class.java)
        .putExtra(PageRouteActivity.ROUTE, Json.encodeToString(route)))
}

/** 页面卡没有任务字段。保留确认时间，打开时由来源应用或浏览器恢复其当前状态。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PageCardContent(
    cardId: String,
    page: PageTarget,
    webCrop: ViewportCrop? = null,
    setCover: (String) -> Unit,
) {
    val context = LocalContext.current
    val album = LocalAlbum.current
    val widgetPage = page.widget
    if (widgetPage != null) {
        val widgets = LocalCoverWidgets.current ?: return
        val id = widgets.ids[cardId]
        val bound = remember(widgets, id, widgets.providerRevision) { id?.let { widgets.manager.getAppWidgetInfo(it) } }
        // 详情只传入页面目标。用首页同一条规则核对提供方，错绑时不挂载视图，也不累计使用天数。
        val source = remember(cardId, page) { CardRecord(cardId, widgetPage.appName, page = page) }
        fun matches(info: AppWidgetProviderInfo) = source.acceptsWidgetCover(info.provider?.packageName, info.provider?.className)
        DockCardFrame(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (id != null && bound != null && matches(bound)) {
                    LaunchedEffect(cardId, id) { album?.used(cardId) }
                    Box(Modifier.fillMaxWidth().aspectRatio(bound.contentAspect).clip(RoundedCornerShape(12.dp))) {
                        WidgetCover(widgets, id, bound, respectMinSize = true)
                    }
                    val editor = bound.reconfigurationActivity
                    if (editor != null) {
                        // 首次添加时可能跳过了可选配置。不支持嵌入时仍可由系统宿主编辑原组件。
                        val embed = remember(context, id, editor, widgets.providerRevision) {
                            context.canEmbedActivity(editor) && context.isCardWidgetEditor(editor, id) &&
                                context.supportsCardActivityEmbedding()
                        }
                        Button(
                            onClick = {
                                if (embed) context.startActivity(CardActivityHost.openIntent(context, editor, widgetPage.appName, id))
                                else context.reconfigureWidget(widgets, id)
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text(if (embed) "在卡坞内编辑组件" else "配置组件", fontWeight = FontWeight.SemiBold) }
                    }
                } else {
                    val provider = widgets.manager.getInstalledProvidersForPackage(widgetPage.packageName, android.os.Process.myUserHandle())
                        .firstOrNull(::matches)
                    if (provider == null) Text("来源应用未提供此组件", color = DockColors.Muted)
                    else {
                        val connect = rememberPageWidgetRequest(widgets) { widgetId, _ -> widgets.bind(cardId, widgetId) }
                        Button(
                            onClick = { connect(provider) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("重新连接组件", fontWeight = FontWeight.SemiBold) }
                    }
                }
                val launch = context.packageManager.getLaunchIntentForPackage(widgetPage.packageName)
                if (launch != null) {
                    OutlinedButton(
                        onClick = { context.startActivity(launch) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                    ) { Text("打开来源应用", color = DockColors.Text) }
                }
            }
        }
        return
    }
    val preview = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.getStringExtra("cover_uri")?.let(setCover)
    }
    var unavailable by remember { mutableStateOf(false) }
    val url = page.url
    val route = page.route
    var reading by rememberSaveable(cardId) { mutableStateOf(false) }
    var previousPage by remember(url, webCrop) { mutableStateOf<WebView?>(null) }
    val hostText = route?.let { "${it.appName} · ${it.targetLabel}" } ?: url?.let { Uri.parse(it).host }.orEmpty()
    val nativeReady = nativePreviewUnavailableReason() == null

    DockCardFrame(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth()) {
            // 网页卡顶部 0dp 全出血实时画框（去内框套娃），底缘柔和过渡到信息区
            if (url != null && route == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (webCrop == null) Modifier.height(186.dp) else Modifier.aspectRatio(webCrop.webAspect))
                        .testTag("web_detail_$cardId")
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                        .background(DockColors.SurfaceSubtle),
                ) {
                    WebLiveCover(url, Modifier.fillMaxSize(), scrollPage = false, cardPreview = true, crop = webCrop,
                        onBackChange = { previousPage = it },
                        onVisiblePage = { if (it != null) album?.used(cardId) })
                }
                HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
            }
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WebBackButton(previousPage)
                    Text(
                        text = hostText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DockColors.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "确认于 ${formatTimestamp(page.verifiedAt)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = DockColors.Muted,
                    )
                    if (url != null && route == null) {
                        Text(
                            text = "·  HTTPS",
                            style = MaterialTheme.typography.labelSmall,
                            color = DockColors.Success,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            val launchPreview = {
                preview.launch(context.livePreviewIntent(url).putExtra("card_id", cardId).putExtra("cover_capture", true).apply {
                    if (route != null) {
                        putExtra("target_package", route.packageName)
                        putExtra(PageRouteActivity.ROUTE, Json.encodeToString(route))
                    }
                })
            }
            val showCapture = nativeReady && route == null && url != null
            if (url != null && route == null) {
                val inApp = LocalPageSession.current.value != null
                if (reading && inApp) WebPageDialog(Uri.parse(url).host.orEmpty(), url) { reading = false }
                if (!inApp) Text("更新系统 WebView 后可在卡内浏览。系统浏览器沿用自己的登录状态。",
                    style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val label = MaterialTheme.typography.labelLarge.fontSize
                    val longest = if (showCapture) 8 else 7
                    val labelWidth = with(LocalDensity.current) { label.toDp() } * longest
                    val stack = (labelWidth + 48.dp) * 2 + 10.dp > maxWidth
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        maxItemsInEachRow = if (stack) 1 else 2,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val primary = if (showCapture) Modifier.fillMaxWidth() else Modifier.weight(1f)
                        if (inApp) Button(
                            onClick = { reading = true },
                            modifier = primary.heightIn(min = 46.dp).testTag("open_live_page"),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("在卡坞内打开", fontWeight = FontWeight.SemiBold) }
                        if (showCapture) {
                            OutlinedButton(
                                onClick = launchPreview,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("open_preview_capture"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                            ) { Text("从浏览器截取封面", color = DockColors.Text) }
                        }
                        OutlinedButton(
                            onClick = { unavailable = !context.openSavedPage(page) },
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("open_saved_page"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                        ) { Text("用系统打开链接", color = DockColors.Text) }
                    }
                }
            } else {
                if (nativeReady && route != null) {
                    Button(
                        onClick = launchPreview,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("open_live_page"),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("在卡坞内打开", fontWeight = FontWeight.SemiBold) }
                }
                if (route != null && Build.VERSION.SDK_INT >= 33) {
                    val entry = remember(context, route.packageName) {
                        context.packageManager.getLaunchIntentForPackage(route.packageName)
                            ?.takeIf { it.hasCategory(Intent.CATEGORY_LAUNCHER) }?.component
                            ?.takeIf { context.canEmbedActivity(it) && context.supportsCardActivityEmbedding() }
                    }
                    if (entry != null) {
                        OutlinedButton(
                            onClick = { context.startActivity(CardActivityHost.openIntent(context, entry, route.appName)) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                        ) { Text("在卡坞内操作应用首页", color = DockColors.Text) }
                    }
                }
                if (route != null) {
                    OutlinedButton(
                        onClick = { unavailable = !context.openSavedPage(page) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("open_saved_page"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                    ) { Text("在来源应用打开", color = DockColors.Text) }
                }
            }
            if (unavailable) Text("设备无法打开该链接。", color = DockColors.Error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun rememberActivityIcon(target: ComponentName?): ImageBitmap? {
    val context = LocalContext.current
    var icon by remember(target) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(target) {
        if (target == null) {
            icon = null
            return@LaunchedEffect
        }
        icon = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getActivityIcon(target).toBitmap(112, 112).asImageBitmap()
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                null
            }
        }
    }
    return icon
}

/**
 * 内置网页预览全屏浮层：
 * - 优先通过 InWindowFullScreenOverlay 直接挂载在宿主 Activity 根窗口内，彻底消除独立 Dialog
 *   建窗入场动画与挖孔区跳变导致的 0.4s 顶栏短暂留白；独立预览或单测回退至无动画 FullScreenDialog。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WebPageDialog(title: String, url: String, onUsePage: ((String) -> Unit)? = null,
                           onExternal: (() -> Unit)? = null, onClose: () -> Unit) {
    var invalidSelection by remember(url) { mutableStateOf(false) }
    var browser by remember(url) { mutableStateOf<WebView?>(null) }
    var previousPage by remember(url) { mutableStateOf<WebView?>(null) }
    var loadedUrl by remember(url) { mutableStateOf<String?>(null) }
    InWindowFullScreenOverlay(
        onDismissRequest = {
            val view = browser
            if (view != null && view.canGoBack()) view.goBack() else onClose()
        },
        darkSystemBars = DockColors.isDark,
    ) {
        Surface(Modifier.fillMaxSize(), color = DockColors.Surface) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                // 顶栏仍在 WebView 之后绘制，避免首帧被遮住；大字模式下网页同步下移。
                val titleHeight = MaterialTheme.typography.titleSmall.lineHeight
                val barHeight = with(LocalDensity.current) { maxOf(56.dp, titleHeight.toDp() + 24.dp) }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    WebLiveCover(
                        url = url,
                        modifier = Modifier.fillMaxSize().padding(top = barHeight),
                        onBackChange = { previousPage = it },
                        onVisiblePage = { view ->
                            if (view != null) browser = view
                            loadedUrl = view?.url
                            invalidSelection = false
                        },
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .zIndex(2f)
                            .background(DockColors.Surface),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(barHeight - 0.5.dp)
                                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            WebBackButton(previousPage)
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = DockColors.SurfaceSubtle,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (loadedUrl != null) DockColors.Accent else DockColors.OutlineStrong),
                                    )
                                    Text(
                                        text = loadedUrl?.let { Uri.parse(it).host } ?: title,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = DockColors.Text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            TextButton(onClose) { Text("关闭", color = DockColors.Text, fontWeight = FontWeight.Medium) }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
                    }
                }
                if (invalidSelection) {
                    Text(
                        text = "此地址无法保存，请选择 HTTPS 网页",
                        modifier = Modifier.fillMaxWidth().background(DockColors.Error.copy(alpha = 0.08f))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        color = DockColors.Error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (onUsePage != null) {
                    HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline)
                    // 按完整按钮文字测量。空间足够时主按钮填满剩余宽度，否则独占下一行。
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(DockColors.Surface)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val buttonPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        if (onExternal != null) {
                            OutlinedButton(
                                onClick = onExternal,
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = buttonPadding,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                            ) { Text("系统打开原链接", color = DockColors.Text) }
                        }
                        if (LocalPageSession.current.value != null) Button(
                            onClick = {
                                // 锚点和网页内部路由可能不重新加载主文档，按确认时的浏览器地址保存。
                                val current = browser?.url
                                val selected = current?.let { pageLink(it) }?.takeIf { it.toString() == current }
                                if (selected == null) invalidSelection = true else onUsePage(selected.toASCIIString())
                            },
                            modifier = Modifier.weight(1f).width(IntrinsicSize.Max).heightIn(min = 48.dp),
                            contentPadding = buttonPadding,
                            enabled = loadedUrl != null,
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("使用此页", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardCoverSettings(card: CardRecord, save: suspend (String?) -> Boolean) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var error by remember(card.id) { mutableStateOf<String?>(null) }
    var loading by remember(card.id) { mutableStateOf(false) }
    val widgets = LocalCoverWidgets.current

    // 新图片能解码且已写入卡片后才解除封面组件。独立组件卡始终保留原绑定。
    suspend fun applyCover(uri: String?, useWidget: Boolean = false) {
        if (save(uri) || card.coverUri == uri) {
            if (!useWidget && card.page?.widget == null) widgets?.remove(card.id)
            error = null
        } else error = "封面未保存，请重试。"
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            loading = true
            error = null
            try {
                if (readCover(resolver, uri, 640) == null) {
                    error = "图片无法读取，请换一张。"
                    return@launch
                }
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                applyCover(uri.toString())
            } catch (_: SecurityException) {
                error = "未取得图片读取授权。"
            } finally { loading = false }
        }
    }
    val cover = rememberCover(card.coverUri)
    val widgetId = widgets?.ids?.get(card.id)
    val hasWidget = widgetId != null && widgets.manager.getAppWidgetInfo(widgetId) != null
    val sourcePackage = card.sourceRoute()?.packageName ?: card.livePackage()
    val source = when {
        (card.page?.controlActivity ?: card.page?.embeddedActivity) != null || card.page?.route != null -> "自动配图"
        card.page?.widget != null -> "应用组件"
        sourcePackage != null -> when {
            nativePreviewUnavailableReason() == null -> "实时应用"
            card.rule != null -> "核验结果"
            else -> "页面入口"
        }
        card.page?.url != null -> if (LocalPageSession.current.value != null) "实时网页" else "网页入口"
        card.rule?.sourceId?.startsWith("demo.") == true -> "演示封面"
        else -> "卡片摘要"
    }
    Text("封面", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = card.coverUri == null && (!hasWidget || card.page?.widget != null),
            enabled = !loading, onClick = { scope.launch { applyCover(null) } },
            label = { Text("$source（默认）") }, modifier = Modifier.testTag("default_cover"))
        if (!loading && widgets != null && card.appWidgetSource() != null) {
            WidgetCoverChoice(card, widgets) { scope.launch { applyCover(null, useWidget = true) } }
        } else if (!loading && widgets != null && sourcePackage == CAINIAO_PACKAGE) {
            CainiaoWidgetChoice(card, widgets) { scope.launch { applyCover(null, useWidget = true) } }
        }
        FilterChip(selected = card.coverUri != null, enabled = !loading, onClick = { pick.launch(arrayOf("image/*")) },
            label = { Text("图片封面") }, modifier = Modifier.testTag("choose_cover"))
    }
    if (cover != null) {
        Image(
            bitmap = cover,
            contentDescription = "当前图片封面",
            modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop,
        )
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Text(it, color = DockColors.Error) }
}

/** 解码放在 IO 线程；按封面用途缩小大图，文档已移除时回到默认展示。 */
@Composable
internal fun rememberCover(coverUri: String?, maxSide: Int = 1200): ImageBitmap? {
    if (coverUri == null) return null
    val resolver = LocalContext.current.contentResolver
    val bitmap = remember(coverUri, maxSide) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(coverUri, maxSide) {
        bitmap.value = readCover(resolver, Uri.parse(coverUri), maxSide)
    }
    return bitmap.value
}

/** 选择时与展示时使用同一解码器。文件提供方报告不存在或撤销授权时不覆盖旧图。 */
private suspend fun readCover(resolver: ContentResolver, uri: Uri, maxSide: Int): ImageBitmap? = withContext(Dispatchers.IO) {
    try {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth <= 0 || options.outHeight <= 0) return@withContext null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSide) options.inSampleSize *= 2
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options)?.asImageBitmap() }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}


/** 从当前对比对象选择两张页面卡；只把页面目标交给应用内调试入口。 */
@Composable
internal fun ComparePagePreviews(members: List<CardRecord>) {
    val context = LocalContext.current
    val pages = members.filter { card ->
        card.page?.let { it.url != null || it.route != null || it.controlActivity != null } == true
    }
    if (pages.size < 2 || nativePreviewUnavailableReason() != null) return
    var selecting by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    fun launch(cards: List<CardRecord>) {
        context.startActivity(context.livePreviewIntent().apply {
            putStringArrayListExtra("compare_ids", ArrayList(cards.map { it.id }))
            putStringArrayListExtra("compare_titles", ArrayList(cards.map { it.title }))
            putStringArrayListExtra("compare_pages", ArrayList(cards.map { Json.encodeToString(requireNotNull(it.page)) }))
        })
        selecting = false
    }
    OutlinedButton(
        onClick = {
            if (pages.size == 2) launch(pages) else { picked = emptyList(); selecting = true }
        },
        modifier = Modifier.testTag("compare_live_pages"),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
    ) { Text("双应用对照", color = DockColors.Text) }
    if (selecting) DockDialog(
        onDismissRequest = { selecting = false },
        title = "选择两张页面卡",
        confirmText = "打开对照",
        confirmEnabled = picked.size == 2,
        onConfirm = { launch(picked.map { id -> pages.first { it.id == id } }) },
    ) {
        Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            pages.forEach { card ->
                val checked = card.id in picked
                val selectable = checked || picked.size < 2
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = selectable) {
                            picked = if (checked) picked - card.id else picked + card.id
                        }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DockCheckCircle(checked = checked)
                    Text(card.title, style = MaterialTheme.typography.bodyMedium, color = if (selectable) DockColors.Text else DockColors.Muted)
                }
            }
        }
    }
}
