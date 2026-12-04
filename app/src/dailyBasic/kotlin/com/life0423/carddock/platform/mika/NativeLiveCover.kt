package com.life0423.carddock.platform.mika

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.OpenSourceButton

internal const val DAILY_NATIVE_PREVIEW = false

/** 基础包不提供手机助手，首页直接使用卡片封面。 */
@Composable
internal fun rememberNativeThumbnailCapture(key: NativeFrameKey): (suspend () -> Unit)? = null

/** 基础包没有设备助手，封面直接打开已保存的来源。 */
@Composable
internal fun NativeLiveCover(cardId: String, route: PageRoute?, modifier: Modifier = Modifier,
    packageName: String, expanded: Boolean) {
    Box(modifier, contentAlignment = Alignment.Center) { OpenSourceButton(packageName, route) }
}
