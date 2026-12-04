package com.life0423.carddock.ui

import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** 验证未完成加载的采集视图随卡片停用而销毁，且封面点击能交给父级。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class WebHomeThumbnailTest {
    @get:Rule val compose = dockComposeRule()

    @Test
    fun onlyLoadsWhileActiveAndLeavesTapToParent() {
        val url = "https://example.org/thumbnail-visibility"
        val active = mutableStateOf(false)
        val times = mutableListOf<Long?>()
        var taps = 0
        compose.setContent {
            Box(Modifier.size(160.dp, 120.dp).testTag("cover").clickable { taps++ }) {
                WebHomeThumbnail(url, active.value, onFrameTime = { times.add(it) }) { Text("网页封面") }
            }
        }
        val views = (compose.activity.window.decorView as ViewGroup).descendants.filterIsInstance<WebView>()
        compose.runOnIdle {
            assertNull(views.firstOrNull())
            assertEquals(listOf<Long?>(null), times)
            active.value = true
        }
        val browser = compose.runOnIdle { views.single() }
        assertEquals(url, shadowOf(browser).lastLoadedUrl)
        compose.onNodeWithTag("cover").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, taps)
            active.value = false
        }
        compose.mainClock.advanceTimeBy(HOME_FRAME_INTERVAL_MS + 1)
        compose.runOnIdle {
            assertTrue(shadowOf(browser).wasDestroyCalled())
            assertNull(views.firstOrNull())
            assertEquals(listOf<Long?>(null), times)
        }
    }
}
