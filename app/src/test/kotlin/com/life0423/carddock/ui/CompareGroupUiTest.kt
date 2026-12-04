package com.life0423.carddock.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performTextInput
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.demo.TemplateCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 检查真实 Compose 路由与动作派发；领域提交结果由固定状态输入，不复制分组算法。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CompareGroupUiTest {
    @get:Rule
    val compose = dockComposeRule()

    private val base = UiFixture.state(TemplateCatalog.templates).let {
        it.copy(cards = it.cards + UiFixture.card.copy(id = "travel-card", title = "周末行程", kind = TemplateKind.TRAVEL))
    }
    private val group = CompareGroup("weekend", "今天怎么安排", base.cards.map { it.id })

    @Test
    fun groupEditorRequiresNameAndTwoCardsAndWaitsForSavedState() {
        val events = mutableListOf<String>()
        val state = mutableStateOf(base)
        var savedId = ""
        val actions = UiFixture.actions(events).let { fixture ->
            fixture.copy(createBoard = { id, name, ids -> savedId = id; fixture.createBoard(id, name, ids) })
        }
        compose.setContent { CardDockApp(state.value, actions) }

        compose.onNodeWithText("看板").performClick()
        compose.onNodeWithText("新建看板").performClick()
        compose.onNodeWithTag("compare_selected").assertIsNotEnabled()
        compose.onNodeWithTag("select_express-card").performClick()
        compose.onNodeWithTag("compare_selected").assertIsNotEnabled()
        compose.onNodeWithTag("select_delivery-card").performClick()
        compose.onNodeWithTag("compare_selected").performClick()
        compose.onNodeWithText("字段对比").assertDoesNotExist()
        compose.onNodeWithText("保存为看板").performClick()
        compose.onNodeWithTag("save_group").assertIsNotEnabled()
        compose.onNodeWithTag("group_name").performTextInput("今日对比")
        compose.onNodeWithTag("save_group").assertIsEnabled().performClick()
        assertEquals(listOf("group:create:今日对比:express-card, delivery-card"), events)
        // 点击并不代表提交成功：领域尚未回传新组时表单仍在，输入不会丢失。
        compose.onNodeWithTag("group_name").assertTextContains("今日对比")
        compose.runOnIdle {
            state.value = base.copy(groups = listOf(CompareGroup(savedId, "今日对比", listOf("express-card", "delivery-card"))))
        }
        compose.onNodeWithTag("group_name").assertDoesNotExist()
        compose.onNodeWithTag("member_delivery-card").assertIsDisplayed()
        compose.onNodeWithTag("preview_back").performClick()
        compose.onNodeWithTag("board_${savedId}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("卡片").performClick()
        compose.onNodeWithTag("preview_express-card").assertExists()
        compose.onNodeWithTag("preview_delivery-card").assertExists()
        compose.captureScreen("07-comparison-feed")
    }

    @Test
    fun memberSwitchExpandReturnRemoveAndDissolveKeepValidRoutes() {
        val events = mutableListOf<String>()
        val state = mutableStateOf(base.copy(groups = listOf(group)))
        compose.setContent { CardDockApp(state.value, UiFixture.actions(events)) }

        compose.onNodeWithTag("preview_weekend").performClick()
        compose.onNodeWithTag("member_delivery-card").performClick()
        compose.onNodeWithTag("card_delivery-card").assertIsDisplayed()
        assertTrue("打开或切换成员不能自行刷新", events.isEmpty())
        compose.captureScreen("08-comparison-members")
        compose.onNodeWithTag("member_delivery-card").assertDoesNotExist()
        compose.onNodeWithTag("refresh_delivery-card").performScrollTo().performClick()
        compose.onNodeWithTag("preview_back").performClick()
        compose.onNodeWithTag("member_delivery-card").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("manage_group").performClick()

        compose.onNodeWithTag("ungroup_delivery-card").performScrollTo().performClick()
        assertEquals(listOf("refresh:delivery-card", "group:remove:weekend:delivery-card"), events)
        compose.runOnIdle {
            state.value = base.copy(
                cards = listOf(base.cards[0], base.cards[2], base.cards[1]),
                groups = listOf(group.copy(memberCardIds = listOf("express-card", "travel-card"))),
            )
        }
        compose.onNodeWithTag("ungroup_delivery-card").assertDoesNotExist()
        compose.onNodeWithTag("ungroup_express-card").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("dissolve_group").performScrollTo().performClick()
        compose.onNodeWithTag("confirm_dissolve").performClick()
        assertEquals("group:dissolve:weekend", events.last())
        compose.runOnIdle { state.value = state.value.copy(groups = emptyList()) }
        compose.onNodeWithTag("preview_back").assertDoesNotExist()
        compose.onNodeWithTag("preview_weekend").assertDoesNotExist()
        compose.onNodeWithTag("preview_express-card").assertExists()
        compose.onNodeWithTag("preview_delivery-card").assertExists()
        compose.onNodeWithTag("preview_travel-card").assertExists()
    }

    @Test
    fun categorySearchUsesCurrentCardMembership() {
        val state = mutableStateOf(base.copy(cards = base.cards.map {
            if (it.id == "delivery-card") it.copy(category = "续测资料分类") else it
        }))
        compose.setContent { CardDockApp(state.value, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithText("搜索卡片").performClick()
        compose.onNodeWithTag("space_search").performTextInput("资料")
        compose.onNodeWithTag("preview_delivery-card").assertIsDisplayed()
        compose.onNodeWithTag("preview_express-card").assertDoesNotExist()
        compose.runOnIdle {
            state.value = state.value.copy(cards = state.value.cards.map { it.copy(category = null) })
        }
        compose.onNodeWithText("没有匹配的卡片").assertIsDisplayed()
    }

    @Test
    fun closingSearchRestoresToolbarAndKeepsSelectedCategory() {
        // 已有分类可能与汇总项同名，仍应能单独选择和恢复。
        val cards = base.cards.map { if (it.id == "delivery-card") it.copy(category = "全部分类") else it }
        compose.setContent { CardDockApp(base.copy(cards = cards), UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("category_filter").assertTextContains("全部分类").performClick()
        compose.onNodeWithText("分类「全部分类」").performClick()
        // 分别点击放大镜一侧和右侧留白，两个位置都应打开同一个输入框。
        compose.onNodeWithText("搜索卡片").performTouchInput { click(percentOffset(0.12f, 0.5f)) }
        compose.onNodeWithTag("space_search").assertIsFocused()
        compose.onNodeWithContentDescription("关闭搜索").performClick()
        compose.onNodeWithText("搜索卡片").performTouchInput { click(percentOffset(0.92f, 0.5f)) }
        compose.onNodeWithTag("space_search").assertIsFocused()
        compose.onNodeWithTag("open_creator").assertDoesNotExist()
        compose.onNodeWithTag("space_search").performTextInput("没有这个标题")
        compose.onNodeWithText("没有匹配的卡片").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭搜索").performClick()
        compose.onNodeWithTag("category_filter").assertTextContains("分类「全部分类」")
        compose.onNodeWithTag("open_creator").assertIsDisplayed()
        compose.onNodeWithTag("preview_delivery-card").assertIsDisplayed()
        compose.onNodeWithTag("preview_express-card").assertDoesNotExist()
    }

    @Test
    fun memberSearchShowsOneGroupAndReturningPreservesFilters() {
        val events = mutableListOf<String>()
        compose.setContent { CardDockApp(base.copy(groups = listOf(group)), UiFixture.actions(events)) }

        compose.onNodeWithText("搜索卡片").performClick()
        compose.onNodeWithTag("space_search").performTextInput("午餐")
        compose.onNodeWithTag("preview_weekend").assertIsDisplayed()
        compose.onNodeWithTag("preview_delivery-card").assertExists()
        compose.onNodeWithTag("preview_weekend").performClick()
        compose.onNodeWithTag("preview_back").performClick()
        compose.onNodeWithTag("space_search").assertTextContains("午餐")
        compose.onNodeWithTag("preview_weekend").assertIsDisplayed()
        assertTrue(events.isEmpty())
    }

    @Test
    fun returningToTheSameComparisonKeepsItsGoal() {
        val monitorA = UiFixture.card.copy(title = "显示器 A", snapshot = UiFixture.snapshot.copy(fields = listOf(
            FieldValue("price", "官网标价", "¥2,499"), FieldValue("size", "尺寸", "27 英寸"), FieldValue("refresh", "刷新率", "144 Hz"))))
        val monitorB = monitorA.copy(id = "travel-card", title = "显示器 B", snapshot = UiFixture.snapshot.copy(fields = listOf(
            FieldValue("price", "官网标价", "¥2,899"), FieldValue("size", "尺寸", "27 英寸"))))
        compose.setContent { CardDockApp(base.copy(cards = listOf(monitorA, monitorB)), UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("open_creator").performClick()
        compose.onNodeWithText("其他方式").performClick()
        compose.onNodeWithTag("create_group").performClick()
        compose.onNodeWithTag("select_express-card").performClick()
        compose.onNodeWithTag("select_travel-card").performClick()
        compose.onNodeWithTag("compare_selected").performClick()
        compose.onNodeWithText("字段对比").performClick()
        compose.onNodeWithText("暂无数据").performScrollTo().assertIsDisplayed()
        compose.captureScreen("board-shared-fields")
        compose.onNodeWithText("按目标对比").performScrollTo().performClick()
        compose.onNodeWithTag("compare_goal").performTextInput("今天能用哪个")
        compose.onNodeWithTag("preview_back").performClick()
        compose.onNodeWithTag("compare_selected").performClick()
        compose.onNodeWithTag("compare_goal").assertTextContains("今天能用哪个")
    }
}
