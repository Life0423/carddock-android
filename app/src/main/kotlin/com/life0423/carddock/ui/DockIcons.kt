/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.life0423.carddock.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 界面实际用到、且不在 material-icons-core 里的 Rounded 图标。
 * 路径与 AndroidX material-icons-extended 1.7.6 一致，视口 24dp，填充黑色以便 Icon 着色。
 * 固定版本源码：https://dl.google.com/dl/android/maven2/androidx/compose/material/material-icons-extended-android/1.7.6/material-icons-extended-android-1.7.6-sources.jar
 * 各图标位于该 JAR 的 commonMain/androidx/compose/material/icons/rounded/。版权：The Android Open Source Project，Apache License 2.0。
 * 上游由 materialIcon 构造 ImageVector，并由 Icons.Rounded 扩展属性的私有字段缓存；本地改为 DockIcons 中的 ImageVector.Builder 构造与 lazy 缓存，path 命令和数字不变。
 * 内联是为了不依赖 material-icons-extended：这里只用到其中几个图标，不必把整包扩展库放进依赖。
 * 下面的路径数据不再逐个加注释。
 */
internal object DockIcons {

    /** 空间与文件导航采用同一套 24dp 线性轮廓，保持选中稿的轻量视觉。 */
    val Layers: ImageVector by lazy {
        ImageVector.Builder("SpaceLayers", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f) {
                moveTo(3f, 7f); lineTo(12f, 2.5f); lineTo(21f, 7f); lineTo(12f, 11.5f); close()
                moveTo(3f, 12f); lineTo(12f, 16.5f); lineTo(21f, 12f)
                moveTo(3f, 17f); lineTo(12f, 21.5f); lineTo(21f, 17f)
            }
        }.build()
    }
    val Conversation: ImageVector by lazy {
        ImageVector.Builder("Conversation", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f) {
                moveTo(6f, 4f); lineTo(18f, 4f); quadTo(21f, 4f, 21f, 7f)
                lineTo(21f, 15f); quadTo(21f, 18f, 18f, 18f); lineTo(10f, 18f)
                lineTo(5f, 21f); lineTo(5f, 18f); quadTo(3f, 18f, 3f, 15f)
                lineTo(3f, 7f); quadTo(3f, 4f, 6f, 4f); close()
                moveTo(7f, 9f); lineTo(17f, 9f); moveTo(7f, 13f); lineTo(14f, 13f)
            }
        }.build()
    }

    val Folder: ImageVector by lazy {
        ImageVector.Builder("FilesFolder", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f) {
                moveTo(3f, 5f); lineTo(9f, 5f); lineTo(11f, 8f); lineTo(21f, 8f)
                lineTo(21f, 20f); lineTo(3f, 20f); close()
            }
        }.build()
    }

    val PersonOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "Rounded.PersonOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12.0f, 5.9f)
                curveToRelative(1.16f, 0.0f, 2.1f, 0.94f, 2.1f, 2.1f)
                reflectiveCurveToRelative(-0.94f, 2.1f, -2.1f, 2.1f)
                reflectiveCurveTo(9.9f, 9.16f, 9.9f, 8.0f)
                reflectiveCurveToRelative(0.94f, -2.1f, 2.1f, -2.1f)
                moveToRelative(0.0f, 9.0f)
                curveToRelative(2.97f, 0.0f, 6.1f, 1.46f, 6.1f, 2.1f)
                verticalLineToRelative(1.1f)
                lineTo(5.9f, 18.1f)
                lineTo(5.9f, 17.0f)
                curveToRelative(0.0f, -0.64f, 3.13f, -2.1f, 6.1f, -2.1f)
                moveTo(12.0f, 4.0f)
                curveTo(9.79f, 4.0f, 8.0f, 5.79f, 8.0f, 8.0f)
                reflectiveCurveToRelative(1.79f, 4.0f, 4.0f, 4.0f)
                reflectiveCurveToRelative(4.0f, -1.79f, 4.0f, -4.0f)
                reflectiveCurveToRelative(-1.79f, -4.0f, -4.0f, -4.0f)
                close()
                moveTo(12.0f, 13.0f)
                curveToRelative(-2.67f, 0.0f, -8.0f, 1.34f, -8.0f, 4.0f)
                verticalLineToRelative(2.0f)
                curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
                horizontalLineToRelative(14.0f)
                curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
                verticalLineToRelative(-2.0f)
                curveToRelative(0.0f, -2.66f, -5.33f, -4.0f, -8.0f, -4.0f)
                close()
            }
        }.build()
    }

    val MoreHoriz: ImageVector by lazy {
        ImageVector.Builder(
            name = "Rounded.MoreHoriz",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.0f, 10.0f)
                curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
                reflectiveCurveToRelative(2.0f, -0.9f, 2.0f, -2.0f)
                reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
                close()
                moveTo(18.0f, 10.0f)
                curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
                reflectiveCurveToRelative(2.0f, -0.9f, 2.0f, -2.0f)
                reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
                close()
                moveTo(12.0f, 10.0f)
                curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
                reflectiveCurveToRelative(2.0f, -0.9f, 2.0f, -2.0f)
                reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
                close()
            }
        }.build()
    }

    val AutoAwesomeMosaic: ImageVector by lazy {
        ImageVector.Builder(
            name = "Rounded.AutoAwesomeMosaic",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3.0f, 5.0f)
                verticalLineToRelative(14.0f)
                curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
                horizontalLineToRelative(6.0f)
                verticalLineTo(3.0f)
                horizontalLineTo(5.0f)
                curveTo(3.89f, 3.0f, 3.0f, 3.9f, 3.0f, 5.0f)
                close()
                moveTo(19.0f, 3.0f)
                horizontalLineToRelative(-6.0f)
                verticalLineToRelative(8.0f)
                horizontalLineToRelative(8.0f)
                verticalLineTo(5.0f)
                curveTo(21.0f, 3.9f, 20.1f, 3.0f, 19.0f, 3.0f)
                close()
                moveTo(13.0f, 21.0f)
                horizontalLineToRelative(6.0f)
                curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                verticalLineToRelative(-6.0f)
                horizontalLineToRelative(-8.0f)
                verticalLineTo(21.0f)
                close()
            }
        }.build()
    }

    val Inventory2: ImageVector by lazy {
        ImageVector.Builder(
            name = "Rounded.Inventory2",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20.0f, 2.0f)
                horizontalLineTo(4.0f)
                curveTo(3.0f, 2.0f, 2.0f, 2.9f, 2.0f, 4.0f)
                verticalLineToRelative(3.01f)
                curveTo(2.0f, 7.73f, 2.43f, 8.35f, 3.0f, 8.7f)
                verticalLineTo(20.0f)
                curveToRelative(0.0f, 1.1f, 1.1f, 2.0f, 2.0f, 2.0f)
                horizontalLineToRelative(14.0f)
                curveToRelative(0.9f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                verticalLineTo(8.7f)
                curveToRelative(0.57f, -0.35f, 1.0f, -0.97f, 1.0f, -1.69f)
                verticalLineTo(4.0f)
                curveTo(22.0f, 2.9f, 21.0f, 2.0f, 20.0f, 2.0f)
                close()
                moveTo(14.0f, 14.0f)
                horizontalLineToRelative(-4.0f)
                curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
                verticalLineToRelative(0.0f)
                curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
                horizontalLineToRelative(4.0f)
                curveToRelative(0.55f, 0.0f, 1.0f, 0.45f, 1.0f, 1.0f)
                verticalLineToRelative(0.0f)
                curveTo(15.0f, 13.55f, 14.55f, 14.0f, 14.0f, 14.0f)
                close()
                moveTo(20.0f, 7.0f)
                horizontalLineTo(4.0f)
                verticalLineTo(4.0f)
                horizontalLineToRelative(16.0f)
                verticalLineTo(7.0f)
                close()
            }
        }.build()
    }

    val LocalShipping: ImageVector by lazy {
        ImageVector.Builder(
            name = "Rounded.LocalShipping",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19.5f, 8.0f)
                lineTo(17.0f, 8.0f)
                lineTo(17.0f, 6.0f)
                curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                lineTo(3.0f, 4.0f)
                curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                verticalLineToRelative(9.0f)
                curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
                reflectiveCurveToRelative(3.0f, -1.34f, 3.0f, -3.0f)
                horizontalLineToRelative(6.0f)
                curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
                reflectiveCurveToRelative(3.0f, -1.34f, 3.0f, -3.0f)
                horizontalLineToRelative(1.0f)
                curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
                verticalLineToRelative(-3.33f)
                curveToRelative(0.0f, -0.43f, -0.14f, -0.85f, -0.4f, -1.2f)
                lineTo(20.3f, 8.4f)
                curveToRelative(-0.19f, -0.25f, -0.49f, -0.4f, -0.8f, -0.4f)
                close()
                moveTo(6.0f, 18.0f)
                curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
                reflectiveCurveToRelative(0.45f, -1.0f, 1.0f, -1.0f)
                reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
                reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
                close()
                moveTo(19.5f, 9.5f)
                lineToRelative(1.96f, 2.5f)
                lineTo(17.0f, 12.0f)
                lineTo(17.0f, 9.5f)
                horizontalLineToRelative(2.5f)
                close()
                moveTo(18.0f, 18.0f)
                curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
                reflectiveCurveToRelative(0.45f, -1.0f, 1.0f, -1.0f)
                reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
                reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
                close()
            }
        }.build()
    }

    val Train: ImageVector by lazy {
        ImageVector.Builder(
            name = "Rounded.Train",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12.0f, 2.0f)
                curveToRelative(-4.0f, 0.0f, -8.0f, 0.5f, -8.0f, 4.0f)
                verticalLineToRelative(9.5f)
                curveTo(4.0f, 17.43f, 5.57f, 19.0f, 7.5f, 19.0f)
                lineToRelative(-1.15f, 1.15f)
                curveToRelative(-0.31f, 0.31f, -0.09f, 0.85f, 0.36f, 0.85f)
                lineTo(7.8f, 21.0f)
                curveToRelative(0.13f, 0.0f, 0.26f, -0.05f, 0.35f, -0.15f)
                lineTo(10.0f, 19.0f)
                horizontalLineToRelative(4.0f)
                lineToRelative(1.85f, 1.85f)
                curveToRelative(0.09f, 0.09f, 0.22f, 0.15f, 0.35f, 0.15f)
                horizontalLineToRelative(1.09f)
                curveToRelative(0.45f, 0.0f, 0.67f, -0.54f, 0.35f, -0.85f)
                lineTo(16.5f, 19.0f)
                curveToRelative(1.93f, 0.0f, 3.5f, -1.57f, 3.5f, -3.5f)
                lineTo(20.0f, 6.0f)
                curveToRelative(0.0f, -3.5f, -4.0f, -4.0f, -8.0f, -4.0f)
                close()
                moveTo(7.5f, 17.0f)
                curveToRelative(-0.83f, 0.0f, -1.5f, -0.67f, -1.5f, -1.5f)
                reflectiveCurveTo(6.67f, 14.0f, 7.5f, 14.0f)
                reflectiveCurveToRelative(1.5f, 0.67f, 1.5f, 1.5f)
                reflectiveCurveTo(8.33f, 17.0f, 7.5f, 17.0f)
                close()
                moveTo(11.0f, 10.0f)
                lineTo(6.0f, 10.0f)
                lineTo(6.0f, 6.0f)
                horizontalLineToRelative(5.0f)
                verticalLineToRelative(4.0f)
                close()
                moveTo(16.5f, 17.0f)
                curveToRelative(-0.83f, 0.0f, -1.5f, -0.67f, -1.5f, -1.5f)
                reflectiveCurveToRelative(0.67f, -1.5f, 1.5f, -1.5f)
                reflectiveCurveToRelative(1.5f, 0.67f, 1.5f, 1.5f)
                reflectiveCurveToRelative(-0.67f, 1.5f, -1.5f, 1.5f)
                close()
                moveTo(18.0f, 10.0f)
                horizontalLineToRelative(-5.0f)
                lineTo(13.0f, 6.0f)
                horizontalLineToRelative(5.0f)
                verticalLineToRelative(4.0f)
                close()
            }
        }.build()
    }

    /** 网页链接与实时网页卡：简约地球经纬线图标。 */
    val Globe: ImageVector by lazy {
        ImageVector.Builder("DockGlobe", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, true, 3f, 12f); arcTo(9f, 9f, 0f, true, true, 21f, 12f); close()
                moveTo(3.5f, 12f); lineTo(20.5f, 12f)
                moveTo(12f, 3f); quadTo(16f, 7.5f, 16f, 12f); quadTo(16f, 16.5f, 12f, 21f)
                moveTo(12f, 3f); quadTo(8f, 7.5f, 8f, 12f); quadTo(8f, 16.5f, 12f, 21f)
            }
        }.build()
    }

    /** 个人路线：起止节点与曲线路径。 */
    val Route: ImageVector by lazy {
        ImageVector.Builder("DockRoute", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(8f, 6f); arcTo(2.5f, 2.5f, 0f, true, true, 3f, 6f); arcTo(2.5f, 2.5f, 0f, true, true, 8f, 6f); close()
                moveTo(21f, 18f); arcTo(2.5f, 2.5f, 0f, true, true, 16f, 18f); arcTo(2.5f, 2.5f, 0f, true, true, 21f, 18f); close()
                moveTo(8f, 6f); lineTo(14f, 6f); quadTo(17f, 6f, 17f, 9f); quadTo(17f, 12f, 14f, 12f)
                lineTo(10f, 12f); quadTo(7f, 12f, 7f, 15f); quadTo(7f, 18f, 10f, 18f); lineTo(16f, 18f)
            }
        }.build()
    }

    /** 应用操作卡 / 分屏操作：左右分屏窗口。 */
    val SplitScreen: ImageVector by lazy {
        ImageVector.Builder("DockSplitScreen", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 4f); lineTo(19f, 4f); quadTo(21f, 4f, 21f, 6f); lineTo(21f, 18f)
                quadTo(21f, 20f, 19f, 20f); lineTo(5f, 20f); quadTo(3f, 20f, 3f, 18f)
                lineTo(3f, 6f); quadTo(3f, 4f, 5f, 4f); close()
                moveTo(12f, 4f); lineTo(12f, 20f)
            }
        }.build()
    }

    /** 原生应用窗口：带顶栏的应用窗口框。 */
    val AppWindow: ImageVector by lazy {
        ImageVector.Builder("DockAppWindow", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 4f); lineTo(19f, 4f); quadTo(21f, 4f, 21f, 6f); lineTo(21f, 18f)
                quadTo(21f, 20f, 19f, 20f); lineTo(5f, 20f); quadTo(3f, 20f, 3f, 18f)
                lineTo(3f, 6f); quadTo(3f, 4f, 5f, 4f); close()
                moveTo(3f, 9f); lineTo(21f, 9f)
            }
        }.build()
    }

    /** 应用组件 / 桌面微件：四宫格错位块。 */
    val Widgets: ImageVector by lazy {
        ImageVector.Builder("DockWidgets", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close()
                moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close()
                moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close()
                moveTo(17f, 14f); lineTo(17f, 20f); moveTo(14f, 17f); lineTo(20f, 17f)
            }
        }.build()
    }

    /** 应用页面读取（无障碍能力）：聚焦阅读之眼。 */
    val AccessibilityEye: ImageVector by lazy {
        ImageVector.Builder("DockAccessibilityEye", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2.5f, 12f); quadTo(12f, 4f, 21.5f, 12f); quadTo(12f, 20f, 2.5f, 12f); close()
                moveTo(15f, 12f); arcTo(3f, 3f, 0f, true, true, 9f, 12f); arcTo(3f, 3f, 0f, true, true, 15f, 12f); close()
            }
        }.build()
    }

    /** 手机助手（Mika）：智能手机轮廓。 */
    val Smartphone: ImageVector by lazy {
        ImageVector.Builder("DockSmartphone", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(8f, 2.5f); lineTo(16f, 2.5f); quadTo(18f, 2.5f, 18f, 4.5f); lineTo(18f, 19.5f)
                quadTo(18f, 21.5f, 16f, 21.5f); lineTo(8f, 21.5f); quadTo(6f, 21.5f, 6f, 19.5f)
                lineTo(6f, 4.5f); quadTo(6f, 2.5f, 8f, 2.5f); close()
                moveTo(10.5f, 18.5f); lineTo(13.5f, 18.5f)
            }
        }.build()
    }

    /** 云空间：简洁云朵轮廓。 */
    val CloudSync: ImageVector by lazy {
        ImageVector.Builder("DockCloudSync", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7f, 18f); lineTo(17.5f, 18f); quadTo(21f, 18f, 21f, 14.5f)
                quadTo(21f, 11.4f, 18f, 11f); quadTo(17.2f, 6.5f, 12.5f, 6.5f)
                quadTo(8.5f, 6.5f, 7.5f, 10f); quadTo(3.5f, 10.3f, 3.5f, 14f)
                quadTo(3.5f, 18f, 7f, 18f); close()
            }
        }.build()
    }

    /** 规则文件（JSON）：折角文档与代码符号。 */
    val FileCode: ImageVector by lazy {
        ImageVector.Builder("DockFileCode", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6f, 3f); lineTo(14f, 3f); lineTo(19f, 8f); lineTo(19f, 19f)
                quadTo(19f, 21f, 17f, 21f); lineTo(6f, 21f); quadTo(4f, 21f, 4f, 19f)
                lineTo(4f, 5f); quadTo(4f, 3f, 6f, 3f); close()
                moveTo(14f, 3f); lineTo(14f, 8f); lineTo(19f, 8f)
                moveTo(9.5f, 13f); lineTo(7.5f, 15f); lineTo(9.5f, 17f)
                moveTo(13.5f, 13f); lineTo(15.5f, 15f); lineTo(13.5f, 17f)
            }
        }.build()
    }

    /** 模板广场：简约橱窗/商店。 */
    val Storefront: ImageVector by lazy {
        ImageVector.Builder("DockStorefront", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 9f); lineTo(5.5f, 4f); lineTo(18.5f, 4f); lineTo(20f, 9f)
                moveTo(3.5f, 9f); lineTo(20.5f, 9f); lineTo(20.5f, 11.5f)
                quadTo(20.5f, 13f, 19f, 13f); lineTo(5f, 13f); quadTo(3.5f, 13f, 3.5f, 11.5f); close()
                moveTo(5.5f, 13f); lineTo(5.5f, 20f); lineTo(18.5f, 20f); lineTo(18.5f, 13f)
                moveTo(10f, 20f); lineTo(10f, 16f); lineTo(14f, 16f); lineTo(14f, 20f)
            }
        }.build()
    }

    /** 收藏书签。 */
    val Bookmark: ImageVector by lazy {
        ImageVector.Builder("DockBookmark", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6.5f, 4f); lineTo(17.5f, 4f); quadTo(19f, 4f, 19f, 5.5f); lineTo(19f, 20.5f)
                lineTo(12f, 16f); lineTo(5f, 20.5f); lineTo(5f, 5.5f); quadTo(5f, 4f, 6.5f, 4f); close()
            }
        }.build()
    }

    /** 已下载。 */
    val Download: ImageVector by lazy {
        ImageVector.Builder("DockDownload", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 4f); lineTo(12f, 15f)
                moveTo(7.5f, 11f); lineTo(12f, 15.5f); lineTo(16.5f, 11f)
                moveTo(5f, 19.5f); lineTo(19f, 19.5f)
            }
        }.build()
    }

    /** 双向对比 / 互换图标。 */
    val SwapVert: ImageVector by lazy {
        ImageVector.Builder("DockSwapVert", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(8f, 5f); lineTo(8f, 18f); moveTo(5f, 8f); lineTo(8f, 5f); lineTo(11f, 8f)
                moveTo(16f, 19f); lineTo(16f, 6f); moveTo(13f, 16f); lineTo(16f, 19f); lineTo(19f, 16f)
            }
        }.build()
    }

    /** 组合流程：顺序节点连接图标。 */
    val Workflow: ImageVector by lazy {
        ImageVector.Builder("DockWorkflow", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 4f); lineTo(11f, 4f); lineTo(11f, 9f); lineTo(4f, 9f); close()
                moveTo(13f, 15f); lineTo(20f, 15f); lineTo(20f, 20f); lineTo(13f, 20f); close()
                moveTo(7.5f, 9f); lineTo(7.5f, 17.5f); lineTo(13f, 17.5f)
            }
        }.build()
    }

}
