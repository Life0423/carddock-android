package com.life0423.carddock.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.DockEntry
import com.life0423.carddock.data.SpaceChoice
import com.life0423.carddock.MainActivity
import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.platform.fanqieShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.time.Duration

/** 有内测服务配置的调试包从欢迎页进入游客空间，本机包则直接挂载。两者都等到控制器就绪。 */
internal fun ComposeContentTestRule.awaitGuestSpace() {
    val container = (RuntimeEnvironment.getApplication() as CardDockApplication).container
    fun ready() = waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        container.entry.value != DockEntry.Loading
    }
    ready()
    if (container.entry.value == DockEntry.Welcome) {
        runOnIdle { container.choose(SpaceChoice.Guest) }
        ready()
    }
    check(container.workspace?.identity?.accountId == null && container.workspace != null)
}

/** Covers the real manifest Application, composition root, lifecycle and demo gateway. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivitySmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @org.junit.Before fun openSpace() = compose.awaitGuestSpace()

    private fun loadDemoSpace() = (compose.activity.application as CardDockApplication).container.controller.also { controller ->
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            !controller.state.value.loading
        }
        compose.onNodeWithTag("first_page").assertIsDisplayed()
        compose.runOnIdle { controller.actions.resetDemo { } }
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            controller.state.value.cards.size == 2
        }
        compose.runOnIdle { controller.actions.dismissNotice() }
    }

    @Test
    fun shareWaitsForOpenEditorAcrossRecreationAndIsConsumedOnce() {
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            !(compose.activity.application as CardDockApplication).container.controller.state.value.loading
        }
        fun send(url: String) {
            compose.activityRule.scenario.onActivity { activity ->
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                    .callActivityOnNewIntent(activity, Intent(Intent.ACTION_SEND)
                        .setType("text/plain").putExtra(Intent.EXTRA_TEXT, url))
            }
            compose.waitForIdle()
        }
        val first = "https://example.test/first"
        val second = "https://example.test/second"
        val third = "https://example.test/third"
        send(first)
        compose.onNodeWithText(first).assertIsDisplayed()
        send(second)
        send(third)
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText(first).assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNodeWithText(second).assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNodeWithText(third).assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("保存网页").assertDoesNotExist()
    }

    @Test
    fun pickupAndShelfAppsRequireInstallationBeforePageAccess() {
        val controller = loadDemoSpace()
        for ((template, appName) in listOf(cainiaoSummaryTemplate to "菜鸟", fanqieShelf to "番茄免费小说")) {
            compose.runOnIdle { controller.actions.openCreator(template) }
            compose.onNodeWithTag("creator_trial").performClick()
            compose.onNodeWithText("请先安装${appName}，再试运行。").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("打开无障碍设置").assertDoesNotExist()
            val manager = shadowOf(compose.activity.packageManager)
            val launcher = ComponentName(template.rule.sourceId, "Launcher")
            manager.addActivityIfNotPresent(launcher)
            manager.addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            compose.onNodeWithTag("creator_trial").performClick()
            compose.onNodeWithTag("creator_trial").assertDoesNotExist()
            compose.onNodeWithText("打开无障碍设置").assertIsDisplayed().performClick()
            assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS,
                shadowOf(compose.activity).nextStartedActivity.action)
            compose.onNodeWithTag("creator_close").performClick()
        }
    }

    @Test
    fun addingTemplatesFromWorkflowReturnsToTheNextStep() {
        val controller = (compose.activity.application as CardDockApplication).container.controller
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            !controller.state.value.loading
        }
        compose.onNodeWithTag("space_switch").performClick()
        compose.onNodeWithTag("space_Tasks").performClick()
        listOf("待取快递", "外卖进度").forEachIndexed { index, title ->
            compose.onNodeWithText("从模板开始").performClick()
            compose.onNodeWithText("演示模板").performClick()
            compose.onNodeWithText(title).performClick()
            compose.onNodeWithTag("creator_trial").performClick()
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
                controller.state.value.draft?.preview != null
            }
            compose.onNodeWithTag("creator_save").performClick()
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
                controller.state.value.cards.size == index + 1
            }
            compose.onNodeWithTag("preview_back").performClick()
            compose.onNodeWithText("创建第一个流程").assertIsDisplayed()
        }
        compose.onNodeWithText("待取快递").performClick()
        compose.onNodeWithText("外卖进度").performClick()
        compose.onNodeWithText("保存流程").assertIsDisplayed()
    }

    @Test
    fun orderedWorkflowUsesVerifiedCardsInSequenceAndSurvivesNavigation() {
        val controller = loadDemoSpace()
        val members = controller.state.value.cards.take(2)
        compose.onNodeWithTag("space_switch").performClick()
        compose.onNodeWithTag("space_Tasks").performClick()
        compose.onNodeWithText(members.first().title).performClick()
        compose.onNodeWithText(members.first().title).assertIsOn()
        compose.onNodeWithText(members[1].title).assertIsOff()
        compose.onNodeWithTag("workflow_name").performTextInput("早间核验")
        members.drop(1).forEach { compose.onNodeWithText(it.title).performClick() }
        compose.onNodeWithText("保存流程").performClick()
        compose.onNodeWithText("执行流程").performClick()
        compose.waitUntil(15_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120))
            controller.state.value.cards.filter { c -> members.any { it.id == c.id } }
                .all { it.run?.phase == RunPhase.SUCCEEDED }
        }
        compose.onNodeWithText("全部 2 张卡已核验").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("space_switch").performClick()
        compose.onNodeWithTag("space_Cards").performClick()
        compose.onNodeWithTag("space_switch").performClick()
        compose.onNodeWithTag("space_Tasks").performClick()
        compose.onNodeWithText("早间核验").assertIsDisplayed()
        compose.onNodeWithText("全部 2 张卡已核验").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun exactAssistantCommandBuildsAnUndoableGroupWithoutAModel() {
        val controller = loadDemoSpace()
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
        val controller = loadDemoSpace()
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
