package com.life0423.carddock.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
class DirectoryHistorySearchTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun oldMessageSearchShowsTheMatchInContextAndRestoresTheLatestPreview() {
        val card = UiFixture.card.copy(id = "visible", title = "收件安排")
        val hidden = UiFixture.card.copy(id = "hidden", title = "备用会话")
        compose.activity.getSharedPreferences("assistant-directory", Context.MODE_PRIVATE).edit()
            .putString("layout", """{"hidden":["hidden"]}""").commit()
        val time = 1_700_000_000_000L
        val latest = "本周记录已归档"
        val reads = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val openedMessages = mutableListOf<Pair<String, Int>>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.5f)) {
                CardDockTheme {
                    ConversationDirectory(listOf(card, hidden), null, mapOf(card.id to latest), mapOf(card.id to time),
                        setOf(card.id), { _, _ -> }, { opened += it }, { _, _ -> }, {}, {}, {},
                        historyFor = { id ->
                            reads += id
                            listOf(CardMessage("收件安排：旧取件码 1234", false, time - 20),
                                CardMessage("交接说明\n" + "前文".repeat(40) + "请到北门取件码 4512", false, time - 10),
                                CardMessage("好的", true, time - 5),
                                CardMessage(latest, false, time))
                        }, onHistoryMatch = { id, index -> openedMessages += id to index })
                }
            }
        }

        compose.onNodeWithText(latest).assertIsDisplayed()
        compose.runOnIdle { assertTrue(reads.isEmpty()) }
        compose.onNodeWithContentDescription("搜索会话").performTextInput("取件码")
        val excerpt = compose.onNodeWithText("…请到北门取件码 4512", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("thread_hidden").assertDoesNotExist()
        val date = compose.onNodeWithText(DateFormat.format("M月d日", time).toString(), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val title = compose.onNodeWithText(card.title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val dot = compose.onNodeWithContentDescription("未读", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val preview = excerpt.fetchSemanticsNode().boundsInRoot
        assertTrue(date.center.y in title.top..title.bottom)
        assertTrue(dot.center.y in preview.top..preview.bottom)
        assertTrue(dot.center.x > preview.right)
        compose.onNodeWithTag("thread_visible").performClick()
        compose.onNodeWithContentDescription("搜索会话").performTextReplacement(card.title)
        compose.onNodeWithTag("thread_visible").performClick()
        compose.onNodeWithContentDescription("搜索会话").performTextReplacement("归档")
        compose.onNodeWithTag("thread_visible").performClick()
        compose.onNodeWithContentDescription("清空搜索").performClick()
        compose.onNodeWithText(latest).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(card.id to 1), openedMessages)
            assertEquals(listOf(card.id, card.id), opened)
            assertEquals(listOf(card.id), reads)
        }
        compose.onNodeWithContentDescription("管理收件安排").performClick()
        compose.onNodeWithText("移至分组").assertIsDisplayed()
    }
}
