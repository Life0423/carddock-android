package com.life0423.carddock.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.life0423.carddock.ai.TaskUnderstanding
import com.life0423.carddock.ai.TaskEvidenceKind
import com.life0423.carddock.ai.WorkspaceModelException
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.core.model.GuidedComparison
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.platform.routes.PageRouteActivity
import com.life0423.carddock.platform.routes.TaskPageEvidence
import com.life0423.carddock.ui.theme.CardDockTheme
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TaskCreationChatTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val plan = TaskUnderstanding("跟踪养书分组里的星海", "不用反复查有没有新章",
        listOf("打开书架", "进入养书", "查看星海的最新章"), "只比较新发表的章号", TaskEvidenceKind.LATEST_CHAPTER,
        subject = "星海")

    @Test fun createStartsAnEmptyChatWithoutWritingBlankHistory() {
        compose.setContent { CardDockApp(UiFixture.state(emptyList()), UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("open_creator").performClick()
        compose.onNodeWithTag("create_card").performClick()
        compose.onNodeWithText("你想让任务卡帮你查什么？").assertIsDisplayed()
        compose.onNodeWithText("我来带路").assertDoesNotExist()
        compose.onNodeWithText("历史").performClick()
        compose.onNodeWithText("发送第一个任务后，可以在这里接着聊。").assertIsDisplayed()
    }

    @Test fun interruptedPlanningIsRecoverableAndDoesNotPretendToHaveStarted() {
        val chats = AssistantConversations(compose.activity.application)
        val request = "查看学校里的快递"
        chats.store(TaskCreationThread("retry", messages = listOf(CardMessage(request, true, 1)), pendingRequest = request))
        val restored = AssistantConversations(compose.activity.application)
        compose.setContent { CardDockTheme {
            TaskCreationChat("retry", restored, UiFixture.actions(mutableListOf()), {}, {}, {}, {}, {})
        } }
        compose.onNodeWithText(request).assertIsDisplayed()
        compose.onNodeWithText("上次请求未完成，需求已保留。尚未开始试查。").assertIsDisplayed()
        compose.onNodeWithText("重新发送给模型").assertIsDisplayed()
        assertNull(restored.creations.getValue("retry").trialId)
    }

    @Test fun firstDraftCanBeReopenedFromHistoryBeforeAnyRequestIsSent() {
        val text = "  查询课程通知，保留我的原话  "
        compose.setContent { CardDockApp(UiFixture.state(emptyList()), UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("open_creator").performClick()
        compose.onNodeWithTag("create_card").performClick()
        compose.onNodeWithTag("task_creation_draft").performTextReplacement(text)
        compose.onNodeWithText("历史").performClick()
        compose.onNodeWithText("草稿").assertIsDisplayed()
        compose.onNodeWithText(text.trim()).performClick()
        compose.onNodeWithTag("task_creation_draft").assertTextContains(text)
        val restored = AssistantConversations(compose.activity.application)
        assertEquals(listOf(text), restored.creationDrafts().values.toList())
        assertTrue(restored.creations.isEmpty())
        compose.onNodeWithTag("task_creation_draft").performTextReplacement(" ")
        compose.onNodeWithText("历史").performClick()
        compose.onNodeWithText("草稿").assertDoesNotExist()
    }

    @Test fun unsentCorrectionNeverBorrowsTheSubmittedTasksReceipt() {
        val chats = AssistantConversations(compose.activity.application)
        chats.store(TaskCreationThread("sent", plan = plan, currentPlan = true, trialId = "existing"))
        chats.editCreation("sent", "另查一个包裹")
        val restored = AssistantConversations(compose.activity.application)
        var opened = ""
        compose.setContent { CardDockTheme { TaskCreationHistory(restored, { opened = it }, {}, {}) } }
        compose.onNodeWithText("另查一个包裹").assertDoesNotExist()
        compose.onNodeWithText("未发送草稿", substring = true).assertIsDisplayed()
        compose.onNodeWithText("未找到试查记录", substring = true).assertIsDisplayed()
        compose.onNodeWithText(plan.goal).performClick()
        assertEquals("sent", opened)
        assertEquals("另查一个包裹", restored.creationDrafts()[opened])
    }

    @Test fun modelFreeStartKeepsDraftAndStillOpensLocalTemplates() {
        var browse = false
        val chats = AssistantConversations(compose.activity.application)
        compose.setContent { CardDockTheme {
            TaskCreationChat("begin", chats, UiFixture.actions(mutableListOf()), {}, {}, {}, {}, {},
                onBrowseTemplates = { browse = true })
        } }
        compose.onNodeWithText("选取页面").assertExists()
        compose.onNodeWithTag("task_creation_draft").performTextReplacement("我想知道更新情况")
        compose.onNodeWithContentDescription("配置模型").performClick()
        compose.onNodeWithText("前往设置").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("选用模板").performScrollTo().performClick()
        assertTrue(browse)
        assertEquals("我想知道更新情况", chats.creationDrafts()["begin"])
        assertTrue(chats.creations.isEmpty())
    }

    @Test fun pickedValueCannotBeSentAsAChatOrSavedUntilTheSameFieldWasRechecked() {
        val app = compose.activity.application
        val chats = AssistantConversations(app)
        chats.editCreation("draft", "先存这句")
        val reading = TaskPageEvidence("example.campus", "校园", "南望体育", "app:id/court", "5 个空场", 230L)
        val id = chats.recordField("draft", reading)
        assertNotEquals("draft", id)
        assertEquals("先存这句", chats.creationDrafts()["draft"])
        val persisted = AssistantConversations(app)
        assertTrue(persisted.creations.getValue(id).localField)
        assertEquals("校园 · 南望体育", persisted.creations.getValue(id).title)
        val route = PageRoute("example.campus", "校园", listOf(PageNavigationStep("体育馆")), "南望体育")
        val target = PageFieldTarget(route, reading.fieldId, reading.objectLabel)
        var saved = false
        val actions = UiFixture.actions(mutableListOf()).copy(saveGuidedTask = { key, title, demand, rule, snapshot, kind ->
            assertEquals(id, key)
            assertEquals("校园 · 南望体育", title)
            assertFalse(demand.contains("空场"))
            assertEquals(target.template().rule, rule)
            assertEquals("2 个空场", snapshot.fields.single().value)
            assertEquals(244L, snapshot.fetchedAt)
            assertEquals(GuidedComparison.FIELD_CHANGE, kind)
            saved = true
            "guided:$id"
        })
        compose.setContent { CardDockTheme {
            TaskCreationChat(id, persisted, actions, {}, {}, {}, {}, {})
        } }
        compose.onNodeWithText("仅本次查看").assertExists()
        compose.onNodeWithTag("task_creation_draft").assertDoesNotExist()
        compose.onNodeWithText("确认字段并保存任务卡").assertDoesNotExist()
        compose.runOnIdle {
            persisted.recordField(id, reading.copy(value = "2 个空场", observedAt = 244L, target = target))
        }
        compose.onNodeWithText("确认字段并保存任务卡").performScrollTo().performClick()
        compose.onNodeWithText("任务卡已保存").assertExists()
        assertTrue(saved)
        assertEquals("guided:$id", AssistantConversations(app).creations.getValue(id).cardId)
    }

    @Test fun legacyUnsentDraftIsRecognizedAndClearedOnlyOnSubmission() {
        val app = compose.activity.application
        val chat = AssistantConversations(app)
        chat.drafts.edit().putString("task:old", "查看新章").putString("regular", "卡片草稿").apply()
        compose.setContent { CardDockTheme { TaskCreationHistory(chat, {}, {}, {}) } }
        compose.onNodeWithText("查看新章").assertIsDisplayed()
        compose.onNodeWithText("卡片草稿").assertDoesNotExist()
        compose.runOnIdle { chat.planCreation("old", "查看新章") { _, _, _ -> plan } }
        compose.runOnIdle {
            val restored = AssistantConversations(app)
            assertTrue(restored.creationDrafts().isEmpty())
            assertEquals("查看新章", restored.creations.getValue("old").messages.first().text)
            assertEquals("卡片草稿", restored.drafts.getString("regular", null))
        }
    }

    @Test fun historyOfARemovedCardOffersANewTaskInsteadOfAnInvalidLink() {
        val chats = AssistantConversations(compose.activity.application)
        chats.updateCards(setOf("card"))
        chats.store(TaskCreationThread("old", plan = plan, cardId = "card", coverStepDone = true).reply("已保存"))
        var next = ""
        compose.setContent { CardDockTheme {
            TaskCreationChat("old", chats, UiFixture.actions(mutableListOf()), {}, {}, {}, {}, { next = it })
        } }
        compose.onNodeWithText("查看任务卡").assertExists()
        compose.runOnIdle { chats.updateCards(emptySet()) }
        compose.onNodeWithText("查看任务卡").assertDoesNotExist()
        compose.onNodeWithText("任务卡已保存").assertDoesNotExist()
        compose.onNodeWithText("原卡已移除").assertExists()
        compose.onNodeWithText("基于此任务新建").performClick()
        assertTrue(next.contains(plan.goal))
        assertTrue(next.contains(plan.criterion))
    }

    @Test fun removedLocalFieldStartsANewThreadOnlyAfterPickingFreshEvidence() {
        val app = compose.activity.application
        val route = PageRoute("example.campus", "校园", listOf(PageNavigationStep("体育馆")), "南望体育")
        val previous = TaskPageEvidence(route.packageName, route.appName, "南望体育", "app:id/court", "5 个空场", 230L,
            PageFieldTarget(route, "app:id/court", "南望体育"))
        val original = TaskCreationThread("old", evidence = previous, cardId = "removed").reply(previous.value)
        AssistantConversations(app).store(original)
        compose.setContent { CardDockApp(UiFixture.state(emptyList()), UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("open_creator").performClick()
        compose.onNodeWithTag("create_card").performClick()
        compose.onNodeWithText("历史").performClick()
        compose.onNodeWithText(original.title).performClick()
        compose.onNodeWithText("原卡已移除").assertExists()
        compose.onNodeWithText("基于此任务新建").assertDoesNotExist()

        fun pick(): Int {
            compose.onNodeWithText("重新选取字段建卡").performScrollTo().performClick()
            val launch = shadowOf(compose.activity).nextStartedActivityForResult
            assertEquals(PageRouteActivity::class.java.name, launch.intent.component?.className)
            assertTrue(launch.intent.getBooleanExtra(PageRouteActivity.TASK_HANDOFF, false))
            assertEquals(previous.packageName, launch.intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME))
            assertFalse(launch.intent.hasExtra(PageRouteActivity.TASK_EVIDENCE))
            assertFalse(launch.intent.hasExtra(PageRouteActivity.ROUTE))
            return launch.requestCode
        }
        val cancelled = pick()
        compose.runOnIdle { compose.activity.activityResultRegistry.dispatchResult(cancelled, Activity.RESULT_CANCELED, null) }
        assertEquals(mapOf(original.id to original), AssistantConversations(app).creations.toMap())

        val request = pick()
        val fresh = previous.copy(value = "2 个空场", observedAt = 244L, target = null)
        compose.runOnIdle {
            compose.activity.activityResultRegistry.dispatchResult(request, Activity.RESULT_OK,
                Intent().putExtra(PageRouteActivity.TASK_EVIDENCE, Json.encodeToString(fresh)))
        }
        compose.onNodeWithText("仅本次查看").assertExists()
        compose.onNodeWithText("确认字段并保存任务卡").assertDoesNotExist()
        compose.onNodeWithTag("task_creation_draft").assertDoesNotExist()
        val history = AssistantConversations(app).creations
        assertEquals(original, history[original.id])
        val created = history.values.single { it.id != original.id }
        assertNull(created.cardId)
        assertEquals(fresh, created.evidence)
        assertTrue(created.messages.single().text.contains(fresh.value))
    }

    @Test fun committedResetOnlyForgetsTheReplacedCardsAndTheirCreationChats() {
        val app = compose.activity.application
        val chats = AssistantConversations(app)
        chats.updateCards(setOf("old", "kept"))
        chats.append("old", "原读数", false)
        chats.append("kept", "保留的消息", false)
        chats.store(TaskCreationThread("first", cardId = "old", plan = plan))
        chats.store(TaskCreationThread("other", cardId = "kept"))
        chats.editCreation("draft", "还没发送")
        chats.editCreation("first", "旧卡")
        chats.cardsReset(setOf("old"))
        val restored = AssistantConversations(app)
        assertEquals(setOf("other"), restored.creations.keys)
        assertEquals(mapOf("draft" to "还没发送"), restored.creationDrafts())
        assertTrue(restored.messages("old").isEmpty())
        assertEquals("保留的消息", restored.messages("kept").single().text)
        assertEquals(setOf("kept"), restored.unread)
    }

    @Test fun revisionFailureCannotExecuteOldUnderstandingAndRetryKeepsUserCorrection() {
        val app = compose.activity.application
        val chat = AssistantConversations(app)
        compose.runOnIdle {
            chat.planCreation("book", "检查星海是否更新") { _, _, prior -> assertNull(prior); plan }
        }
        compose.runOnIdle {
            val thread = chat.creations.getValue("book")
            assertTrue(thread.currentPlan)
            assertTrue("打开书架 -> 进入养书 -> 查看星海的最新章" in thread.messages.last().text)
            chat.planCreation("book", "改成周末关注") { _, _, previous ->
                assertEquals(plan, previous)
                throw WorkspaceModelException("请检查模型设置")
            }
        }
        compose.runOnIdle {
            val old = chat.creations.getValue("book")
            assertFalse(old.currentPlan)
            assertEquals("改成周末关注", old.pendingRequest)
            assertEquals("请检查模型设置", chat.creationErrors["book"])
            chat.planCreation("book", null) { _, request, previous ->
                assertEquals("改成周末关注", request)
                assertEquals(plan, previous)
                plan.copy(goal = "周末查看星海更新")
            }
        }
        compose.runOnIdle {
            val restored = AssistantConversations(app).creations.getValue("book")
            assertEquals("周末查看星海更新", restored.plan?.goal)
            assertEquals(2, restored.messages.count { it.mine })
            assertTrue(restored.currentPlan)
            assertNull(restored.pendingRequest)
        }
    }

    @Test fun userMaySelectAnUnspecifiedBookOnItsPage() {
        val chats = AssistantConversations(compose.activity.application)
        chats.store(TaskCreationThread("pick", plan = plan.copy(subject = null, question = "关注哪本书？",
            pickSubjectOnPage = true), currentPlan = true).reply("关注哪本书？"))
        compose.setContent { CardDockTheme {
            TaskCreationChat("pick", chats, UiFixture.actions(mutableListOf()), {}, {}, {}, {}, {})
        } }
        compose.onNodeWithText("我来带路").assertExists()
        compose.onNodeWithText("让助手尝试").assertDoesNotExist()
    }

    @Test fun savedTaskOffersCoverAndSkipPersistsAcrossReopening() {
        val app = compose.activity.application
        val chats = AssistantConversations(app)
        chats.store(TaskCreationThread("cover", cardId = "card").reply("已保存"))
        compose.setContent { CardDockTheme {
            TaskCreationChat("cover", chats, UiFixture.actions(mutableListOf()), {}, {}, {}, {}, {})
        } }
        compose.onNodeWithText("选择截图并框选").assertExists()
        compose.onNodeWithText("跳过封面").performClick()
        assertTrue(AssistantConversations(app).creations.getValue("cover").coverStepDone)
        compose.onNodeWithText("查看任务卡").assertExists()
        compose.onNodeWithText("重新选择封面").performClick()
        compose.onNodeWithText("选择截图并框选").assertExists()
    }

    @Test fun handoffWithoutReplayShowsReadingButCannotSaveACard() {
        val chats = AssistantConversations(compose.activity.application)
        val source = TaskPageEvidence("example.books", "书架", "星海", "latest_chapter", "最新 第 52 章", 123L)
        chats.store(TaskCreationThread("book", plan = plan, currentPlan = true, evidence = source).reply("已带回最新 第 52 章"))
        val persisted = AssistantConversations(compose.activity.application)
        assertEquals(source, persisted.creations["book"]?.evidence)
        compose.setContent { CardDockTheme {
            TaskCreationChat("book", persisted, UiFixture.actions(mutableListOf()), {}, {}, {}, {}, {})
        } }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        compose.onNodeWithText("仅本次查看").assertIsDisplayed()
        compose.onNodeWithText("确认字段并保存任务卡").assertDoesNotExist()
        compose.onNodeWithText("保存任务卡").assertDoesNotExist()
    }
}
