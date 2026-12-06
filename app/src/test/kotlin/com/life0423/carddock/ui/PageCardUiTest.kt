package com.life0423.carddock.ui

import android.content.Intent
import android.app.Activity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.platform.routes.PageRouteActivity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 用户打开并核对同一链接后才能提交；替换链接作废旧确认。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PageCardUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun pageSaveRequiresUserConfirmationAfterLaunch() {
        var saved: Pair<String, PageTarget>? = null
        compose.setContent {
            PageCreator("https://example.com/books", { name, page -> saved = name to page; true }, {})
        }
        compose.onNodeWithTag("page_title").performTextInput("我的书架")
        compose.onNodeWithTag("page_save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("page_trial").performScrollTo().performClick()
        val launched = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, launched.action)
        assertEquals("https://example.com/books", launched.dataString)
        compose.onNodeWithTag("page_save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("page_confirm").performScrollTo().performClick()
        compose.onNodeWithTag("page_save").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals("我的书架", saved?.first)
            assertEquals("https://example.com/books", saved?.second?.url)
        }
    }

    @Test
    fun verifiedLinkWithoutTitleUsesItsHost() {
        var savedTitle: String? = null
        compose.setContent {
            PageCreator("https://example.org/books", { title, _ -> savedTitle = title; true }, {})
        }
        compose.onNodeWithTag("page_trial").performScrollTo().performClick()
        compose.onNodeWithTag("page_save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("我已看到要保存的页面").performScrollTo().performClick()
        compose.onNodeWithTag("page_save").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("example.org", savedTitle) }
    }

    @Test
    fun sharedTextOnlyAcceptsAnHttpsDestination() {
        assertEquals("https://example.com/books", pageLink("分享一本书 https://example.com/books。")?.toASCIIString())
        assertNull(pageLink("intent://settings/#Intent;end"))
        assertNull(pageLink("https://example.com@other.com/books"))
    }

    @Test
    fun twoCardsForTheSamePageLaunchTheirOwnPreview() {
        val source = PageTarget("https://example.com/books", 100L)
        val selected = mutableStateOf("book-card-a")
        compose.activity.applicationInfo.flags = compose.activity.applicationInfo.flags or
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
        compose.setContent { Column { PageCardContent(selected.value, source, "测试页面") {} } }
        for (id in listOf("book-card-a", "book-card-b")) {
            compose.runOnIdle { selected.value = id }
            compose.onNodeWithTag("open_preview_capture").performClick()
            val intent = shadowOf(compose.activity).nextStartedActivity
            assertEquals(id, intent.getStringExtra("card_id"))
            assertEquals(source.url, intent.getStringExtra("target_url"))
        }
    }

    @Test
    fun pinnedPageExpandsInSpaceAndKeepsItsExternalRouteInDetails() {
        val route = PageRoute("com.android.settings", "设置", emptyList(), "网络", secondLabel = "互联网")
        val card = CardRecord("network-page", "网络", page = PageTarget(null, 100L, route), pinOrder = 0)
        val state = UiFixture.state(emptyList()).copy(cards = listOf(card), groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("preview_network-page").performClick()
        compose.onNodeWithContentDescription("收起").assertExists()
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        compose.onNodeWithTag("details_network-page").performScrollTo().performClick()
        compose.onNodeWithTag("open_saved_page").performScrollTo().performClick()
        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(PageRouteActivity::class.java.name, intent.component?.className)
        assertEquals(route, Json.decodeFromString<PageRoute>(intent.getStringExtra(PageRouteActivity.ROUTE)!!))
    }

    @Test
    fun demonstratedPageOpensCreatorOnlyAfterFieldSelection() {
        val route = PageRoute("com.android.settings", "设置", emptyList(), "网络", secondLabel = "互联网")
        val card = CardRecord("network-page", "网络", page = PageTarget(null, 100L, route))
        val controller = (compose.activity.application as CardDockApplication).container.controller
        var draft: TemplateDefinition? = null
        compose.setContent {
            Column { CardDetail(card, controller.actions.copy(openCreator = { draft = it })) }
        }
        val host = shadowOf(compose.activity)
        val button = compose.onNodeWithText("从这页建读取任务")
        button.performClick()
        val first = host.nextStartedActivityForResult
        assertEquals(route, Json.decodeFromString<PageRoute>(first.intent.getStringExtra(PageRouteActivity.ROUTE)!!))
        assertEquals(true, first.intent.getBooleanExtra(PageRouteActivity.PICK_FIELD, false))
        compose.runOnIdle { compose.activity.activityResultRegistry.dispatchResult(first.requestCode, Activity.RESULT_CANCELED, null) }
        assertNull(draft)
        button.performClick()
        val second = host.nextStartedActivityForResult
        val field = "com.android.settings:id/summary"
        compose.runOnIdle { compose.activity.activityResultRegistry.dispatchResult(second.requestCode, Activity.RESULT_OK,
            Intent().putExtra(PageRouteActivity.FIELD_ID, field)) }
        assertEquals(PageFieldTarget(route, field).template(), draft)
    }
}
