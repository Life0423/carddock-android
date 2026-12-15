package com.life0423.carddock.platform.mika

import android.content.ComponentName
import android.content.Intent
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.RemoteException
import android.view.MotionEvent
import android.view.Surface as DisplaySurface
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.routes.PageRouteService
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 用户手动选择调试目标。预览接管、操作、收起和原应用交接均不需要模型。 */
class LivePreviewActivity : ComponentActivity() {
    private lateinit var visiblePaneIds: Set<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 预览可能包含个人页面；最后一帧只保存在进程内存中。
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val requestedPackage = intent.getStringExtra("target_package")
        val url = intent.getStringExtra("target_url")
        val route = intent.getStringExtra(PageRouteActivity.ROUTE)?.let { Json.decodeFromString<PageRoute>(it) }
        val choices = availableTargets(requestedPackage, url).map { it.copy(label = route?.appName ?: it.label, route = route) }
        val pageIds = intent.getStringArrayListExtra("compare_ids").orEmpty()
        val pages = intent.getStringArrayListExtra("compare_pages").orEmpty().map { Json.decodeFromString<PageTarget>(it) }
        val titles = intent.getStringArrayListExtra("compare_titles").orEmpty()
        val comparison = pages.mapIndexed { index, page ->
            // 普通应用卡也绑定所选来源，避免在对照窗口把其他应用当成这张卡。
            val app = page.controlActivity ?: page.embeddedActivity
            val source = page.route?.packageName ?: app?.let(ComponentName::unflattenFromString)?.packageName
            val candidates = if (app != null && source == null) emptyList() else {
                availableTargets(source, page.url).map { it.copy(label = page.route?.appName ?: it.label, route = page.route) }
            }
            PreviewPane(pageIds[index], titles[index], candidates)
        }
        val singleId = intent.getStringExtra("card_id") ?: "profile-preview"
        visiblePaneIds = if (comparison.isEmpty()) setOf(singleId) else comparison.map { it.id }.toSet()
        panes.entries.removeAll { it.key !in visiblePaneIds && it.value.running == null && it.value.lastFrame == null }
        val allowCoverCapture = intent.getBooleanExtra("cover_capture", false)
        setContent {
            CardDockTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (Build.VERSION.SDK_INT < 34) {
                        Column(Modifier.safeDrawingPadding().padding(20.dp)) {
                            Text("实时预览需要 Android 14 或更新版本。")
                            TextButton(::finish) { Text("返回") }
                        }
                    } else if (comparison.size == 2) {
                        Comparison(comparison)
                    } else {
                        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                            Experiment(choices, allowCoverCapture, panes.getOrPut(singleId) { PreviewMemory() }, selectSingle = requestedPackage != null)
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun availableTargets(requestedPackage: String?, url: String?): List<PreviewTarget> {
        val source = if (url == null) Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER) else {
            val uri = Uri.parse(url)
            if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) return emptyList()
            Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        }
        if (requestedPackage != null) source.setPackage(requestedPackage)
        val flags = if (url == null) 0 else android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
        return packageManager.queryIntentActivities(source, flags)
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { PreviewTarget(it.activityInfo.packageName, it.loadLabel(packageManager).toString(), url) }
            .sortedBy { it.label }
    }

    /** 两个面板各自保留来源、虚拟屏和最后一帧。结束对照释放两侧，收起后可以继续。 */
    @Composable
    private fun Comparison(pair: List<PreviewPane>) {
        fun end() { pair.forEach { panes.remove(it.id)?.end() }; finish() }
        BackHandler { end() }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 10.dp)) {
                Text("双应用对照", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(::finish) { Text("收起对照") }
                TextButton({ end() }) { Text("结束对照") }
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (maxWidth > maxHeight) Row(Modifier.fillMaxSize()) {
                    pair.forEachIndexed { i, pane ->
                        if (i > 0) VerticalDivider()
                        Column(Modifier.weight(1f).fillMaxSize()) { PairPane(pane) }
                    }
                } else Column(Modifier.fillMaxSize()) {
                    pair.forEachIndexed { i, pane ->
                        if (i > 0) HorizontalDivider()
                        Column(Modifier.weight(1f).fillMaxWidth()) { PairPane(pane) }
                    }
                }
            }
        }
    }

    @Composable
    private fun PairPane(pane: PreviewPane) {
        val memory = panes.getOrPut(pane.id) { PreviewMemory() }
        var folded by remember { mutableStateOf(memory.folded) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(pane.title, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.labelLarge)
            TextButton({ folded = !folded; memory.folded = folded }) { Text(if (folded) "展开此卡" else "收起此卡") }
        }
        if (!folded) Experiment(pane.choices, false, memory, paired = true,
            onHandoff = { folded = true; memory.folded = true })
    }

    @Composable
    private fun Experiment(choices: List<PreviewTarget>, allowCoverCapture: Boolean, memory: PreviewMemory,
        paired: Boolean = false, selectSingle: Boolean = false, onHandoff: () -> Unit = ::finish) {
        val helper by LivePreviewHandoff.display.collectAsStateWithLifecycle()
        var target by remember { mutableStateOf(choices.singleOrNull()?.takeIf { paired || selectSingle || it.route != null } ?: memory.target?.takeIf(choices::contains)) }
        var retry by remember { mutableIntStateOf(0) }

        Column(Modifier.fillMaxSize()) {
            val selected = target
            if (selected == null) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (paired) "选择来源应用" else "实时预览实验", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                            if (!paired) TextButton(::finish) { Text("返回") }
                        }
                        if (helper == null) {
                            Text("用 USB 或无线调试授权此设备，在电脑运行 tools/start-live-preview.sh <设备序列号>。")
                            Text("等待调试连接", style = MaterialTheme.typography.labelLarge)
                        } else if (!paired) {
                            TextButton({
                                memory.end()
                                helper?.call { stopHelper(); true }
                            }) { Text("断开调试助手") }
                        }
                        if (choices.isEmpty()) Text("此设备没有可打开目标的应用。")
                    }
                    items(choices, key = { it.packageName }) { entry ->
                        TextButton(onClick = {
                            if (memory.target != entry) {
                                memory.end()
                                memory.target = entry
                            }
                            target = entry
                        }, enabled = helper != null, modifier = Modifier.fillMaxWidth().testTag("preview_app_${entry.packageName}")) {
                            Text(entry.label, Modifier.fillMaxWidth())
                        }
                    }
                }
            } else {
                key(selected, retry, helper) {
                    Preview(
                        selected, helper, allowCoverCapture, memory, paired, onHandoff,
                        onChoose = { memory.end(); target = null },
                        onRetry = { memory.end(keepFrame = true); retry++ },
                    )
                }
            }
        }
    }

    @Composable
    private fun ColumnScope.Preview(
        target: PreviewTarget,
        helper: ILivePreviewDisplay?,
        allowCoverCapture: Boolean,
        memory: PreviewMemory,
        paired: Boolean,
        onHandoff: () -> Unit,
        onChoose: () -> Unit,
        onRetry: () -> Unit,
    ) {
        var view by remember { mutableStateOf<PreviewTexture?>(null) }
        var live by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        var savingCover by remember { mutableStateOf(false) }
        var occupiedBy by remember { mutableStateOf<PreviewMemory?>(null) }
        var showConnectionHelp by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val texture = view
        val route = target.route
        var navigating by remember { mutableStateOf(route != null) }
        LaunchedEffect(live, navigating, texture) {
            val session = memory.running ?: return@LaunchedEffect
            if (!live || !navigating || route == null || session.arrived) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val service = PageRouteService.instance
                message = if (service == null) "请先启用「卡坞 · 页面导航」。" else {
                    val error = service.follow(route, session.id, session.routeStep) { session.routeStep = it }
                    session.arrived = error == null
                    error ?: "打开时已核对 · ${route.targetLabel}"
                }
                navigating = false
            }
        }
        BackHandler(enabled = !paired) {
            if (!live || memory.running?.back() != true) finish()
        }
        LaunchedEffect(texture, helper) {
            if (texture == null || helper == null) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val start = android.os.SystemClock.uptimeMillis()
                while (true) {
                    val running = memory.running
                    val result = withContext(Dispatchers.IO) {
                        running?.helper?.call { showsTarget(running.id) } == true
                    }
                    val wasLive = live
                    live = result && texture.frameTime > 0
                    if (live) {
                        if (!wasLive) message = null
                        val stamp = texture.frameTime
                        if (stamp > (memory.lastFrame?.time ?: 0)) {
                            texture.capture(256)?.let { memory.lastFrame = PreviewFrame(it, stamp) }
                        }
                    } else if (message == null && android.os.SystemClock.uptimeMillis() - start > 5_000) {
                        message = "目标应用暂未显示。"
                    }
                    delay(700)
                    if (memory.running == null && message != null) break
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(target.label, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.titleMedium)
            if (!paired) TextButton(::finish) { Text("收起") }
            if (paired) TextButton({
                if (memory.running?.back() != true) message = "当前页面无法返回。"
            }, enabled = live) { Text("返回") }
            if (live) TextButton({
                val running = memory.running
                if (running?.helper?.call { openOnMainDisplay(running.id) } == true) {
                    memory.end()
                    onHandoff()
                } else {
                    message = "无法移交当前页面，仍留在预览。"
                }
            }) { Text("在原应用打开") }
        }
        if (!paired || !live || route != null && memory.running?.arrived != true) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!paired) TextButton({
                    if (memory.running?.back() != true) message = "当前页面无法返回。"
                }, enabled = live) { Text("返回") }
                if (!paired) TextButton(onChoose) { Text("结束预览") }
                if (route != null && live && memory.running?.arrived != true) TextButton({
                    navigating = !navigating
                    message = if (navigating) "正在打开" else "已暂停导航，可手动操作。"
                }) { Text(if (navigating) "我来操作" else "继续导航") }
                if (allowCoverCapture && live) TextButton(
                    enabled = !savingCover,
                    onClick = {
                        val running = memory.running
                        val bitmap = if (running?.helper?.call { showsTarget(running.id) } == true) texture?.capture(720) else null
                        if (bitmap == null) {
                            message = "当前画面无法保存为封面。"
                        } else {
                            savingCover = true
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    val directory = File(filesDir, "mika-covers").apply { mkdirs() }
                                    val destination = File(directory, "${UUID.randomUUID()}.png")
                                    try {
                                        destination.outputStream().use {
                                            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) {
                                                throw IOException("Unable to encode preview")
                                            }
                                        }
                                        destination
                                    } catch (_: IOException) {
                                        destination.delete()
                                        null
                                    }
                                }
                                savingCover = false
                                if (file == null) {
                                    message = "封面保存失败，请重试。"
                                } else {
                                    setResult(RESULT_OK, Intent().putExtra("cover_uri", Uri.fromFile(file).toString()))
                                    finish()
                                }
                            }
                        }
                    },
                ) { Text("保存为封面") }
                if (!live) {
                    if (helper == null) TextButton({ showConnectionHelp = true }) { Text("恢复连接") }
                    else if (occupiedBy != null) TextButton({
                        occupiedBy?.end()
                        onRetry()
                    }) { Text("结束已收起的${occupiedBy?.target?.label.orEmpty()}预览并打开此卡") }
                    else TextButton(onRetry) { Text("重新打开目标") }
                }
            }
        }
        if (!live && (helper == null || memory.running != null && message != null)) {
            TextButton({
                val original = when {
                    route != null -> Intent(this@LivePreviewActivity, PageRouteActivity::class.java)
                        .putExtra(PageRouteActivity.ROUTE, Json.encodeToString(route))
                    target.url != null -> Intent(Intent.ACTION_VIEW, Uri.parse(target.url))
                        .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(target.packageName)
                    else -> packageManager.getLaunchIntentForPackage(target.packageName)
                }
                if (original == null) {
                    message = "设备无法打开来源应用。"
                    return@TextButton
                }
                try {
                    memory.end()
                    startActivity(original)
                    onHandoff()
                } catch (_: ActivityNotFoundException) {
                    message = "设备无法打开保存的目标。"
                } catch (_: SecurityException) {
                    message = "系统限制了此目标的打开方式。"
                }
            }) { Text(if (route != null || target.url != null) "在原应用重新打开已保存的目标" else "单独打开${target.label}") }
        }
        if (showConnectionHelp) AlertDialog(
            onDismissRequest = { showConnectionHelp = false },
            title = { Text("恢复调试连接") },
            text = { Text("在电脑运行 tools/start-live-preview.sh <设备序列号>。旧画面会保留到重新看到来源应用。") },
            confirmButton = { TextButton({ showConnectionHelp = false }) { Text("知道了") } },
        )

        Box(Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (helper != null) AndroidView(
                modifier = if (paired) Modifier.align(Alignment.Center).aspectRatio(PHONE_ASPECT) else Modifier.fillMaxSize(),
                factory = { context ->
                    PreviewTexture(
                        activity = this@LivePreviewActivity,
                        target = target,
                        memory = memory,
                        phoneViewport = paired,
                        helper = helper,
                        onFailure = { result ->
                            val folded = panes.filterKeys { it !in visiblePaneIds }.values
                            occupiedBy = when (result) {
                                -3 -> folded.firstOrNull { it.running != null && it.target?.packageName == target.packageName }
                                -4 -> folded.firstOrNull { it.running != null }
                                else -> null
                            }
                            message = when (result) {
                                -2 -> "目标应用正在使用主屏，收起后重试。"
                                -3 -> "此来源应用已在另一张卡中打开。"
                                -4 -> "已有两张卡占用实时预览。"
                                else -> "无法启动实验预览。"
                            }
                        },
                        onLost = { live = false },
                    ).also { view = it }
                },
                update = { it.allowInput = live && (!navigating || memory.running?.arrived == true) },
            )
            if (!live) {
                val snapshot = memory.lastFrame?.takeIf { memory.target.sameSource(target) }
                Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
                    if (snapshot != null) Image(snapshot.bitmap.asImageBitmap(), contentDescription = "离线画面",
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Surface(Modifier.align(Alignment.TopCenter)) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(
                            when {
                                snapshot != null -> "快照 · " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM)
                                    .format(Date(snapshot.time))
                                message != null -> requireNotNull(message)
                                helper == null -> "调试连接已断开"
                                else -> "正在打开"
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (snapshot != null) Text(message ?: if (helper == null) "调试连接已断开" else "正在恢复")
                        if (message == null && snapshot == null && helper != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            } else if (message != null) {
                Surface(Modifier.align(Alignment.TopCenter)) { Text(requireNotNull(message), Modifier.padding(8.dp)) }
            }
        }
    }
}

/** 版本满足要求后，首页仍须等实际助手连接才启用预览入口。 */
@Composable
internal fun nativePreviewUnavailableReason(): String? {
    if (Build.VERSION.SDK_INT < 34) return "实时预览需 Android 14+"
    val display by LivePreviewHandoff.display.collectAsStateWithLifecycle()
    return if (display == null) "实时预览未连接" else null
}

/** 首页和放大界面按卡片 ID 复用同一原生任务，只有前台纹理接收手势；未展开时可应用用户自定义的实时框选矩阵。 */
@Composable
internal fun NativeLiveCover(
    cardId: String,
    route: PageRoute?,
    modifier: Modifier = Modifier,
    packageName: String,
    expanded: Boolean,
    crop: com.life0423.carddock.ui.ViewportCrop? = null,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsState()
    val helper by LivePreviewHandoff.display.collectAsStateWithLifecycle()
    val memory = remember(cardId) { panes.getOrPut(cardId) { PreviewMemory() } }
    val target = PreviewTarget(packageName, route?.appName ?: packageName, null, route)
    DisposableEffect(memory) {
        onDispose {
            if (state.isAtLeast(Lifecycle.State.RESUMED)) {
                memory.end()
                panes.remove(cardId, memory)
            }
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val display = helper
        when {
            Build.VERSION.SDK_INT < 34 -> Text("应用内操作需 Android 14+")
            display == null -> Text("等待调试助手连接", style = MaterialTheme.typography.labelMedium)
            state.isAtLeast(Lifecycle.State.RESUMED) -> key(display, target) {
                var attempt by remember { mutableIntStateOf(0) }
                key(attempt) {
                    var texture by remember { mutableStateOf<PreviewTexture?>(null) }
                    var live by remember { mutableStateOf(false) }
                    var message by remember { mutableStateOf<String?>(null) }
                    var navigating by remember { mutableStateOf(false) }
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            PreviewTexture(context, target, memory, true, display, onFailure = { code ->
                                message = when (code) {
                                    -2 -> "来源正在主屏使用"
                                    -3 -> "此应用已在另一张卡打开"
                                    -4 -> "两个实时窗口均在使用"
                                    else -> "来源暂时无法显示"
                                }
                            }, onLost = { live = false }).also { texture = it }
                        },
                        update = {
                            it.allowInput = live && !navigating
                            it.activeCrop = if (expanded) null else crop
                        },
                    )
                    LaunchedEffect(texture) {
                        val view = texture ?: return@LaunchedEffect
                        val started = android.os.SystemClock.uptimeMillis()
                        var followed = false
                        while (true) {
                            val session = memory.running
                            live = session != null && session.viewer === view && view.frameTime > 0 &&
                                withContext(Dispatchers.IO) { display.call { showsTarget(session.id) } == true }
                            if (live && !followed && session != null) {
                                followed = true
                                message = null
                                if (route != null && !session.arrived) {
                                    val service = PageRouteService.instance
                                    if (service == null) {
                                        message = "启用页面导航可恢复目标"
                                        followed = false
                                    } else {
                                        navigating = true
                                        message = service.follow(route, session.id, session.routeStep) { session.routeStep = it }
                                        session.arrived = message == null
                                        navigating = false
                                    }
                                }
                            }
                            if (!live && message == null && android.os.SystemClock.uptimeMillis() - started > 5000)
                                message = "来源暂时无法显示"
                            delay(700)
                        }
                    }
                    if (expanded && live && !navigating) {
                        Surface(Modifier.align(Alignment.BottomStart), shape = MaterialTheme.shapes.small) {
                            TextButton({ memory.running?.back() }) { Text("应用返回") }
                        }
                    }
                    if (message != null || !live) {
                        Surface(Modifier.align(if (live) Alignment.TopCenter else Alignment.Center)) {
                            if (!live && message != null) TextButton({ memory.end(); attempt++ }) {
                                Text("${message} · 重试", style = MaterialTheme.typography.labelSmall)
                            } else Text(message ?: "正在打开", Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

private const val PHONE_ASPECT = 400f / 700f
private val panes = mutableMapOf<String, PreviewMemory>()
private data class PreviewPane(val id: String, val title: String, val choices: List<PreviewTarget>)
private data class PreviewTarget(val packageName: String, val label: String, val url: String?, val route: PageRoute? = null)
private fun PreviewTarget?.sameSource(target: PreviewTarget): Boolean =
    this != null && packageName == target.packageName && url == target.url && route == target.route

private data class PreviewFrame(val bitmap: Bitmap, val time: Long)

/** 在同一进程内按面板保留实验会话。收起释放本地 Surface，原任务留在同一个助手屏。 */
private class PreviewMemory {
    var folded = false
    var target: PreviewTarget? = null
    var running: PreviewSession? = null
    var lastFrame: PreviewFrame? = null

    fun end(keepFrame: Boolean = false) {
        running?.let { session -> session.helper.call { closePreview(session.id); true } }
        running = null
        if (!keepFrame) {
            target = null
            lastFrame = null
        }
    }
}

private class PreviewSession(
    val helper: ILivePreviewDisplay,
    val id: Int,
    var width: Int,
    var height: Int,
) {
    var routeStep = 0
    var arrived = false
    var viewer: PreviewTexture? = null
    fun back(): Boolean = helper.call { back(id) } == true
}

private class PreviewTexture(
    activity: android.content.Context,
    private val target: PreviewTarget,
    private val memory: PreviewMemory,
    private val phoneViewport: Boolean,
    private val helper: ILivePreviewDisplay,
    private val onFailure: (Int?) -> Unit,
    private val onLost: () -> Unit,
) : TextureView(activity), TextureView.SurfaceTextureListener {
    private var output: DisplaySurface? = null
    var allowInput = false
    var activeCrop: com.life0423.carddock.ui.ViewportCrop? = null
        set(value) {
            if (field == value) return
            field = value
            applyCropTransform()
        }
    var frameTime: Long = 0
        private set

    private fun applyCropTransform() {
        if (width <= 0 || height <= 0) return
        val m = activeCrop?.toTextureMatrix(width.toFloat(), height.toFloat()) ?: Matrix()
        setTransform(m)
    }

    init {
        contentDescription = "${target.label}实时画面"
        surfaceTextureListener = this
        setOnTouchListener { _, event ->
            val session = memory.running
            if (!allowInput || session?.viewer !== this) return@setOnTouchListener false
            if (event.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL)
                parent?.requestDisallowInterceptTouchEvent(false)
            val scaled = MotionEvent.obtain(event)
            try {
                val transform = Matrix()
                activeCrop?.let { crop ->
                    val inv = Matrix()
                    if (crop.toTextureMatrix(width.toFloat(), height.toFloat()).invert(inv)) {
                        transform.postConcat(inv)
                    }
                }
                transform.postScale(session.width.toFloat() / width, session.height.toFloat() / height)
                scaled.transform(transform)
                helper.call { touch(session.id, scaled); true } == true
            } finally {
                scaled.recycle()
            }
        }
    }

    /** 只截取当前预览纹理，保留比例；系统标记为安全的来源窗口由 Android 隐去。 */
    fun capture(maxWidth: Int): Bitmap? {
        if (!isAvailable || width == 0) return null
        val outputWidth = width.coerceAtMost(maxWidth)
        val outputHeight = (height.toLong() * outputWidth / width).toInt().coerceAtLeast(1)
        return getBitmap(outputWidth, outputHeight)
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        // 缩小的是预览窗口，来源仍按手机尺寸布局，避免收起工具栏后目标字消失。
        val metrics = resources.displayMetrics
        val displayWidth = if (phoneViewport) (400 * metrics.density).toInt() else width
        val displayHeight = (displayWidth.toLong() * height / width).toInt()
        texture.setDefaultBufferSize(displayWidth, displayHeight)
        val surface = DisplaySurface(texture).also { output = it }
        val previous = memory.running
        if (previous != null && previous.helper.asBinder() == helper.asBinder() && memory.target.sameSource(target) &&
            helper.call { attachSurface(previous.id, surface, displayWidth, displayHeight, metrics.densityDpi) } == true
        ) {
            previous.width = displayWidth
            previous.height = displayHeight
            previous.viewer = this
            return
        }
        memory.end(keepFrame = memory.target.sameSource(target))
        memory.target = target
        val result = helper.call { openPreview(surface, displayWidth, displayHeight, metrics.densityDpi,
            target.packageName, target.url) }
        if (result == null || result < 0) {
            onFailure(result)
        } else {
            memory.running = PreviewSession(helper, result, displayWidth, displayHeight).also { it.viewer = this }
        }
        applyCropTransform()
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        memory.running?.takeIf { it.viewer === this }?.let { session ->
            session.viewer = null
            session.helper.call { attachSurface(session.id, null, 0, 0, 0) }
        }
        output?.release()
        output = null
        onLost()
        return true
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        val session = memory.running?.takeIf { it.viewer === this } ?: return
        val displayWidth = if (phoneViewport) (400 * resources.displayMetrics.density).toInt() else width
        val displayHeight = (displayWidth.toLong() * height / width).toInt()
        texture.setDefaultBufferSize(displayWidth, displayHeight)
        if (session.width == displayWidth && session.height == displayHeight) return
        if (helper.call { attachSurface(session.id, output, displayWidth, displayHeight, resources.displayMetrics.densityDpi) } == true) {
            session.width = displayWidth
            session.height = displayHeight
        }
        applyCropTransform()
    }
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) { frameTime = System.currentTimeMillis() }
}

/** 只处理出现频率可见的断连，权限或参数错误留给相应入口报告。 */
private inline fun <T> ILivePreviewDisplay.call(remote: ILivePreviewDisplay.() -> T): T? = try {
    remote()
} catch (_: RemoteException) {
    null
}
