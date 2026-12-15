package com.life0423.carddock.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.Group
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.RenderVectorGroup
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.vectorResource
import com.life0423.carddock.R
import com.life0423.carddock.ui.theme.DockMotion

/** 由各视图共用，切换页面时橙扣仍能完整落回卡槽。 */
@Composable
internal fun rememberDockFanPainter(expanded: Boolean): Painter {
    val mark = ImageVector.vectorResource(R.drawable.ic_carddock_mark)
    val sheets = remember(mark) { mark.root.filterIsInstance<VectorGroup>() }
    val spread by animateFloatAsState(
        if (expanded) 1f else 0f,
        animationSpec = if (expanded) DockMotion.ExpandSpring else DockMotion.DismissSpring,
        label = "dock_fan",
    )
    val release by animateFloatAsState(
        if (expanded) 1f else 0f,
        animationSpec = if (expanded) DockMotion.PressSpring else spring(dampingRatio = .68f, stiffness = 310f),
        label = "dock_pin",
    )
    return rememberVectorPainter(
        defaultWidth = mark.defaultWidth,
        defaultHeight = mark.defaultHeight,
        viewportWidth = mark.viewportWidth,
        viewportHeight = mark.viewportHeight,
        autoMirror = false,
    ) { _, _ ->
        // 与桌面图标共用矢量轮廓。旋转中心是卡片靠左下的装订点。
        for (sheet in sheets) {
            val swing = when (sheet.name) {
                "amber" -> -8f
                "blue" -> -1f
                else -> 8f
            }
            val lift = when (sheet.name) {
                "amber" -> 0f
                "blue" -> 4f
                else -> 3f
            }
            Group(
                rotation = sheet.rotation + swing * spread,
                translationX = sheet.translationX,
                translationY = sheet.translationY - lift * spread,
            ) {
                if (sheet.name == "pin") {
                    Group(translationY = -16f * release) { RenderVectorGroup(sheet) }
                } else {
                    RenderVectorGroup(sheet)
                }
            }
        }
    }
}
