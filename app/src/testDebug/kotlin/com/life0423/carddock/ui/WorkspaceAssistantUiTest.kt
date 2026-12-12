package com.life0423.carddock.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.life0423.carddock.ai.ModelConfig
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.ai.WorkspaceProposal
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.meituanOrderTemplate
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.MeituanOrderTarget
import com.life0423.carddock.ui.theme.CardDockTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class WorkspaceAssistantUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun firstMainChatOpensTheTemplateCatalogWithoutAModel() {
        val state = UiFixture.state(emptyList()).copy(cards = emptyList(), groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("tab_templates").performClick()
        compose.onNodeWithContentDescription("模板操作").performClick()
        compose.onNodeWithText("规则文件").performClick()
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithText("卡坞助手").assertIsDisplayed()
        compose.onNodeWithText("从模板建卡").performClick()
        compose.onNodeWithTag("tab_templates").assertIsSelected()
        compose.onNodeWithContentDescription("模板操作").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回卡片模板").assertDoesNotExist()
    }

    @Test
    fun mainChatShowsLocalOverviewAndKeepsDraftAcrossTabs() {
        val state = UiFixture.state(emptyList()).copy(cards = listOf(UiFixture.card), groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("tab_profile").performClick()
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithText("空间概览").performClick()
        compose.onNodeWithText("共 1 张卡片", substring = true).assertIsDisplayed()
        compose.onNodeWithText("卡坞助手").assertDoesNotExist()
        compose.onNodeWithTag("card_chat_draft").performTextReplacement("稍后再问")
        compose.runOnIdle {
            val window = compose.activity.window
            WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        compose.onNodeWithTag("tab_templates").performClick().assertIsSelected()
        compose.onNodeWithTag("tab_assistant").performClick().assertIsSelected()
        compose.onNodeWithTag("card_chat_draft").assertTextContains("稍后再问")
        compose.onNodeWithText("共 1 张卡片", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(shadows = [ConfiguredAssistantSettings::class])
    fun modelReplyReturnsToTheSendingConversationAfterSwitchingTabs() {
        val state = UiFixture.state(emptyList()).copy(cards = listOf(UiFixture.card), groups = emptyList())
        val question = "这周该整理哪些卡片？"
        val answer = "先从快递卡开始整理。"
        val response = CompletableDeferred<String>()
        var requests = 0
        val application = compose.activity.application
        compose.setContent {
            viewModel {
                AssistantConversations(application) { _, _, _ ->
                    requests++
                    response.await()
                }
            }
            CardDockApp(state, UiFixture.actions(mutableListOf()))
        }
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithTag("card_chat_draft").performTextInput(question)
        compose.onNodeWithContentDescription("发送").performClick()
        compose.onNodeWithText("发送给模型").performClick()
        compose.onNodeWithText("正在回复…").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, requests)
            val window = compose.activity.window
            WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        compose.onNodeWithTag("tab_templates").performClick().assertIsSelected()
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithText("正在回复…").assertIsDisplayed()
        compose.onNodeWithTag("tab_profile").performClick().assertIsSelected()
        compose.runOnIdle { response.complete(answer) }
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onAllNodesWithText(question).assertCountEquals(1)
        compose.onAllNodesWithText(answer).assertCountEquals(1)
        compose.onNodeWithText("正在回复…").assertDoesNotExist()
        compose.onNodeWithText("此次模型请求已中断。").assertDoesNotExist()

        compose.onNodeWithContentDescription("卡片会话").performClick()
        compose.onNodeWithTag("thread_${UiFixture.card.id}").performClick()
        compose.onNodeWithText(answer).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun mainChatResultsOpenTheRightCardAndSurviveRenameOrRemoval() {
        val cards = (1..4).map { UiFixture.card.copy(id = "card$it", title = "快递") }
        val state = mutableStateOf(UiFixture.state(emptyList()).copy(cards = cards, groups = emptyList()))
        val context = compose.activity
        context.getSharedPreferences("card-conversations-v1", Context.MODE_PRIVATE).edit()
            .putString("card4", """[{"text":"北门驿站","mine":false,"time":1}]""").commit()
        compose.setContent { CardDockApp(state.value, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithTag("card_chat_draft").performTextInput("查找快递")
        compose.onNodeWithContentDescription("发送").performClick()
        compose.onNodeWithText("展开其余 1 张").performClick()
        compose.onNodeWithTag("reply_card_card4").performClick()
        compose.onNodeWithText("北门驿站").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回主对话").performClick()
        compose.runOnIdle {
            state.value = state.value.copy(cards = cards.drop(1).map {
                if (it.id == "card4") it.copy(title = "北门快递") else it
            })
        }
        compose.onNodeWithTag("reply_card_card1").assertIsNotEnabled()
        compose.onNodeWithTag("reply_card_card4").assertTextContains("北门快递").performClick()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("找到 4 张卡片").assertExists()
        compose.onNodeWithText("收起").performClick()
        compose.onNodeWithContentDescription("会话选项").performClick()
        compose.onNodeWithText("在聊天中查找").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("北门")
        compose.onNodeWithText("匹配 1 张卡片").assertIsDisplayed()
        compose.onNodeWithTag("reply_card_card4").assertIsDisplayed()
        compose.onNodeWithTag("reply_card_card2").assertDoesNotExist()
        compose.onNodeWithTag("reply_card_card4").performClick()
        compose.onNodeWithText("北门驿站").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回主对话").performClick()
        compose.onNodeWithText("匹配 1 张卡片").assertIsDisplayed()
    }

    @Test
    fun inChatFindRestoresReadingPositionAndOpensTheChosenOccurrence() {
        val repeat = "到站之后在北门集合"
        val messages = (0 until 60).map { i ->
            CardMessage(if (i == 5 || i == 35) repeat else "旅程记录 $i", mine = false, time = 1000L * i)
        }
        compose.activity.getSharedPreferences("assistant-main-dialog", Context.MODE_PRIVATE)
            .edit().putString("history", Json.encodeToString(messages)).putString("draft", "稍后继续编辑").commit()
        val state = UiFixture.state(emptyList()).copy(cards = emptyList(), groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("tab_assistant").performClick()
        val history = compose.onNodeWithTag("card_chat_history")
        history.performScrollToIndex(20)
        history.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 39f) }
        val anchor = compose.onNodeWithText("旅程记录 22")
        val originalTop = anchor.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top

        fun find() {
            compose.onNodeWithContentDescription("会话选项").performClick()
            compose.onNodeWithText("在聊天中查找").performClick()
            compose.onNode(hasSetTextAction()).performTextInput("北门集合")
            compose.onAllNodesWithText(repeat, useUnmergedTree = true).assertCountEquals(2)
        }

        find()
        compose.onNode(hasSetTextAction()).performTextReplacement("不存在的词")
        compose.onNodeWithText("未找到消息").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("")
        compose.onNodeWithContentDescription("退出查找").performClick()
        assertEquals(originalTop, anchor.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.onNodeWithTag("card_chat_draft").assertTextContains("稍后继续编辑")

        find()
        compose.onAllNodesWithContentDescription("查看消息上下文")[1].performClick()
        compose.onNodeWithContentDescription("退出查找").assertDoesNotExist()
        compose.onNodeWithText(repeat, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("旅程记录 36").assertIsDisplayed()
        compose.onNodeWithText("旅程记录 6").assertDoesNotExist()
        compose.onNodeWithTag("card_chat_draft").assertTextContains("稍后继续编辑")
    }

    @Test
    fun backFromSearchedConversationRestoresResultsThenClearsSearch() {
        val cards = listOf(UiFixture.card.copy(id = "a", title = "待取快递"), UiFixture.card.copy(id = "b", title = "外卖进度"))
        val state = UiFixture.state(emptyList()).copy(cards = cards, groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithContentDescription("卡片会话").performClick()
        compose.onNodeWithContentDescription("搜索会话").performTextInput("快递")
        compose.onNodeWithTag("thread_b").assertDoesNotExist()
        compose.onNodeWithTag("thread_a").performClick()
        compose.onNodeWithTag("card_chat_draft").assertIsDisplayed()
        compose.onNodeWithTag("tab_assistant").assertDoesNotExist()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("tab_assistant").assertIsSelected()
        compose.onNodeWithContentDescription("搜索会话").assertTextContains("快递")
        compose.onNodeWithTag("thread_b").assertDoesNotExist()

        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("thread_b").assertIsDisplayed()
        compose.onNodeWithContentDescription("清空搜索").assertDoesNotExist()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("卡片会话").assertIsDisplayed()
    }

    @Test
    fun unreadFilterFindsFoldedCardsAndSurvivesVisitingHiddenThreads() {
        val cards = listOf(UiFixture.card.copy(id = "a", title = "待取快递"), UiFixture.card.copy(id = "b", title = "外卖进度"))
        val unread = mutableStateOf(setOf("b"))
        compose.setContent {
            CardDockTheme {
                ConversationDirectory(cards, null, emptyMap(), emptyMap(), unread.value, { _, _ -> },
                    onSelect = { unread.value -= it }, onRename = { _, _ -> }, onMain = {}, onWorkspace = {}, onSettings = {})
            }
        }
        compose.onNodeWithText("卡片会话").performClick()
        compose.onNodeWithTag("thread_b").assertDoesNotExist()
        compose.onNodeWithText("1 个未读").performClick()
        compose.onNodeWithTag("thread_b").assertIsDisplayed()
        compose.onNodeWithTag("thread_a").assertDoesNotExist()
        compose.onNodeWithContentDescription("搜索会话").performTextInput("快递")
        compose.onNodeWithTag("thread_b").assertDoesNotExist()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("thread_b").assertIsDisplayed()
        compose.onNodeWithTag("thread_a").assertDoesNotExist()
        compose.onNodeWithContentDescription("会话选项").performClick()
        compose.onNodeWithText("已隐藏的会话").performClick()
        compose.onNodeWithContentDescription("搜索会话").performTextInput("快递")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("清空搜索").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回会话").performClick()
        compose.onNodeWithTag("thread_b").performClick()
        compose.onNodeWithText("1 个未读").assertDoesNotExist()
        compose.onNodeWithTag("thread_b").assertDoesNotExist()
        compose.runOnIdle { unread.value = setOf("a") }
        compose.onNodeWithText("1 个未读").assertIsDisplayed()
        compose.onNodeWithTag("thread_a").assertDoesNotExist()
    }

    @Test
    fun demandSurvivesLeavingAssistant() {
        RuntimeEnvironment.getApplication().getSharedPreferences("space-assistant", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val show = mutableStateOf(true)
        compose.setContent {
            CardDockTheme {
                if (show.value) AssistantScreen(listOf(UiFixture.card), emptyList(), { _, _ -> }, {}, onOpenSettings = {})
            }
        }

        compose.onNodeWithTag("assistant_demand").performTextInput("找一下平板卡")
        compose.runOnIdle { show.value = false }
        compose.onNodeWithTag("assistant_demand").assertDoesNotExist()
        compose.runOnIdle { show.value = true }
        compose.onNodeWithTag("assistant_demand").assertTextContains("找一下平板卡")
    }

    @Test
    fun aSavedProposalRequiresConfirmationAndUndoUsesTheCommittedGroupId() {
        val cards = listOf(UiFixture.card.copy(id = "a", title = "小平板"), UiFixture.card.copy(id = "b", title = "大平板"))
        val proposal = WorkspaceProposal("平板备选", cards.map { it.id })
        val preferences = RuntimeEnvironment.getApplication().getSharedPreferences("space-assistant", Context.MODE_PRIVATE)
        preferences.edit().clear().putString("demand", "分组平板").putString("proposal", Json.encodeToString(proposal)).commit()
        val groups = mutableStateOf(emptyList<CompareGroup>())
        var request: WorkspaceProposal? = null
        var undoId: String? = null
        compose.setContent {
            CardDockTheme {
                AssistantScreen(cards, groups.value, { name, members -> request = WorkspaceProposal(name, members) }, {
                    undoId = it
                    groups.value = emptyList()
                }, onOpenSettings = {})
            }
        }

        compose.onNodeWithTag("assistant_screen").performScrollToNode(hasTestTag("assistant_confirm_group"))
        compose.onNodeWithTag("assistant_confirm_group").assertIsDisplayed()
        assertNull(request)
        compose.onNodeWithTag("assistant_confirm_group").performClick()
        assertEquals(proposal, request)
        assertEquals("分组平板", preferences.getString("demand", null))
        compose.runOnIdle { groups.value = listOf(CompareGroup("committed", proposal.name, proposal.cardIds)) }

        compose.onNodeWithTag("assistant_screen").performScrollToNode(hasTestTag("assistant_undo_group"))
        assertNull(preferences.getString("proposal", null))
        compose.onNodeWithTag("assistant_undo_group").performClick()
        assertEquals("committed", undoId)
    }

    @Test
    fun openingAVerifiedOrderUsesItsSavedRouteAndRetainsTheSelection() {
        val route = "1234567890123456789"
        val template = meituanOrderTemplate(MeituanOrderTarget.parse(route, "123456789012345")!!)
        val card = UiFixture.card.copy(rule = template.rule, snapshot = CardSnapshot(
            fields = listOf(FieldValue("status", "订单状态", "订单已完成")), fetchedAt = 2L, sourceLabel = "美团 · 当前订单",
        ))
        compose.setContent { CardDockTheme { CompareWithAssistant(listOf(card), initiallyExpanded = true) } }
        compose.onNodeWithText("订单状态").performClick()
        compose.onNodeWithText("订单已完成").performClick()
        compose.onNodeWithText("打开原订单").performClick()
        val launched = shadowOf(compose.activity).nextStartedActivity
        assertEquals(MEITUAN_PACKAGE, launched.`package`)
        assertEquals(route, launched.data?.getQueryParameter("oid"))
        compose.onNodeWithText("返回对比").performClick()
        compose.onNodeWithText("订单已完成").assertIsDisplayed()
    }

    @Test
    fun manualSelectionShowsVerifiedValuesAndMissingFields() {
        val card = UiFixture.card.copy(snapshot = CardSnapshot(
            fields = listOf(FieldValue("stock", "库存", "有货")), fetchedAt = 1L, sourceLabel = "小米商城",
        ))
        val other = UiFixture.card.copy(id = "b", title = "另一个型号", snapshot = null)
        compose.setContent { CardDockTheme { CompareWithAssistant(listOf(card, other)) } }

        compose.onNodeWithTag("compare_with_assistant").performClick()
        compose.onNodeWithText("库存").performClick()
        compose.onNodeWithText("有货").assertIsDisplayed()
        compose.onAllNodesWithText("未取得").assertCountEquals(1)
        compose.onNodeWithText("小米商城", substring = true).assertIsDisplayed()
        compose.onNodeWithText("有货").performClick()
        compose.onNodeWithText("核验来源").assertIsDisplayed()
        compose.onNodeWithText("库存 · 有货").assertIsDisplayed()
        compose.onNodeWithText("核验于 ${formatTimestamp(1L)}").assertIsDisplayed()
        compose.onNodeWithText("返回对比").performClick()
        compose.onNodeWithText("有货").assertIsDisplayed()
    }
}

@Implements(value = ModelSettings::class, isInAndroidSdk = false)
internal class ConfiguredAssistantSettings {
    @Implementation
    protected suspend fun load(): ModelConfig = ModelConfig("https://example.invalid", "test-model", "test-only")
}
