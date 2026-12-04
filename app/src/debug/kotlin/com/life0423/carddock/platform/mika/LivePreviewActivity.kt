package com.life0423.carddock.platform.mika

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.RemoteException
import android.os.SystemClock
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.HOME_FRAME_INTERVAL_MS
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.routes.OpenSourceButton
import com.life0423.carddock.platform.routes.PageRouteService
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
            val candidates = availableTargets(page.route?.packageName, page.url).map { it.copy(label = page.route?.appName ?: it.label, route = page.route) }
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
                            Experiment(choices, allowCoverCapture, panes.getOrPut(singleId) { PreviewMemory(singleId) }, selectSingle = requestedPackage != null)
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
        val memory = panes.getOrPut(pane.id) { PreviewMemory(pane.id) }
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
                        }, modifier = Modifier.fillMaxWidth().testTag("preview_app_${entry.packageName}")) {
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
                            texture.keepHomeFrame()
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
            else if (helper == null || message != null) OpenSourceButton(target.packageName, route, target.url) {
                memory.end()
                onHandoff()
            }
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

/** 首页和放大界面按卡片 ID 复用同一原生任务，只有前台纹理接收手势。 */
@Composable
internal fun NativeLiveCover(cardId: String, route: PageRoute?, modifier: Modifier = Modifier,
    packageName: String, expanded: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsState()
    val helper by LivePreviewHandoff.display.collectAsStateWithLifecycle()
    val memory = remember(cardId) { panes.getOrPut(cardId) { PreviewMemory(cardId) } }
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
            Build.VERSION.SDK_INT < 34 || display == null -> OpenSourceButton(packageName, route)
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
                        update = { it.allowInput = live && !navigating },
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
                            if (live && !navigating) view.keepHomeFrame()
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
                            if (!live && message != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                TextButton({ memory.end(); attempt++ }) { Text("${message} · 重试", style = MaterialTheme.typography.labelSmall) }
                                OpenSourceButton(packageName, route) { memory.end() }
                            } else Text(message ?: "正在打开", Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

private val thumbnailSlot = Mutex()

/** 调试助手已连接时复用同卡会话，否则借一块虚拟屏；只为可见卡片取一帧。 */
@Composable
internal fun rememberNativeThumbnailCapture(key: NativeFrameKey): (suspend () -> Unit)? {
    val helper by LivePreviewHandoff.display.collectAsStateWithLifecycle()
    val display = helper ?: return null
    if (Build.VERSION.SDK_INT < 34) return null
    val context = LocalContext.current
    return remember(key, display, context) {
        val capture: suspend () -> Unit = {
            thumbnailSlot.withLock {
                if (key.route == null || PageRouteService.instance != null) {
                    captureDebugThumbnail(key, context, display)
                }
            }
        }
        capture
    }
}

/** ImageReader 直接接收 Android 合成到非安全虚拟屏的内容，取帧结束或取消即还屏。 */
private suspend fun captureDebugThumbnail(key: NativeFrameKey, context: android.content.Context, helper: ILivePreviewDisplay) {
    val target = PreviewTarget(key.packageName, key.route?.appName ?: key.packageName, null, key.route)
    val memory = panes.getOrPut(key.cardId) { PreviewMemory(key.cardId) }
    val previous = memory.running
    if (previous != null && (!memory.target.sameSource(target) || previous.helper.asBinder() != helper.asBinder())) return
    previous?.viewer?.let { it.keepHomeFrame(); return }
    val metrics = context.resources.displayMetrics
    val width = 360
    val shortSide = minOf(metrics.widthPixels, metrics.heightPixels)
    val height = width * maxOf(metrics.widthPixels, metrics.heightPixels) / shortSide
    val dpi = width * metrics.densityDpi / shortSide
    ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).use { reader ->
        val session = if (previous != null) {
            if (helper.call { attachSurface(previous.id, reader.surface, width, height, dpi) } != true) return
            previous
        } else {
            val id = helper.call { openPreview(reader.surface, width, height, dpi, key.packageName, null) } ?: return
            if (id < 0) return
            if (!memory.target.sameSource(target)) memory.lastFrame = null
            memory.target = target
            PreviewSession(helper, id, width, height).also { memory.running = it }
        }
        try {
            key.captureVerified(session.id) { after ->
                withContext(Dispatchers.IO) {
                    reader.acquireLatestImage()?.use image@{ image ->
                        if (image.timestamp <= after || helper.call { showsTarget(session.id) } != true) return@image null
                        // ImageReader 每行可能有填充，只保留实际显示区域。
                        val plane = image.planes[0]
                        val rowBytes = width * plane.pixelStride
                        val input = plane.buffer
                        val packed = if (rowBytes == plane.rowStride) input else java.nio.ByteBuffer.allocateDirect(rowBytes * height).apply {
                            for (y in 0 until height) {
                                input.limit(y * plane.rowStride + rowBytes)
                                input.position(y * plane.rowStride)
                                put(input)
                            }
                            rewind()
                        }
                        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { it.copyPixelsFromBuffer(packed) }
                    }
                }
            }
        } finally {
            // 用户在取帧期间展开卡片时，纹理已接管同一会话，不能再关闭它。
            if (memory.running === session && session.viewer == null) {
                if (previous == null) {
                    memory.end(keepFrame = true)
                    if (memory.lastFrame == null) panes.remove(key.cardId, memory)
                } else helper.call { attachSurface(session.id, null, 0, 0, 0) }
            }
        }
    }
}

internal const val DAILY_NATIVE_PREVIEW = false
private const val PHONE_ASPECT = 400f / 700f
private val panes = mutableMapOf<String, PreviewMemory>()
private data class PreviewPane(val id: String, val title: String, val choices: List<PreviewTarget>)
private data class PreviewTarget(val packageName: String, val label: String, val url: String?, val route: PageRoute? = null)
private fun PreviewTarget?.sameSource(target: PreviewTarget): Boolean =
    this != null && packageName == target.packageName && url == target.url && route == target.route

private data class PreviewFrame(val bitmap: Bitmap, val time: Long)

/** 在同一进程内按面板保留实验会话。收起释放本地 Surface，原任务留在同一个助手屏。 */
private class PreviewMemory(val cardId: String) {
    var folded = false
    var target: PreviewTarget? = null
    var running: PreviewSession? = null
    var lastFrame: PreviewFrame? = null

    fun end(keepFrame: Boolean = false) {
        running?.viewer?.keepHomeFrame(finalFrame = true)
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
    var frameTime: Long = 0
        private set
    val homeKey = NativeFrameKey(memory.cardId, target.route, target.packageName)

    /** 只将当前可见目标任务的纹理交给首页，复用活动已有的小图；收起时再留最后一帧。 */
    fun keepHomeFrame(finalFrame: Boolean = false) {
        val session = memory.running?.takeIf { it.viewer === this } ?: return
        if (target.url != null || frameTime == 0L) return
        val cached = nativeFrames.get(homeKey)
        if (cached != null && (cached.capturedAt == frameTime || !finalFrame &&
                SystemClock.elapsedRealtime() - cached.receivedAt < HOME_FRAME_INTERVAL_MS)) return
        if (helper.call { showsTarget(session.id) } != true || !homeKey.matchesPage(session.id)) return
        val bitmap = memory.lastFrame?.takeIf { it.time == frameTime }?.bitmap ?: capture(256) ?: return
        homeKey.saveFrame(NativeFrame(bitmap, frameTime))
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
                scaled.transform(Matrix().apply { setScale(session.width.toFloat() / width, session.height.toFloat() / height) })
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
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        keepHomeFrame(finalFrame = true)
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
    }
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) { frameTime = System.currentTimeMillis() }
}

/** 只处理出现频率可见的断连，权限或参数错误留给相应入口报告。 */
private inline fun <T> ILivePreviewDisplay.call(remote: ILivePreviewDisplay.() -> T): T? = try {
    remote()
} catch (_: RemoteException) {
    null
}
