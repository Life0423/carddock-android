package com.life0423.carddock.ui

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.MainActivity
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.platform.mika.NativeLiveCover
import com.life0423.carddock.core.model.RunPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.time.Duration

/** Covers the real manifest Application, composition root, lifecycle and demo gateway. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivitySmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun unavailableNativePreviewOffersTheSourceOnItsCover() {
        // Debug 和 Release 共用真实清单的入口，核对封面调用系统 launcher 的结果。
        val pkg = compose.activity.packageName
        val launcher = requireNotNull(compose.activity.packageManager.getLaunchIntentForPackage(pkg))
        val route = PageRoute(pkg, "测试来源", emptyList(), "网络")
        compose.runOnUiThread {
            compose.activity.setContent { NativeLiveCover("network", route, packageName = pkg, expanded = false) }
        }
        compose.onNodeWithText("打开原应用").performClick()
        assertEquals(launcher.component, shadowOf(compose.activity).nextStartedActivity.component)
    }

    @Test
    fun orderedWorkflowUsesVerifiedCardsInSequenceAndSurvivesNavigation() {
        val controller = (compose.activity.application as CardDockApplication).container.controller
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            !controller.state.value.loading
        }
        val members = controller.state.value.cards.take(2)
        compose.onNodeWithText("任务").performClick()
        compose.onNodeWithText("创建流程").performClick()
        compose.onNodeWithText("流程名称").performTextInput("早间核验")
        members.forEach { compose.onNodeWithText(it.title).performClick() }
        compose.onNodeWithText("保存流程").performClick()
        compose.onNodeWithText("执行流程").performClick()
        compose.waitUntil(15_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120))
            controller.state.value.cards.filter { c -> members.any { it.id == c.id } }
                .all { it.run?.phase == RunPhase.SUCCEEDED }
        }
        compose.onNodeWithText("全部 2 张卡已核验").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("卡片").performClick()
        compose.onNodeWithText("任务").performClick()
        compose.onNodeWithText("早间核验").assertIsDisplayed()
        compose.onNodeWithText("全部 2 张卡已核验").performScrollTo().assertIsDisplayed()
        compose.captureScreen("task-page-with-workflow")
    }

    @Test
    fun exactAssistantCommandBuildsAnUndoableGroupWithoutAModel() {
        val controller = (compose.activity.application as CardDockApplication).container.controller
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            !controller.state.value.loading
        }
        val cards = controller.state.value.cards
        val members = cards.take(2)
        val command = "把${members.joinToString("和") { "「${it.title}」" }}建成「我的备选」"
        compose.onNodeWithTag("tab_assistant").performClick()
        compose.onNodeWithContentDescription("快捷操作").performClick()
        compose.onNodeWithTag("assistant_workspace").performClick()
        compose.onNodeWithTag("assistant_demand").performTextInput(command)
        compose.onNodeWithText("直接建组").performClick()
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            controller.state.value.groups.any { it.name == "我的备选" }
        }
        assertEquals(members.map { it.id }, controller.state.value.groups.single().memberCardIds)
        compose.onNodeWithTag("assistant_screen").performScrollToNode(hasTestTag("assistant_undo_group"))
        compose.onNodeWithTag("assistant_undo_group").performClick()
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            controller.state.value.groups.isEmpty()
        }
        assertEquals(cards, controller.state.value.cards)
    }

    @Test
    fun realEntryLoadsCardsAndRefreshesThroughVerifiedEngine() {
        val application = compose.activity.application as CardDockApplication
        val controller = application.container.controller
        compose.waitUntil(timeoutMillis = 10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            !controller.state.value.loading
        }

        val id = "starter-express-pickup"
        compose.onNodeWithTag("preview_$id").performClick()
        compose.onNodeWithTag("refresh_$id").performScrollTo().assertIsDisplayed().performClick()

        try {
            compose.waitUntil(timeoutMillis = 10_000) {
                // Disk writes precede the gateway, so advance after its delay is registered too.
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
                controller.state.value.cards.firstOrNull { it.id == id }?.run?.phase == RunPhase.SUCCEEDED
            }
        } catch (failure: Exception) {
            throw AssertionError(
                "Real refresh did not complete: ${controller.state.value.cards.firstOrNull { it.id == id }?.run}",
                failure,
            )
        }
        val card = controller.state.value.cards.first { it.id == id }
        assertNotNull(card.snapshot)
        compose.onNodeWithText("A3-6281").performScrollTo()
        compose.onNodeWithText("A3-6281").assertIsDisplayed()
        compose.captureScreen("05-native-demo-verified")
    }
}
