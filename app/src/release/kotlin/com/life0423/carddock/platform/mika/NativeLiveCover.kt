package com.life0423.carddock.platform.mika

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.ui.ViewportCrop

@Composable
internal fun nativePreviewUnavailableReason(): String? = "此版本未启用实时预览"

@Composable
internal fun NativeLiveCover(
    cardId: String,
    route: PageRoute?,
    modifier: Modifier = Modifier,
    packageName: String,
    expanded: Boolean,
    crop: ViewportCrop? = null,
) {
    Box(modifier, contentAlignment = Alignment.Center) { Text("此版本不支持应用内操作") }
}
