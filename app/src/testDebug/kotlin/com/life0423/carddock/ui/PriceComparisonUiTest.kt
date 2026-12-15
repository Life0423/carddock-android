package com.life0423.carddock.ui

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.demo.TemplateCatalog
import com.life0423.carddock.platform.embedding.CardActivityHost
import com.life0423.carddock.platform.routes.PageRouteActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 手动记录不得触发读屏、启动第三方应用、调用模型或计入卡片使用。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PriceComparisonUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val events = mutableListOf<String>()
    private val members = listOf("甲店", "乙店", "丙店").mapIndexed { i, title ->
        CardRecord("shop$i", title, page = PageTarget(null, 0L, controlActivity = "example.shop$i/.Main"))
    }
    private val group = CompareGroup("food", "午饭", members.map { it.id })

    @Test fun removalExplainsOnlyTheGroupsThatWillDissolve() {
        val pair = CompareGroup("pair", "工作餐", members.take(2).map { it.id })
        val other = CompareGroup("other", "晚餐", members.drop(1).map { it.id })
        ui.setContent {
            CompositionLocalProvider(LocalCardGroups provides listOf(group, pair, other)) {
                androidx.compose.material3.Text(cardRemovalMessage(members.first()))
            }
        }
        ui.onNodeWithText("「工作餐」将解散", substring = true).assertIsDisplayed()
        ui.onNodeWithText("午饭", substring = true).assertDoesNotExist()
        ui.onNodeWithText("晚餐", substring = true).assertDoesNotExist()
    }

    private fun start() {
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = members, groups = listOf(group))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        // 首帧封面异步解码，等实际封面显示后再触发共享元素转场。
        ui.waitUntil(5000) {
            ui.onAllNodesWithTag("paper_art_Meal", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithTag("cover_shop1").performClick()
        ui.onNodeWithTag("group_destination").assertIsDisplayed()
        ui.onNodeWithTag("group_prices").assertDoesNotExist()
        ui.onNodeWithTag("group_compare_options").performClick()
        ui.onNodeWithTag("group_prices").performClick()
    }

    private fun edit(index: Int, price: String) {
        ui.onNodeWithTag("price_shop$index").performScrollTo().performClick()
        ui.onNodeWithTag("price_input").performTextReplacement(price)
    }

    @Test fun offersAreManualRevisableAndReopenWithTheNewlySelectedSource() {
        start()
        edit(0, "19.125")
        ui.onNodeWithTag("price_save").assertIsNotEnabled()
        ui.onNodeWithTag("price_input").performTextReplacement("19.12")
        ui.onNodeWithTag("price_input").performImeAction()
        ui.onNodeWithText("已记最低").assertDoesNotExist()
        edit(1, "20")
        ui.onNodeWithTag("price_save").performClick()
        ui.onNodeWithText("贵 ¥0.88").assertExists()
        ui.onNodeWithText("已记最低").assertExists()
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("cover_shop2").performClick()
        ui.onNodeWithTag("member_shop2").assertIsSelected()
        ui.onNodeWithText("¥19.12").assertExists()
        edit(1, "19.12")
        ui.onNodeWithTag("price_save").performClick()
        ui.onAllNodesWithText("并列最低").assertCountEquals(2)
        ui.runOnIdle {
            assertEquals(2, PriceBook(ui.activity).read(group.id).size)
            assertNull(shadowOf(ui.activity).nextStartedActivity)
            assertEquals(0, CardAlbum(ui.activity).entry("shop0").days)
            assertTrue(events.toString(), events.isEmpty())
        }
    }

    @Test fun cancelAndClearOnlyAffectThisRoundAfterConfirmation() {
        start()
        edit(1, "0")
        ui.onNodeWithTag("price_save").performClick()
        edit(1, "123")
        ui.onNodeWithTag("price_cancel").performClick()
        ui.onNodeWithText("¥0.00").assertExists()
        ui.onNodeWithTag("price_reset").performScrollTo().performClick()
        ui.onNodeWithText("保留记录").performClick()
        ui.onNodeWithText("¥0.00").assertExists()
        ui.onNodeWithTag("price_reset").performScrollTo().performClick()
        ui.onNodeWithTag("price_reset_confirm").performClick()
        ui.onNodeWithText("¥0.00").assertDoesNotExist()
        assertTrue(PriceBook(ui.activity).read(group.id).isEmpty())
        ui.onNodeWithTag("member_shop1").assertIsSelected()
        assertTrue(events.isEmpty())
    }

    @Test
    @Config(sdk = [28])
    fun olderAndroidKeepsManualNotesAndOpensTheCardWithoutAskingForSplitScreen() {
        start()
        ui.onNodeWithTag("group_alongside").assertDoesNotExist()
        edit(0, "19.05")
        ui.onNodeWithTag("price_save").performClick()
        ui.onNodeWithTag("price_open_shop2").performScrollTo().performClick()
        ui.waitForIdle()
        val host = shadowOf(ui.activity).nextStartedActivity
        assertEquals(CardActivityHost::class.java.name, host.component?.className)
        assertEquals(0, host.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        assertEquals(1905, PriceBook(ui.activity).read(group.id).getValue("shop0").cents)
    }

    @Test fun changingARecordedPageDefersItsQuoteAndRestoresItOnlyAfterConfirmation() {
        val old = PageRoute("example.shop0", "商店", emptyList(), "商品甲")
        val before = members[0].copy(page = members[0].page!!.copy(route = old))
        val current = before.copy(page = before.page!!.copy(route = old.copy(targetLabel = "商品乙")))
        assertQuoteRequiresConfirmation(before, current)
    }

    @Test fun changingOnlyTheSharedWebProductQueryRequiresPriceConfirmation() {
        val before = members[0].copy(
            page = PageTarget("https://example.org/item?sku=tea-a", 10),
            cloud = CloudCardKey("shared", "tea"),
        )
        val current = before.copy(page = PageTarget("https://example.org/item?sku=tea-b", 10))
        assertQuoteRequiresConfirmation(before, current)
    }

    private fun assertQuoteRequiresConfirmation(before: CardRecord, current: CardRecord) {
        val notes = mapOf("shop0" to PriceNote(1500, 500, before.priceDestination()), "shop1" to PriceNote(2000, 600))
        PriceBook(ui.activity).save(group.id, notes)
        val state = UiFixture.state(emptyList()).copy(cards = listOf(current) + members.drop(1), groups = listOf(group))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("resume_prices_food").assertTextContains("已记 1/3")
            .assertTextContains("1 笔待确认").performScrollTo().performClick()
        ui.onNodeWithTag("member_shop0").assertIsSelected()
        ui.onNodeWithText("已记最低").assertDoesNotExist()
        ui.onNodeWithTag("price_shop0").assertTextContains("待确认").performScrollTo().performClick()
        ui.onNodeWithTag("price_input").assertTextContains("15.00")
        ui.onNodeWithTag("price_cancel").performClick()
        assertEquals(notes, PriceBook(ui.activity).read(group.id))
        ui.onNodeWithTag("price_shop0").performClick()
        ui.onNodeWithText("确认价格").performClick()
        ui.onNodeWithText("已记最低").assertExists()
        ui.onNodeWithText("贵 ¥5.00").assertExists()
        assertEquals(current.priceDestination(), PriceBook(ui.activity).read(group.id).getValue("shop0").destination)
        assertTrue(events.isEmpty())
    }

    @Test fun priceSourceOpensACardAndMakesItTheNewFocusBeforeExplicitSplit() {
        start()
        ui.onNodeWithTag("price_open_shop2").performScrollTo().performClick()
        ui.waitForIdle()
        val host = shadowOf(ui.activity).nextStartedActivity
        assertEquals(CardActivityHost::class.java.name, host.component?.className)
        assertEquals(0, host.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        ui.onNodeWithTag("member_shop2").assertIsSelected()
        ui.onNodeWithTag("group_alongside").performClick()
        val launched = shadowOf(ui.activity).nextStartedActivity
        assertEquals("example.shop2", launched.component?.packageName)
        assertTrue(launched.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT != 0)
        assertTrue(launched.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals(0, launched.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        assertTrue(PriceBook(ui.activity).read(group.id).isEmpty())
        assertEquals(0, CardAlbum(ui.activity).entry("shop2").days)
        assertTrue(events.isEmpty())
    }

    @Test fun groupCanLaunchTheFocusedSourceAlongsideWithoutStartingAnAccessibilityFlow() {
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = members, groups = listOf(group))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_shop2").performClick()
        ui.onNodeWithTag("group_alongside").performClick()
        val launch = shadowOf(ui.activity).nextStartedActivity
        assertEquals("example.shop2", launch.component?.packageName)
        assertTrue(launch.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT != 0)
        assertTrue(events.isEmpty())
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-port-xxhdpi")
    fun enlargedGroupNameStillFitsBesideBothActions() {
        val title = "Calendar · Clock"
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = members, groups = listOf(group.copy(name = title)))
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.35f)) {
                CardDockApp(state, UiFixture.actions(events))
            }
        }
        ui.onNodeWithTag("cover_shop0").performClick()
        ui.onNodeWithTag("group_alongside").assertIsDisplayed().assertTextContains("并排")
        ui.onNodeWithTag("manage_group").assertIsDisplayed()
        ui.onNode(hasText(title) and hasAnyAncestor(hasTestTag("preview_handle")), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { read ->
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(read(layouts))
                val layout = layouts.single()
                assertFalse(layout.hasVisualOverflow)
                assertFalse((0 until layout.lineCount).any { layout.isLineEllipsized(it) })
            }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h540dp-port-xxhdpi")
    fun openingPricesRevealsTheRowsBelowTheDeckOnShortScreens() {
        val state = UiFixture.state(emptyList()).copy(cards = members, groups = listOf(group))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_shop0").performClick()
        ui.onNodeWithTag("group_compare_options").performScrollTo().performClick()
        ui.onNodeWithTag("group_prices").performClick()
        ui.onNodeWithTag("price_shop0").assertIsDisplayed()
        val last = ui.onNodeWithTag("price_shop2").getUnclippedBoundsInRoot()
        val screen = ui.onRoot().getUnclippedBoundsInRoot()
        assertTrue("记价入口底部 ${last.bottom} 超出屏幕 ${screen.bottom}", last.bottom <= screen.bottom)
        ui.onNodeWithTag("price_shop2").performClick()
        ui.onNodeWithTag("price_input").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h560dp-port-xxhdpi")
    fun deckResumesOnlyRealNotesOnTheFirstMissingSourceAndHidesTheirValues() {
        val state = UiFixture.state(emptyList()).copy(cards = members, groups = listOf(group.copy(name = "今天吃什么")))
        val notes = mapOf("shop0" to PriceNote(1950, 1500L), "shop2" to PriceNote(2330, 2500L))
        PriceBook(ui.activity).save(group.id, notes)
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        val resume = ui.onNodeWithTag("resume_prices_food")
        resume.assertIsDisplayed().assertTextContains("继续比价").assertTextContains("已记 2/3")
        ui.onNodeWithText("¥19.50").assertDoesNotExist()
        resume.performClick()
        ui.onNodeWithTag("member_shop1").assertIsSelected()
        ui.onNodeWithTag("price_shop1").assertIsDisplayed()
        ui.onNodeWithText("¥19.50").assertIsDisplayed()
        ui.onNodeWithTag("price_reset").performClick()
        ui.onNodeWithTag("price_reset_confirm").performClick()
        ui.onNodeWithTag("preview_back").performClick()
        resume.assertDoesNotExist()
        ui.onNodeWithTag("cover_shop2").performClick()
        ui.onNodeWithTag("member_shop2").assertIsSelected()
        assertTrue(events.isEmpty())
    }

    @Test
    @Config(qualifiers = "zh-rCN-w360dp-h320dp-land-xxhdpi")
    fun continuingInSplitScreenBringsTheMissingFifthOfferIntoView() {
        shadowOf(ui.activity).setInMultiWindowMode(true)
        val stores = (0..4).map { index ->
            members.first().copy(id = "shop$index", title = "商家$index")
        }
        val five = group.copy(memberCardIds = stores.map { it.id })
        val state = UiFixture.state(emptyList()).copy(cards = stores, groups = listOf(five))
        PriceBook(ui.activity).save(group.id, stores.take(4).associate { it.id to PriceNote(2000, 1000L) })
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("resume_prices_food").performScrollTo().performClick()
        val missing = ui.onNodeWithTag("price_shop4")
        val row = missing.getUnclippedBoundsInRoot()
        val screen = ui.onRoot().getUnclippedBoundsInRoot()
        assertTrue("最后一笔 ${row.bottom} 超出分屏 ${screen.bottom}", row.bottom <= screen.bottom)
        missing.assertIsDisplayed().performClick()
        ui.onNodeWithTag("price_input").assertIsDisplayed()
    }

    @Test fun typingInAnotherWindowCannotFocusAnAdjacentCardBehindIt() {
        val active = mutableStateOf(true)
        val state = UiFixture.state(emptyList()).copy(cards = members, groups = listOf(group))
        ui.setContent {
            val window = object : WindowInfo by LocalWindowInfo.current {
                override val isWindowFocused get() = active.value
            }
            val input = object : InputModeManager by LocalInputModeManager.current {
                override val inputMode = InputMode.Keyboard
            }
            CompositionLocalProvider(LocalWindowInfo provides window, LocalInputModeManager provides input) {
                CardDockApp(state, UiFixture.actions(events))
            }
        }
        ui.onNodeWithTag("cover_shop2").performClick()
        ui.onNodeWithTag("member_shop2").assertIsSelected()
        ui.runOnIdle { active.value = false }
        ui.onNodeWithTag("focus_shop1").performSemanticsAction(SemanticsActions.RequestFocus) { assertFalse(it()) }
        ui.onNodeWithTag("member_shop2").assertIsSelected()
        ui.runOnIdle { active.value = true }
        ui.onNodeWithTag("focus_shop1").performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
    }

    @Test fun compactGroupSwipesOnlySelectAndTapsRequestAnAdjacentWindow() {
        shadowOf(ui.activity).setInMultiWindowMode(true)
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = members, groups = listOf(group))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_shop0").performClick()
        ui.onNodeWithTag("deck_pages").assertDoesNotExist()
        ui.onNodeWithTag("deck_rail").performTouchInput { swipeRight() }
        ui.onNodeWithTag("member_shop2").assertIsSelected()
        assertNull(shadowOf(ui.activity).nextStartedActivity)
        ui.onNodeWithTag("member_shop1").performClick()
        assertEquals("example.shop1", shadowOf(ui.activity).nextStartedActivity.component?.packageName)
        ui.onNodeWithTag("member_shop1").assertIsSelected()
        ui.onNodeWithTag("group_compare_options").performClick()
        ui.onNodeWithTag("group_prices").performClick()
        ui.onNodeWithTag("deck_rail").assertDoesNotExist()
        ui.onNodeWithTag("price_shop1").assertIsDisplayed()
        ui.onNodeWithTag("price_open_shop2").performScrollTo().performClick()
        assertEquals("example.shop2", shadowOf(ui.activity).nextStartedActivity.component?.packageName)
        ui.onNodeWithTag("compact_close_prices").performClick()
        ui.onNodeWithTag("member_shop2").assertIsSelected()
    }

    @Test fun oneStoreWithTwoShortcutsKeepsThePageToolsUpFront() {
        val cards = members.take(2).mapIndexed { index, card ->
            card.copy(page = PageTarget(null, 0, controlActivity = "com.jingdong.app.mall/.Entry$index"))
        }
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = cards,
            groups = listOf(group.copy(memberCardIds = cards.map { it.id })))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_shop0").performClick()
        ui.onNodeWithTag("group_destination").assertIsDisplayed()
        ui.onNodeWithTag("group_prices").assertDoesNotExist()
    }

    @Test fun removingAnUnpricedMemberOfAPairProtectsTheOtherMembersQuote() {
        val pair = group.copy(memberCardIds = group.memberCardIds.take(2))
        val book = PriceBook(ui.activity)
        val notes = mapOf("shop1" to PriceNote(1234, 5L))
        book.save(pair.id, notes)
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = members.take(2), groups = listOf(pair))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_shop0").performClick()
        ui.onNodeWithTag("manage_group").performClick()
        ui.onNodeWithTag("ungroup_shop0").performClick()
        ui.onNodeWithText("卡组会解散", substring = true).assertIsDisplayed()
        ui.onNodeWithText("清除 1 笔比价记录", substring = true).assertIsDisplayed()
        ui.onNodeWithText("保留").performClick()
        ui.onNodeWithTag("dissolve_group").performClick()
        ui.onNodeWithText("清除 1 笔比价记录", substring = true).assertIsDisplayed()
        ui.onNodeWithText("保留").performClick()
        ui.runOnIdle {
            assertEquals(notes, book.read(pair.id))
            assertTrue(events.toString(), events.isEmpty())
        }
        ui.onNodeWithTag("ungroup_shop0").performClick()
        ui.onNodeWithTag("confirm_ungroup").performClick()
        ui.runOnIdle { assertEquals(listOf("group:remove:food:shop0"), events) }
    }

    @Test fun sortingIsReversibleAndKeepsTheFocusedMemberAndRecordedPrices() {
        val model = mutableStateOf(UiFixture.state(emptyList()).copy(cards = members, groups = listOf(group)))
        val notes = mapOf("shop1" to PriceNote(1830, 10L))
        val book = PriceBook(ui.activity).apply { save(group.id, notes) }
        var writes = 0
        val actions = UiFixture.actions(events).copy(reorderGroup = { id, order ->
            assertEquals(group.id, id)
            writes++
            if (writes > 1) {
                model.value = model.value.copy(groups = listOf(group.copy(memberCardIds = order)))
            }
            writes > 1
        })
        ui.setContent { CardDockApp(model.value, actions) }
        ui.onNodeWithTag("cover_shop1").performClick()
        ui.onNodeWithTag("manage_group").performClick()
        val save = ui.onNodeWithTag("save_group_order")
        val sort = ui.onNodeWithTag("sort_members")
        val up = ui.onNodeWithContentDescription("上移乙店")
        sort.performClick()
        save.assertIsNotEnabled()
        up.performClick()
        up.assertIsNotEnabled()
        ui.onNodeWithText("取消").performClick()
        assertEquals(0, writes)
        sort.performClick()
        up.assertIsEnabled().performClick()
        save.performClick()
        ui.onNodeWithText("顺序未保存，请重试").assertIsDisplayed()
        assertEquals(group, model.value.groups.single())
        save.performClick()
        save.assertDoesNotExist()
        assertEquals(listOf("shop1", "shop0", "shop2"), model.value.groups.single().memberCardIds)
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("member_shop1").assertIsSelected()
        ui.onNodeWithText("¥18.30").performScrollTo().assertIsDisplayed()
        assertEquals(notes, book.read(group.id))
        assertTrue(events.isEmpty())
    }

    @Test fun splitScreenRetainsTheSelectedCardAfterTheMemberBeforeItLeaves() {
        shadowOf(ui.activity).setInMultiWindowMode(true)
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = members, groups = listOf(group))
        val model = mutableStateOf(state)
        ui.setContent { CardDockApp(model.value, UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_shop2").performClick()
        ui.onNodeWithTag("manage_group").performClick()
        ui.onNodeWithTag("ungroup_shop0").performClick()
        ui.runOnIdle {
            assertEquals(listOf("group:remove:food:shop0"), events)
            model.value = state.copy(groups = listOf(group.copy(memberCardIds = listOf("shop1", "shop2"))))
        }
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("member_shop2").assertIsSelected()
        ui.onNodeWithTag("group_destination").performClick()
        ui.waitForIdle()
        assertEquals("example.shop2", shadowOf(ui.activity).nextStartedActivity.getStringExtra(Intent.EXTRA_PACKAGE_NAME))
    }

    @Test fun comingBackFromComparisonKeepsAnEmptyRoundOpen() {
        start()
        ui.onNodeWithTag("group_compare_goal").performClick()
        ui.onNodeWithTag("price_shop1").assertDoesNotExist()
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("price_shop1").assertExists()
    }

    @Test fun returningFromAssistantDoesNotReopenACollapsedRoundInSplitScreen() {
        shadowOf(ui.activity).setInMultiWindowMode(true)
        PriceBook(ui.activity).save(group.id, mapOf("shop1" to PriceNote(1212, 5L)))
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = members, groups = listOf(group))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_shop1").performClick()
        ui.onNodeWithTag("compact_close_prices").performClick()
        ui.onNodeWithTag("group_compare_options").performClick()
        ui.onNodeWithTag("group_compare_goal").performClick()
        ui.onNodeWithTag("deck_rail").assertDoesNotExist()
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("member_shop1").assertIsSelected()
        ui.onNodeWithTag("group_destination").assertIsDisplayed()
    }

    @Test fun shoppingGroupSurfacesPriceToolButStillOpensASavedDestinationThroughTheCard() {
        val route = PageRoute("com.taobao.taobao", "淘宝", emptyList(), "闪购", secondLabel = "附近")
        val cards = listOf(
            members[0].copy(page = PageTarget(null, 0, route, controlActivity = "com.taobao.taobao/.Main")),
            members[1].copy(page = PageTarget(null, 0, controlActivity = "com.jingdong.app.mall/.Home")),
        )
        val state = UiFixture.state(TemplateCatalog.templates).copy(cards = cards,
            groups = listOf(group.copy(memberCardIds = cards.map { it.id })))
        ui.setContent { CardDockApp(state, UiFixture.actions(events)) }
        ui.onNodeWithTag("cover_shop0").performClick()
        ui.onNodeWithTag("group_prices").assertIsDisplayed().performClick()
        ui.onNodeWithTag("price_open_shop0").performScrollTo().performClick()
        ui.waitForIdle()
        val host = shadowOf(ui.activity).nextStartedActivity
        assertEquals(CardActivityHost::class.java.name, host.component?.className)
        assertTrue(host.hasExtra(PageRouteActivity.ROUTE))
        assertEquals(0, host.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
    }
}
