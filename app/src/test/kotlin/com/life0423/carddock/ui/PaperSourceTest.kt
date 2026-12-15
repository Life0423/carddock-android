package com.life0423.carddock.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 用真实 Bitmap 与 Palette 取色，覆盖大块留白、透明边和缺少品牌色的图标。 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperSourceTest {
    @Test fun brightBrandInsideTransparentAndWhiteBordersIsRetained() {
        val icon = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        for (x in 10 until 70) for (y in 10 until 70) {
            icon.setPixel(x, y, if (x in 28..50 && y in 28..50) Color.rgb(5, 164, 134) else Color.WHITE)
        }
        val ink = requireNotNull(iconPigment(icon))
        assertTrue(ink.green > ink.blue && ink.blue > ink.red)
        assertEquals(ink.toArgb(), iconPigment(icon)?.toArgb())
    }

    @Test fun uncoloredIconsUseThePaperPalette() {
        val icon = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        for (color in listOf(Color.BLACK, Color.WHITE, Color.GRAY, Color.TRANSPARENT)) {
            icon.eraseColor(color)
            assertNull(iconPigment(icon))
        }
    }

    @Test fun translucentColorAroundAnIconCannotDrownOutTheVisibleBrand() {
        val icon = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        icon.eraseColor(Color.argb(12, 249, 4, 8))
        for (x in 21..56) for (y in 22..54) icon.setPixel(x, y, Color.rgb(12, 75, 221))
        val ink = requireNotNull(iconPigment(icon))
        assertTrue(ink.blue > ink.red)
    }

    @Test fun colorsAreDerivedIndependentlyForEachApp() {
        val icon = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
        for (color in listOf(Color.rgb(245, 106, 18), Color.rgb(86, 45, 208))) {
            icon.eraseColor(color)
            val ink = requireNotNull(iconPigment(icon)).toArgb()
            assertEquals(Color.red(color).toFloat(), Color.red(ink).toFloat(), 9f)
            assertEquals(Color.blue(color).toFloat(), Color.blue(ink).toFloat(), 9f)
        }
    }
}
