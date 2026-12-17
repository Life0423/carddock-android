package com.life0423.carddock.ui

import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.core.app.ActivityOptionsCompat
import kotlin.math.roundToInt

/** 只保留可见卡片的布局引用。启动系统分区时再取坐标，滚动时不触发额外重组。 */
internal val LocalCardOrigins = staticCompositionLocalOf { CardOrigins() }

internal class CardOrigins {
    private val items = mutableMapOf<String, LayoutCoordinates>()
    var active by mutableStateOf<String?>(null)

    fun place(id: String, coordinates: LayoutCoordinates) { items[id] = coordinates }

    fun remove(id: String, coordinates: LayoutCoordinates?) {
        if (items[id] === coordinates) items.remove(id)
    }

    /** 在运动开始时或落位前读取，滚动过程中不把坐标写进 Compose 状态。 */
    fun bounds(id: String) = items[id]?.takeIf { it.isAttached }?.boundsInRoot()?.takeUnless { it.isEmpty }

    fun animation(id: String, root: View): ActivityOptionsCompat? {
        val bounds = bounds(id) ?: return null
        return ActivityOptionsCompat.makeScaleUpAnimation(root, bounds.left.roundToInt(), bounds.top.roundToInt(),
            bounds.width.roundToInt(), bounds.height.roundToInt())
    }
}

@Composable
internal fun Modifier.cardOrigin(id: String): Modifier {
    val origins = LocalCardOrigins.current
    val ref = remember(id) { OriginRef() }
    DisposableEffect(id, origins) { onDispose { origins.remove(id, ref.coordinates) } }
    // 真实来源占据系统分区时，保留下方原卡的悬起状态，关闭后弹回原位置。
    val amount by animateFloatAsState(if (origins.active == id) 1f else 0f,
        spring(dampingRatio = .66f, stiffness = 395f), label = "card_origin")
    return onGloballyPositioned { ref.coordinates = it; origins.place(id, it) }.graphicsLayer {
        scaleX = 1f + amount * .029f
        scaleY = scaleX
        translationY = -amount * 4 * density
    }
}

private class OriginRef(var coordinates: LayoutCoordinates? = null)
