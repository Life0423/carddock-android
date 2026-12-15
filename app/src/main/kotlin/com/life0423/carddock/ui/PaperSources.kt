package com.life0423.carddock.ui

import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import com.life0423.carddock.core.model.CardRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 图标、类别和主色来自同一次查询，不写入卡片，也不读取应用中的用户内容。 */
internal data class PaperSource(
    val icon: ImageBitmap? = null,
    val name: String? = null,
    val category: Int = ApplicationInfo.CATEGORY_UNDEFINED,
    val pigment: Color? = null,
)

internal val CardRecord.paperKey: String?
    get() = page?.controlActivity ?: page?.embeddedActivity ?: page?.route?.packageName
        ?: page?.widget?.packageName ?: livePackage() ?: comparisonSourcePackage

/** 小面积彩色标记也可以代表品牌。滤去透明留白、黑白和灰色阴影，避免它们压过图案。 */
internal fun iconPigment(bitmap: Bitmap): Color? {
    // Palette 按 RGB 统计像素。先在白纸上合成小样，低透明度的彩色阴影才不会盖过主体。
    val swatch = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
    Canvas(swatch).apply {
        drawColor(android.graphics.Color.WHITE)
        drawBitmap(bitmap, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
    }
    val palette = Palette.from(swatch).maximumColorCount(8).generate()
    val strongest = palette.swatches.filter { it.hsl[1] >= .22f && it.hsl[2] in 0.16f..0.85f }
        .maxByOrNull { it.population * it.hsl[1] }
    return strongest?.let { Color(it.rgb) }
}

/** 优先使用实际桌面入口的图标。只有包名的卡片使用应用图标，不需要启动来源。 */
@Suppress("DEPRECATION")
private fun PackageManager.readPaperSource(key: String, includeIcon: Boolean = true): PaperSource {
    return try {
        val entry = ComponentName.unflattenFromString(key)?.let { getActivityInfo(it, 0) }
        val app = entry?.applicationInfo ?: getApplicationInfo(key, 0)
        val info = entry ?: app
        val name = info.loadLabel(this).toString()
        if (!includeIcon) return PaperSource(name = name, category = app.category)
        val bitmap = info.loadIcon(this).toBitmap(144, 144, Bitmap.Config.ARGB_8888)
        val icon = bitmap.asImageBitmap().also { it.prepareToDraw() }
        PaperSource(icon, name, app.category, iconPigment(bitmap))
    } catch (_: PackageManager.NameNotFoundException) {
        PaperSource()
    } catch (_: SecurityException) {
        // 当前用户不可见的应用与卸载的应用一样，保留可辨认的纸面和标题。
        PaperSource()
    }
}

private val LocalPaperSources = compositionLocalOf<LruCache<String, Lazy<PaperSource>>?> { null }

/** 只缓存看过的入口。48 个 144px 图标约 3.8 MiB，返回前台时重新核对已安装应用。 */
@Composable
internal fun PaperSources(content: @Composable () -> Unit) {
    val packages = LocalContext.current.packageManager
    val revision by rememberLauncherRevision()
    // 首次进入时会立刻收到 ON_RESUME，不能让它废弃刚创建的首屏缓存。
    val cache = remember(packages, revision.coerceAtLeast(1)) {
        object : LruCache<String, Lazy<PaperSource>>(48) {
            override fun create(key: String) = lazy { packages.readPaperSource(key) }
        }
    }
    CompositionLocalProvider(LocalPaperSources provides cache, content = content)
}

/** 单卡、组内预览、横排图标和卡册共用同一份后台计算，切换页面不重复解码和取色。 */
@Composable
internal fun rememberPaperSource(key: String?, includeIcon: Boolean = true): PaperSource? {
    val cache = LocalPaperSources.current
    if (key == null) return null
    val packages = LocalContext.current.packageManager
    val source = remember(cache, packages, key, includeIcon) {
        if (includeIcon && cache != null) cache.get(key) else lazy { packages.readPaperSource(key, includeIcon) }
    }
    var value by remember(key, includeIcon) { mutableStateOf(source.takeIf { it.isInitialized() }?.value) }
    if (!source.isInitialized() || value !== source.value) {
        LaunchedEffect(source) { value = withContext(Dispatchers.IO) { source.value } }
    }
    return value
}
