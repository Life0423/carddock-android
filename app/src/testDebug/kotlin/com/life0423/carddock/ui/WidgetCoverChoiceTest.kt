package com.life0423.carddock.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.view.allViews
import androidx.window.WindowSdkExtensions
import androidx.window.WindowSdkExtensionsDecorator
import androidx.window.embedding.EmbeddingBackend
import androidx.window.embedding.EmbeddingBackendDecorator
import androidx.window.embedding.SplitController
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.WidgetPage
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.platform.embedding.CardActivityHost
import com.life0423.carddock.platform.embedding.WidgetEditorHostShadow
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetHost
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetCoverChoiceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val clock = CardRecord("clock", "计时", page = PageTarget(null, 1, controlActivity = "sample.clock/.Main"))
    private val widgets by lazy { CoverWidgets(ui.activity) }
    private val updates = mutableListOf<String?>()

    private fun provider(name: String, label: String, pkg: String = "sample.clock",
                         category: Int = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, hidden: Boolean = false) =
        AppWidgetProviderInfo().apply {
            provider = ComponentName(pkg, "$pkg.$name")
            widgetCategory = category
            if (hidden) widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER
            ReflectionHelpers.setField(this, "providerInfo", ActivityInfo().apply {
                packageName = pkg
                nonLocalizedLabel = label
                this.name = provider.className
            })
            shadowOf(widgets.manager).addInstalledProvidersForProfile(android.os.Process.myUserHandle(), this)
        }

    private fun show(card: CardRecord = clock, inWindow: Boolean = false, saved: Boolean = true) {
        ui.setContent {
            CardDockTheme {
                CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                    if (inWindow) {
                        WidgetCoverChoice(card, widgets, actionLabel = "把应用组件放到卡面") { error("重新配置不应关闭应用窗口") }
                    } else Column { CardCoverSettings(card) { updates += it; saved } }
                }
            }
        }
    }

    /** 从真实的选择图片回调走到解码、授权与持久化；任一步失败都保留用户配好的组件。 */
    private fun choosePhoto(bytes: ByteArray): Uri {
        val info = provider("Timer", "秒表")
        shadowOf(widgets.manager).addBoundWidget(71, info)
        ui.runOnIdle { widgets.bind(clock.id, 71) }
        val image = Uri.parse("content://sample.provider/clock.jpg")
        shadowOf(ui.activity.contentResolver).registerInputStreamSupplier(image) { bytes.inputStream() }
        ui.onNodeWithTag("choose_cover").performClick()
        val pick = shadowOf(ui.activity).nextStartedActivityForResult
        ui.runOnIdle {
            ui.activity.activityResultRegistry.dispatchResult(pick.requestCode, Activity.RESULT_OK, Intent().setData(image))
        }
        return image
    }

    private fun picture(): ByteArray = java.io.ByteArrayOutputStream().also {
        Bitmap.createBitmap(50, 80, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    @Test fun brokenPhotoKeepsBoundWidgetWithoutPersistingReadAccess() {
        show()
        val image = choosePhoto(byteArrayOf(1, 2, 3))
        ui.waitUntil(5000) { ui.onAllNodesWithText("图片无法读取，请换一张。").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(updates.isEmpty())
        assertEquals(71, widgets.ids[clock.id])
        assertFalse(ui.activity.contentResolver.persistedUriPermissions.any { it.uri == image })
    }

    @Test fun savingPhotoMustSucceedBeforeUnbindingWidget() {
        show(saved = false)
        val image = choosePhoto(picture())
        ui.waitUntil(5000) { updates.isNotEmpty() }
        assertEquals(listOf(image.toString()), updates)
        assertEquals(71, widgets.ids[clock.id])
        ui.onNodeWithText("封面未保存，请重试。").assertIsDisplayed()
    }

    @Test fun validPhotoReplacesOrdinaryWidgetAfterSaving() {
        show()
        val image = choosePhoto(picture())
        ui.waitUntil(5000) { updates.isNotEmpty() }
        // 回调先写入记录，返回成功后才解绑。等主线程完成同一次选择再检查两者。
        ui.runOnIdle {
            assertEquals(listOf(image.toString()), updates)
            assertNull(widgets.ids[clock.id])
        }
    }

    @Test fun firstAppCanAddItsWidgetFromHomeAndCancelWithoutLosingTheCard() {
        val timer = provider("Timer", "秒表")
        val events = mutableListOf<String>()
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockApp(UiFixture.state(emptyList()).copy(cards = listOf(clock)), UiFixture.actions(events))
            }
        }
        fun request(): Int {
            ui.onNodeWithTag("source_widget_picker").assertTextContains("添加「计时」组件").performClick()
            ui.onNodeWithText("秒表").assertIsDisplayed()
            ui.onNodeWithTag("use_widget").performClick()
            return shadowOf(ui.activity).nextStartedActivityForResult.requestCode
        }
        val cancel = request()
        ui.runOnIdle { ui.activity.activityResultRegistry.dispatchResult(cancel, Activity.RESULT_CANCELED, null) }
        assertTrue(widgets.ids.isEmpty())
        val accept = request()
        shadowOf(widgets.manager).addBoundWidget(17, timer)
        ui.runOnIdle {
            ui.activity.activityResultRegistry.dispatchResult(accept, Activity.RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 17))
        }
        ui.onNodeWithTag("widget_zoom_clock").assertIsDisplayed()
        ui.onNodeWithTag("source_widget_picker").assertDoesNotExist()
        assertEquals(17, widgets.ids[clock.id])
        assertTrue(events.isEmpty())
    }

    @Test fun aBoundWidgetWithNoAlternativesOrConfigurationHasNoChangeAction() {
        val timer = provider("Timer", "秒表")
        shadowOf(widgets.manager).addBoundWidget(22, timer)
        widgets.bind(clock.id, 22)
        show(inWindow = true)
        ui.onNodeWithTag("source_widget_picker").assertDoesNotExist()
        assertEquals(22, widgets.ids[clock.id])
    }

    @Test fun groupOffersOnlyTheFocusedAppsWidgetsAndKeepsTheBindingAfterSwitching() {
        val timer = provider("Timer", "秒表")
        val other = CardRecord("other", "阅读", page = PageTarget(null, 1, controlActivity = "sample.reader/.Main"))
        val focused = mutableStateOf(clock)
        ui.setContent {
            CardDockTheme {
                CompositionLocalProvider(LocalCoverWidgets provides widgets) { FocusedWidget(focused.value, 600.dp) }
            }
        }
        ui.onNodeWithTag("source_widget_picker").assertTextContains("添加「计时」组件").performClick()
        ui.onNodeWithText("秒表").performClick()
        ui.onNodeWithTag("use_widget").performClick()
        val launch = shadowOf(ui.activity).nextStartedActivityForResult
        assertEquals(timer.provider.flattenToString(), launch.intent.getStringExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER))
        shadowOf(widgets.manager).addBoundWidget(70, timer)
        ui.runOnIdle {
            ui.activity.activityResultRegistry.dispatchResult(launch.requestCode, Activity.RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 70))
        }
        ui.onNodeWithTag("member_widget_clock").assertIsDisplayed()
        ui.runOnIdle { focused.value = other }
        ui.onNodeWithTag("member_widget_clock").assertDoesNotExist()
        ui.onNodeWithTag("source_widget_picker").assertDoesNotExist()
        ui.runOnIdle { focused.value = clock.copy(coverUri = "content://covers/clock") }
        ui.onNodeWithTag("member_widget_clock").assertDoesNotExist()
        ui.onNodeWithTag("source_widget_picker").assertDoesNotExist()
        ui.runOnIdle { focused.value = clock }
        ui.onNodeWithTag("member_widget_clock").assertIsDisplayed()
        assertEquals(70, widgets.ids[clock.id])
    }

    @Test fun appWidgetExpandsInPlaceAndBackReturnsToTheSameBinding() {
        val source = provider("Timer", "秒表").apply {
            targetCellWidth = 3
            targetCellHeight = 2
            minWidth = 500
            minHeight = 480
        }
        shadowOf(widgets.manager).addBoundWidget(19, source)
        widgets.bind(clock.id, 19)
        val state = mutableStateOf(UiFixture.state(emptyList()).copy(cards = listOf(clock)))
        val events = mutableListOf<String>()
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockApp(state.value, UiFixture.actions(events))
            }
        }
        val decor = ui.activity.window.decorView
        val action = ui.onNodeWithTag("widget_zoom_clock")
        for (card in listOf(clock, clock.copy(pinOrder = 0))) {
            ui.runOnIdle { state.value = state.value.copy(cards = listOf(card)) }
            action.assertContentDescriptionEquals("放大计时组件")
            val compact = ui.onNodeWithTag("widget_content_19").getUnclippedBoundsInRoot()
            val label = ui.onNodeWithTag("preview_clock").getUnclippedBoundsInRoot()
            assertTrue("方形组件应在标题右侧", compact.left >= label.right)
            assertEquals(compact.width.value, compact.height.value, 1f)
            val original = ui.runOnIdle { decor.allViews.filterIsInstance<AppWidgetHostView>().single() }
            val short = original.height
            action.performClick().assertContentDescriptionEquals("收起计时组件")
            val large = ui.onNodeWithTag("widget_content_19").getUnclippedBoundsInRoot()
            assertTrue(large.width > compact.width)
            assertTrue(large.bottom <= ui.onNodeWithTag("preview_clock").getUnclippedBoundsInRoot().top)
            ui.runOnIdle {
                assertSame(original, decor.allViews.filterIsInstance<AppWidgetHostView>().single())
                assertTrue(original.height > short)
                ui.activity.onBackPressedDispatcher.onBackPressed()
            }
            action.assertContentDescriptionEquals("放大计时组件")
            ui.runOnIdle {
                assertEquals(short, original.height)
                assertEquals(19, widgets.ids[clock.id])
                assertTrue(events.isEmpty())
                assertNull(shadowOf(ui.activity).nextStartedActivity)
            }
        }
    }

    /** 下一张卡应随组件一起移动。独立的网格位移动画会在放大时遮住表盘下缘。 */
    @Test fun adjacentWidgetNeverCoversGrowingDial() {
        val source = provider("Pair", "表盘").apply {
            targetCellWidth = 2
            targetCellHeight = 2
            minWidth = 420
            minHeight = 420
        }
        val cards = listOf(clock.copy(pinOrder = 0), clock.copy(id = "other", pinOrder = 1))
        cards.forEachIndexed { index, card ->
            shadowOf(widgets.manager).addBoundWidget(38 + index, source)
            widgets.bind(card.id, 38 + index)
        }
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockApp(UiFixture.state(emptyList()).copy(cards = cards), UiFixture.actions(mutableListOf()))
            }
        }
        fun gap(): Float = ui.onNodeWithTag("widget_content_39").fetchSemanticsNode().boundsInRoot.top -
            ui.onNodeWithTag("widget_content_38").fetchSemanticsNode().boundsInRoot.bottom
        val initial = gap()
        ui.mainClock.autoAdvance = false
        try {
            ui.onNodeWithTag("widget_zoom_clock").performClick()
            ui.mainClock.advanceTimeBy(128)
            val middle = gap()
            assertTrue("相邻组件的间隔不应缩小，实际 $initial → $middle", middle >= initial - 2f)
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    /** 只检查首尾会漏掉外框先裁切、表盘却已放到最大的中间帧。 */
    @Test fun squareWidgetStaysWholeDuringZoomAndCollapse() {
        val source = provider("Dial", "表盘").apply {
            targetCellWidth = 2
            targetCellHeight = 2
            minWidth = 420
            minHeight = 420
        }
        shadowOf(widgets.manager).addBoundWidget(37, source)
        val expanded = mutableStateOf(false)
        ui.setContent {
            CardDockTheme {
                BoundWidget(widgets, 37, source).ResizableCover(clock, 650.dp, expanded.value, titleAbove = true) {
                    WidgetZoomButton(clock, expanded.value) { expanded.value = !expanded.value }
                }
            }
        }
        val dial = ui.onNodeWithTag("widget_content_37")
        fun bounds() = dial.fetchSemanticsNode().boundsInRoot
        val small = bounds()
        val host = ui.activity.window.decorView.allViews.filterIsInstance<AppWidgetHostView>().single()
        var touches = 0
        host.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) touches++
            true
        }
        fun tapDial() {
            val rect = bounds()
            ui.onRoot().performTouchInput { click(Offset(rect.right - rect.width * .1f, rect.center.y)) }
        }
        tapDial()
        assertEquals(1, touches)
        ui.mainClock.autoAdvance = false
        try {
            for (zoom in listOf(true, false)) {
                ui.onNodeWithTag("widget_zoom_clock").performClick()
                ui.mainClock.advanceTimeBy(112)
                val middle = bounds()
                assertEquals("表盘在转场中应完整可见 $middle", middle.width, middle.height, 2f)
                tapDial()
                assertEquals("转场中的点击不应传入缩放前的坐标", if (zoom) 1 else 2, touches)
                ui.mainClock.advanceTimeBy(300)
                val end = bounds()
                if (zoom) {
                    assertTrue(middle.width > small.width && middle.width < end.width)
                    assertTrue(middle.top > small.top && middle.top < end.top)
                } else {
                    assertTrue(middle.width > end.width && end.width == small.width)
                    assertTrue(middle.top > end.top)
                }
                tapDial()
                assertEquals(if (zoom) 2 else 3, touches)
                assertSame(host, ui.activity.window.decorView.allViews.filterIsInstance<AppWidgetHostView>().single())
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun shortSquareWidgetGrowsWithoutLosingItsNativeView() {
        val source = provider("Square", "时钟").apply {
            targetCellWidth = 2
            targetCellHeight = 2
            minWidth = 600
            minHeight = 600
        }
        shadowOf(widgets.manager).addBoundWidget(34, source)
        widgets.bind(clock.id, 34)
        val expanded = mutableStateOf(false)
        ui.setContent {
            CardDockTheme {
                Box(Modifier.requiredWidth(388.dp)) {
                    BoundWidget(widgets, 34, source).ResizableCover(clock, 240.dp, expanded.value) {
                        WidgetZoomButton(clock, expanded.value) { expanded.value = !expanded.value }
                    }
                }
            }
        }
        fun native() = ui.activity.window.decorView.allViews.filterIsInstance<AppWidgetHostView>().single()
        fun visibleSide() = ui.runOnIdle {
            val view = native()
            minOf(view.width * view.scaleX, view.height * view.scaleY)
        }
        val host = ui.runOnIdle { native() }
        val before = visibleSide()
        val zoom = ui.onNodeWithTag("widget_zoom_clock")
        zoom.performClick()
        val after = visibleSide()
        assertTrue("方形组件的可见短边应增大，实际 $before → $after", after > before)
        ui.runOnIdle { assertSame(host, native()) }
        zoom.performClick()
        assertEquals(before, visibleSide(), 1f)
        assertEquals(34, widgets.ids[clock.id])
    }

    @Test fun wideWidgetsKeepThePaperMarginAndTheFullNativeTouchArea() {
        val source = provider("Search", "搜索").apply {
            targetCellWidth = 4
            targetCellHeight = 2
            // 宽于测试屏幕，迫使宿主缩放并转换触摸坐标。
            minWidth = 1200
            minHeight = 600
        }
        shadowOf(widgets.manager).addBoundWidget(32, source)
        widgets.bind(clock.id, 32)
        val standalone = clock.copy(page = PageTarget(null, 1, widget = WidgetPage("sample.clock", source.provider.className, "时钟")))
        val state = mutableStateOf(UiFixture.state(emptyList()).copy(cards = listOf(clock)))
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockApp(state.value, UiFixture.actions(mutableListOf()))
            }
        }
        for (card in listOf(clock, standalone)) {
            ui.runOnIdle { state.value = state.value.copy(cards = listOf(card)) }
            val area = ui.onNodeWithTag("widget_content_32").assertIsDisplayed()
            val content = area.getUnclippedBoundsInRoot()
            val label = ui.onNodeWithTag(if (card === clock) "preview_clock" else "details_clock").getUnclippedBoundsInRoot()
            assertTrue(content.bottom <= label.top)
            assertTrue(content.width > content.height * 1.8f)
            assertTrue("组件两侧要同时保留卡片外边距和纸面内边距", content.left >= 20.dp && content.right <= 340.dp)
            val touches = mutableListOf<Offset>()
            ui.runOnIdle {
                val view = ui.activity.window.decorView.allViews.filterIsInstance<AppWidgetHostView>().single()
                assertEquals(32, view.appWidgetId)
                assertTrue(view.scaleX < 1f)
                val density = ui.activity.resources.displayMetrics.density
                assertEquals(content.width.value * density, view.width * view.scaleX, 1f)
                assertEquals(content.height.value * density, view.height * view.scaleY, 1f)
                view.setOnTouchListener { v, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        touches += Offset(event.x / v.width, event.y / v.height)
                    }
                    true
                }
            }
            val corners = listOf(Offset(.02f, .02f), Offset(.98f, .02f), Offset(.02f, .98f), Offset(.98f, .98f))
            area.performTouchInput {
                corners.forEach { click(Offset(width * it.x, height * it.y)) }
            }
            val zoom = ui.onNodeWithTag("widget_zoom_clock")
            zoom.performTouchInput { click() }
            zoom.assertContentDescriptionEquals("收起计时组件").performClick()
            ui.runOnIdle {
                assertEquals(corners.size, touches.size)
                corners.zip(touches).forEach { (expected, actual) ->
                    assertEquals(expected.x, actual.x, .01f)
                    assertEquals(expected.y, actual.y, .01f)
                }
            }
        }
    }

    /** 搜索栏收起时保留一行高度，放大后仍是横向布局，不留大块正方形空白。 */
    @Test fun narrowToolbarGainsRoomForASecondRowWithoutReplacingItsNativeView() {
        val source = provider("Quick", "快捷搜索").apply {
            targetCellWidth = 4
            targetCellHeight = 1
            minWidth = 792
            minHeight = 144
        }
        shadowOf(widgets.manager).addBoundWidget(33, source)
        widgets.bind(clock.id, 33)
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockApp(UiFixture.state(emptyList()).copy(cards = listOf(clock)), UiFixture.actions(mutableListOf()))
            }
        }
        fun native() = ui.activity.window.decorView.allViews.filterIsInstance<AppWidgetHostView>().single()
        val original = ui.runOnIdle { native() }
        val area = ui.onNodeWithTag("widget_content_33")
        val compact = area.getUnclippedBoundsInRoot()
        assertTrue(compact.width >= compact.height * 3f)
        val zoom = ui.onNodeWithTag("widget_zoom_clock")
        zoom.performClick().assertContentDescriptionEquals("收起计时组件")
        val large = area.getUnclippedBoundsInRoot()
        assertTrue(large.width >= large.height * 1.8f)
        assertTrue(large.height >= compact.height * 1.5f)
        ui.runOnIdle { assertSame(original, native()) }
        zoom.performClick()
        assertEquals(compact.height, area.getUnclippedBoundsInRoot().height)
        ui.runOnIdle { assertSame(original, native()) }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w768dp-h360dp-land-xxhdpi")
    fun landscapeShowsTheWidgetAndItsZoomTogetherOnHomeAndInAGroup() {
        shadowOf(widgets.manager).addBoundWidget(28, provider("Timer", "秒表"))
        widgets.bind(clock.id, 28)
        val other = clock.copy(id = "other", title = "天气")
        val group = CompareGroup("daily", "日常", listOf(clock.id, other.id))
        val state = UiFixture.state(emptyList()).copy(cards = listOf(clock.copy(pinOrder = 0), other), groups = listOf(group))
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockApp(state, UiFixture.actions(mutableListOf()))
            }
        }
        val zoom = ui.onNodeWithTag("widget_zoom_clock")
        fun checkZoom() {
            fun native() = ui.activity.window.decorView.allViews.filterIsInstance<AppWidgetHostView>().single()
            val view = ui.runOnIdle { native() }
            val before = view.height
            zoom.assertIsDisplayed().performClick().assertContentDescriptionEquals("收起计时组件").assertIsDisplayed()
            ui.runOnIdle {
                assertSame(view, native())
                assertTrue(view.height > before)
                val visible = android.graphics.Rect()
                assertTrue(view.getGlobalVisibleRect(visible))
                assertEquals("放大后整个组件都应在滚动区域内", view.height.toFloat(), visible.height().toFloat(), 1f)
                ui.activity.onBackPressedDispatcher.onBackPressed()
            }
            zoom.assertContentDescriptionEquals("放大计时组件")
        }
        checkZoom()
        ui.onNodeWithTag("cover_clock").performScrollTo().performClick()
        ui.onNodeWithTag("member_widget_clock").performScrollTo()
        checkZoom()
    }

    @Test fun backCollapsesTheComponentBeforeSearchAndChangingResultsForgetsHiddenZoom() {
        val timer = provider("Timer", "秒表")
        shadowOf(widgets.manager).addBoundWidget(27, timer)
        widgets.bind(clock.id, 27)
        val second = clock.copy(id = "other", title = "天气")
        val state = UiFixture.state(emptyList()).copy(cards = listOf(clock, second))
        val events = mutableListOf<String>()
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockApp(state, UiFixture.actions(events))
            }
        }
        ui.onNodeWithContentDescription("搜索卡片").performClick()
        val search = ui.onNodeWithTag("space_search")
        val zoom = ui.onNodeWithTag("widget_zoom_clock")
        search.performTextInput("计时")
        zoom.performClick().assertContentDescriptionEquals("收起计时组件")
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        zoom.assertContentDescriptionEquals("放大计时组件")
        search.assertTextContains("计时")
        zoom.performClick()
        search.performTextReplacement("天气")
        zoom.assertDoesNotExist()
        search.performTextReplacement("计时")
        zoom.assertContentDescriptionEquals("放大计时组件")
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        search.assertDoesNotExist()
    }

    @Test fun removingTheExpandedMemberDoesNotEnlargeTheNextMembersWidget() {
        val reader = CardRecord("reader", "阅读", page = PageTarget(null, 1, controlActivity = "sample.reader/.Main"))
        val third = clock.copy(id = "third", title = "日程")
        val group = CompareGroup("daily", "日常", listOf(clock.id, reader.id, third.id))
        val state = mutableStateOf(UiFixture.state(emptyList()).copy(cards = listOf(clock, reader, third), groups = listOf(group)))
        val actions = UiFixture.actions(mutableListOf()).copy(removeGroupMember = { _, id ->
            state.value = state.value.copy(groups = listOf(group.copy(memberCardIds = group.memberCardIds - id)))
        })
        shadowOf(widgets.manager).addBoundWidget(21, provider("Timer", "秒表"))
        shadowOf(widgets.manager).addBoundWidget(22, provider("Shelf", "书架", "sample.reader"))
        widgets.bind(clock.id, 21)
        widgets.bind(reader.id, 22)
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) { CardDockApp(state.value, actions) }
        }
        ui.onNodeWithTag("cover_clock").performClick()
        ui.onNodeWithTag("widget_zoom_clock").performClick().assertContentDescriptionEquals("收起计时组件")
        ui.onNodeWithTag("manage_group").performClick()
        ui.onNodeWithTag("ungroup_clock").performClick()
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("member_reader").assertIsSelected()
        ui.onNodeWithTag("widget_zoom_reader").assertContentDescriptionEquals("放大阅读组件")
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("cover_reader").assertExists()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h520dp-port-xxhdpi")
    fun groupingKeepsZoomSwitchingChangesBindingAndBackCollapsesFirst() {
        val reader = CardRecord("reader", "阅读", page = PageTarget(null, 1, controlActivity = "sample.reader/.Main"))
        val group = CompareGroup("daily", "日常", listOf(clock.id, reader.id))
        val state = UiFixture.state(emptyList()).copy(cards = listOf(clock, reader), groups = listOf(group))
        val events = mutableListOf<String>()
        shadowOf(widgets.manager).addBoundWidget(21, provider("Timer", "秒表"))
        shadowOf(widgets.manager).addBoundWidget(22, provider("Shelf", "书架", "sample.reader"))
        widgets.bind(clock.id, 21)
        widgets.bind(reader.id, 22)
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockApp(state, UiFixture.actions(events))
            }
        }
        ui.onNodeWithTag("cover_clock").performClick()
        val zoom = ui.onNodeWithTag("widget_zoom_clock")
        val deck = ui.onNodeWithTag("deck_pages")
        fun native() = ui.activity.window.decorView.allViews.filterIsInstance<AppWidgetHostView>().single()
        val initial = ui.runOnIdle { native() }
        val height = initial.height
        zoom.performScrollTo().performClick().assertContentDescriptionEquals("收起计时组件")
        val enlarged = ui.onNodeWithTag("member_widget_clock").getUnclippedBoundsInRoot()
        val screen = ui.onRoot().getUnclippedBoundsInRoot()
        assertTrue("放大后组件底部 ${enlarged.bottom} 超出屏幕 ${screen.bottom}", enlarged.bottom <= screen.bottom)
        ui.runOnIdle {
            assertSame(initial, native())
            assertTrue(native().height > height)
            ui.activity.onBackPressedDispatcher.onBackPressed()
        }
        zoom.assertContentDescriptionEquals("放大计时组件")
        ui.runOnIdle { assertEquals(height, native().height) }
        zoom.performClick()
        deck.performScrollTo().performTouchInput { swipeLeft() }
        ui.onNodeWithTag("widget_zoom_reader").assertContentDescriptionEquals("放大阅读组件")
        ui.runOnIdle { assertEquals(22, native().appWidgetId) }
        deck.performScrollTo().performTouchInput { swipeRight() }
        zoom.assertContentDescriptionEquals("放大计时组件")
        ui.runOnIdle {
            assertEquals(21, native().appWidgetId)
            ui.activity.onBackPressedDispatcher.onBackPressed()
        }
        ui.onNodeWithTag("cover_clock").assertIsDisplayed()
        assertTrue(events.isEmpty())
    }

    @Test fun standaloneDetailOnlyMountsAndCountsTheSavedProvider() {
        val other = provider("Alarm", "闹钟").apply {
            configure = ComponentName("sample.clock", "sample.clock.Settings")
            widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        }
        val wanted = provider("Timer", "秒表")
        val foreign = provider("Timer", "其他应用", "sample.reader").apply {
            provider = ComponentName("sample.reader", wanted.provider.className)
        }
        val page = PageTarget(null, 1, widget = WidgetPage("sample.clock", wanted.provider.className, "时钟"))
        val album = CardAlbum(ui.activity).apply { reconcile(setOf(clock.id), emptySet()) }
        val decor = ui.activity.window.decorView
        shadowOf(widgets.manager).addBoundWidget(10, other)
        shadowOf(widgets.manager).addBoundWidget(11, foreign)
        shadowOf(widgets.manager).addBoundWidget(12, wanted)
        widgets.bind(clock.id, 10)
        ui.setContent {
            CardDockTheme {
                CompositionLocalProvider(LocalCoverWidgets provides widgets, LocalAlbum provides album) {
                    PageCardContent(clock.id, page) {}
                }
            }
        }
        // 同包不同类、不同包同类都不能显示。只有显式重连成功后才记有效使用。
        for (id in listOf(10, 11)) {
            ui.runOnIdle { widgets.ids[clock.id] = id }
            ui.onNodeWithText("重新连接组件").assertIsDisplayed()
            ui.onNodeWithText("配置组件").assertDoesNotExist()
            ui.runOnIdle {
                assertFalse(decor.allViews.any { it is AppWidgetHostView })
                assertEquals(0, album.entry(clock.id).days)
                assertEquals(id, widgets.ids[clock.id])
            }
        }
        ui.onNodeWithText("重新连接组件").performClick()
        val launch = shadowOf(ui.activity).nextStartedActivityForResult
        assertEquals(wanted.provider.flattenToString(), launch.intent.getStringExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER))
        ui.runOnIdle {
            ui.activity.activityResultRegistry.dispatchResult(launch.requestCode, Activity.RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 12))
        }
        ui.onNodeWithText("重新连接组件").assertDoesNotExist()
        ui.runOnIdle {
            assertEquals(12, decor.allViews.filterIsInstance<AppWidgetHostView>().single().appWidgetId)
            assertEquals(1, album.entry(clock.id).days)
        }
    }

    /** 直接打开已绑定的独立组件详情，确认测试确实进入了原生组件分支。 */
    private fun showStandaloneWidget(info: AppWidgetProviderInfo, id: Int = 12) {
        val page = PageTarget(null, 1, widget = WidgetPage(info.provider.packageName, info.provider.className, "时钟"))
        shadowOf(widgets.manager).addBoundWidget(id, info)
        widgets.bind(clock.id, id)
        ui.setContent {
            CardDockTheme {
                CompositionLocalProvider(LocalCoverWidgets provides widgets) { PageCardContent(clock.id, page) {} }
            }
        }
        ui.runOnIdle {
            assertEquals(id, ui.activity.window.decorView.allViews.filterIsInstance<AppWidgetHostView>().single().appWidgetId)
        }
    }

    @SuppressLint("RestrictedApi")
    @Config(shadows = [WidgetEditorHostShadow::class])
    @Test fun standaloneEmbeddableEditorStillOpensInCardDockWithItsBoundId() {
        val settings = ComponentName("sample.clock", "sample.clock.Settings")
        val pm = shadowOf(ui.activity.packageManager)
        pm.addOrUpdateActivity(pm.addActivityIfNotPresent(settings).apply {
            exported = true
            enabled = true
            applicationInfo.enabled = true
            flags = ActivityInfo.FLAG_ALLOW_UNTRUSTED_ACTIVITY_EMBEDDING
        })
        // 测试宿主持有组件 ID 42。模拟设备支持分屏，检查详情页实际发出的 Intent。
        try {
            WindowSdkExtensions.overrideDecorator(object : WindowSdkExtensionsDecorator {
                override fun decorate(windowSdkExtensions: WindowSdkExtensions) = object : WindowSdkExtensions() {
                    override val extensionVersion = 3
                }
            })
            EmbeddingBackend.overrideDecorator(object : EmbeddingBackendDecorator {
                override fun decorate(embeddingBackend: EmbeddingBackend) = object : EmbeddingBackend by embeddingBackend {
                    override val splitSupportStatus = SplitController.SplitSupportStatus.SPLIT_AVAILABLE
                }
            })
            showStandaloneWidget(provider("Timer", "秒表").apply {
                configure = settings
                widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
            }, id = 42)
            ui.onNodeWithText("配置组件").assertDoesNotExist()
            ui.onNodeWithText("在卡坞内编辑组件").assertIsDisplayed().performClick()
            ui.waitForIdle()
            val intent = shadowOf(ui.activity).nextStartedActivity
            assertEquals(CardActivityHost::class.java.name, intent.component?.className)
            assertEquals(settings.flattenToString(), intent.getStringExtra("component"))
            assertEquals(42, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        } finally {
            EmbeddingBackend.reset()
            WindowSdkExtensions.reset()
        }
    }

    @Config(shadows = [PickerHostShadow::class])
    @Test fun standaloneOptionalSetupUsesTheExistingIdAndKeepsItOnCancel() {
        PickerHostShadow.configure = null
        PickerHostShadow.allocations = 0
        PickerHostShadow.deleted.clear()
        val settings = ComponentName("sample.clock", "sample.clock.Settings")
        // 来源有配置页，但没有开放嵌入。首次添加时允许跳过配置。
        shadowOf(ui.activity.packageManager).addActivityIfNotPresent(settings)
        showStandaloneWidget(provider("Timer", "秒表").apply {
            configure = settings
            widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL or
                AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        })
        ui.onNodeWithText("在卡坞内编辑组件").assertDoesNotExist()
        ui.onNodeWithText("配置组件").assertIsDisplayed().performClick()
        ui.waitForIdle()
        val (id, code) = requireNotNull(PickerHostShadow.configure)
        assertEquals(12, id)
        assertNull(shadowOf(ui.activity).nextStartedActivityForResult)
        ui.runOnIdle { shadowOf(ui.activity).callOnActivityResult(code, Activity.RESULT_CANCELED, null) }
        ui.onNodeWithText("配置组件").assertIsEnabled()
        assertEquals(0, PickerHostShadow.allocations)
        assertTrue(PickerHostShadow.deleted.isEmpty())
        assertEquals(12, widgets.ids[clock.id])
        assertEquals(12, CoverWidgets(ui.activity).ids[clock.id])
    }

    @Config(shadows = [UnavailableWidgetHostShadow::class])
    @Test fun standaloneConfigurationFailureKeepsTheBindingAndRetryAction() {
        showStandaloneWidget(provider("Timer", "秒表").apply {
            configure = ComponentName("sample.clock", "sample.clock.Settings")
            widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        })
        ui.onNodeWithText("配置组件").performClick()
        ui.waitForIdle()
        assertEquals("当前无法配置这个应用组件", ShadowToast.getTextOfLatestToast())
        ui.onNodeWithText("配置组件").assertIsEnabled()
        assertEquals(12, widgets.ids[clock.id])
        assertEquals(12, CoverWidgets(ui.activity).ids[clock.id])
    }

    @Test fun standaloneInitialSetupAloneDoesNotOfferReconfiguration() {
        showStandaloneWidget(provider("Timer", "秒表").apply {
            configure = ComponentName("sample.clock", "sample.clock.InitialSetup")
        })
        ui.onNodeWithText("配置组件").assertDoesNotExist()
        ui.onNodeWithText("在卡坞内编辑组件").assertDoesNotExist()
    }

    @Test fun standaloneReconfigurableFlagWithoutAnEditorOffersNoAction() {
        showStandaloneWidget(provider("Timer", "秒表").apply {
            widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        })
        ui.onNodeWithText("配置组件").assertDoesNotExist()
        ui.onNodeWithText("在卡坞内编辑组件").assertDoesNotExist()
    }

    private fun openCurrentConfiguration(inWindow: Boolean = false) {
        val current = provider("Timer", "秒表").apply {
            configure = ComponentName("sample.clock", "sample.clock.Settings")
            widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        }
        shadowOf(widgets.manager).addBoundWidget(12, current)
        widgets.bind(clock.id, 12)
        show(inWindow = inWindow)
        ui.onNodeWithTag("source_widget_picker").performClick()
        ui.onNodeWithTag("use_widget").assertIsEnabled().assertTextEquals("配置组件").performClick()
        ui.waitForIdle()
    }

    @Config(shadows = [PickerHostShadow::class])
    @Test fun onlyCurrentWidgetReusesItsIdAndCancellationKeepsTheBinding() {
        PickerHostShadow.configure = null
        PickerHostShadow.allocations = 0
        PickerHostShadow.deleted.clear()
        openCurrentConfiguration()
        val (id, code) = requireNotNull(PickerHostShadow.configure)
        assertEquals(12, id)
        assertNull(shadowOf(ui.activity).nextStartedActivityForResult)
        ui.runOnIdle { shadowOf(ui.activity).callOnActivityResult(code, Activity.RESULT_CANCELED, null) }
        ui.onNodeWithTag("source_widget_picker").assertIsSelected()
        assertEquals(0, PickerHostShadow.allocations)
        assertTrue(PickerHostShadow.deleted.isEmpty())
        assertEquals(12, widgets.ids[clock.id])
        assertTrue(updates.isEmpty())
    }

    @Config(shadows = [UnavailableWidgetHostShadow::class])
    @Test fun failedConfigurationLeavesTheCurrentWidgetInPlace() {
        openCurrentConfiguration(inWindow = true)
        assertEquals("当前无法配置这个应用组件", ShadowToast.getTextOfLatestToast())
        ui.onNodeWithText("配置卡面组件").assertIsDisplayed()
        assertEquals(12, widgets.ids[clock.id])
    }

    @Test fun repeatedLabelsShowDescriptionsSizesAndStableNumbersWithoutChangingTheProvider() {
        val described = provider("World", "时钟").apply { descriptionRes = 0x7f120001 }
        shadowOf(ui.activity.packageManager).addStringResource("sample.clock", described.descriptionRes, "多地时间")
        provider("Digital", "时钟").apply { targetCellWidth = 2; targetCellHeight = 1 }
        val second = provider("Second", "秒表")
        provider("First", "秒表")
        show()
        ui.onNodeWithTag("source_widget_picker").performClick()
        ui.onNodeWithText("时钟 · 多地时间").assertIsDisplayed()
        ui.onNodeWithText("时钟 · 2 × 1 格").assertIsDisplayed()
        ui.onNodeWithText("秒表 · 样式 1").assertIsDisplayed()
        ui.onNodeWithText("秒表 · 样式 2").performClick()
        ui.onNodeWithTag("use_widget").performClick()
        val launch = shadowOf(ui.activity).nextStartedActivityForResult
        assertEquals(second.provider.flattenToString(), launch.intent.getStringExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER))
    }

    @Test fun pickerOnlyOffersVisibleHomeWidgetsFromTheSameSourceAndDefersBindingUntilConfirmation() {
        val wanted = provider("Timer", "秒表")
        provider("Stack", "多地时钟")
        provider("Credential", "锁屏时钟", category = AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD)
        provider("Entry", "阅读组件", "example.reader")
        provider("Hidden", "隐藏组件", hidden = true)
        show()
        ui.onNodeWithTag("source_widget_picker").performClick()
        ui.onNodeWithText("秒表").assertIsDisplayed()
        ui.onNodeWithText("多地时钟").assertIsDisplayed()
        listOf("锁屏时钟", "阅读组件", "隐藏组件").forEach { ui.onNodeWithText(it).assertDoesNotExist() }
        ui.onNodeWithText("秒表").performClick()
        assertNull(shadowOf(ui.activity).nextStartedActivity)
        ui.onNodeWithTag("use_widget").performClick()
        val launch = shadowOf(ui.activity).nextStartedActivityForResult
        assertEquals(AppWidgetPagePickerActivity::class.java.name, launch.intent.component?.className)
        assertEquals(wanted.provider.flattenToString(), launch.intent.getStringExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER))
        assertTrue(widgets.ids.isEmpty())
        shadowOf(widgets.manager).addBoundWidget(71, wanted)
        ui.runOnIdle {
            ui.activity.activityResultRegistry.dispatchResult(launch.requestCode, Activity.RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 71))
        }
        ui.waitForIdle()
        assertEquals(71, widgets.ids[clock.id])
        assertEquals(listOf<String?>(null), updates)
        ui.onNodeWithTag("source_widget_picker").assertIsSelected()
    }

    @Test fun cancelKeepsThePreviousChoiceAndIgnoresACrossAppResult() {
        val old = provider("Old", "时钟").apply {
            configure = ComponentName("sample.clock", "sample.clock.InitialSetup")
        }
        provider("New", "秒表")
        val foreign = provider("Shelf", "书架", "sample.reader")
        shadowOf(widgets.manager).addBoundWidget(12, old)
        widgets.bind(clock.id, 12)
        show()
        fun request(): Int {
            ui.onNodeWithTag("source_widget_picker").performClick()
            ui.onNodeWithTag("use_widget").assertIsNotEnabled()
            ui.onNodeWithText("秒表").performClick()
            ui.onNodeWithTag("use_widget").performClick()
            return shadowOf(ui.activity).nextStartedActivityForResult.requestCode
        }
        val first = request()
        ui.runOnIdle { ui.activity.activityResultRegistry.dispatchResult(first, Activity.RESULT_CANCELED, null) }
        ui.waitForIdle()
        assertEquals(12, widgets.ids[clock.id])
        shadowOf(widgets.manager).addBoundWidget(13, foreign)
        val second = request()
        ui.runOnIdle {
            ui.activity.activityResultRegistry.dispatchResult(second, Activity.RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 13))
        }
        ui.waitForIdle()
        assertEquals(12, widgets.ids[clock.id])
        assertTrue(updates.isEmpty())
    }

    @Test fun noWidgetsLeavesTheDefaultCoverAndDestinationAlone() {
        provider("Shelf", "书架", "sample.reader")
        show()
        ui.onNodeWithTag("source_widget_picker").assertDoesNotExist()
        ui.onNodeWithTag("default_cover").assertIsSelected()
        assertTrue(updates.isEmpty())
    }
}

/** 模拟来源配置页已不可用，绑定信息仍由系统组件管理器提供。 */
@Implements(AppWidgetHost::class)
class UnavailableWidgetHostShadow : ShadowAppWidgetHost() {
    @Implementation fun startAppWidgetConfigureActivityForResult(
        activity: Activity, id: Int, flags: Int, request: Int, options: Bundle?,
    ) {
        throw ActivityNotFoundException()
    }
}
