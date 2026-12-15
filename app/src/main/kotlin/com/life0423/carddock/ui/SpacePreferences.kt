package com.life0423.carddock.ui

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.life0423.carddock.DockLanding
import com.life0423.carddock.data.LocalSpace

/** 与画面一起切换，退出时旧页面仍持有原偏好对象，不会将最后一笔修改存到新账号。 */
internal val LocalDockSpace = staticCompositionLocalOf { LocalSpace.Original }
internal val LocalDockLanding = staticCompositionLocalOf { DockLanding.Home }

@Composable
internal fun rememberSpacePreferences(name: String): SharedPreferences {
    val context = LocalContext.current
    val space = LocalDockSpace.current
    return remember(context, space, name) { space.preferences(context, name) }
}
