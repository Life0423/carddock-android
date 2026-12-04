package com.life0423.carddock.platform.mika

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.PageRouteService
import com.life0423.carddock.platform.routes.RouteWindow
import com.life0423.carddock.ui.HOME_FRAME_INTERVAL_MS
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** 同一张卡修改目标页后，旧来源的图片不能继续作为新目标的封面。 */
internal data class NativeFrameKey(val cardId: String, val route: PageRoute?, val packageName: String)

/** 核对保存路线当前所在的窗口；包级卡片由预览助手核对任务归属。 */
internal fun NativeFrameKey.matchesPage(display: Int): Boolean {
    val saved = route ?: return true
    val service = PageRouteService.instance ?: return false
    val window = RouteWindow.read(service, display, packageName) ?: return false
    return saved.matches(window.title, window.labels, window.headings)
}

internal data class NativeFrame(val bitmap: Bitmap, val capturedAt: Long,
    val receivedAt: Long = SystemClock.elapsedRealtime())

/** 预览图只保存在进程内。按位图占用的字节淘汰，保留来源的真实取帧时间。 */
internal val nativeFrames = object : LruCache<NativeFrameKey, NativeFrame>(8 * 1024 * 1024) {
    override fun sizeOf(key: NativeFrameKey, value: NativeFrame) = value.bitmap.allocationByteCount
}

/** 系统会遮黑安全层。避开系统栏，在内容区均匀抽样，整块空白时保留原图和原时间。 */
internal fun NativeFrameKey.saveFrame(frame: NativeFrame): Boolean {
    val bitmap = frame.bitmap
    val first = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    for (row in 1..24) for (column in 1..24) {
        val color = bitmap.getPixel(column * (bitmap.width - 1) / 25, (row + 2) * (bitmap.height - 1) / 29)
        if (color != first && ((color or first) and 0x00f8f8f8) != 0) {
            nativeFrames.put(this, frame)
            return true
        }
    }
    return false
}

/** 目标窗口出现后等待生产者的新帧，随后再核对页面。期间只读，不会点击或重放路线。 */
internal suspend fun NativeFrameKey.captureVerified(display: Int, read: suspend (afterNanos: Long) -> Bitmap?) {
    val sample: suspend () -> Unit = {
        withTimeoutOrNull(3_000L) {
            while (!matchesPage(display)) delay(120)
            val confirmedAt = System.nanoTime()
            while (true) {
                val image = read(confirmedAt)
                if (image != null) {
                    if (!matchesPage(display) || saveFrame(NativeFrame(image, System.currentTimeMillis()))) break
                }
                delay(120)
            }
        }
        Unit
    }
    if (route == null) sample() else PageRouteService.instance?.withPreviewSource(display, packageName, sample)
}

/** active 由首页可见区域和前台状态决定，离开后立即取消采集并保留最近一次成功结果。 */
@Composable
internal fun NativeHomeThumbnail(cardId: String, route: PageRoute?, packageName: String, active: Boolean,
    modifier: Modifier = Modifier, onFrameTime: (Long?) -> Unit, fallback: @Composable () -> Unit) {
    val key = remember(cardId, route, packageName) { NativeFrameKey(cardId, route, packageName) }
    var frame by remember(key) { mutableStateOf(nativeFrames.get(key)) }
    val reportTime by rememberUpdatedState(onFrameTime)
    LaunchedEffect(key, frame) { reportTime(frame?.capturedAt) }
    if (active) {
        val capture = rememberNativeThumbnailCapture(key)
        LaunchedEffect(key, capture) {
            while (true) {
                val cached = nativeFrames.get(key)
                frame = cached
                if (cached != null) {
                    val remaining = HOME_FRAME_INTERVAL_MS - (SystemClock.elapsedRealtime() - cached.receivedAt)
                    if (remaining > 0) delay(remaining)
                }
                capture?.invoke()
                frame = nativeFrames.get(key)
                delay(HOME_FRAME_INTERVAL_MS)
            }
        }
    }
    Box(modifier) {
        val current = frame
        if (current == null) fallback()
        else Image(current.bitmap.asImageBitmap(), "${route?.appName ?: packageName}预览快照",
            Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.Crop)
    }
}
