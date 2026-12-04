package com.life0423.carddock.platform.mika

import android.content.Context
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.RemoteException
import android.view.Display
import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.OpenSourceButton
import com.life0423.carddock.platform.routes.PageRouteService
import com.life0423.carddock.ui.PhoneTools
import com.wangzan101.mika.cap.phone.PhoneServices
import com.wangzan101.mika.cap.phone.display.AgentDisplay
import com.wangzan101.mika.cap.phone.shell.ShellService
import com.wangzan101.mika.shell.IMikaShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.DateFormat
import java.util.Date
import java.util.WeakHashMap
import kotlin.math.roundToInt

internal const val DAILY_NATIVE_PREVIEW = true

// 同一张卡横竖屏切换时，先等旧窗口把任务交还；滑出空间的卡 ID 可随组合一起回收。
private val cardTransitions = WeakHashMap<String, Mutex>()
private val previewSlots = Semaphore(2)

/** 手势或移交只发给此卡创建的屏，且必须仍是用户当前看到的来源任务。 */
private class LiveSource(val shell: IMikaShell, val display: AgentDisplay, val packageName: String) {
    fun task(): Int? = shell.topTaskId(display.displayId).takeIf {
        it >= 0 && shell.packageOfTask(it) == packageName && shell.displayOfTask(it) == display.displayId
    }
}

/** 只复用用户已连接的助手。每次取一帧后交还后台任务，展开和缩略图共用同一组预览窗口。 */
@Composable
internal fun rememberNativeThumbnailCapture(key: NativeFrameKey): (suspend () -> Unit)? {
    val context = LocalContext.current
    val phone = remember(context) { PhoneServices.of(context) }
    val connected by phone.hub.shell.collectAsStateWithLifecycle()
    val shell = connected ?: return null
    return remember(context, key, shell) {
        val transition = cardTransitions.getOrPut(key.cardId) { Mutex() }
        val capture: suspend () -> Unit = {
            transition.withLock {
                previewSlots.withPermit {
                    if (key.route == null || PageRouteService.instance != null) previewFailure {
                        showSource(shell, context, key.packageName) { session, task ->
                            val display = session.display
                            key.captureVerified(display.displayId) { after ->
                                withContext(Dispatchers.IO) {
                                    if ((display.lastFrameAt() ?: 0L) <= after || session.task() != task) return@withContext null
                                    display.frames.value
                                }
                            }
                            null
                        }
                    }
                }
            }
        }
        capture
    }
}

/** 两个预览入口共用系统拒绝原因，离开前台的协程取消仍交给窗口的 finally 处理。 */
private suspend fun previewFailure(open: suspend () -> String?): String? = try {
    open()
} catch (cancelled: kotlinx.coroutines.CancellationException) {
    throw cancelled
} catch (_: RemoteException) {
    "手机助手连接已断开"
} catch (_: IllegalStateException) {
    "系统未能创建预览屏"
} catch (_: SecurityException) {
    "系统限制了此来源的预览"
}

/** 已连接的助手直接呈现卡面。用户手工收起后保留最后一帧，展开可继续来源任务。 */
@Composable
internal fun NativeLiveCover(cardId: String, route: PageRoute?, modifier: Modifier = Modifier,
    packageName: String, expanded: Boolean) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val frameKey = remember(cardId, route, packageName) { NativeFrameKey(cardId, route, packageName) }
    val phone = remember(context) { PhoneServices.of(context) }
    val transition = remember(cardId) { cardTransitions.getOrPut(cardId) { Mutex() } }
    val connected by phone.hub.shell.collectAsStateWithLifecycle()
    var requestedOverride by rememberSaveable(cardId) { mutableStateOf<Boolean?>(null) }
    var attempt by remember(cardId) { mutableIntStateOf(0) }
    var frame by remember(cardId, packageName) { mutableStateOf<Bitmap?>(null) }
    var frameAt by remember(cardId) { mutableLongStateOf(0) }
    var followedTask by rememberSaveable(cardId, route) { mutableIntStateOf(-1) }
    val requested = requestedOverride ?: (expanded || connected != null || frame != null)
    var message by remember(cardId) { mutableStateOf<String?>(null) }
    var needsPairing by remember(cardId) { mutableStateOf(false) }
    var source by remember(cardId) { mutableStateOf<LiveSource?>(null) }
    var navigation by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    var delivering by remember { mutableStateOf(false) }

    fun operate(session: LiveSource, action: (LiveSource, Int) -> Boolean, done: () -> Unit = {}) {
        if (delivering || !requested || session !== source) return
        delivering = true
        scope.launch {
            try {
                val sent = withContext(Dispatchers.IO) { session.task()?.let { action(session, it) } == true }
                if (sent) done() else message = "来源任务未能接收操作"
            } catch (_: RemoteException) {
                message = "手机助手连接已断开"
            } finally { delivering = false }
        }
    }

    LaunchedEffect(cardId, route, packageName, lifecycle, requested, attempt) {
        if (!requested) return@LaunchedEffect
        val shared = phone.sharedShell
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val binding = shared.acquire()
            try {
                binding.shell.collectLatest { shell ->
                    needsPairing = shell == null
                    message = null
                    if (shell == null) return@collectLatest
                    try {
                        transition.withLock {
                            message = "等待预览窗口"
                            previewSlots.withPermit {
                                message = null
                                val failure = previewFailure { showSource(shell, context, packageName) { session, task ->
                                    source = session
                                    if (route != null && followedTask != task) navigation = launch {
                                        val service = PageRouteService.instance
                                        message = if (service == null) "启用页面导航可恢复目标页"
                                            else service.follow(route, session.display.displayId)
                                        if (message == null) followedTask = task
                                    }.also { job -> job.invokeOnCompletion { if (navigation === job) navigation = null } }
                                    // 只展示本次来源任务的画面。来源跳到其他应用时关闭窗口并清掉快照。
                                    var lastVerified: NativeFrame? = null
                                    try {
                                        session.display.frames.first { image ->
                                            if (image == null) return@first false
                                            if (withContext(Dispatchers.IO) { session.task() } != task) {
                                                frame = null
                                                lastVerified = null
                                                navigation?.cancel()
                                                true
                                            } else {
                                                frame = image
                                                frameAt = System.currentTimeMillis()
                                                lastVerified = NativeFrame(image, frameAt)
                                                false
                                            }
                                        }
                                    } finally {
                                        // 交还屏幕前才缓存在当前目标页看到的最后一帧，避免持续读取窗口树。
                                        val last = lastVerified
                                        if (last != null && frameKey.matchesPage(session.display.displayId)) frameKey.saveFrame(last)
                                    }
                                    "来源已切换，请在原应用继续或重试预览"
                                } }
                                message = failure
                            }
                        }
                    } finally {
                        source = null
                        navigation = null
                    }
                }
            } finally {
                shared.release()
            }
        }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        val session = source.takeIf { requested && connected === it?.shell }
        // 先留出可操作的工具栏，再把剩余宽高分给完整画面。
        if (session != null) {
            var menuOpen by remember(session) { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton({
                    operate(session, { s, task -> s.shell.moveTask(task, Display.DEFAULT_DISPLAY) }) { requestedOverride = false }
                }, enabled = !delivering, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text("移交原应用", maxLines = 1)
                }
                Box {
                    IconButton({ menuOpen = true }) { Icon(Icons.Rounded.MoreVert, "预览操作") }
                    DropdownMenu(menuOpen, { menuOpen = false }) {
                        navigation?.let { job -> DropdownMenuItem({ Text("我来操作") }, {
                            menuOpen = false; followedTask = -1; job.cancel()
                        }) }
                        if (expanded) DropdownMenuItem({ Text("应用返回") }, {
                            menuOpen = false
                            operate(session, { s, _ -> s.shell.injectKey(s.display.displayId, KeyEvent.KEYCODE_BACK) })
                        }, enabled = !delivering && navigation == null)
                        DropdownMenuItem({ Text("收起预览") }, { menuOpen = false; requestedOverride = false })
                    }
                }
            }
        }
        frame?.let { bitmap ->
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                key(session) {
                    val dimensions = remember(session, bitmap.width, bitmap.height) {
                        session?.display?.let { it.width to it.height }
                    }
                    val interactive = if (session != null && dimensions != null && navigation == null)
                        Modifier.previewGestures(dimensions.first, dimensions.second) { xs, ys, times ->
                            operate(session, { s, _ -> s.shell.injectStroke(s.display.displayId, xs, ys, times) })
                        } else Modifier
                    val label = if (session == null) "预览快照" else "实时画面"
                    val ratio = bitmap.width.toFloat() / bitmap.height
                    val width = minOf(maxWidth, maxHeight * ratio)
                    Image(bitmap.asImageBitmap(), "${route?.appName ?: packageName}$label",
                        Modifier.size(width, width / ratio)
                            .then(interactive).testTag(if (session == null) "preview_snapshot_$cardId" else "live_frame_$cardId"),
                        contentScale = ContentScale.Fit)
                }
            }
            if (session == null) Text("快照 · ${DateFormat.getTimeInstance().format(Date(frameAt))}",
                style = MaterialTheme.typography.labelSmall)
        }
        message?.let { Text(it, Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelSmall) }
        when {
            !requested -> TextButton({ requestedOverride = true }) { Text("实时预览") }
            needsPairing -> TextButton({ PhoneTools.settings(context) }) { Text("连接手机助手") }
            message != null && session == null -> TextButton({ attempt++ }) { Text("重试预览") }
            session == null -> Text("正在打开来源", style = MaterialTheme.typography.labelSmall)
        }
        if (session == null) OpenSourceButton(packageName, route) { requestedOverride = false }
    }
}

/** 在 IO 线程创建并归还此来源的虚拟屏，只在收到目标任务的帧后将会话交给界面。 */
private suspend fun showSource(shell: IMikaShell, context: Context, packageName: String,
    show: suspend kotlinx.coroutines.CoroutineScope.(LiveSource, Int) -> String?): String? = withContext(Dispatchers.IO) {
    // 两种预览共用本机纵横比和逻辑宽度，在卡面中再缩放来源画面。
    val metrics = context.resources.displayMetrics
    val shortSide = minOf(metrics.widthPixels, metrics.heightPixels)
    val displayHeight = (540f * maxOf(metrics.widthPixels, metrics.heightPixels) / shortSide).roundToInt()
    val displayDpi = (540f * metrics.densityDpi / shortSide).roundToInt()
    val manager = context.getSystemService(DisplayManager::class.java)
    val display = AgentDisplay(shell, 540, displayHeight, displayDpi, manager)
    var started = false
    try {
        when (shell.startApp(display.displayId, packageName)) {
            ShellService.START_OK -> started = true
            ShellService.START_IN_USE_ON_MAIN -> return@withContext "来源正在主屏使用"
            ShellService.START_IN_USE_BY_OTHER -> return@withContext "来源已在另一窗口使用"
            ShellService.START_NOT_FOUND -> return@withContext "找不到来源应用"
            else -> return@withContext "系统未能打开来源应用"
        }
        val session = LiveSource(shell, display, packageName)
        val task = withTimeoutOrNull(8_000) {
            var id: Int? = null
            while (id == null) {
                if (display.frames.value != null) id = session.task()
                if (id == null) delay(200)
            }
            id
        } ?: return@withContext "未收到来源应用画面"
        withContext(Dispatchers.Main) { show(session, task) }
    } finally {
        // 收起时把任务放回后台，下次可继续；已经移交主屏的任务不在这块屏上。
        try {
            if (started) shell.finishDisplay(display.displayId, arrayOf(packageName), emptyArray())
        } finally { display.release() }
    }
}

/** 在图片实际绘制区域记录单指接触，按原始时序换算为虚拟屏坐标；抬手后交给助手一次。 */
internal fun Modifier.previewGestures(width: Int, height: Int,
    send: (IntArray, IntArray, LongArray) -> Unit): Modifier = pointerInput(width, height) {
    awaitEachGesture {
        val down = awaitFirstDown()
        val points = mutableListOf(down)
        down.consume()
        var valid = true
        do {
            val event = awaitPointerEvent()
            val change = event.changes.first { it.id == down.id }
            if (event.changes.size != 1 || change.isConsumed) valid = false
            if (valid) points.add(change)
            change.consume()
        } while (change.pressed)
        // 沿用设备助手单笔的点数和时长限制，取消及多指手势不投递。
        if (valid && points.size in 2..1024 && points.last().uptimeMillis - down.uptimeMillis <= 10_000L) {
            send(IntArray(points.size) { ((points[it].position.x / size.width) * width).toInt().coerceIn(0, width - 1) },
                IntArray(points.size) { ((points[it].position.y / size.height) * height).toInt().coerceIn(0, height - 1) },
                LongArray(points.size) { points[it].uptimeMillis - down.uptimeMillis })
        }
    }
}
