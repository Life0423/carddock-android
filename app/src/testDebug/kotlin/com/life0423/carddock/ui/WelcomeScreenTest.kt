package com.life0423.carddock.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.life0423.carddock.DockEntry
import com.life0423.carddock.DockLanding
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.data.LocalSpace
import com.life0423.carddock.data.PrivateCipherFile
import com.life0423.carddock.data.SpaceChoice
import com.life0423.carddock.data.SpaceSelection
import com.life0423.carddock.data.SquareClient
import com.life0423.carddock.data.SquareIdentity
import com.life0423.carddock.demo.TemplateCatalog
import com.life0423.carddock.ui.theme.CardDockTheme
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 走真实手势和表单，只有用户明确选择后才能打开本机空间。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h720dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class WelcomeScreenTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val choices = mutableListOf<SpaceChoice>()
    private val client by lazy { SquareClient(ui.activity, serviceUrl = "https://example.invalid") }

    private fun signedInClient(): SquareClient {
        val file = PrivateCipherFile(ui.activity.filesDir.resolve("change.enc"), "test") {
            SecretKeySpec(ByteArray(16) { 8 }, "AES")
        }
        file.write("""{"id":"a","name":"小林","endpoint":"https://example.invalid","token":"sample"}""")
        val signedIn = SquareClient(ui.activity, file, "https://example.invalid")
        runBlocking { signedIn.restore() }
        return signedIn
    }

    @Test fun accountDeletionNeverSubmitsFromKeyboardAndDiscardsCancelledConfirmation() {
        val signedIn = signedInClient()
        ui.setContent { CardDockTheme { SquareAccount(signedIn) {} } }
        fun enter() = ui.onNodeWithText("注销账号").performScrollTo().performClick()
        enter()
        val password = ui.onNode(hasSetTextAction())
        password.assert(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Password))
        ui.onNodeWithText("确认注销").assertIsNotEnabled()
        password.performTextInput("Sample000")
        password.assert(hasImeAction(androidx.compose.ui.text.input.ImeAction.Done)).performImeAction()
        ui.onNodeWithText("确认注销").assertIsEnabled()
        ui.onNodeWithText("保留账号").performClick()
        enter()
        ui.onNodeWithText("确认注销").assertIsNotEnabled()
        assertEquals("", password.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
    }

    @Test fun changingPasswordChecksBothEntriesAndClearsTheFormOnCancel() {
        val signedIn = signedInClient()
        ui.setContent { CardDockTheme { SquareAccount(signedIn) {} } }
        fun enter() = ui.onNodeWithText("修改密码").performScrollTo().performClick()
        val change = ui.onNodeWithTag("square_change")
        enter()
        ui.onNodeWithTag("square_current").performTextInput("Sample000")
        ui.onNodeWithTag("square_new").performTextInput("Sample000")
        ui.onNodeWithTag("square_new_repeat").performTextInput("Sample001")
        change.performScrollTo().performClick()
        ui.onNodeWithText("新密码不能和当前密码相同").assertExists()
        ui.onNodeWithTag("square_new").performTextReplacement("Sample002")
        change.performScrollTo().performClick()
        ui.onNodeWithText("两次密码不一致，请核对").assertExists()
        ui.onNodeWithText("取消").performScrollTo().performClick()
        enter()
        change.assertIsNotEnabled()
        listOf("square_current", "square_new", "square_new_repeat").forEach {
            val node = ui.onNodeWithTag(it).fetchSemanticsNode()
            assertEquals("", node.config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
        }
        ui.onNodeWithTag("square_error").assertDoesNotExist()
    }

    @Test fun demoOpensSelectedCardAndNeverStartsAnAppOrGuestSession() {
        val restore = StateRestorationTester(ui)
        restore.setContent { EntryScreen(DockEntry.Welcome, client, choices::add) }
        ui.onNodeWithTag("welcome_login").assertIsDisplayed()
        ui.onNodeWithTag("welcome_guest").assertIsDisplayed()
        ui.onNodeWithTag("tab_profile").assertDoesNotExist()
        ui.onNodeWithTag("cover_lunch_jd").performClick()
        ui.onNodeWithTag("member_lunch_jd").assertIsSelected()
        ui.onNodeWithTag("deck_rail").performTouchInput { swipeRight() }
        ui.onNodeWithTag("member_lunch_taobao").assertIsSelected()
        restore.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("member_lunch_taobao").assertIsSelected()
        ui.onNodeWithTag("welcome_collapse").performClick()
        assertNull(shadowOf(ui.activity).nextStartedActivity)
        assertTrue(choices.isEmpty())
        ui.onNodeWithTag("welcome_guest").performClick()
        assertEquals(listOf(SpaceChoice.Guest), choices)
    }

    @Test fun authBackReturnsToWelcomeAndPasswordsAreNotSaved() {
        val restore = StateRestorationTester(ui)
        restore.setContent { EntryScreen(DockEntry.Welcome, client, choices::add) }
        ui.onNodeWithTag("welcome_login").performClick()
        ui.onNodeWithText("注册").performClick()
        ui.onNodeWithTag("square_name").performTextInput("欢迎")
        ui.onNodeWithTag("square_password").performTextInput("testonly123")
        ui.onNodeWithTag("square_repeat").performScrollTo().performTextInput("testonly123")
        restore.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("square_name").assertTextContains("欢迎")
        ui.onNodeWithTag("square_submit").assertIsNotEnabled()
        ui.onNodeWithContentDescription("返回").performClick()
        ui.onNodeWithTag("welcome_login").assertIsDisplayed()
        assertTrue(choices.isEmpty())
    }

    @Test fun decisionSurvivesRecreationWithoutAcceptingEitherOption() {
        val restore = StateRestorationTester(ui)
        val identity = SquareIdentity("https://example.invalid", "1", "小米")
        val stage = DockEntry.Choose(identity, SpaceSelection.Choose(3, 1))
        restore.setContent { EntryScreen(stage, client, choices::add) }
        restore.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("3 张卡片 · 1 个卡组").assertIsDisplayed()
        ui.onNodeWithText("当前账号 · 小米").assertIsDisplayed()
        ui.onNodeWithText("不会上传", substring = true).assertExists()
        ui.onNodeWithTag("tab_space").assertDoesNotExist()
        assertTrue(choices.isEmpty())
        ui.onNodeWithTag("space_keep").performScrollTo().performClick()
        assertEquals(listOf(SpaceChoice.Keep), choices)
    }

    @Test fun firstAccountCanSkipTheRealPackWithoutSeedingAnyCards() {
        val events = mutableListOf<String>()
        val empty = UiFixture.state(TemplateCatalog.templates).copy(cards = emptyList(), groups = emptyList())
        val space = LocalSpace.fresh()
        ui.setContent {
            CompositionLocalProvider(LocalDockLanding provides DockLanding.Pack, LocalDockSpace provides space) {
                CardDockApp(empty, UiFixture.actions(events))
            }
        }
        ui.onNodeWithTag("pack_skip").assertIsDisplayed().performClick()
        ui.onNodeWithTag("first_page").assertIsDisplayed()
        assertTrue(CardAlbum(ui.activity, space).deferred)
        assertFalse(CardAlbum(ui.activity).deferred)
        assertTrue(events.toString(), events.isEmpty())
    }

    @Test fun damagedCredentialsInOfflineBuildCanOnlyContinueThroughGuestSelection() {
        val local = SquareClient(ui.activity, serviceUrl = "")
        var retries = 0
        ui.setContent { EntryScreen(DockEntry.Failed(true), local, choices::add) { retries++ } }
        ui.onNodeWithText("进入游客空间").performClick()
        assertEquals(1, retries)
        assertTrue(choices.isEmpty())
    }

    @Test fun businessLoginDefersPackUntilFirstHomeVisitAndShowsItOnlyOnce() {
        val empty = UiFixture.state(TemplateCatalog.templates).copy(cards = emptyList(), groups = emptyList())
        val space = LocalSpace.fresh()
        space.preferences(ui.activity, "paper-album-v1").edit().putBoolean("offer-on-home", true).apply()
        ui.setContent {
            CompositionLocalProvider(LocalDockLanding provides DockLanding.Favorites, LocalDockSpace provides space) {
                CardDockApp(empty, UiFixture.actions(mutableListOf()))
            }
        }
        ui.onNodeWithTag("pack_skip").assertDoesNotExist()
        assertTrue(CardAlbum(ui.activity, space).offerOnHome)
        ui.onNodeWithTag("tab_space").performClick()
        ui.onNodeWithTag("pack_skip").assertIsDisplayed()
        assertFalse(CardAlbum(ui.activity, space).offerOnHome)
        ui.onNodeWithTag("collection_back").performClick()
        ui.onNodeWithTag("tab_profile").performClick()
        ui.onNodeWithTag("tab_space").performClick()
        ui.onNodeWithTag("pack_skip").assertDoesNotExist()
    }
}
