package com.life0423.carddock.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.life0423.carddock.core.model.RunInfo
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.session.CreationDraft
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

/** User-visible contracts and real 360 dp native renders, without app services. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CardDockUiTest {
    @get:Rule
    val compose = dockComposeRule()

    /** 同排长标题不撑高卡面，完整取件信息仍留在详情。 */
    @Test
    fun homeCardsKeepOneCaptionAndEqualRowBounds() {
        val initial = UiFixture.state(emptyList())
        val parcel = initial.cards.first()
        val delivery = initial.cards.last().copy(title = "这是一张标题很长仍然只占一行的外卖配送状态卡片")
        compose.setContent { CardDockApp(initial.copy(cards = listOf(parcel, delivery)), UiFixture.actions(mutableListOf())) }
        val left = compose.onNodeWithTag("preview_${parcel.id}").fetchSemanticsNode().boundsInRoot
        val right = compose.onNodeWithTag("preview_${delivery.id}").fetchSemanticsNode().boundsInRoot
        assertEquals(left.top, right.top, 1f)
        assertEquals(left.height, right.height, 1f)
        compose.onNodeWithText("2 件包裹").assertIsDisplayed()
        compose.onNodeWithText("配送途中").assertIsDisplayed()
        compose.onNodeWithText("8-26-1088", substring = true).assertDoesNotExist()
    }

    /** 从模板直接选文件，从可移植卡片的更多菜单单独保存规则。 */
    @Test
    fun ruleFileActionsLaunchTheMatchingDocumentPickers() {
        val catalog = TemplateCatalog.templates
        val card = UiFixture.card.copy(rule = catalog.first().rule)
        val state = UiFixture.state(catalog).copy(cards = listOf(card))
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        val host = org.robolectric.Shadows.shadowOf(compose.activity)
        compose.onNodeWithTag("tab_templates").performClick()
        compose.onNodeWithTag("import_rule").performClick()
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, host.nextStartedActivity.action)
        compose.onNodeWithTag("tab_space").performClick()
        compose.onNodeWithTag("preview_${card.id}").performClick()
        compose.onNodeWithTag("menu_${card.id}").performScrollTo().performClick()
        compose.onNodeWithText("导出规则").performClick()
        assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT, host.nextStartedActivity.action)
    }

    @Test
    fun creationAndPermissionEntryAreReachable() {
        var settingsOpened = false
        val templates = TemplateCatalog.templates + com.life0423.carddock.cainiaoEmptyTemplate
        compose.setContent { CardDockApp(UiFixture.state(templates), UiFixture.actions(mutableListOf()), openAccessibilitySettings = { settingsOpened = true }) }
        compose.onNodeWithTag("open_creator").performClick()
        compose.onNodeWithText("其他方式").performClick()
        compose.onNodeWithTag("create_card").performClick()
        compose.onNodeWithTag("tab_profile").performClick()
        compose.onNodeWithTag("profile_list").performScrollToNode(hasTestTag("accessibility_settings"))
        compose.captureScreen("06-native-settings")
        compose.onNodeWithTag("accessibility_settings").performClick()
        assertTrue(settingsOpened)
    }

    @Test
    fun navigationTemplatesAndResetDispatchExplicitActions() {
        val events = mutableListOf<String>()
        compose.setContent { CardDockApp(UiFixture.state(TemplateCatalog.templates), UiFixture.actions(events)) }

        compose.onNodeWithTag("tab_space").assertIsSelected()
        compose.onNodeWithTag("open_creator").assertIsDisplayed()
        compose.captureScreen("01-space")
        compose.onNodeWithTag("open_creator").performClick()

        compose.onNodeWithText("其他方式").performClick()
        compose.onNodeWithTag("create_card").performClick()
        compose.onNodeWithTag("tab_assistant").performClick()
        // 主对话内即可切换一级标签，无需先退到会话列表。
        compose.onNodeWithTag("card_chat_draft").assertIsDisplayed()
        listOf("space", "assistant", "templates", "profile").forEach {
            compose.onNodeWithTag("tab_$it").assertIsDisplayed()
        }
        compose.onNodeWithTag("tab_assistant").assertIsSelected()
        compose.onNodeWithTag("tab_templates").performClick().assertIsSelected()
        compose.onNodeWithText("导入规则").assertIsDisplayed()
        compose.captureScreen("02-templates")

        compose.onNodeWithTag("tab_profile").performClick().assertIsSelected()
        compose.captureScreen("04-profile")
        compose.onNodeWithTag("profile_list").performScrollToNode(hasTestTag("demo_settings"))
        compose.onNodeWithTag("demo_settings").performClick()
        compose.onNodeWithTag("profile_list")
            .performScrollToNode(hasTestTag("scenario_READ_FAILURE"))
        compose.onNodeWithTag("scenario_READ_FAILURE").performClick()
        compose.onNodeWithTag("profile_list").performScrollToNode(hasTestTag("reset_demo"))
        compose.onNodeWithTag("reset_demo").performClick()
        compose.onNodeWithTag("confirm_reset").assertIsDisplayed().performClick()

        assertEquals(listOf("open:blank", "scenario:READ_FAILURE", "reset"), events)
    }

    @Test
    fun creatorOnlyShowsOrderFieldsAfterChoosingMeituan() {
        val state = UiFixture.state(TemplateCatalog.templates).copy(draft = CreationDraft())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }

        compose.onNodeWithTag("creator_prompt").assertIsDisplayed()
        compose.onNodeWithTag("creator_trial").assertIsNotEnabled()
        compose.onNodeWithTag("creator_title").assertDoesNotExist()
        compose.onNodeWithTag("creator_save").assertDoesNotExist()
        compose.onNodeWithTag("meituan_number").assertDoesNotExist()
        compose.onNodeWithTag("creator_templates").performClick()
        compose.onNodeWithTag("creator_meituan").performClick()
        compose.onNodeWithTag("creator_prompt").assertDoesNotExist()
        compose.onNodeWithTag("meituan_number").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("meituan_route").assertDoesNotExist()
        compose.onNodeWithText("填写路由编号（选填）").performScrollTo().performClick()
        compose.onNodeWithTag("meituan_route").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun creatorRequiresVerifiedPreviewAndSupportsRevalidationAfterTakeover() {
        val events = mutableListOf<String>()
        val express = TemplateCatalog.templates.first { it.id == "express-pickup" }
        val draft = CreationDraft(
            prompt = express.examplePrompt,
            title = "我的待取快递",
            template = express,
            phase = RunPhase.NEEDS_USER,
            message = "模拟页面需要确认后继续。",
        )
        val state = mutableStateOf(UiFixture.state(TemplateCatalog.templates).copy(draft = draft))
        compose.setContent { CardDockApp(state.value, UiFixture.actions(events)) }

        compose.onNodeWithTag("creator_save").assertDoesNotExist()
        compose.onNodeWithTag("creator_title").assertDoesNotExist()
        compose.onNodeWithText("完成操作后重新试运行").performClick()
        assertEquals(listOf("trial"), events)

        compose.runOnIdle { state.value = state.value.copy(draft = draft.copy(phase = RunPhase.RUNNING)) }
        compose.onNodeWithTag("creator_prompt").assertIsNotEnabled()
        compose.onNodeWithTag("creator_trial").assertIsNotEnabled()
        compose.onNodeWithTag("creator_save").assertDoesNotExist()

        compose.runOnIdle {
            state.value = state.value.copy(
                draft = draft.copy(
                    phase = RunPhase.SUCCEEDED,
                    preview = UiFixture.snapshot,
                    message = "试运行通过，已核验对象与必需字段。",
                ),
            )
        }
        compose.onNodeWithTag("creator_save").assertIsEnabled()
        compose.onNodeWithTag("creator_trial").assertDoesNotExist()
        compose.onNodeWithText("保存后，刷新会直接运行已核验的规则。").performScrollTo()
        compose.captureScreen("03-create-preview")
        compose.onNodeWithTag("creator_save").performClick()
        assertEquals(listOf("trial", "save"), events)
    }

    @Test
    fun cardSupportsRefreshCancellationTakeoverAndConfirmedRemoval() {
        val events = mutableListOf<String>()
        val state = mutableStateOf(UiFixture.state(TemplateCatalog.templates).copy(cards = listOf(UiFixture.card)))
        compose.setContent { CardDockApp(state.value, UiFixture.actions(events)) }

        compose.onNodeWithTag("preview_express-card").performClick()
        compose.onNodeWithTag("refresh_express-card").performClick()

        compose.runOnIdle {
            state.value = state.value.copy(
                cards = listOf(UiFixture.card.copy(run = RunInfo("run", RunPhase.RUNNING))),
            )
        }
        compose.onNodeWithTag("cancel_express-card").performScrollTo()
        compose.onNodeWithTag("cancel_express-card").performClick()

        compose.runOnIdle {
            state.value = state.value.copy(
                cards = listOf(UiFixture.card.copy(run = RunInfo("run", RunPhase.NEEDS_USER))),
            )
        }
        compose.onNodeWithTag("resume_express-card").performScrollTo()
        compose.onNodeWithTag("resume_express-card").performClick()
        compose.onNodeWithTag("menu_express-card").performScrollTo()
        compose.onNodeWithTag("menu_express-card").performClick()
        compose.onNodeWithTag("remove_express-card").performClick()
        compose.onNodeWithTag("confirm_remove_express-card").assertIsDisplayed().performClick()

        assertEquals(
            listOf("refresh:express-card", "cancel:express-card", "resume:express-card", "delete:express-card"),
            events,
        )
    }
}
