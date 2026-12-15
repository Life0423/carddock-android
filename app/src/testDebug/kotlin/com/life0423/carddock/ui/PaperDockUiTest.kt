package com.life0423.carddock.ui

import android.content.ComponentName
import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.session.AppShortcut
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.data.SquareClient
import com.life0423.carddock.demo.TemplateCatalog
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 同一套手势在示例与真实组都走 Compose 事件分发，不直接调用内部选择回调。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PaperDockUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val empty = UiFixture.state(TemplateCatalog.templates).copy(cards = emptyList(), groups = emptyList())
    private val events = mutableListOf<String>()

    @Test fun guestCanExploreThreeCardsAndDismissWithoutCreatingOrLaunchingAnything() {
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        ui.onNodeWithTag("first_group").assertIsDisplayed()
        ui.onNodeWithTag("cover_lunch_jd").performClick()
        ui.onNodeWithTag("member_lunch_jd").assertIsSelected()
        ui.onNodeWithTag("deck_rail").performTouchInput { swipeRight() }
        ui.onNodeWithTag("member_lunch_taobao").assertIsSelected()
        ui.onNodeWithTag("member_lunch_meituan").performClick().assertIsSelected()
        ui.onNodeWithTag("preview_handle").performTouchInput {
            swipe(center, center + Offset(0f, 100f), 300)
        }
        ui.onNodeWithTag("example_create").assertIsDisplayed()
        ui.onNodeWithTag("preview_handle").performTouchInput {
            swipe(center, center + Offset(0f, 600f), 450)
        }
        ui.onNodeWithTag("example_deck").assertIsDisplayed()
        ui.onNodeWithTag("deck_rail").assertDoesNotExist()
        assertTrue(events.isEmpty())
        assertNull(shadowOf(ui.activity).nextStartedActivity)
    }

    @Test fun mealPracticeComparesOnlyUserInputsAndDropsThemWhenClosed() {
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        ui.onNodeWithTag("example_deck").performClick()
        fun tryPrice(entry: String, price: String) {
            ui.onNodeWithTag("try_price_$entry").performClick()
            ui.onNodeWithTag("price_input").performTextReplacement(price)
            ui.onNodeWithTag("price_save").performClick()
        }
        ui.onNodeWithText("已记最低").assertDoesNotExist()
        tryPrice("lunch_jd", "23.1")
        ui.onNodeWithText("¥23.10").assertIsDisplayed()
        ui.onNodeWithText("已记最低").assertDoesNotExist()
        tryPrice("lunch_meituan", "19.90")
        ui.onNodeWithText("贵 ¥3.20").assertIsDisplayed()
        ui.onNodeWithText("已记最低").assertIsDisplayed()
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("example_deck").performClick()
        ui.onNodeWithText("¥19.90").assertDoesNotExist()
        ui.onNodeWithText("贵 ¥3.20").assertDoesNotExist()
        assertFalse(PriceBook(ui.activity).hasRound("lunch_example"))
        assertTrue(events.toString(), events.isEmpty())
        assertNull(shadowOf(ui.activity).nextStartedActivity)
    }

    @Test fun mealPracticeRestoresConfirmedValuesAndTheEditorOnlyWhileOpen() {
        val restore = StateRestorationTester(ui)
        restore.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        ui.onNodeWithTag("example_deck").performClick()
        ui.onNodeWithTag("try_price_lunch_jd").performClick()
        ui.onNodeWithTag("price_input").performTextReplacement("9999999.99")
        ui.onNodeWithTag("price_save").performClick()
        ui.onNodeWithTag("try_price_lunch_taobao").performScrollTo().performClick()
        ui.onNodeWithTag("price_input").performTextReplacement("19.90")
        restore.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("price_input").assertTextContains("19.90")
        ui.onNodeWithTag("price_save").performClick()
        ui.onNodeWithText("¥9999999.99").assertExists()
        ui.onNodeWithText("贵 ¥9999980.09").assertExists()
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("example_deck").performClick()
        ui.onNodeWithText("¥19.90").assertDoesNotExist()
        assertFalse(PriceBook(ui.activity).hasRound("lunch_example"))
    }

    @Test fun secondTapBeforeTheFirstPreviewFrameCannotHitThePreviousScreen() {
        val template = cainiaoSummaryTemplate
        ui.setContent { CardDockApp(empty.copy(templates = listOf(template)), UiFixture.actions(events)) }
        val tile = ui.onNodeWithTag("first_template_${template.id}")
        val point = tile.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center
        ui.mainClock.autoAdvance = false
        ui.onNodeWithTag("example_deck").performClick()
        // 预览已经请求，AnimatedVisibility 还没画出能拦截手势的第一帧。
        ui.onRoot().performTouchInput { click(point) }
        ui.mainClock.autoAdvance = true
        ui.onNodeWithTag("example_create").assertIsDisplayed()
        assertTrue(events.toString(), events.isEmpty())
    }

    @Test fun tappingDuringDeckExpansionDoesNotActivateTheTemplateUnderneath() {
        val template = cainiaoSummaryTemplate
        ui.setContent { CardDockApp(empty.copy(templates = listOf(template)), UiFixture.actions(events)) }
        val tile = ui.onNodeWithTag("first_template_${template.id}")
        val point = tile.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center
        ui.mainClock.autoAdvance = false
        ui.onNodeWithTag("example_deck").performClick()
        ui.mainClock.advanceTimeBy(32)
        ui.onRoot().performTouchInput { click(point) }
        ui.mainClock.autoAdvance = true
        ui.onNodeWithTag("example_create").assertIsDisplayed()
        assertTrue(events.toString(), events.isEmpty())
        ui.onNodeWithTag("preview_back").performClick()
        ui.onRoot().performTouchInput { click(point) }
        ui.runOnIdle { assertEquals(listOf("open:${template.id}"), events) }
    }

    @Test fun movingDeckButtonIgnoresNewTapsUntilThePreviewSettles() {
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        ui.mainClock.autoAdvance = false
        ui.onNodeWithTag("example_deck").performClick()
        ui.mainClock.advanceTimeBy(80)
        val button = ui.onNodeWithTag("example_create")
        button.performTouchInput { click(center) }
        ui.mainClock.autoAdvance = true
        ui.waitForIdle()
        ui.onNodeWithTag("quick_group_search").assertDoesNotExist()
        button.performTouchInput { click(center) }
        ui.onNodeWithTag("quick_group_search").assertIsDisplayed()
        assertTrue(events.toString(), events.isEmpty())
    }

    @Test fun spaceSwitchShowsOnlyOneTitleDuringPageChange() {
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        ui.onNodeWithTag("space_switch").assertTextEquals("卡坞").performClick()
        ui.onNodeWithTag("space_Groups").assertIsDisplayed()
        // 在两个页面都还存在的帧上检查，等到动画结束会漏掉双标题。
        ui.mainClock.autoAdvance = false
        ui.onNodeWithTag("space_Groups").performClick()
        ui.mainClock.advanceTimeBy(64)
        ui.onAllNodesWithTag("space_switch").assertCountEquals(1)
        ui.onNodeWithTag("space_switch").assertTextEquals("卡组")
        ui.mainClock.autoAdvance = true
        ui.onNodeWithTag("space_switch").performClick()
        ui.onNodeWithTag("space_Cards").performClick()
        ui.onNodeWithTag("space_switch").assertTextEquals("卡坞")
    }

    @Test fun emptyCompareOpensTheAppPickerAndEmptyWorkflowOffersTemplates() {
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        ui.onNodeWithTag("space_switch").performClick()
        ui.onNodeWithTag("space_Groups").performClick()
        ui.onNodeWithText("选择卡片对比").assertDoesNotExist()
        ui.onNodeWithText("选择应用建组").performClick()
        ui.onNodeWithTag("quick_group_search").assertIsDisplayed()
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.onNodeWithText("助手对比").performClick()
        ui.onNodeWithText("你想比较什么？").assertIsDisplayed()
        ui.onNodeWithText("选择已有卡片").assertDoesNotExist()
        ui.onNodeWithContentDescription("返回").performClick()
        ui.onNodeWithTag("space_switch").assertTextEquals("卡组").performClick()
        ui.onNodeWithTag("space_Tasks").performClick()
        ui.onNodeWithText("从模板开始").performClick()
        ui.onNodeWithTag("tab_templates").assertIsSelected()
        assertTrue(events.isEmpty())
    }

    @Test fun groupsPageRetainsAnUnsentComparisonAfterReturning() {
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        ui.onNodeWithTag("space_switch").performClick()
        ui.onNodeWithTag("space_Groups").performClick()
        ui.onNodeWithText("助手对比").performClick()
        ui.onNodeWithTag("compare_prompt").performTextReplacement("比较午餐总价和配送时间")
        ui.onNodeWithContentDescription("返回").performClick()
        ui.onNodeWithText("助手对比").performClick()
        ui.onNodeWithTag("compare_prompt").assertTextContains("比较午餐总价和配送时间")
        assertTrue(events.isEmpty())
    }

    @Test fun searchFindsTheSavedPageAndSourceWithoutReplacingPersonalTitles() {
        fun shortcut(id: String, title: String, app: String, target: String) = CardRecord(id, title,
            page = PageTarget(null, 0L, PageRoute("fixture.$id", app, emptyList(), target),
                controlActivity = "fixture.$id/.Main"))
        val cards = listOf(
            shortcut("campus", "课程提醒", "校园助手", "消息列表"),
            shortcut("sport", "小程序", "小程序", "运动预约"),
        )
        ui.setContent { CardDockApp(empty.copy(cards = cards), UiFixture.actions(events)) }
        // 卡面图集在后台解码，等两个实际 Image 挂载再取图。
        ui.waitUntil(5_000) {
            listOf("Letter", "Sports").all { art ->
                ui.onAllNodesWithTag("paper_art_$art", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
        ui.captureScreen("paper_route_fixture")
        ui.onNodeWithContentDescription("搜索卡片").performClick()
        val query = ui.onNodeWithTag("space_search")
        query.performTextInput("运动预约")
        ui.onNodeWithTag("preview_sport").assertIsDisplayed()
        ui.onNodeWithTag("preview_campus").assertDoesNotExist()
        query.performTextReplacement("校园助手")
        ui.onNodeWithTag("preview_campus").assertTextContains("课程提醒").assertTextContains("消息列表")
        ui.onNodeWithTag("preview_sport").assertDoesNotExist()
        assertTrue(events.isEmpty())
    }

    @Test fun tappingASearchResultGroupFocusesTheMatchingRouteAndPreservesTheQuery() {
        val cards = listOf("我的订单", "运动预约").mapIndexed { i, target ->
            CardRecord("app$i", "小程序", page = PageTarget(null, 0L,
                PageRoute("fixture.mini", "小程序", emptyList(), target), controlActivity = "fixture.mini/.Main"))
        }
        val group = CompareGroup("campus", "校园", cards.map { it.id })
        ui.setContent { CardDockApp(empty.copy(cards = cards, groups = listOf(group)), UiFixture.actions(events)) }
        ui.onNodeWithContentDescription("搜索卡片").performClick()
        ui.onNodeWithTag("space_search").performTextInput("运动预约")
        ui.onNodeWithTag("preview_campus").performClick()
        ui.onNodeWithTag("member_app1").assertIsSelected()
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("space_search").assertTextContains("运动预约")
        assertNull(shadowOf(ui.activity).nextStartedActivity)
    }

    @Test fun groupRecordsTheFocusedAppsRealNameAndCancellationKeepsTheSameCard() {
        val pm = shadowOf(ui.activity.packageManager)
        val target = ComponentName("example.reader", "example.reader.Main")
        val info = pm.addActivityIfNotPresent(target).apply {
            applicationInfo.nonLocalizedLabel = "阅读"
            exported = true
        }
        pm.addOrUpdateActivity(info)
        val cards = listOf(
            CardRecord("tools", "工具", page = PageTarget(null, 0L, controlActivity = "example.tools/.Home")),
            CardRecord("books", "我的故事", page = PageTarget(null, 0L, controlActivity = target.flattenToString())),
        )
        val group = CompareGroup("daily", "通勤", cards.map { it.id })
        ui.setContent { CardDockApp(empty.copy(cards = cards, groups = listOf(group)), UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_books").performClick()
        ui.onNodeWithTag("group_destination").performClick()
        val launch = shadowOf(ui.activity).nextStartedActivityForResult
        assertEquals(PageRouteActivity::class.java.name, launch.intent.component?.className)
        assertEquals("example.reader", launch.intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME))
        assertEquals("阅读", launch.intent.getStringExtra(Intent.EXTRA_TITLE))
        ui.runOnIdle {
            ui.activity.activityResultRegistry.dispatchResult(launch.requestCode, Activity.RESULT_CANCELED, null)
        }
        ui.onNodeWithTag("member_books").assertIsSelected()
        ui.onNodeWithText("设置直达").assertIsDisplayed()
        assertTrue(events.isEmpty())
    }

    @Test fun wideTaskShowsOnlySafeStatusWithDemoAndTimestampAndDetailsKeepTheReading() {
        val fields = UiFixture.snapshot.fields + com.life0423.carddock.core.model.FieldValue("status", "包裹状态", "待取件")
        val card = UiFixture.card.copy(pinOrder = 1, rule = UiFixture.card.rule!!.copy(sourceId = "demo.express"),
            snapshot = UiFixture.snapshot.copy(fields = fields))
        val snapshot = requireNotNull(card.snapshot)
        ui.setContent { CardDockApp(empty.copy(cards = listOf(card)), UiFixture.actions(events)) }
        ui.onNodeWithText(card.title, useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("待取件", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText(snapshot.fields.first().value, useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText(snapshot.fields[1].value, useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("演示 · ${formatShortTimestamp(snapshot.fetchedAt)}", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithTag("preview_${card.id}").performClick()
        ui.onNodeWithText(snapshot.fields.first().value, useUnmergedTree = true).assertExists()
        ui.onNodeWithText(snapshot.fields[1].value, useUnmergedTree = true).assertExists()
        ui.onNodeWithTag("pin_${card.id}").assertExists()
    }

    @Test fun firstAppKeepsTheGuideUntilDismissedAndGuideRemainsInProfile() {
        val app = CardRecord("clock", "时钟", page = PageTarget(null, 0L, controlActivity = "clock/.Main"))
        ui.setContent { CardDockApp(empty.copy(cards = listOf(app)), UiFixture.actions(events)) }
        ui.onNodeWithTag("preview_clock").assertIsDisplayed()
        ui.onNodeWithTag("example_deck").assertIsDisplayed()
        ui.onNodeWithTag("dismiss_group_hint").performClick()
        ui.onNodeWithTag("example_deck").assertDoesNotExist()
        ui.onNodeWithTag("tab_profile").performClick()
        ui.onNodeWithTag("replay_guide").performScrollTo().performClick()
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("tab_space").performClick()
        ui.onNodeWithTag("preview_clock").assertIsDisplayed()
        ui.onNodeWithTag("example_deck").assertDoesNotExist()
        assertTrue(events.isEmpty())
    }

    @Test fun draggingRealAppRailOnlyChangesFocusAndCoverReopensTheChosenMember() {
        val cards = listOf("时钟", "日历", "文件").mapIndexed { index, title ->
            CardRecord("app$index", title, page = PageTarget(null, 0L, controlActivity = "sample$index/.Main"))
        }
        val group = CompareGroup("apps", "随手用", cards.map { it.id })
        val state = empty.copy(cards = cards, groups = listOf(group))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_app0").performClick()
        ui.onNodeWithTag("deck_rail").performTouchInput { swipeRight() }
        ui.onNodeWithTag("member_app2").assertIsSelected()
        assertNull(shadowOf(ui.activity).nextStartedActivity)
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("cover_app1").performClick()
        ui.onNodeWithTag("member_app1").assertIsSelected()
        ui.onNodeWithTag("member_app2").performClick()
        ui.onNodeWithTag("member_app2").assertIsSelected()
        val component = requireNotNull(shadowOf(ui.activity).nextStartedActivity.getStringExtra("component"))
        assertEquals(ComponentName("sample2", "sample2.Main"), ComponentName.unflattenFromString(component))
        assertTrue(events.isEmpty())
    }

    @Test fun secondRowOfFiveAppGroupStillScrubsWithoutStartingAnActivity() {
        val cards = (0..4).map { index ->
            CardRecord("tool$index", "应用$index", page = PageTarget(null, 0L, controlActivity = "tool$index/.Main"))
        }
        val group = CompareGroup("tools", "五个常用应用", cards.map { it.id })
        ui.setContent { CardDockApp(empty.copy(cards = cards, groups = listOf(group)), UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_tool0").performClick()
        ui.onNodeWithTag("member_tool3").performTouchInput {
            swipe(center, center + Offset(width.toFloat(), 0f), 430)
        }
        ui.onNodeWithTag("member_tool4").assertIsSelected()
        assertNull(shadowOf(ui.activity).nextStartedActivity)
        assertTrue(events.isEmpty())
    }

    @Test fun unverifiedAppsOpenAnEditableComparisonAndReturnToTheSameMember() {
        val packages = Starter.Meal.packages
        val cards = listOf("美团", "京东秒送", "淘宝闪购").mapIndexed { index, title ->
            CardRecord("meal$index", title, page = PageTarget(null, 0L, controlActivity = "${packages[index]}/.Main"))
        }
        val group = CompareGroup("meal", "今天吃什么", cards.map { it.id })
        ui.setContent { CardDockApp(empty.copy(cards = cards, groups = listOf(group)), UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_meal1").performClick()
        ui.onNodeWithTag("deck_pages").performTouchInput { swipeLeft() }
        ui.onNodeWithTag("member_meal2").assertIsSelected()
        ui.onNodeWithTag("group_compare_goal").assertTextContains("助手对比").performClick()
        ui.onNodeWithTag("compare_prompt").assertTextContains("对比美团、京东秒送、淘宝闪购，重点看")
            .performTextReplacement("比较同一家店的午餐到手价")
        ui.onNodeWithText("你想比较什么？").assertIsDisplayed()
        ui.onNodeWithContentDescription("返回").performClick()
        ui.onNodeWithTag("member_meal2").assertIsSelected()
        ui.onNodeWithTag("group_compare_goal").performClick()
        ui.onNodeWithTag("compare_prompt").assertTextContains("比较同一家店的午餐到手价")
        assertTrue(events.isEmpty())
        assertNull(shadowOf(ui.activity).nextStartedActivity)
    }

    @Test fun comparisonViewportMakesRoomForTheKeyboardAndGrowsAgainOnDismissal() {
        var viewport = 0f
        ui.setContent {
            CardDockTheme {
                PreviewWindow("对比", {}) { height ->
                    androidx.compose.runtime.SideEffect { viewport = height.value }
                    CompareWithAssistant(UiFixture.state(emptyList()).cards, initiallyExpanded = true)
                }
            }
        }
        val goal = ui.onNodeWithTag("compare_goal")
        val view = (goal.fetchSemanticsNode().root as ViewRootForTest).view
        fun keyboard(pixels: Int) = ui.runOnIdle {
            view.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, pixels))
                .setVisible(WindowInsets.Type.ime(), pixels > 0).build())
        }
        goal.performClick()
        val full = ui.runOnIdle { viewport }
        keyboard(900)
        ui.runOnIdle { assertTrue("遮挡前 $full，弹键盘后 $viewport", viewport < full - 200f) }
        // 横屏输入法只留 120dp 左右，先把整行输入框让出来，收起后再显示标题和手柄。
        keyboard(view.height - (120 * view.resources.displayMetrics.density).toInt())
        ui.onNodeWithTag("preview_handle").assertDoesNotExist()
        ui.runOnIdle { assertTrue("键盘上方只剩 $viewport", viewport >= 72f) }
        keyboard(0)
        ui.onNodeWithTag("preview_handle").assertIsDisplayed()
        ui.runOnIdle { assertEquals(full, viewport, 1f) }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w720dp-h360dp-land-xxhdpi")
    fun landscapeKeyboardKeepsTheComparisonTextReadableWithoutSendingIt() {
        ui.setContent {
            CardDockTheme {
                CompareCreationChat("landscape", UiFixture.actions(events), {}, {},
                    initialInput = "对比时钟、日历，重点看")
            }
        }
        val field = ui.onNodeWithTag("compare_prompt")
        val view = (field.fetchSemanticsNode().root as ViewRootForTest).view
        val bottom = view.height - (98 * view.resources.displayMetrics.density).toInt()
        fun showKeyboard(height: Int) = ui.runOnIdle {
            view.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height))
                .setVisible(WindowInsets.Type.ime(), height > 0).build())
        }
        field.performClick()
        showKeyboard(bottom)
        field.assertIsDisplayed().assertTextContains("对比时钟、日历，重点看")
        val height = field.getUnclippedBoundsInRoot().let { (it.bottom - it.top).value }
        assertTrue("输入区只剩 ${height}dp", height >= 44)
        showKeyboard(0)
        ui.onNodeWithText("历史").assertIsDisplayed()
        ui.runOnIdle { assertTrue(events.isEmpty()) }
    }

    @Test fun groupOverviewOnlyShowsRelevantReadingsAndKeepsTheirSources() {
        val state = UiFixture.state(TemplateCatalog.templates)
        val group = CompareGroup("day", "今天", state.cards.map { it.id })
        ui.setContent { CardDockApp(state.copy(groups = listOf(group)), UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_delivery-card").performClick()
        ui.onAllNodesWithText("未取得").assertCountEquals(0)
        ui.onNodeWithText("12:35 前").performScrollTo().performClick()
        ui.onNodeWithText("预计到达 · 12:35 前").assertExists()
        ui.onNodeWithText("返回对比").performClick()
        ui.onNodeWithText("8-26-1088").performScrollTo().performClick()
        ui.onNode(hasText("取件码 · 8-26-1088") and !hasTestTag("focus_express-card")).assertExists()
        assertTrue(events.isEmpty())
    }

    @Test fun overviewComparesSharedReadingsOnceAndKeepsAppOnlyMembersAccessible() {
        val state = UiFixture.state(TemplateCatalog.templates)
        val second = UiFixture.card.copy(id = "other", title = "另一个驿站")
        val app = CardRecord("clock", "时钟", page = PageTarget(null, 0L, controlActivity = "clock/.Main"))
        val cards = state.cards + second + app
        val group = CompareGroup("day", "今天", cards.map { it.id })
        ui.setContent { CardDockApp(state.copy(cards = cards, groups = listOf(group)), UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_express-card").performClick()
        ui.onAllNodesWithText("未取得").assertCountEquals(0)
        ui.onAllNodesWithText("取件地点").assertCountEquals(1)
        ui.onAllNodesWithText("社区服务站 · A 区").assertCountEquals(2)
        ui.onNodeWithTag("overview_open_clock").performScrollTo().performClick()
        ui.onNodeWithTag("member_clock").assertIsSelected()
        assertTrue(events.isEmpty())
    }

    @Test fun reopeningComparisonKeepsGoalButHonorsNewCoverFocus() {
        val state = UiFixture.state(TemplateCatalog.templates)
        val group = CompareGroup("day", "今天", state.cards.map { it.id })
        ui.setContent { CardDockApp(state.copy(groups = listOf(group)), UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_express-card").performClick()
        ui.onNodeWithText("按目标对比").performScrollTo().performClick()
        ui.onNodeWithTag("compare_goal").performTextInput("哪一个先到")
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("cover_delivery-card").performClick()
        ui.onNodeWithTag("member_delivery-card").assertIsSelected()
        ui.onNodeWithTag("compare_goal").assertTextContains("哪一个先到")
        assertTrue(events.isEmpty())
    }

    @Test fun guideOpenedFromProfileCreatesAGroupFromExistingCardsAndOpensIt() {
        val state = androidx.compose.runtime.mutableStateOf(UiFixture.state(TemplateCatalog.templates))
        ui.setContent { CardDockApp(state.value, UiFixture.actions(events)) }
        ui.onNodeWithTag("space_switch").performClick()
        ui.onNodeWithTag("space_Groups").performClick()
        ui.onNodeWithTag("tab_profile").performClick()
        ui.onNodeWithTag("replay_guide").performScrollTo().performClick()
        ui.onNodeWithTag("example_create").performClick()
        ui.onNodeWithTag("quick_group_existing").performClick()
        ui.onNodeWithTag("group_name").performTextInput("生活")
        ui.onNodeWithTag("select_express-card").performClick()
        ui.onNodeWithTag("select_delivery-card").performClick()
        ui.onNodeWithTag("save_group").performClick()
        ui.runOnIdle {
            state.value = state.value.copy(groups = listOf(CompareGroup("daily", "生活", listOf("express-card", "delivery-card"))))
        }
        ui.onNodeWithTag("member_express-card").assertIsSelected()
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("preview_daily").assertIsDisplayed()
    }

    @Test fun pickerKeepsOrderAcrossSearchAndOnlyWritesAfterConfirmation() {
        val pm = shadowOf(ui.activity.packageManager)
        val apps = listOf("日历", "闹钟").mapIndexed { index, title ->
            val app = ComponentName("example.calendar$index", "example.calendar$index.Main")
            val info = pm.addActivityIfNotPresent(app).apply {
                exported = true
                enabled = true
                applicationInfo.enabled = true
                nonLocalizedLabel = title
            }
            pm.addOrUpdateActivity(info)
            pm.addIntentFilterForActivity(app, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            AppShortcut(app.flattenToString(), title)
        }
        val saved = mutableListOf<Pair<String, List<AppShortcut>>>()
        var opened: String? = null
        ui.setContent {
            CardDockTheme {
                AppGroupPicker("日常", { name, entries -> saved += name to entries; "day" },
                    onSaved = { opened = it }, onExisting = null, onClose = {})
            }
        }
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("quick_app_example.calendar1").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("quick_app_example.calendar1").performClick()
        ui.onNodeWithTag("quick_group_next").assertIsNotEnabled()
        val search = ui.onNodeWithTag("quick_group_search")
        search.performTextReplacement("没有这个应用")
        ui.onNodeWithText("没有找到应用").assertIsDisplayed()
        val bounds = ui.onNodeWithTag("quick_group_list").getUnclippedBoundsInRoot()
        search.performTextReplacement("日历")
        assertEquals(bounds, ui.onNodeWithTag("quick_group_list").getUnclippedBoundsInRoot())
        ui.onNodeWithTag("quick_app_example.calendar0").performClick()
        ui.onNodeWithTag("quick_group_next").performClick()
        ui.onNodeWithTag("quick_group_name").performTextReplacement("")
        ui.onNodeWithTag("quick_group_next").assertIsNotEnabled()
        ui.onNodeWithTag("quick_group_name").performTextReplacement("上班")
        assertTrue(saved.isEmpty())
        ui.onNodeWithTag("quick_group_next").performClick()
        ui.runOnIdle {
            assertEquals("day", opened)
            assertEquals(listOf("上班" to apps.reversed()), saved)
            assertNull(shadowOf(ui.activity).nextStartedActivity)
        }
    }

    @Config(application = com.life0423.carddock.CardDockApplication::class)
    @Test fun localModeReturnsToCardsWhileBackPreservesTheAccountEntryPoint() {
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        fun chooseLocal() {
            ui.onNodeWithText("继续在本机使用").assertIsEnabled().performScrollTo().performClick()
            ui.onNodeWithTag("tab_space").assertIsSelected()
            ui.onNodeWithTag("first_page").assertIsDisplayed()
        }
        ui.onNodeWithTag("tab_profile").performClick()
        ui.onNodeWithTag("shared_spaces").performScrollTo().performClick()
        val onlineBuild = com.life0423.carddock.BuildConfig.SERVICE_URL.isNotEmpty()
        if (onlineBuild) {
            ui.onNodeWithText("登录 / 注册").performClick()
            ui.onNodeWithTag("square_name").assertIsDisplayed()
            ui.onNodeWithContentDescription("返回").performClick()
            ui.onNodeWithText("登录 / 注册").performClick()
        } else ui.onNodeWithText("共享空间尚未开放").assertIsDisplayed()
        chooseLocal()
        ui.onNodeWithTag("tab_profile").performClick()
        ui.onNodeWithTag("square_account").performClick()
        ui.onNodeWithTag("square_endpoint").assertDoesNotExist()
        ui.onNodeWithContentDescription("返回").performClick()
        ui.onNodeWithTag("square_account").performClick()
        chooseLocal()
        assertTrue(events.toString(), events.isEmpty())
    }

    @Test fun offlineBuildDoesNotCollectPasswordsOrAskForAnAddress() {
        ui.activity.getSharedPreferences("square-main-v1", 0).edit().putString("endpoint", "https://old.invalid").commit()
        val client = SquareClient(ui.activity, serviceUrl = "")
        var closed = false
        ui.setContent { CardDockTheme { SquareAccount(client) { closed = true } } }
        ui.onNodeWithTag("square_name").assertDoesNotExist()
        ui.onNodeWithTag("square_password").assertDoesNotExist()
        ui.onNodeWithTag("square_endpoint").assertDoesNotExist()
        ui.onNodeWithTag("square_connect").assertDoesNotExist()
        ui.onNodeWithText("使用原账号登录").assertDoesNotExist()
        ui.onNodeWithText("账号服务尚未开放", substring = true).assertIsDisplayed()
        ui.onNodeWithText("继续在本机使用").assertIsEnabled().performClick()
        assertTrue(closed)
    }

    @Test fun unavailableMarketReturnsToLocalTemplatesWithoutAnySetup() {
        val client = SquareClient(ui.activity, serviceUrl = "")
        var closed = false
        ui.setContent { CardDockTheme {
            SquareMarket(client, emptyList(), emptyList(), {}, {}, { closed = true })
        } }
        ui.onNodeWithTag("square_endpoint").assertDoesNotExist()
        ui.onNodeWithText("模板广场尚未开放").assertIsDisplayed()
        ui.onNodeWithText("浏览本机模板").performClick()
        assertTrue(closed)
    }

    @Test fun managedLoginOpensDirectlyAndDoesNotExposeConfiguration() {
        val client = SquareClient(ui.activity, serviceUrl = "https://example.invalid")
        var local = false
        var closed = false
        ui.setContent { CardDockTheme {
            SquareAccount(client, onUseLocal = { local = true }) { closed = true }
        } }
        ui.onNodeWithTag("square_name").assertIsDisplayed()
        ui.onNodeWithTag("square_password").assertIsDisplayed()
        ui.onNodeWithText("登录卡坞").assertIsDisplayed()
        ui.onNodeWithText("注册").assertIsDisplayed()
        ui.onNodeWithTag("square_edit").assertDoesNotExist()
        ui.onNodeWithTag("square_endpoint").assertDoesNotExist()
        ui.onNodeWithText("example.invalid", substring = true).assertDoesNotExist()
        ui.onNodeWithText("继续在本机使用").performScrollTo().performClick()
        assertTrue(local && closed)
        assertNull(client.state.value.accountId)
    }

    @Test fun previousLoginRequiresDeliberateChoiceAndClearsEnteredCredentials() {
        ui.activity.getSharedPreferences("square-main-v1", 0).edit().putString("endpoint", "https://old.invalid").commit()
        val client = SquareClient(ui.activity, serviceUrl = "https://example.invalid")
        val restoration = StateRestorationTester(ui)
        restoration.setContent { CardDockTheme { SquareAccount(client) {} } }
        ui.onNodeWithText("old.invalid", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("square_name").performTextInput("新账号")
        ui.onNodeWithTag("square_password").performTextInput("only-for-new")
        ui.onNodeWithText("使用原账号登录").performScrollTo().performClick()
        ui.onNodeWithText("原账号 · old.invalid").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("注册").assertDoesNotExist()
        ui.onNodeWithText("新账号").assertDoesNotExist()
        ui.onNodeWithTag("square_name").performTextInput("旧账号")
        ui.onNodeWithTag("square_submit").assertIsNotEnabled()
        ui.onNodeWithTag("square_password").performTextInput("old-only")
        restoration.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("原账号 · old.invalid").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("旧账号").assertExists()
        ui.onNodeWithTag("square_submit").assertIsNotEnabled()
        ui.onNodeWithContentDescription("返回").performClick()
        ui.onNodeWithText("注册").assertIsDisplayed()
        ui.onNodeWithText("旧账号").assertDoesNotExist()
        assertEquals("https://example.invalid", client.state.value.endpoint)
    }

    @Test fun switchingFormsClearsPasswordsAndMismatchedSignupCannotLeaveDevice() {
        val client = SquareClient(ui.activity, serviceUrl = "https://example.invalid")
        ui.setContent { CardDockTheme { SquareAccount(client) {} } }
        ui.onNodeWithText("注册").performClick()
        ui.onNodeWithTag("square_name").performTextInput("练习")
        ui.onNodeWithTag("square_password").performTextInput("pass-for-test")
        ui.onNodeWithTag("square_repeat").performTextInput("different")
        ui.onNodeWithTag("square_submit").performScrollTo().performClick()
        ui.onNodeWithText("两次密码不一致，请核对").assertExists()
        ui.onNodeWithText("登录").performScrollTo().performClick()
        ui.onNodeWithTag("square_repeat").assertDoesNotExist()
        ui.onNodeWithTag("square_submit").assertIsNotEnabled()
        ui.onNodeWithTag("square_error").assertDoesNotExist()
        assertNull(client.state.value.accountId)
    }
}
