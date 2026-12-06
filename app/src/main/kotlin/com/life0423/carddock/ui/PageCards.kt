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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.mika.nativePreviewUnavailableReason
import com.life0423.carddock.platform.routes.AppControlActivity
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageRouteActivity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.ui.theme.DockColors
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

internal fun Context.livePreviewAvailable(): Boolean =
    Build.VERSION.SDK_INT >= 34 && applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

/** 仅 Debug Manifest 注册预览入口。页面卡可把原始链接交给调试实验。 */
internal fun Context.livePreviewIntent(url: String? = null) =
    Intent().setComponent(ComponentName(packageName, "com.life0423.carddock.platform.mika.LivePreviewActivity"))
        .putExtra("target_url", url)

/** 操作卡由用户主动打开，只把已选来源与本卡 ID 交给已连接的调试预览。 */
internal fun Context.controlPreviewIntent(component: ComponentName, cardId: String) =
    livePreviewIntent().putExtra("target_package", component.packageName).putExtra("card_id", cardId)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageCreator(initialUrl: String, save: suspend (String, PageTarget) -> Boolean, onClose: () -> Unit, initialTitle: String = "") {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    var visited by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var choosingControl by rememberSaveable { mutableStateOf(false) }
    var demonstrated by rememberSaveable { mutableStateOf<String?>(null) }
    val demonstrate = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            demonstrated = result.data?.getStringExtra(PageRouteActivity.ROUTE)
            val route = demonstrated?.let { Json.decodeFromString<PageRoute>(it) }
            if (route != null && title.isBlank()) title = (route.windowTitle?.takeIf { it.isNotBlank() && it != route.appName } ?: route.targetLabel).take(40)
            confirmed = route != null
            message = route?.let { "已重走并核对 · ${it.appName} · ${it.targetLabel}" }
        }
    }
    val destination = remember(url) { pageLink(url) }
    val link = destination?.toASCIIString()
    val suggestedTitle = destination?.host.orEmpty().take(40)
    ModalBottomSheet(onDismissRequest = { if (!saving) onClose() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = DockColors.Surface) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (choosingControl) "应用操作卡" else "保存页面", style = MaterialTheme.typography.headlineSmall)
            if (choosingControl) {
                TextButton({ choosingControl = false }) { Text("返回保存页面") }
                ControlAppPicker(save, onClose)
                return@Column
            }
            if (Build.VERSION.SDK_INT >= 32) {
                OutlinedButton({ choosingControl = true }, Modifier.fillMaxWidth().testTag("page_control"),
                    enabled = !saving) { Text("应用操作卡") }
            }
            OutlinedTextField(title, { title = it.take(40) }, Modifier.fillMaxWidth().testTag("page_title"),
                enabled = !saving, label = { Text(if (suggestedTitle.isEmpty()) "卡片名称" else "卡片名称（选填）") },
                placeholder = { Text(suggestedTitle) }, singleLine = true)
            OutlinedTextField(url, {
                url = it
                demonstrated = null
                visited = null
                confirmed = false
                message = null
            }, Modifier.fillMaxWidth().testTag("page_link"), enabled = !saving,
                label = { Text("来源分享链接") }, placeholder = { Text("https://…") })
            OutlinedButton({
                val target = link ?: return@OutlinedButton
                val opened = openPage(context, target)
                if (opened) { visited = target; demonstrated = null }
                confirmed = false
                message = if (opened) null else "设备无法打开该链接。"
            }, Modifier.testTag("page_trial"), enabled = !saving && link != null) { Text("打开链接核对") }
            if (link == null || demonstrated != null) OutlinedButton({ demonstrate.launch(Intent(context, PageRouteActivity::class.java)) },
                enabled = !saving, modifier = Modifier.testTag("page_demonstrate")) { Text("在应用中示范导航") }
            if (demonstrated == null && link != null && visited == link) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("page_confirm")
                    .toggleable(confirmed, enabled = !saving, role = Role.Checkbox) { confirmed = it },
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(confirmed, onCheckedChange = null, enabled = !saving)
                    Text("我已看到要保存的页面")
                }
            }
            message?.let { Text(it, color = DockColors.Error) }
            Button({
                val route = demonstrated?.let { Json.decodeFromString<PageRoute>(it) }
                if (link == null && route == null) return@Button
                val target = PageTarget(link.takeIf { route == null }, System.currentTimeMillis(), route)
                saving = true
                scope.launch {
                    if (save(title.ifBlank { suggestedTitle }, target)) onClose()
                    else message = "页面卡未保存，请重试。"
                    saving = false
                }
            }, Modifier.fillMaxWidth().testTag("page_save"), enabled = confirmed && !saving && (title.isNotBlank() || (demonstrated == null && suggestedTitle.isNotEmpty()))) {
                Text("保存到空间")
            }
        }
    }
}

@Composable
private fun ControlAppPicker(save: suspend (String, PageTarget) -> Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<Pair<ComponentName, String>>?>(null) }
    var component by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val entries = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            entries.map { it.activityInfo.packageName }.distinct().filter { it != context.packageName }.mapNotNull { pkg ->
                val launch = pm.getLaunchIntentForPackage(pkg) ?: return@mapNotNull null
                val target = launch.component ?: return@mapNotNull null
                val info = launch.resolveActivityInfo(pm, 0) ?: return@mapNotNull null
                if (info.exported) target to info.loadLabel(pm).toString() else null
            }.sortedBy { it.second }
        }
    }
    val selected = component
    if (selected != null) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text("保存后，轻点空间里的卡面开始操作。", color = DockColors.Muted)
        Button({
            saving = true
            scope.launch {
                if (save(title, PageTarget(null, 0L, controlActivity = selected))) onClose()
                else failed = true
                saving = false
            }
        }, Modifier.fillMaxWidth().testTag("save_control_page"), enabled = !saving) { Text("保存到空间") }
        if (failed) Text("卡片未保存，请重试。", color = DockColors.Error)
    } else {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("control_app_search"),
            label = { Text("搜索应用名称") }, singleLine = true)
        val choices = apps?.filter { it.second.contains(query.trim(), ignoreCase = true) }
        when {
            choices == null -> Text("正在查找可用的应用…")
            choices.isEmpty() -> Text("没有找到可选择的应用。")
            else -> choices.forEach { (target, label) ->
                OutlinedButton({
                    component = target.flattenToString()
                    title = label
                }, Modifier.fillMaxWidth().testTag("control_" + target.flattenToString())) { Text(label) }
            }
        }
    }
}

internal fun Context.openSavedPage(page: PageTarget): Boolean {
    val route = page.route ?: return page.url?.let { openPage(this, it) } == true
    startActivity(Intent(this, PageRouteActivity::class.java)
        .putExtra(PageRouteActivity.ROUTE, Json.encodeToString(route)))
    return true
}

/** 页面卡没有任务字段。保留确认时间，打开时由来源应用或浏览器恢复其当前状态。 */
@Composable
internal fun PageCardContent(cardId: String, page: PageTarget, cardTitle: String, setCover: (String) -> Unit) {
    val context = LocalContext.current
    page.controlActivity?.let { component ->
        val target = ComponentName.unflattenFromString(component) ?: return
        val split = { context.startActivity(AppControlActivity.intent(context, target, cardTitle)) }
        if (nativePreviewUnavailableReason() == null) {
            Button({ context.startActivity(context.controlPreviewIntent(target, cardId)) },
                Modifier.testTag("open_control_touch")) { Text("卡内触控") }
            OutlinedButton(split, Modifier.testTag("open_control_activity")) { Text("分屏操作") }
        } else Button(split, Modifier.testTag("open_control_activity")) { Text("分屏操作") }
        return
    }
    val preview = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.getStringExtra("cover_uri")?.let(setCover)
    }
    var unavailable by remember { mutableStateOf(false) }
    val url = page.url
    val route = page.route
    Text(route?.let { "${it.appName} · ${it.targetLabel}" } ?: url?.let { Uri.parse(it).host }.orEmpty(), style = MaterialTheme.typography.titleLarge)
    Text("确认于 ${formatTimestamp(page.verifiedAt)}", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
    var reading by rememberSaveable(cardId) { mutableStateOf(false) }
    if (url != null && route == null) {
        Button({ reading = true }, Modifier.testTag("open_live_page")) { Text("在卡坞内打开") }
        if (reading) WebPageDialog(Uri.parse(url).host.orEmpty(), url) { reading = false }
    }
    if (context.livePreviewAvailable() && (route != null || url != null)) {
        val launchPreview = {
            preview.launch(context.livePreviewIntent(url).putExtra("card_id", cardId).putExtra("cover_capture", true).apply {
                if (route != null) {
                    putExtra("target_package", route.packageName)
                    putExtra(PageRouteActivity.ROUTE, Json.encodeToString(route))
                }
            })
        }
        if (route != null) Button(launchPreview, Modifier.testTag("open_live_page")) { Text("在卡坞内打开") }
        else OutlinedButton(launchPreview, Modifier.testTag("open_preview_capture")) { Text("从浏览器截取封面") }
    }
    if (route != null || url != null) OutlinedButton({ unavailable = !context.openSavedPage(page) }, Modifier.testTag("open_saved_page")) {
        Text(if (route != null) "在来源应用打开" else "用系统打开链接")
    }
    if (unavailable) Text("设备无法打开该链接。", color = DockColors.Error)
}

@Composable
internal fun WebPageDialog(title: String, url: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = DockColors.Surface) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    TextButton(onClose) { Text("关闭") }
                }
                WebLiveCover(url, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
internal fun CardCoverSettings(card: CardRecord, setCover: (String?) -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                setCover(uri.toString())
                error = false
            } catch (_: SecurityException) {
                error = true
            }
        }
    }
    val cover = rememberCover(card.coverUri)
    val source = when {
        card.page?.controlActivity != null -> "应用操作入口"
        card.page?.url != null -> "实时网页"
        card.page?.route != null || card.rule?.sourceId == PAGE_FIELD_SOURCE || card.livePackage() != null ->
            if (context.livePreviewAvailable()) "实时应用" else "应用封面"
        card.rule?.sourceId?.startsWith("demo.") == true -> "演示封面"
        else -> "卡片摘要"
    }
    Text("封面", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = card.coverUri == null, onClick = { setCover(null); error = false },
            label = { Text("$source（默认）") }, modifier = Modifier.testTag("default_cover"))
        FilterChip(selected = card.coverUri != null, onClick = { pick.launch(arrayOf("image/*")) },
            label = { Text("图片封面") }, modifier = Modifier.testTag("choose_cover"))
    }
    if (cover != null) Image(cover, "当前图片封面", Modifier.fillMaxWidth().height(150.dp), contentScale = ContentScale.Crop)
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
    val pages = members.filter { it.page != null }
    if (pages.size < 2 || !context.livePreviewAvailable()) return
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
    OutlinedButton({
        if (pages.size == 2) launch(pages) else { picked = emptyList(); selecting = true }
    }, Modifier.testTag("compare_live_pages")) { Text("双应用对照") }
    if (selecting) AlertDialog(onDismissRequest = { selecting = false }, title = { Text("选择两张页面卡") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            pages.forEach { card ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(card.id in picked, { select ->
                        picked = if (select) picked + card.id else picked - card.id
                    }, enabled = card.id in picked || picked.size < 2)
                    Text(card.title)
                }
            }
        } },
        confirmButton = { TextButton({ launch(picked.map { id -> pages.first { it.id == id } }) }, enabled = picked.size == 2) { Text("打开对照") } },
        dismissButton = { TextButton({ selecting = false }) { Text("取消") } })
}
