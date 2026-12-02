package com.life0423.carddock.platform.mika

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.routes.OpenSourceButton

@Composable
internal fun NativeLiveCover(cardId: String, route: PageRoute?, modifier: Modifier = Modifier,
    packageName: String, expanded: Boolean) {
    Box(modifier, contentAlignment = Alignment.Center) { OpenSourceButton(packageName, route) }
}
