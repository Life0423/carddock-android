package com.life0423.carddock.ui

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.life0423.carddock.MainActivity
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.phone.PhoneSettingsActivity
import com.life0423.carddock.platform.mika.previewGestures
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 在真实日常构建的详情和对照入口核验未配对手机的显示、设置跳转和退出。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyPagePreviewTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val first = CardRecord("a", "网络设置",
        page = PageTarget(null, 100L, PageRoute("com.android.settings", "设置", emptyList(), "网络")))
    private val second = CardRecord("b", "快递列表",
        page = PageTarget(null, 100L, PageRoute("com.cainiao.wireless", "菜鸟", emptyList(), "快递")))

    @Test fun singlePageOffersDevicePairingAndOriginalApp() {
        compose.runOnUiThread {
            compose.activity.setContent { Column { PageCardContent(first.id, requireNotNull(first.page)) {} } }
        }
        compose.onNodeWithTag("open_live_page").performClick()
        compose.onNodeWithText("打开原应用").assertExists()
        compose.onNodeWithText("连接手机助手").performClick()
        assertEquals(PhoneSettingsActivity::class.java.name, shadowOf(compose.activity).nextStartedActivity.component?.className)
    }

    @Test fun bothPageCardsKeepTheirOwnUnpairedFallbackAndCloseTogether() {
        compose.runOnUiThread {
            compose.activity.setContent { ComparePagePreviews(listOf(first, second)) }
        }
        compose.onNodeWithTag("compare_live_pages").performClick()
        compose.onNodeWithText(first.title).assertExists()
        compose.onNodeWithText(second.title).assertExists()
        compose.onAllNodesWithText("打开原应用").assertCountEquals(2)
        compose.onAllNodesWithText("连接手机助手").assertCountEquals(2)
        compose.onNodeWithText("关闭").performClick()
        compose.onAllNodesWithText("打开原应用").assertCountEquals(0)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Test fun touchOnFrameUsesItsOwnDisplayCoordinatesAndOriginalGestureTiming() {
        val strokes = mutableListOf<Triple<IntArray, IntArray, LongArray>>()
        compose.runOnUiThread {
            compose.activity.setContent {
                Box(Modifier.size(100.dp, 200.dp).testTag("frame")
                    .previewGestures(540, 960) { xs, ys, times -> strokes += Triple(xs, ys, times) })
            }
        }
        compose.onNodeWithTag("frame").performTouchInput {
            click(Offset(width / 2f, height / 2f))
            swipe(Offset(width / 4f, height * .75f), Offset(width * .75f, height / 4f), 320)
        }
        compose.runOnIdle {
            assertEquals(2, strokes.size)
            assertArrayEquals(intArrayOf(270, 270), strokes.first().first)
            assertArrayEquals(intArrayOf(480, 480), strokes.first().second)
            val (xs, ys, times) = strokes.last()
            assertEquals(135, xs.first())
            assertEquals(405, xs.last())
            assertEquals(720, ys.first())
            assertEquals(240, ys.last())
            assertTrue(times.toList().zipWithNext().all { (a, b) -> a <= b })
            assertEquals(320L, times.last())
        }
    }
}
