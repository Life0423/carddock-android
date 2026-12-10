package com.life0423.carddock.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.WidgetPage
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.mika.nativePreviewUnavailableReason
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.routes.AppControlActivity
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
import com.life0423.carddock.ui.theme.DockSheetHeader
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

/** 操作卡由用户主动打开，只把已选来源与本卡 ID 交给已连接的调试预览。 */
internal fun Context.controlPreviewIntent(component: ComponentName, cardId: String) =
    livePreviewIntent().putExtra("target_package", component.packageName).putExtra("card_id", cardId)

private enum class PageSource { Web, App, Native, Control }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageCreator(initialUrl: String, save: suspend (String, PageTarget) -> Boolean, onClose: () -> Unit,
                         initialTitle: String = "", saveWidget: (suspend (String, PageTarget) -> String?)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    var visited by rememberSaveable { mutableStateOf<String?>(null) }
    var previewing by rememberSaveable { mutableStateOf(false) }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var demonstrated by rememberSaveable { mutableStateOf<String?>(null) }
    var source by rememberSaveable { mutableStateOf(if (initialUrl.isBlank()) null else PageSource.Web) }
    var appTitle by rememberSaveable { mutableStateOf(initialTitle.takeIf { it.isNotBlank() }) }
    val widgets = LocalCoverWidgets.current
    val pickWidget = if (widgets != null && saveWidget != null) rememberPageWidgetRequest(widgets) { widgetId, info ->
        val label = info.loadLabel(context.packageManager).orEmpty().ifBlank { info.provider.packageName }
        val appName = try {
            val app = context.packageManager.getApplicationInfo(info.provider.packageName, 0)
            app.loadLabel(context.packageManager).toString()
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            info.provider.packageName
        }
        val page = PageTarget(url = null, verifiedAt = System.currentTimeMillis(),
            widget = WidgetPage(info.provider.packageName, info.provider.className, appName))
        saving = true
        scope.launch {
            val id = withContext(kotlinx.coroutines.NonCancellable) {
                saveWidget(label, page).also { cardId ->
                    if (cardId == null) widgets.host.deleteAppWidgetId(widgetId) else widgets.bind(cardId, widgetId)
                }
            }
            saving = false
            if (id == null) message = "组件卡未保存，请重试。" else onClose()
        }
    } else null
    val demonstrate = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringExtra(PageRouteActivity.ROUTE)?.let { encoded ->
                demonstrated = encoded
                source = PageSource.App
                message = null
            }
        }
    }
    val destination = remember(url) { pageLink(url) }
    val link = destination?.toASCIIString()
    val suggestedTitle = destination?.host.orEmpty().take(40)
    val route = remember(demonstrated) { demonstrated?.let { Json.decodeFromString<PageRoute>(it) } }
    val routeTitle = appTitle ?: route?.let { (it.windowTitle?.takeIf { name -> name.isNotBlank() && name != it.appName } ?: it.targetLabel).take(40) }.orEmpty()
    val web = source == PageSource.Web
    val review = if (web) confirmed || visited != null else source == PageSource.App && route != null
    if (!previewing) ModalBottomSheet(
        onDismissRequest = { if (!saving) onClose() },
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
            DockSheetHeader(
                title = when (source) {
                    PageSource.Web -> "保存网页"
                    PageSource.App -> "保存应用页面"
                    PageSource.Native -> "原生应用窗口"
                    PageSource.Control -> "应用操作卡"
                    null -> "保存页面"
                },
                onClose = { if (!saving) onClose() },
                closeLabel = "关闭保存页面",
                onBack = if (source != null) {
                    {
                        if (!saving) {
                            focus.clearFocus()
                            source = null
                            message = null
                        }
                    }
                } else null,
                backLabel = "返回来源选择",
            )
            Spacer(Modifier.height(14.dp))
            if (source == null) {
                DockCardFrame(shape = RoundedCornerShape(16.dp), containerColor = DockColors.SurfaceSubtle) {
                    Column {
                        ProfileSettingRow(
                            icon = Icons.Rounded.Share,
                            title = "网页链接",
                            subtitle = "支持预览与框选",
                            tag = "page_web",
                            onClick = { source = PageSource.Web },
                            enabled = !saving,
                        )
                        if (Build.VERSION.SDK_INT >= 32) {
                            HorizontalDivider(Modifier.padding(start = 52.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            ProfileSettingRow(
                                icon = DockIcons.Layers,
                                title = "应用操作卡",
                                subtitle = if (nativePreviewUnavailableReason() == null) "卡内触控" else "分屏操作",
                                tag = "page_control",
                                onClick = {
                                    message = null
                                    source = PageSource.Control
                                },
                                enabled = !saving,
                            )
                        }
                        if (Build.VERSION.SDK_INT >= 33) {
                            HorizontalDivider(Modifier.padding(start = 52.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            ProfileSettingRow(
                                icon = DockIcons.AutoAwesomeMosaic,
                                title = "原生应用窗口",
                                subtitle = "打开开放首页的应用",
                                tag = "page_native",
                                onClick = {
                                    message = null
                                    source = PageSource.Native
                                },
                                enabled = !saving,
                            )
                        }
                        HorizontalDivider(Modifier.padding(start = 52.dp), thickness = 0.5.dp, color = DockColors.Outline)
                        ProfileSettingRow(
                            icon = DockIcons.Layers,
                            title = "应用页面",
                            subtitle = "记录应用内页面路径",
                            tag = "page_demonstrate",
                            onClick = {
                                if (route == null) demonstrate.launch(Intent(context, PageRouteActivity::class.java))
                                else source = PageSource.App
                            },
                            enabled = !saving,
                        )
                        if (pickWidget != null) {
                            HorizontalDivider(Modifier.padding(start = 52.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            ProfileSettingRow(
                                icon = DockIcons.AutoAwesomeMosaic,
                                title = "应用组件",
                                subtitle = "添加系统桌面小组件",
                                tag = "page_widget",
                                onClick = {
                                    message = null
                                    pickWidget(null)
                                },
                                enabled = !saving,
                            )
                        }
                    }
                }
                message?.let { Text(it, Modifier.padding(top = 10.dp), color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(16.dp))
            } else if (source == PageSource.Native || source == PageSource.Control) {
                ActivityPagePicker(source == PageSource.Control, save, onClose)
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (web) {
                        SettingsField(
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
                        )
                        if (visited != null || confirmed) {
                            OutlinedButton(
                                onClick = preview,
                                modifier = Modifier.testTag("page_trial"),
                                enabled = !saving,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                            ) {
                                Text("重新预览", color = DockColors.Text)
                            }
                        }
                    } else if (route != null) {
                        DockCardFrame(shape = RoundedCornerShape(14.dp), containerColor = DockColors.SurfaceSubtle) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${route.appName} · ${route.targetLabel}",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                )
                                TextButton({ demonstrate.launch(Intent(context, PageRouteActivity::class.java)) }, enabled = !saving) {
                                    Text("重新选择页面")
                                }
                            }
                        }
                    }
                    if (review || web && title.isNotBlank()) {
                        SettingsField(
                            label = if (web) "卡片名称（选填）" else "卡片名称",
                            value = if (web) title else routeTitle,
                            update = { if (web) title = it.take(40) else appTitle = it.take(40) },
                            tag = "page_title",
                            type = KeyboardType.Text,
                            enabled = !saving,
                            hint = if (web) suggestedTitle else null,
                        )
                    }
                    if (web && link != null && visited == link) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .testTag("page_confirm")
                                .toggleable(confirmed, enabled = !saving, role = Role.Checkbox) { confirmed = it },
                            shape = RoundedCornerShape(12.dp),
                            color = DockColors.SurfaceSubtle,
                            border = BorderStroke(0.6.dp, if (confirmed) DockColors.Text else DockColors.Outline),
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
                    message?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
                }
                Spacer(Modifier.height(12.dp))
                if (review) {
                    Button(
                        onClick = {
                            val target = PageTarget(if (web) link else null, System.currentTimeMillis(), if (web) null else route)
                            val name = if (web) title.ifBlank { suggestedTitle } else routeTitle
                            focus.clearFocus()
                            saving = true
                            scope.launch {
                                if (save(name, target)) onClose() else message = "页面卡未保存，请重试。"
                                saving = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("page_save"),
                        enabled = !saving && (if (web) confirmed else routeTitle.isNotBlank()),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("保存到空间", fontWeight = FontWeight.SemiBold) }
                } else {
                    Button(
                        onClick = preview,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("page_trial"),
                        enabled = !saving && link != null,
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("预览网页", fontWeight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(16.dp))
            }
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

@Composable
private fun ActivityPagePicker(control: Boolean, save: suspend (String, PageTarget) -> Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    if (!control && !remember(context) { context.supportsCardActivityEmbedding() }) {
        Text("这台设备不支持在卡坞内显示其他应用的原生页面。", Modifier.padding(vertical = 16.dp))
        return
    }
    var apps by remember { mutableStateOf<List<Pair<ComponentName, String>>?>(null) }
    LaunchedEffect(context, control) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val entries = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            val targets = if (control) {
                // 调试助手按包打开默认入口；分屏也保存这个组件，避免同一个包的不同图标打开不同页面。
                entries.map { it.activityInfo.packageName }.distinct().filter { it != context.packageName }.mapNotNull { pkg ->
                    val launch = pm.getLaunchIntentForPackage(pkg) ?: return@mapNotNull null
                    val component = launch.component ?: return@mapNotNull null
                    val info = launch.resolveActivityInfo(pm, 0) ?: return@mapNotNull null
                    if (info.exported) component to info.loadLabel(pm).toString() else null
                }
            } else entries.mapNotNull { entry ->
                val component = ComponentName(entry.activityInfo.packageName, entry.activityInfo.name)
                if (context.canEmbedActivity(component)) component to entry.loadLabel(pm).toString() else null
            }.distinctBy { it.first }
            targets.sortedBy { it.second }
        }
    }
    var component by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var verified by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val open = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        verified = it.resultCode == Activity.RESULT_OK
        error = if (verified) null else "没有确认原生窗口，未保存卡片。"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 460.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val picked = component
        if ((control || verified) && picked != null) {
            val selectedTarget = remember(picked) { ComponentName.unflattenFromString(picked) }
            val selectedIcon = rememberActivityIcon(selectedTarget)
            DockCardFrame(shape = RoundedCornerShape(16.dp), containerColor = DockColors.SurfaceSubtle) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)).background(DockColors.Surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        selectedIcon?.let { Image(it, null, Modifier.size(38.dp).clip(RoundedCornerShape(9.dp))) }
                            ?: Icon(DockIcons.Layers, null, Modifier.size(21.dp), tint = DockColors.Text)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                        if (control) {
                            Text("保存后，轻点空间里的卡面即可直接操作", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                        }
                    }
                }
            }
            Button(
                onClick = {
                    writing = true
                    scope.launch {
                        // 操作卡只记录用户选择的桌面入口，此时尚未在来源应用执行操作。
                        val page = if (control) PageTarget(null, 0L, controlActivity = component)
                            else PageTarget(null, System.currentTimeMillis(), embeddedActivity = component)
                        if (save(title, page)) onClose() else error = "卡片未保存，请重试。"
                        writing = false
                    }
                },
                enabled = !writing,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(if (control) "save_control_page" else "save_native_page"),
                shape = RoundedCornerShape(12.dp),
            ) { Text("保存到空间", fontWeight = FontWeight.SemiBold) }
        } else {
            if (control) SettingsField("搜索应用名称", query, { query = it }, "control_app_search", KeyboardType.Text, true)
            val choices = apps?.filter { it.second.contains(query.trim(), ignoreCase = true) }
            if (choices == null) {
                Text("正在查找可用的应用…", Modifier.padding(vertical = 12.dp), color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
            } else if (choices.isEmpty()) {
                Text(
                    text = if (control) "没有找到可选择的应用。" else "已安装的应用中，没有向卡坞开放原生首页的应用。",
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = DockColors.Muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                DockCardFrame(shape = RoundedCornerShape(16.dp), containerColor = DockColors.SurfaceSubtle) {
                    Column {
                        choices.forEachIndexed { index, (target, label) ->
                            if (index > 0) HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            val appIcon = rememberActivityIcon(target)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = if (control) "选择应用" else "在卡坞内打开",
                                    ) {
                                        component = target.flattenToString()
                                        title = label
                                        error = null
                                        if (!control) open.launch(CardActivityHost.openIntent(context, target, label))
                                    }
                                    .testTag((if (control) "control_" else "native_") + target.flattenToString())
                                    .heightIn(min = 56.dp)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(DockColors.Surface),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    appIcon?.let { Image(it, null, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))) }
                                        ?: Icon(DockIcons.Layers, null, Modifier.size(18.dp), tint = DockColors.Text)
                                }
                                Text(
                                    text = label,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = DockColors.Text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(17.dp), tint = DockColors.Muted)
                            }
                        }
                    }
                }
            }
        }
        error?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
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
@Composable
internal fun PageCardContent(cardId: String, page: PageTarget, cardTitle: String = "应用操作卡", setCover: (String) -> Unit) {
    val context = LocalContext.current
    page.controlActivity?.let { component ->
        val target = ComponentName.unflattenFromString(component) ?: return
        val split = { context.startActivity(AppControlActivity.intent(context, target, cardTitle)) }
        val connected = nativePreviewUnavailableReason() == null
        val appIcon = rememberActivityIcon(target)
        DockCardFrame(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(DockColors.SurfaceSubtle),
                        contentAlignment = Alignment.Center,
                    ) {
                        appIcon?.let { Image(it, null, Modifier.size(36.dp).clip(RoundedCornerShape(9.dp))) }
                            ?: Icon(DockIcons.Layers, null, Modifier.size(20.dp), tint = DockColors.Text)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(cardTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (connected) DockColors.Success else DockColors.OutlineStrong),
                            )
                            Text(
                                text = if (connected) "支持卡内触控" else "分屏模式",
                                style = MaterialTheme.typography.bodySmall,
                                color = DockColors.Muted,
                            )
                        }
                    }
                }
                if (connected) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { context.startActivity(context.controlPreviewIntent(target, cardId)) },
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("open_control_touch"),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("卡内触控", fontWeight = FontWeight.SemiBold) }
                        OutlinedButton(
                            onClick = split,
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("open_control_activity"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                        ) { Text("分屏操作", color = DockColors.Text) }
                    }
                } else {
                    Button(
                        onClick = split,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("open_control_activity"),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("分屏操作", fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        return
    }
    if (page.embeddedActivity != null) {
        val target = ComponentName.unflattenFromString(page.embeddedActivity.orEmpty()) ?: return
        DockCardFrame(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(cardTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                Text("原生应用窗口", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                Button(
                    onClick = { context.startActivity(CardActivityHost.openIntent(context, target, "原生应用窗口")) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("open_native_activity"),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("在卡坞内操作", fontWeight = FontWeight.SemiBold) }
            }
        }
        return
    }
    val widgetPage = page.widget
    if (widgetPage != null) {
        val widgets = LocalCoverWidgets.current ?: return
        val id = widgets.ids[cardId]
        val bound = remember(widgets, id, widgets.providerRevision) { id?.let { widgets.manager.getAppWidgetInfo(it) } }
        DockCardFrame(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (id != null && bound != null) {
                    Box(Modifier.fillMaxWidth().aspectRatio(bound.contentAspect).clip(RoundedCornerShape(12.dp))) {
                        WidgetCover(widgets, id, bound, respectMinSize = true)
                    }
                    val editor = bound.configure
                    if (editor != null && remember(id, editor) {
                            context.canEmbedActivity(editor) && context.isCardWidgetEditor(editor, id) && context.supportsCardActivityEmbedding()
                        }) {
                        Button(
                            onClick = { context.startActivity(CardActivityHost.openIntent(context, editor, widgetPage.appName, id)) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("在卡坞内编辑组件", fontWeight = FontWeight.SemiBold) }
                    }
                } else {
                    val provider = widgets.manager.getInstalledProvidersForPackage(widgetPage.packageName, android.os.Process.myUserHandle())
                        .firstOrNull { it.provider.className == widgetPage.className }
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
    val hostText = route?.let { "${it.appName} · ${it.targetLabel}" } ?: url?.let { Uri.parse(it).host }.orEmpty()
    val nativeReady = nativePreviewUnavailableReason() == null

    DockCardFrame(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth()) {
            // 网页卡顶部 0dp 全出血实时画框（去内框套娃），底缘柔和过渡到信息区
            if (url != null && route == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(186.dp)
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                        .background(DockColors.SurfaceSubtle),
                ) {
                    CroppedWebViewport(crop = null, modifier = Modifier.fillMaxSize()) { webMod ->
                        WebLiveCover(url, webMod, scrollPage = false, topAlignedLoading = true)
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(20.dp)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, DockColors.Surface.copy(alpha = 0.85f)))),
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = DockColors.Outline.copy(alpha = 0.7f))
            }
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = hostText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DockColors.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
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
                if (reading) WebPageDialog(Uri.parse(url).host.orEmpty(), url) { reading = false }
                if (!showCapture) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { reading = true },
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("open_live_page"),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("在卡坞内打开", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        OutlinedButton(
                            onClick = { unavailable = !context.openSavedPage(page) },
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("open_saved_page"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                        ) { Text("用系统打开链接", color = DockColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                } else {
                    Button(
                        onClick = { reading = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("open_live_page"),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("在卡坞内打开", fontWeight = FontWeight.SemiBold) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = launchPreview,
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("open_preview_capture"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                        ) { Text("从浏览器截取封面", color = DockColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        OutlinedButton(
                            onClick = { unavailable = !context.openSavedPage(page) },
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("open_saved_page"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                        ) { Text("用系统打开链接", color = DockColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
@Composable
internal fun WebPageDialog(title: String, url: String, onUsePage: ((String) -> Unit)? = null,
                           onExternal: (() -> Unit)? = null, onClose: () -> Unit) {
    var invalidSelection by remember(url) { mutableStateOf(false) }
    var browser by remember(url) { mutableStateOf<WebView?>(null) }
    var loadedUrl by remember(url) { mutableStateOf<String?>(null) }
    InWindowFullScreenOverlay(
        onDismissRequest = {
            val view = browser
            if (view != null && view.canGoBack()) view.goBack() else onClose()
        },
        darkSystemBars = DockColors.isDark,
    ) {
        Surface(Modifier.fillMaxSize(), color = DockColors.Surface) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                // 在 Box 中先放 WebLiveCover 再放顶栏 + zIndex(2f)，确保顶栏在渲染树中位于 AndroidView(WebView)
                // 之后绘制（与底栏一致），物理杜绝 Android 16 上 WebView 初始化首帧短暂白底遮挡顶栏。
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    WebLiveCover(
                        url = url,
                        modifier = Modifier.fillMaxSize().padding(top = 56.dp),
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
                                .height(55.5.dp)
                                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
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
                                            .background(if (loadedUrl != null) DockColors.Mint else DockColors.OutlineStrong),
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(DockColors.Surface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onExternal != null) {
                            OutlinedButton(
                                onClick = onExternal,
                                modifier = Modifier.heightIn(min = 46.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                            ) { Text("系统打开原链接", color = DockColors.Text, maxLines = 1) }
                        }
                        Button(
                            onClick = {
                                // 锚点和网页内部路由可能不重新加载主文档，按确认时的浏览器地址保存。
                                val current = browser?.url
                                val selected = current?.let { pageLink(it) }?.takeIf { it.toString() == current }
                                if (selected == null) invalidSelection = true else onUsePage(selected.toASCIIString())
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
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
internal fun CardCoverSettings(card: CardRecord, setCover: (String?) -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf(false) }
    val widgets = LocalCoverWidgets.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (card.page?.widget == null) widgets?.remove(card.id)
                setCover(uri.toString())
                error = false
            } catch (_: SecurityException) {
                error = true
            }
        }
    }
    val cover = rememberCover(card.coverUri)
    val widgetId = widgets?.ids?.get(card.id)
    val hasWidget = widgetId != null && widgets.manager.getAppWidgetInfo(widgetId) != null
    val sourcePackage = card.sourceRoute()?.packageName ?: card.livePackage()
    val source = when {
        card.page?.controlActivity != null -> "应用操作入口"
        card.page?.embeddedActivity != null -> "原生应用窗口入口"
        card.page?.widget != null -> "应用组件"
        sourcePackage != null -> when {
            nativePreviewUnavailableReason() == null -> "实时应用"
            card.rule != null -> "核验结果"
            else -> "页面入口"
        }
        card.page?.url != null -> "实时网页"
        card.rule?.sourceId?.startsWith("demo.") == true -> "演示封面"
        else -> "卡片摘要"
    }
    Text("封面", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = card.coverUri == null && (!hasWidget || card.page?.widget != null), onClick = {
            if (card.page?.widget == null) widgets?.remove(card.id)
            setCover(null)
            error = false
        },
            label = { Text("$source（默认）") }, modifier = Modifier.testTag("default_cover"))
        if (widgets != null && sourcePackage == CAINIAO_PACKAGE) {
            CainiaoWidgetChoice(card, widgets) { setCover(null); error = false }
        }
        FilterChip(selected = card.coverUri != null, onClick = { pick.launch(arrayOf("image/*")) },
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
    if (error) Text("未取得图片读取授权。", color = DockColors.Error)
}

/** 解码放在 IO 线程；按封面用途缩小大图，文档已移除时回到默认展示。 */
@Composable
internal fun rememberCover(coverUri: String?): ImageBitmap? {
    val resolver = LocalContext.current.contentResolver
    val bitmap = remember(coverUri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(coverUri) {
        val uri = coverUri?.let(Uri::parse) ?: return@LaunchedEffect
        bitmap.value = withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val sampling = BitmapFactory.Options().apply {
                    while (maxOf(bounds.outWidth, bounds.outHeight) / (inSampleSize.coerceAtLeast(1)) > 1200) {
                        inSampleSize = inSampleSize.coerceAtLeast(1) * 2
                    }
                }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sampling)?.asImageBitmap() }
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }
    }
    return bitmap.value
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
