package com.life0423.carddock.platform.routes

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import com.life0423.carddock.core.model.PageRoute
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 从卡面或实验页打开选定的来源。导航服务可用时恢复已保存的路线。 */
@Composable
internal fun OpenSourceButton(packageName: String, route: PageRoute?, url: String? = null, onOpened: () -> Unit = {}) {
    val context = LocalContext.current
    var error by remember(packageName, route, url) { mutableStateOf<String?>(null) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton({
            val intent = when {
                route != null && PageRouteService.instance != null -> Intent(context, PageRouteActivity::class.java)
                    .putExtra(PageRouteActivity.ROUTE, Json.encodeToString(route))
                url != null -> Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(packageName)
                else -> context.packageManager.getLaunchIntentForPackage(packageName)
            }
            error = if (intent == null) "找不到可打开的来源应用。" else try {
                context.startActivity(intent)
                onOpened()
                null
            } catch (_: ActivityNotFoundException) {
                "找不到可打开的来源应用。"
            } catch (_: SecurityException) {
                "系统限制了此目标的打开方式。"
            }
        }) { Text("打开原应用") }
        error?.let { Text(it) }
    }
}
