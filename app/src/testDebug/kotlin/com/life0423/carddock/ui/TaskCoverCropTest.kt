package com.life0423.carddock.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.life0423.carddock.ui.theme.CardDockTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h640dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TaskCoverCropTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun screenshot(w: Int, h: Int): Uri {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
            android.graphics.Canvas(this).drawRect(0f, h / 2f, w.toFloat(), h.toFloat(),
                android.graphics.Paint().apply { color = Color.RED })
        }
        val file = File(compose.activity.cacheDir, "test-source.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    @Test fun longScreenshotUsesFullResolutionForSmallDetailAndWritesOnlyThatRegion() {
        val context = compose.activity
        val original = screenshot(80, 4096)
        val region = Rect(.25f, .5f, .75f, .625f)
        assertEquals(2, taskCoverBounds(80, 4096, null).second)
        val (bounds, sample) = taskCoverBounds(80, 4096, region)
        assertEquals(android.graphics.Rect(20, 2048, 60, 2560), bounds)
        assertEquals(1, sample)
        val detail = readTaskCover(context, original, region)
        assertEquals(40, detail.width)
        assertEquals(512, detail.height)
        // Robolectric 4.14.1 的 RegionDecoder 返回空白位图，只模拟区域尺寸。
        // 用真实源像素单独验证 PNG 持久化，设备端验证 RegionDecoder 的实际像素。
        val pixels = Bitmap.createBitmap(BitmapFactory.decodeFile(original.path), bounds.left, bounds.top, bounds.width(), bounds.height())
        val saved = Uri.parse(writeTaskCover(context, pixels))
        assertEquals("file", saved.scheme)
        val file = File(requireNotNull(saved.path))
        assertEquals(File(context.filesDir, "mika-covers"), file.parentFile)
        val read = BitmapFactory.decodeFile(file.path)
        assertEquals(40, read.width)
        assertEquals(512, read.height)
        assertEquals(Color.RED, read.getPixel(0, 0))
        assertEquals(Color.RED, read.getPixel(39, 511))
    }

    @Test fun draggingTheSelectionAndPreviewingDoesNotWriteUntilConfirmed() {
        val context = compose.activity
        val source = screenshot(160, 80)
        val covers = File(context.filesDir, "mika-covers")
        val before = covers.list().orEmpty().toSet()
        var path: String? = null
        compose.setContent { CardDockTheme { TaskCoverCrop(source, {}, { path = it }) } }
        compose.waitUntil(10_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("task_cover_selection"))
            .fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("task_cover_selection").performTouchInput {
            swipe(center, Offset(center.x, center.y * 1.8f))
        }
        compose.onNodeWithText("预览").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("裁剪后的封面"))
            .fetchSemanticsNodes().isNotEmpty() }
        assertEquals(before, covers.list().orEmpty().toSet())
        assertNull(path)
        compose.onNodeWithText("使用封面").performClick()
        compose.waitUntil(10_000) { path != null }
        val result = BitmapFactory.decodeFile(Uri.parse(path).path)
        assertTrue(result.width in 133..135 && result.height in 28..30)
        assertEquals(before.size + 1, covers.list().orEmpty().size)
    }

    @Test fun cancellingTheCropLeavesNoFile() {
        val source = screenshot(160, 80)
        val covers = File(compose.activity.filesDir, "mika-covers")
        val before = covers.list().orEmpty().toSet()
        val visible = mutableStateOf(true)
        compose.setContent { CardDockTheme {
            if (visible.value) TaskCoverCrop(source, { visible.value = false }, { fail("cancelled crop was saved") })
        } }
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle {
            assertFalse(visible.value)
            assertEquals(before, covers.list().orEmpty().toSet())
        }
    }
}
