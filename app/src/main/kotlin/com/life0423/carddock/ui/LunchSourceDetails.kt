package com.life0423.carddock.ui

import android.content.ActivityNotFoundException
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.isLunchPhoto
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 回到规则声明的来源字段，导入规则可给图片取不同的输出键。 */
internal fun lunchPhotoUrl(rule: RuleSpec?, fields: List<FieldValue>?): String? {
    if (rule?.sourceId != LUNCH_SOURCE || fields == null) return null
    val key = rule.steps.filterIsInstance<RuleStep.ReadField>().firstOrNull { it.sourceField == "photo" }?.outputKey
    return fields.firstOrNull { it.key == key }?.value?.takeIf(::isLunchPhoto)
}

/** 菜品图仅显示真实来源图；用户主动核对来源时打开美团，购物行为由用户自行完成。 */
@Composable
internal fun LunchSourceDetails(fields: List<FieldValue>, rule: RuleSpec?) {
    val photo = lunchPhotoUrl(rule, fields)
    val summary = fields.firstOrNull { it.key == "reviewSummary" }?.value
    var showSummary by remember(summary) { mutableStateOf(false) }
    val context = LocalContext.current
    var missingApp by remember { mutableStateOf(false) }
    val bitmap = rememberLunchPhoto(photo)
    if (summary != null && summary != "未取得评价") {
        OutlinedButton({ showSummary = !showSummary }) { Text(if (showSummary) "收起评价总结" else "查看评价总结") }
        if (showSummary) Text(summary)
    }
    bitmap?.let { Image(it, "首选餐品的美团图片", Modifier.fillMaxWidth().heightIn(max = 210.dp)) }
    if (bitmap == null) Text(if (photo == null) "未取得来源图片" else "来源图片尚未显示")
    OutlinedButton({
        val launch = context.packageManager.getLaunchIntentForPackage(MEITUAN_PACKAGE)
        if (launch == null) missingApp = true else try {
            context.startActivity(launch)
            missingApp = false
        } catch (_: ActivityNotFoundException) { missingApp = true }
    }) { Text("去美团核对") }
    if (missingApp) Text("本机无法打开美团。")
}

@Composable
internal fun rememberLunchPhoto(photo: String?): ImageBitmap? {
    var bitmap by remember(photo) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(photo) {
        if (photo == null) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            val connection = URL(photo).openConnection() as HttpsURLConnection
            connection.connectTimeout = 6000
            connection.readTimeout = 6000
            connection.instanceFollowRedirects = false
            try {
                if (connection.responseCode != 200) return@withContext null
                // 仅在取得可解码的小图时显示，限制远端图片字节与解码像素占用。
                val data = connection.inputStream.use { stream ->
                    val bytes = java.io.ByteArrayOutputStream()
                    val block = ByteArray(8192)
                    while (true) {
                        val n = stream.read(block)
                        if (n < 0) break
                        if (bytes.size()+n > 4*1024*1024) return@withContext null
                        bytes.write(block, 0, n)
                    }
                    bytes.toByteArray()
                }
                val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, dimensions)
                val options = BitmapFactory.Options().apply {
                    inSampleSize = 1
                    while (maxOf(dimensions.outWidth, dimensions.outHeight) / inSampleSize > 960) inSampleSize *= 2
                }
                BitmapFactory.decodeByteArray(data, 0, data.size, options)?.asImageBitmap()
            } catch (_: IOException) { null } finally { connection.disconnect() }
        }
    }
    return bitmap
}
