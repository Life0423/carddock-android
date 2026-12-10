package com.life0423.carddock.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 框选坐标始终按来源图片计算。采样也以选区自身的像素尺寸为准。 */
internal fun taskCoverBounds(w: Int, h: Int, region: Rect?): Pair<android.graphics.Rect, Int> {
    val l = ((region?.left ?: 0f) * w).roundToInt().coerceIn(0, w - 1)
    val t = ((region?.top ?: 0f) * h).roundToInt().coerceIn(0, h - 1)
    val r = ((region?.right ?: 1f) * w).roundToInt().coerceIn(l + 1, w)
    val b = ((region?.bottom ?: 1f) * h).roundToInt().coerceIn(t + 1, h)
    val bounds = android.graphics.Rect(l, t, r, b)
    var sample = 1
    while (max(bounds.width(), bounds.height()) / sample > 3072) sample *= 2
    return bounds to sample
}

/** 先按原图比例预览。确认选区时重新从源文件解码该区域，长截图的小字不会被整图预览的采样丢掉。 */
@Suppress("DEPRECATION") // API 26 起均可用于 PNG、JPEG 等截图。
internal fun readTaskCover(context: Context, uri: Uri, region: Rect?): Bitmap {
    val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("无法读取截图")
    return stream.use {
        val decoder = BitmapRegionDecoder.newInstance(it, false) ?: throw IOException("无法识别这张截图")
        try {
            val (bounds, sample) = taskCoverBounds(decoder.width, decoder.height, region)
            decoder.decodeRegion(bounds, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IOException("无法读取所选区域")
        } finally {
            decoder.recycle()
        }
    }
}

/** 与既有封面共用本机清理目录。只接收裁剪预览里的位图。 */
internal fun writeTaskCover(context: Context, selection: Bitmap): String {
    val dir = File(context.filesDir, "mika-covers").apply { mkdirs() }
    val image = File.createTempFile("task-", ".png", dir)
    try {
        image.outputStream().use { if (!selection.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("封面写入失败") }
        return Uri.fromFile(image).toString()
    } catch (e: IOException) {
        image.delete()
        throw e
    }
}

@Composable
internal fun TaskCoverCrop(uri: Uri, onCancel: () -> Unit, onSave: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selection by rememberSaveable(uri, stateSaver = listSaver<Rect, Float>(
        save = { listOf(it.left, it.top, it.right, it.bottom) }, restore = { Rect(it[0], it[1], it[2], it[3]) }
    )) { mutableStateOf(Rect(.08f, .24f, .92f, .60f)) }
    var preview by rememberSaveable(uri) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val sourceRegion = selection.takeIf { preview }
    var bitmap by remember(uri, sourceRegion) { mutableStateOf<Bitmap?>(null) }
    var error by remember(uri, sourceRegion) { mutableStateOf<String?>(null) }
    LaunchedEffect(uri, sourceRegion) {
        try {
            bitmap = withContext(Dispatchers.IO) { readTaskCover(context, uri, sourceRegion) }
        } catch (_: IOException) {
            error = "无法解码这张截图，请返回选择另一张。"
        } catch (_: SecurityException) {
            error = "截图的读取权限已失效，请重新选择。"
        }
    }

    Dialog(onDismissRequest = { if (!saving) { if (preview) preview = false else onCancel() } },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
            dismissOnClickOutside = false)) {
        BackHandler(enabled = !saving) { if (preview) preview = false else onCancel() }
        Column(Modifier.fillMaxSize().background(DockColors.Background).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = !saving, onClick = { if (preview) preview = false else onCancel() }) {
                    Text(if (preview) "重选区域" else "取消")
                }
                Text(if (preview) "封面预览" else "框选封面", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Button(enabled = bitmap != null && !saving, onClick = {
                    if (!preview) preview = true
                    else bitmap?.let { selected ->
                        saving = true
                        scope.launch {
                            try {
                                onSave(withContext(Dispatchers.IO) { writeTaskCover(context, selected) })
                            } catch (_: IOException) {
                                error = "无法保存封面，请检查本机可用空间。"; saving = false
                            }
                        }
                    }
                }) { Text(if (preview) "使用封面" else "预览") }
            }
            Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xff171a20)), contentAlignment = Alignment.Center) {
                val frame = bitmap
                if (frame != null) {
                    Box(Modifier.aspectRatio(frame.width.toFloat() / frame.height)) {
                        Image(frame.asImageBitmap(), if (preview) "裁剪后的封面" else "原始截图", Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillBounds)
                        if (!preview) Canvas(Modifier.fillMaxSize().testTag("task_cover_selection")
                            .semantics { contentDescription = "拖动选框，或拖动左上和右下角调整范围" }
                            .pointerInput(uri) {
                                var mode = 0
                                var anchor = Offset.Zero
                                val touch = 24.dp.toPx()
                                detectDragGestures(onDragStart = { p ->
                                    val box = Rect(selection.left * size.width, selection.top * size.height,
                                        selection.right * size.width, selection.bottom * size.height)
                                    mode = when {
                                        (p - box.topLeft).getDistance() <= touch -> 1
                                        (p - box.bottomRight).getDistance() <= touch -> 2
                                        box.contains(p) -> 3
                                        else -> 4
                                    }
                                    anchor = Offset((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
                                }) { change, drag ->
                                    change.consume()
                                    val x = (change.position.x / size.width).coerceIn(0f, 1f)
                                    val y = (change.position.y / size.height).coerceIn(0f, 1f)
                                    val s = selection
                                    val minX = min(.04f, 1f / frame.width)
                                    val minY = min(.04f, 1f / frame.height)
                                    selection = when (mode) {
                                        1 -> Rect(min(x, s.right - minX), min(y, s.bottom - minY), s.right, s.bottom)
                                        2 -> Rect(s.left, s.top, max(x, s.left + minX), max(y, s.top + minY))
                                        3 -> s.translate((drag.x / size.width).coerceIn(-s.left, 1f - s.right),
                                            (drag.y / size.height).coerceIn(-s.top, 1f - s.bottom))
                                        else -> if (abs(anchor.x - x) >= minX && abs(anchor.y - y) >= minY)
                                            Rect(min(anchor.x, x), min(anchor.y, y), max(anchor.x, x), max(anchor.y, y)) else s
                                    }
                                }
                            }) {
                            val s = Rect(selection.left * size.width, selection.top * size.height,
                                selection.right * size.width, selection.bottom * size.height)
                            val shade = Color.Black.copy(alpha = .56f)
                            drawRect(shade, size = Size(size.width, s.top))
                            drawRect(shade, Offset(0f, s.bottom), Size(size.width, size.height - s.bottom))
                            drawRect(shade, Offset(0f, s.top), Size(s.left, s.height))
                            drawRect(shade, s.topRight, Size(size.width - s.right, s.height))
                            drawRect(Color.White, s.topLeft, s.size, style = Stroke(1.5.dp.toPx()))
                            drawCircle(Color.White, 5.dp.toPx(), s.topLeft)
                            drawCircle(Color.White, 5.dp.toPx(), s.bottomRight)
                        }
                    }
                } else if (error == null) CircularProgressIndicator()
            }
            Text(error ?: if (preview) "确认后仅将选中区域保存到本机。" else "拖动边角调整范围，拖动框内移动，也可以在框外重新画框。",
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = if (error != null) DockColors.Error else DockColors.Muted,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
