package com.life0423.carddock.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.life0423.carddock.ai.ModelConfig
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.ai.WorkspaceModelException
import com.life0423.carddock.ai.WorkspaceProposal
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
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
        compose.onNodeWithText("规则文件").performClick()
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithText("卡坞助手").assertIsDisplayed()
        compose.onNodeWithText("从模板建卡").performClick()
        compose.onNodeWithTag("tab_templates").assertIsSelected()
        compose.onNodeWithText("规则文件").assertIsDisplayed()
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
    @Config(qualifiers = "zh-rCN-w320dp-h680dp-port-night-xxhdpi")
    fun welcomeActionsOpenTheRightConversationAndReadItsLastResultLocally() {
        val photo = FieldValue("photo", "照片", "https://sample.invalid/photo.png")
        val snapshot = UiFixture.snapshot.copy(fields = listOf(photo) + UiFixture.snapshot.fields)
        val state = UiFixture.state(emptyList()).copy(cards = listOf(UiFixture.card.copy(snapshot = snapshot)), groups = emptyList())
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.35f)) {
                CardDockApp(state, UiFixture.actions(mutableListOf()))
            }
        }
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithText("空间概览").assertIsDisplayed()
        compose.onNodeWithText("列出卡片").assertIsDisplayed().performClick()
        compose.onNodeWithTag("reply_card_${UiFixture.card.id}").assertIsDisplayed().performClick()
        compose.onNodeWithText("取件码 · 8-26-1088").assertIsDisplayed()
        compose.onNodeWithText("卡片详情").assertIsDisplayed()
        compose.onNodeWithText("查看近况").assertIsDisplayed().performClick()
        compose.onNodeWithText("社区服务站", substring = true).assertIsDisplayed()
        compose.onNodeWithText(photo.value, substring = true).assertDoesNotExist()
        compose.onNodeWithText("配置模型").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回主对话").performClick()
        compose.onNodeWithTag("reply_card_${UiFixture.card.id}").assertIsDisplayed()
    }

    @Test fun plainAppChatOffersALocalPinActionAndItsInverse() {
        val app = CardRecord("clock", "时钟", page = PageTarget(null, 1, controlActivity = "sample.clock/.Main"))
        val pinned = app.copy(id = "timer", title = "秒表", pinOrder = 0)
        val state = UiFixture.state(emptyList()).copy(cards = listOf(app, pinned), groups = emptyList())
        val toggled = mutableListOf<String>()
        val actions = UiFixture.actions(mutableListOf()).copy(togglePin = { toggled += it })
        compose.setContent { CardDockApp(state, actions) }
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithText("列出卡片").performClick()
        compose.onNodeWithTag("reply_card_clock").performClick()
        compose.onNodeWithText("查看近况").assertDoesNotExist()
        compose.onNodeWithText("置顶卡片").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("返回主对话").performClick()
        compose.onNodeWithTag("reply_card_timer").performClick()
        compose.onNodeWithText("取消置顶").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("clock", "timer"), toggled) }
    }

    @Test
    @Config(shadows = [ConfiguredAssistantSettings::class])
    fun modelFailureReturnsTheQuestionForEditingWithoutResendingOrOverwritingANewDraft() {
        val state = UiFixture.state(emptyList()).copy(cards = listOf(UiFixture.card), groups = emptyList())
        val first = "帮我选一本书"
        val revised = "我想今晚读完一本书"
        val outgoing = mutableListOf<String>()
        val application = compose.activity.application
        compose.setContent {
            viewModel {
                AssistantConversations(application) { _, _, prompt ->
                    outgoing += prompt
                    if (outgoing.size == 1) throw WorkspaceModelException("网络不可用")
                    "可以从短篇开始。"
                }
            }
            CardDockApp(state, UiFixture.actions(mutableListOf()))
        }
        compose.onNodeWithTag("tab_assistant").performClick()
        val input = compose.onNodeWithTag("card_chat_draft")
        input.performTextInput(first)
        compose.onNodeWithContentDescription("发送").performClick()
        compose.onNodeWithText("发送给模型").performClick()
        compose.onNodeWithText("网络不可用").assertIsDisplayed()
        input.performTextReplacement("另一件事")
        compose.onNodeWithText("重新编辑").assertDoesNotExist()
        input.assertTextContains("另一件事")
        input.performTextReplacement("")
        compose.onNodeWithText("重新编辑").performClick()
        input.assertTextContains(first)
        compose.runOnIdle { assertEquals(1, outgoing.size) }
        input.performTextReplacement(revised)
        compose.onNodeWithContentDescription("发送").performClick()
        compose.onNodeWithText("可以从短篇开始。").assertIsDisplayed()
        compose.onNodeWithText("重新编辑").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(2, outgoing.size)
            assertEquals(false, outgoing.last().contains(first))
            assertEquals(true, outgoing.last().contains(revised))
        }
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
    fun searchCanOpenTheTaskCardDirectlyAndReturnWithoutReplacingADraft() {
        val task = UiFixture.card.copy(id = "post", title = "待取快递")
        val state = mutableStateOf(UiFixture.state(emptyList()).copy(cards = listOf(task), groups = emptyList()))
        compose.setContent { CardDockApp(state.value, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("tab_assistant").performClick()
        val draft = compose.onNodeWithTag("card_chat_draft")
        draft.performTextInput("帮我打开快递")
        compose.onNodeWithContentDescription("发送").performClick()
        draft.performTextInput("留给下一次提问")
        compose.onNodeWithTag("reply_open_post").performClick()
        compose.onNodeWithTag("preview_back").performClick()
        draft.assertTextContains("留给下一次提问")
        compose.onNodeWithTag("reply_card_post").performClick()
        compose.onNodeWithText("查看近况").performClick()
        compose.onNodeWithContentDescription("打开卡片详情").performClick()
        compose.onNodeWithTag("preview_back").performClick()
        compose.onNodeWithContentDescription("返回主对话").performClick()
        compose.runOnIdle { state.value = state.value.copy(cards = listOf(task.copy(id = "other"))) }
        compose.onNodeWithTag("reply_open_post").assertDoesNotExist()
        compose.onNodeWithTag("reply_card_post").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h540dp-port-xxhdpi")
    fun localPricesLinkOpensTheUnfilledSourceWithoutCopyingPricesToChat() {
        val cards = listOf("美团", "京东秒送", "微信").mapIndexed { i, title -> CardRecord("s$i", title) }
        val meal = CompareGroup("meal", "午餐", listOf("s0", "s1"))
        val other = CompareGroup("other", "其他", listOf("s1", "s2"))
        PriceBook(compose.activity).save(meal.id, mapOf("s0" to PriceNote(1530, 1L)))
        val state = UiFixture.state(emptyList()).copy(cards = cards, groups = listOf(meal, other))
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithContentDescription("快捷操作").performClick()
        compose.onNodeWithText("查看比价").performClick()
        compose.onNodeWithTag("reply_group_other").assertDoesNotExist()
        compose.onNodeWithText("¥15.30", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("reply_group_meal").assertTextContains("比价 · 已记 1/2").performClick()
        compose.onNodeWithTag("member_s1").assertIsSelected()
        val missing = compose.onNodeWithTag("price_s1").getUnclippedBoundsInRoot()
        check(missing.bottom <= compose.onRoot().getUnclippedBoundsInRoot().bottom) { "看不全续填价格：$missing" }
        compose.onNodeWithTag("price_s1").assertIsDisplayed()
        compose.onNodeWithText("¥15.30").assertIsDisplayed()
        compose.onNodeWithTag("price_s1").performClick()
        compose.onNodeWithTag("price_input").performTextReplacement("21.99")
        compose.onNodeWithTag("price_save").performClick()
        compose.onNodeWithTag("preview_back").performClick()
        compose.onNodeWithTag("reply_group_meal").assertTextContains("比价 · 已记 2/2")
        compose.onNodeWithText("21.99", substring = true).assertDoesNotExist()
        compose.onNodeWithText("¥15.30", substring = true).assertDoesNotExist()
    }

    @Test fun groupListSeparatesTheTitleFromProgressAndAvoidsRepeatingNames() {
        val cards = listOf(CardRecord("a", "Clock"), CardRecord("b", "Calendar"))
        val group = CompareGroup("work", "Clock · Calendar", cards.map { it.id })
        val state = UiFixture.state(emptyList()).copy(cards = cards, groups = listOf(group))
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("space_switch").performClick()
        compose.onNodeWithTag("space_Groups").performClick()
        compose.onNodeWithText(group.name).assertTextContains("2 张卡片").assertIsDisplayed()
        compose.onNodeWithText("Clock、Calendar").assertDoesNotExist()
    }

    @Test
    fun namedGroupOpensLocallyAndHistorySurvivesRenameAndDissolution() {
        val cards = listOf(CardRecord("a", "美团"), CardRecord("b", "京东秒送"))
        val group = CompareGroup("meal", "今天吃什么", cards.map { it.id })
        val state = mutableStateOf(UiFixture.state(emptyList()).copy(cards = cards, groups = listOf(group)))
        compose.setContent { CardDockApp(state.value, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithTag("card_chat_draft").performTextInput("今天吃什么？")
        compose.onNodeWithContentDescription("发送").performClick()
        compose.onNodeWithText("配置模型").assertDoesNotExist()
        val result = compose.onNodeWithTag("reply_group_meal")
        result.assertTextContains("卡组 · 美团、京东秒送").performClick()
        compose.onNodeWithTag("manage_group").assertIsDisplayed()
        compose.onNodeWithTag("group_compare_goal").performClick()
        compose.onNodeWithTag("manage_group").assertDoesNotExist()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("manage_group").assertIsDisplayed()
        compose.onNodeWithTag("preview_back").performClick()
        compose.onNodeWithTag("tab_assistant").assertIsSelected()
        compose.runOnIdle { state.value = state.value.copy(groups = listOf(group.copy(name = "午餐"))) }
        result.assertTextContains("午餐")
        compose.onNodeWithContentDescription("会话选项").performClick()
        compose.onNodeWithText("在聊天中查找").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("京东")
        compose.onNodeWithText("匹配 1 个卡组").assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle { state.value = state.value.copy(groups = listOf(group.copy(id = "new"))) }
        result.assertTextContains("卡组已解散").assertIsNotEnabled()
        compose.onNodeWithTag("reply_group_new").assertDoesNotExist()
    }

    @Test
    @Config(shadows = [ConfiguredAssistantSettings::class])
    fun localGroupSearchStaysOnDeviceWhenTheNextQuestionUsesAModel() {
        val cards = listOf(CardRecord("a", "日历"), CardRecord("b", "时钟"))
        val group = CompareGroup("a", "晨间安排？", cards.map { it.id })
        val state = UiFixture.state(emptyList()).copy(cards = cards, groups = listOf(group))
        val prompts = mutableListOf<String>()
        val application = compose.activity.application
        compose.setContent {
            viewModel { AssistantConversations(application) { _, _, prompt -> prompts += prompt; "已回答" } }
            CardDockApp(state, UiFixture.actions(mutableListOf()))
        }
        compose.onNodeWithTag("tab_assistant").performClick()
        val input = compose.onNodeWithTag("card_chat_draft")
        input.performTextInput("查找日历")
        compose.onNodeWithContentDescription("发送").performClick()
        compose.onNodeWithTag("reply_group_a").assertTextContains("晨间安排？")
        compose.onNodeWithTag("reply_card_a").assertTextContains("日历")
        input.performTextReplacement("如何提高效率？")
        compose.onNodeWithContentDescription("发送").performClick()
        compose.onNodeWithText("发送给模型").performClick()
        compose.onNodeWithText("已回答").assertIsDisplayed()
        // 即使本轮已经同意提问，带标点的完整卡组名依然只查本机。
        input.performTextReplacement("晨间安排？")
        compose.onNodeWithContentDescription("发送").performClick()
        compose.runOnIdle {
            assertEquals(1, prompts.size)
            assertEquals(false, prompts.single().contains("晨间安排"))
            assertEquals(false, prompts.single().contains("查找日历"))
            val restored = AssistantConversations(application).messages(null)
            assertEquals(mapOf("a" to "晨间安排？"), restored[1].groupLinks)
            assertEquals(restored[1].groupLinks, restored.last().groupLinks)
        }
    }

    @Test
    fun localLookupAndReplyFilterUseTheSameRouteNamesAsHome() {
        fun route(id: String, name: String, app: String, target: String) =
            CardRecord(id, name, page = PageTarget(null, 0L, PageRoute("local.$id", app, emptyList(), target)))
        val cards = listOf(
            route("field", "南望体育", "微信", "场地预约"),
            route("school", "校园助手", "校园助手", "场地预约记录"),
        )
        val state = UiFixture.state(emptyList()).copy(cards = cards, groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithTag("card_chat_draft").performTextInput("查找场地预约")
        compose.onNodeWithContentDescription("发送").performClick()
        compose.onNodeWithText("找到 2 张卡片").assertIsDisplayed()
        compose.onNodeWithTag("reply_card_field").assertTextContains("南望体育").assertTextContains("场地预约")
        compose.onNodeWithTag("reply_card_school").assertTextContains("场地预约记录")
        compose.onNodeWithContentDescription("会话选项").performClick()
        compose.onNodeWithText("在聊天中查找").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("微信")
        compose.onNodeWithText("匹配 1 张卡片").assertIsDisplayed()
        compose.onNodeWithTag("reply_card_field").assertIsDisplayed()
        compose.onNodeWithTag("reply_card_school").assertDoesNotExist()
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
    fun olderTapOnlyDraftStillOpensAsALocalSelection() {
        val ids = linkedMapOf("火车" to "train", "住宿" to "hotel")
        val cards = ids.map { (title, id) -> UiFixture.card.copy(title = title, id = id) }
        RuntimeEnvironment.getApplication().getSharedPreferences("space-assistant", Context.MODE_PRIVATE)
            .edit().putString("demand", "把「火车」和「住宿」")
            .putString("references", Json.encodeToString<Map<String, String>>(ids)).commit()
        compose.setContent { CardDockTheme { AssistantScreen(cards, emptyList(), { _, _ -> }, {}, {}) } }
        compose.onNodeWithTag("assistant_group_name").assertTextContains("火车 · 住宿")
        compose.onNodeWithText("直接建组").assertIsDisplayed()
    }

    @Test
    fun lastTwoSelectionsCanReturnToTheFormWithoutGuessingWhereToScroll() {
        val cards = (1..14).map { UiFixture.card.copy(id = "a$it", title = "行程$it") }
        var created = false
        compose.setContent { CardDockTheme {
            AssistantScreen(cards, emptyList(), { _, _ -> created = true }, {}, {})
        } }
        val list = compose.onNodeWithTag("assistant_screen")
        list.performScrollToIndex(15)
        compose.onNodeWithText("行程13").performClick()
        compose.onNodeWithText("行程14").performClick()
        list.performScrollToIndex(16)
        compose.onNodeWithTag("review_selection").assertIsDisplayed().performClick()
        compose.onNodeWithTag("assistant_group_name").assertIsDisplayed().assertTextContains("行程13 · 行程14")
        compose.onNodeWithTag("review_selection").assertDoesNotExist()
        assertEquals(false, created)
    }

    @Test
    fun freeformGroupingWithoutModelKeepsDraftAndOffersSettings() {
        val cards = UiFixture.state(emptyList()).cards
        var settings = false
        compose.setContent { CardDockTheme {
            AssistantScreen(cards, emptyList(), { _, _ -> error("unconfirmed") }, {}, { settings = true })
        } }
        compose.onNodeWithTag("assistant_demand").performTextInput("把校园常用的卡放在一起")
        compose.onNodeWithTag("assistant_propose").performClick()
        compose.onNodeWithText("前往设置").performClick()
        assertEquals(true, settings)
        compose.onNodeWithTag("assistant_demand").assertTextContains("把校园常用的卡放在一起")
    }

    @Test
    fun tappingTwoCardsPreparesALocalGroupAndTappingAgainUnselects() {
        val cards = listOf(UiFixture.card.copy(id = "a", title = "火车"),
            UiFixture.card.copy(id = "b", title = "住宿"))
        var saved: WorkspaceProposal? = null
        compose.setContent {
            CardDockTheme {
                AssistantScreen(cards, emptyList(), { name, ids -> saved = WorkspaceProposal(name, ids) }, {}, {})
            }
        }
        compose.onNodeWithText("住宿").performClick()
        compose.onNodeWithTag("assistant_propose").assertIsNotEnabled()
        compose.onNodeWithText("火车").performClick()
        compose.onNodeWithTag("assistant_group_name").assertTextContains("住宿 · 火车")
        compose.onNodeWithText("火车").performClick()
        compose.onNodeWithTag("assistant_group_name").assertDoesNotExist()
        compose.onNodeWithText("火车").performClick()
        compose.onNodeWithTag("assistant_group_name").performTextReplacement("旅行准备")
        compose.onNodeWithText("直接建组").performClick()
        assertEquals(WorkspaceProposal("旅行准备", listOf("b", "a")), saved)
    }

    @Test
    fun duplicateRequestCannotOfferUndoOfAPreexistingGroup() {
        val cards = listOf(UiFixture.card.copy(id = "a", title = "火车"),
            UiFixture.card.copy(id = "b", title = "住宿"))
        val old = CompareGroup("old", "旅行准备", listOf("a", "b"))
        var submitted = false
        var opened: String? = null
        compose.setContent {
            CardDockTheme {
                AssistantScreen(cards, listOf(old), { _, _ -> submitted = true }, {}, {}, onOpenGroup = { opened = it })
            }
        }
        compose.onNodeWithTag("assistant_demand").performTextInput("把「火车」和「住宿」建成「旅行准备」")
        compose.onNodeWithTag("assistant_propose").performClick()
        compose.onNodeWithTag("assistant_undo_group").assertDoesNotExist()
        assertEquals(false, submitted)
        assertEquals("old", opened)
    }

    @Test
    fun sameNameGroupsWithOppositeMemberOrdersOpenInTheRequestedOrder() {
        val cards = listOf(UiFixture.card.copy(id = "a", title = "火车"),
            UiFixture.card.copy(id = "b", title = "住宿"))
        val groups = listOf(CompareGroup("ab", "旅行准备", listOf("a", "b")),
            CompareGroup("ba", "旅行准备", listOf("b", "a")))
        val opened = mutableListOf<String>()
        compose.setContent { CardDockTheme {
            AssistantScreen(cards, groups, { _, _ -> error("不应重复建组") }, {}, {}, onOpenGroup = { opened.add(it) })
        } }
        val demand = compose.onNodeWithTag("assistant_demand")
        demand.performTextReplacement("把「住宿」和「火车」建成「旅行准备」")
        compose.onNodeWithText("打开已有卡组").performClick()
        demand.performTextReplacement("把「火车」和「住宿」建成「旅行准备」")
        compose.onNodeWithText("打开已有卡组").performClick()
        compose.onNodeWithTag("assistant_undo_group").assertDoesNotExist()
        assertEquals(listOf("ba", "ab"), opened)
    }

    @Test
    fun aSavedProposalRequiresConfirmationAndUndoUsesTheCommittedGroupId() {
        val cards = listOf(UiFixture.card.copy(id = "a", title = "小平板"), UiFixture.card.copy(id = "b", title = "大平板"))
        val proposal = WorkspaceProposal("平板备选", cards.map { it.id })
        val preferences = RuntimeEnvironment.getApplication().getSharedPreferences("space-assistant", Context.MODE_PRIVATE)
        preferences.edit().clear().putString("demand", "分组平板").putString("proposal", Json.encodeToString(proposal)).commit()
        val reversed = CompareGroup("reversed", proposal.name, proposal.cardIds.reversed())
        val groups = mutableStateOf(listOf(reversed))
        var request: WorkspaceProposal? = null
        var undoId: String? = null
        compose.setContent {
            CardDockTheme {
                AssistantScreen(cards, groups.value, { name, members -> request = WorkspaceProposal(name, members) }, { id ->
                    undoId = id
                    groups.value = groups.value.filterNot { it.id == id }
                }, onOpenSettings = {})
            }
        }

        compose.onNodeWithTag("assistant_screen").performScrollToNode(hasTestTag("assistant_confirm_group"))
        compose.onNodeWithTag("assistant_confirm_group").assertIsDisplayed().assertTextContains("确认建组")
        assertNull(request)
        compose.onNodeWithTag("assistant_confirm_group").performClick()
        compose.onNodeWithTag("assistant_undo_group").assertDoesNotExist()
        assertEquals(proposal, request)
        assertEquals("分组平板", preferences.getString("demand", null))
        compose.runOnIdle { groups.value = listOf(reversed, CompareGroup("committed", proposal.name, proposal.cardIds)) }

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
    fun comparisonKeepsChosenReadingsAndGoalWhenModelSetupIsCancelled() {
        compose.setContent { CardDockTheme {
            CompareWithAssistant(UiFixture.state(emptyList()).cards, initiallyExpanded = true)
        } }
        compose.onNodeWithText("预计到达").performClick()
        compose.onNodeWithTag("compare_goal").performTextInput("哪件更早到")
        compose.onNodeWithTag("compare_suggest").performClick()
        compose.onNodeWithText("前往设置").performClick()
        compose.onNodeWithTag("model_name").assertExists()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("compare_goal").assertTextContains("哪件更早到")
        compose.onNodeWithText("12:35 前").assertExists()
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
