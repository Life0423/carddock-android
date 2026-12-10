package com.life0423.carddock.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.life0423.carddock.core.model.RunInfo
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.testing.UiFixture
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
class SpaceCaptionLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun compactCardMatchesTwoLineFailedCardEvenAfterPinning() {
        val short = UiFixture.card.copy(id = "short", title = "快递", snapshot = null, run = null)
        val long = UiFixture.card.copy(id = "long", title = "本周需要领取的全部快递",
            run = RunInfo("retry", RunPhase.FAILED, startedAt = UiFixture.snapshot.fetchedAt + 86_400_000L))
        val state = mutableStateOf(UiFixture.state(emptyList()).copy(cards = listOf(short), groups = emptyList()))
        val actions = UiFixture.actions(mutableListOf()).copy(togglePin = { id ->
            state.value = state.value.copy(cards = state.value.cards.map { if (it.id == id) it.copy(pinOrder = 1) else it })
        })
        compose.setContent { CardDockApp(state.value, actions) }

        val shortTile = compose.onNodeWithTag("preview_short")
        val loneWideSize = shortTile.fetchSemanticsNode().size
        compose.runOnIdle { state.value = state.value.copy(cards = listOf(short, long)) }
        val longTile = compose.onNodeWithTag("preview_long")
        val first = shortTile.getUnclippedBoundsInRoot()
        val second = longTile.getUnclippedBoundsInRoot()
        assertTrue(first.right <= second.left)
        assertEquals(first.top, second.top)
        val mixedSize = shortTile.fetchSemanticsNode().size
        assertEquals(mixedSize, longTile.fetchSemanticsNode().size)
        // 单张落单卡自动升格为全宽卡（消除半屏白洞），双卡时自动排成等高双列。
        assertTrue(loneWideSize.width > mixedSize.width)

        val title = compose.onNodeWithText(long.title, useUnmergedTree = true)
        title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
            val results = mutableListOf<TextLayoutResult>()
            assertTrue(getLayout(results))
            assertEquals(2, results.single().lineCount)
        }
        val oldTime = formatShortTimestamp(UiFixture.snapshot.fetchedAt)
        val time = compose.onNodeWithText(oldTime, substring = true, useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val status = compose.onNodeWithText("刷新失败", useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(time.left >= second.left && time.right <= second.right && time.bottom <= second.bottom)
        assertTrue(status.bottom <= time.top || status.right <= time.left)
        compose.onNodeWithText(formatShortTimestamp(long.run!!.startedAt), substring = true).assertDoesNotExist()

        shortTile.performClick()
        compose.onNodeWithTag("pin_short").performScrollTo().performClick()
        compose.onNodeWithContentDescription("收起").performClick()
        compose.onNodeWithText("置顶").assertIsDisplayed()
        val pinned = shortTile.getUnclippedBoundsInRoot()
        // 置顶卡采用全宽 Hero Bento 布局，完整横跨两列并位于普通区上方。
        assertTrue(shortTile.fetchSemanticsNode().size.width > mixedSize.width)
        assertTrue(pinned.bottom <= longTile.getUnclippedBoundsInRoot().top)
    }
}
