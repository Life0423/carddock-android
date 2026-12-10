package com.life0423.carddock.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.life0423.carddock.ai.TaskUnderstanding
import com.life0423.carddock.ai.TaskEvidenceKind
import com.life0423.carddock.ai.WorkspaceModelException
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.platform.routes.TaskPageEvidence
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
