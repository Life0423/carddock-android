package com.life0423.carddock.ui

import android.app.Activity
import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ActivityScenario
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.core.session.AppShortcut
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.data.AtomicFileCardStore
import com.life0423.carddock.platform.embedding.CardActivityHost
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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

/** 卡册和小窗使用同一套真实控制器，删除后重新读盘，避免只验证界面消失。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CardDockApplication::class, qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CardDeletionUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val workspace by lazy { requireNotNull((ui.activity.application as CardDockApplication).container.workspace) }
    private val controller get() = workspace.controller

    /** 真机点添加后连点，第二下可能落到刚出现的动画上，不能让卡片在翻面前消失。 */
    @Test fun doubleTapOnSaveDoesNotSkipNewCardBeforeRevealingIt() {
        val state = UiFixture.state(emptyList()).copy(cards = emptyList(), groups = emptyList())
        val ready = androidx.compose.runtime.mutableStateOf(state)
        val actions = UiFixture.actions(mutableListOf())
        try {
            ui.setContent { CardDockApp(ready.value, actions) }
            ui.waitForIdle()
            ui.mainClock.autoAdvance = false
            ui.runOnUiThread {
                ready.value = state.copy(cards = listOf(UiFixture.card))
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            }
            ui.mainClock.advanceTimeBy(176)
            ui.onNodeWithTag("card_receipt").performTouchInput { click() }
            ui.mainClock.advanceTimeBy(180)
            ui.onNodeWithTag("card_receipt").assertIsDisplayed()
            ui.mainClock.advanceTimeBy(1280)
            ui.onNodeWithText("获得新卡").assertIsDisplayed()
            ui.onNodeWithTag("card_receipt").performTouchInput { click() }
            ui.mainClock.advanceTimeBy(64)
            ui.onNodeWithTag("card_receipt").assertDoesNotExist()
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    private fun waitForState(ready: (PrototypeState) -> Boolean) {
        ui.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            ready(controller.state.value)
        }
    }

    private fun savePair(): List<String> {
        ui.awaitGuestSpace()
        ui.runOnIdle {
            ui.activity.lifecycleScope.launch {
                controller.state.first { !it.loading }
                controller.actions.saveAppGroup("学习", listOf(
                    AppShortcut("example.clock/example.clock.Main", "时钟"),
                    AppShortcut("example.calendar/example.calendar.Main", "日历"),
                ))
            }
        }
        waitForState { state -> state.groups.any { it.name == "学习" } }
        return controller.state.value.groups.single { it.name == "学习" }.memberCardIds
    }

    private fun verifyRemoval(removed: String, retained: String) {
        waitForState { state -> state.cards.none { it.id == removed } }
        val store = AtomicFileCardStore(ui.activity, Json, workspace.space)
        val saved = runBlocking { requireNotNull(store.loadSpace()) }
        assertFalse(saved.cards.any { it.id == removed })
        assertTrue(saved.cards.any { it.id == retained })
        assertFalse(saved.groups.any { it.name == "学习" })
    }

    @Test fun shatteringFromHomeFirstSelectsAMemberAndPersistsOnlyThatDeletion() {
        val (clock, calendar) = savePair()
        val current = workspace
        val id = controller.state.value.groups.single { it.name == "学习" }.id
        ui.setContent {
            CompositionLocalProvider(LocalDockSpace provides current.space) {
                CardDockApp(current.controller.state.collectAsState().value, current.controller.actions)
            }
        }
        ui.onNodeWithTag("home_shatter").performClick()
        ui.onNodeWithTag("shatter_group_$id").performClick()
        ui.onNodeWithTag("shatter_member_$clock").performClick()
        ui.onNodeWithText("「学习」将解散", substring = true).assertIsDisplayed()
        ui.onNodeWithText("保留").performClick()
        assertTrue(controller.state.value.groups.any { it.id == id })
        ui.onNodeWithTag("home_shatter").performClick()
        ui.onNodeWithTag("shatter_group_$id").performClick()
        ui.onNodeWithTag("shatter_member_$clock").performClick()
        ui.onNodeWithText("确认碎卡").performClick()
        verifyRemoval(clock, calendar)
        ui.onNodeWithTag("shatter_group_$id").assertDoesNotExist()
        ui.onNodeWithTag("preview_$calendar").assertIsDisplayed()
        assertNull(shadowOf(ui.activity).nextStartedActivity)
    }

    @Test fun singleHomeCardCanBeKeptOrShatteredWithoutOpeningTheCard() {
        val card = UiFixture.card
        val events = mutableListOf<String>()
        ui.setContent {
            CardDockApp(UiFixture.state(emptyList()).copy(cards = listOf(card), groups = emptyList()), UiFixture.actions(events))
        }
        ui.onNodeWithText("碎卡").performClick()
        ui.onNodeWithTag("shatter_${card.id}").performClick()
        ui.onNodeWithText("保留").performClick()
        ui.onNodeWithTag("preview_${card.id}").assertIsDisplayed()
        assertTrue(events.isEmpty())
        ui.onNodeWithTag("home_shatter").performClick()
        ui.onNodeWithTag("shatter_${card.id}").performClick()
        ui.onNodeWithText("确认碎卡").performClick()
        assertEquals(listOf("delete:${card.id}"), events)
        ui.onNodeWithTag("shatter_${card.id}").assertDoesNotExist()
    }

    @Test fun albumDeletesOnlyTheSelectedCardAfterExplainingTheGroupImpact() {
        val (clock, calendar) = savePair()
        val current = workspace
        ui.setContent {
            CompositionLocalProvider(LocalDockSpace provides current.space) {
                CardDockApp(current.controller.state.collectAsState().value, current.controller.actions)
            }
        }
        ui.onNodeWithTag("tab_profile").performClick()
        ui.onNodeWithTag("my_album").performScrollTo().performClick()
        ui.onNodeWithTag("owned_$clock").performClick()
        ui.onNodeWithText("删除卡片").assertIsDisplayed().performClick()
        ui.onNodeWithText("「学习」将解散", substring = true).assertIsDisplayed()
        ui.onNodeWithText("保留").performClick()
        assertTrue(controller.state.value.cards.any { it.id == clock })
        ui.onNodeWithTag("album_delete_$clock").performClick()
        ui.onNodeWithTag("confirm_remove_$clock").performClick()
        verifyRemoval(clock, calendar)
        ui.onNodeWithTag("owned_$clock").assertDoesNotExist()
        ui.onNodeWithTag("owned_$calendar").assertIsDisplayed()
        assertNull(shadowOf(ui.activity).nextStartedActivity)
    }

    @Test fun windowCancellationAndReopeningNeverDeleteUntilExplicitConfirmation() {
        val (clock, calendar) = savePair()
        val request = Intent(ui.activity, CardMaterialsActivity::class.java)
            .putExtra(CardActivityHost.CARD_ID, clock)
            .putExtra(CardMaterialsActivity.CONFIRM_DELETE, true)
        ActivityScenario.launch<CardMaterialsActivity>(request).use {
            ui.onNodeWithText("「学习」将解散", substring = true).assertIsDisplayed()
            ui.onNodeWithText("保留").performClick()
        }
        ActivityScenario.launch<CardMaterialsActivity>(request).use {
            ui.onNodeWithTag("confirm_remove_$clock").assertIsDisplayed()
            assertTrue(controller.state.value.cards.any { it.id == clock })
            lateinit var editor: CardMaterialsActivity
            it.onActivity { activity -> editor = activity }
            ui.onNodeWithText("删除").performClick()
            verifyRemoval(clock, calendar)
            ui.runOnIdle {
                assertTrue(editor.isFinishing)
                assertEquals(Activity.RESULT_OK, shadowOf(editor).resultCode)
            }
        }
    }

    @Test fun taskHasADirectDeleteActionOutsideTheResultMenu() {
        val card = UiFixture.card
        val events = mutableListOf<String>()
        ui.setContent {
            CardDockApp(UiFixture.state(emptyList()).copy(cards = listOf(card), groups = emptyList()), UiFixture.actions(events))
        }
        ui.onNodeWithTag("preview_${card.id}").performClick()
        ui.onNodeWithContentDescription("删除卡片").assertIsDisplayed().performClick()
        ui.onNodeWithText("保留").performClick()
        ui.onNodeWithTag("delete_${card.id}").performClick()
        ui.onNodeWithTag("confirm_remove_${card.id}").performClick()
        assertEquals(listOf("delete:${card.id}"), events.filter { it.startsWith("delete:") })
    }

    @Test fun hidingTheEmptyHomeExampleKeepsBothCreationButtonsAndTheProfilePractice() {
        val events = mutableListOf<String>()
        ui.setContent { CardDockApp(PrototypeState(loading = false), UiFixture.actions(events)) }
        ui.onNodeWithTag("dismiss_group_hint").performClick()
        ui.onNodeWithTag("example_deck").assertDoesNotExist()
        ui.onNodeWithTag("first_page").assertIsDisplayed()
        ui.onNodeWithTag("first_group").assertIsDisplayed()
        ui.onNodeWithTag("tab_profile").performClick()
        ui.onNodeWithTag("replay_guide").performScrollTo().performClick()
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("tab_space").performClick()
        ui.onNodeWithTag("example_deck").assertDoesNotExist()
        assertTrue(events.isEmpty())
    }
}
