package com.life0423.carddock.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithText
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.mika.NativeFrame
import com.life0423.carddock.platform.mika.NativeFrameKey
import com.life0423.carddock.platform.mika.NativeHomeThumbnail
import com.life0423.carddock.platform.mika.saveFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 用真实位图和卡片组合验证可见时的采样间隔、空帧处理及不同路线的缓存隔离。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class NativeHomeThumbnailTest {
    @get:Rule val compose = dockComposeRule()

    @Test fun samplesAgainOnlyWhileVisibleAndKeepsOriginalTimeForBlankOrOtherRoute() {
        val route = PageRoute("clock.test", "时钟", emptyList(), "秒表")
        val key = NativeFrameKey("clock-card", route, route.packageName)
        val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            setPixel(32, 32, Color.BLUE)
        }
        assertTrue(key.saveFrame(NativeFrame(image, 101L)))
        val active = mutableStateOf(true)
        val target = mutableStateOf(route)
        val times = mutableListOf<Long?>()
        compose.setContent {
            NativeHomeThumbnail(key.cardId, target.value, route.packageName, active.value,
                onFrameTime = { times.add(it) }) { Text("来源封面") }
        }
        compose.runOnIdle {
            assertEquals(listOf(101L), times)
            assertTrue(key.saveFrame(NativeFrame(image, 202L)))
        }
        compose.mainClock.advanceTimeBy(HOME_FRAME_INTERVAL_MS / 2)
        compose.runOnIdle { assertEquals(listOf(101L), times) }
        compose.mainClock.advanceTimeBy(HOME_FRAME_INTERVAL_MS / 2 + 64)
        compose.runOnIdle {
            assertEquals(listOf(101L, 202L), times)
            active.value = false
        }
        compose.runOnIdle {
            assertTrue(key.saveFrame(NativeFrame(image, 303L)))
            val black = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
            assertFalse(key.saveFrame(NativeFrame(black, 404L)))
        }
        compose.mainClock.advanceTimeBy(HOME_FRAME_INTERVAL_MS + 64)
        compose.runOnIdle {
            assertEquals(202L, times.last())
            active.value = true
        }
        compose.runOnIdle {
            assertEquals(303L, times.last())
            target.value = route.copy(targetLabel = "世界时钟")
        }
        compose.onNodeWithText("来源封面").assertExists()
        compose.runOnIdle { assertEquals(null, times.last()) }
    }
}
