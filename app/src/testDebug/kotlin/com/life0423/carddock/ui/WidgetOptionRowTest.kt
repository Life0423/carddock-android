package com.life0423.carddock.ui

import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.life0423.carddock.R
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetOptionRowTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    // 只补齐系统通常写入的提供方元数据，用测试 APK 的现有资源走真实 loadPreviewImage。
    private fun provider(image: Int = 0): AppWidgetProviderInfo {
        val app = ui.activity.applicationInfo
        return AppWidgetProviderInfo().apply {
            provider = ComponentName(app.packageName, "${app.packageName}.ClockWidget")
            icon = R.drawable.ic_carddock_mark
            previewImage = image
            ReflectionHelpers.setField(this, "providerInfo", ActivityInfo().apply {
                applicationInfo = app
                packageName = app.packageName
                name = provider.className
            })
        }
    }

    @Test fun noPreviewKeepsCompactRadioRowAndTappingTheFarEdgeSelectsOnce() {
        val info = provider()
        val clicks = mutableStateOf(0)
        ui.setContent {
            CardDockTheme(darkTheme = false) {
                Column(Modifier.requiredWidth(240.dp)) {
                    WidgetOptionRow(info, "World Clock", selected = clicks.value > 0, current = false) { clicks.value++ }
                }
            }
        }
        ui.onNodeWithTag("widget_option_preview", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("当前").assertDoesNotExist()
        ui.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        val row = ui.onNodeWithText("World Clock")
        row.assertIsDisplayed().assertIsNotSelected().assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertWidthIsEqualTo(240.dp).assertHeightIsEqualTo(52.dp)
        row.performTouchInput { click(percentOffset(0.98f, 0.5f)) }
        row.assertIsSelected()
        ui.runOnIdle { assertEquals(1, clicks.value) }
    }

    @Test fun currentMarkerIsIndependentOfSelectionAndTheProviderIconIsNotAPreview() {
        val info = provider(R.drawable.ic_carddock_mark)
        ui.setContent {
            CardDockTheme {
                WidgetOptionRow(info, "Timer · 2 × 1 格", selected = false, current = true) {}
            }
        }
        ui.onNodeWithText("Timer · 2 × 1 格").assertIsNotSelected().assertTextEquals("Timer · 2 × 1 格", "当前")
        ui.onNodeWithText("当前", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithTag("widget_option_preview", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun declaredPreviewFitsBelowFullTitleAndSharesTheRowActionAtLargeFontScale() {
        val info = mutableStateOf(provider(R.drawable.demo_parcels))
        val title = "World Clock · 多地时间 · 2 × 1 格 · 样式 2"
        val selected = mutableStateOf(false)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.5f)) {
                CardDockTheme(darkTheme = true) {
                    Column(Modifier.requiredWidth(208.dp)) {
                        WidgetOptionRow(info.value, title, selected.value, current = true) { selected.value = true }
                    }
                }
            }
        }
        ui.waitUntil(5_000) {
            ui.onAllNodesWithTag("widget_option_preview", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val preview = ui.onNodeWithTag("widget_option_preview", useUnmergedTree = true)
        val label = ui.onNodeWithText(title, useUnmergedTree = true)
        label.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
            val results = mutableListOf<TextLayoutResult>()
            assertTrue(getLayout(results))
            val layout = results.single()
            assertTrue(layout.lineCount > 1)
            assertFalse(layout.hasVisualOverflow)
            assertFalse((0 until layout.lineCount).any { layout.isLineEllipsized(it) })
        }
        val size = preview.assertIsDisplayed().assertHasNoClickAction().fetchSemanticsNode().size
        val source = requireNotNull(info.value.loadPreviewImage(ui.activity, ui.activity.resources.displayMetrics.densityDpi))
        assertEquals(source.intrinsicWidth.toFloat() / source.intrinsicHeight, size.width.toFloat() / size.height, 0.01f)
        assertTrue(size.width <= with(ui.density) { 112.dp.roundToPx() })
        assertTrue(size.height <= with(ui.density) { 56.dp.roundToPx() })
        assertTrue(preview.getUnclippedBoundsInRoot().top >= label.getUnclippedBoundsInRoot().bottom)
        preview.performTouchInput { click(center) }
        ui.onNodeWithText(title).assertIsSelected().assertTextEquals(title, "当前")

        // 同一行换成没有预览的提供方时，不能留下前一张图。
        val withoutImage = provider()
        ui.runOnIdle { info.value = withoutImage }
        preview.assertDoesNotExist()
        label.assertIsDisplayed()
    }
}
