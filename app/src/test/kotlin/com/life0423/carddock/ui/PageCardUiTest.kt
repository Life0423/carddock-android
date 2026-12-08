package com.life0423.carddock.ui

import android.content.Intent
import android.app.Activity
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.RunInfo
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.platform.mika.LivePreviewHandoff
import com.life0423.carddock.platform.mika.LivePreviewActivity
import com.life0423.carddock.platform.routes.AppControlActivity
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.platform.routes.PageRouteActivity
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowBinder

/** 用户打开并核对同一链接后才能提交；替换链接作废旧确认。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PageCardUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var disconnectPreview: IBinder.DeathRecipient? = null

    /** 用真实交接入口设置连接状态。实时画面和手势由设备验证。 */
    private fun connectPreview() {
        val display = object : Binder() {
            override fun linkToDeath(recipient: IBinder.DeathRecipient, flags: Int) {
                disconnectPreview = recipient
            }
        }
        val previousUid = Binder.getCallingUid()
        ShadowBinder.setCallingUid(LivePreviewHandoff.SHELL_UID)
        try {
            checkNotNull(LivePreviewHandoff().call("attach", null, Bundle().apply { putBinder("display", display) }))
        } finally {
            ShadowBinder.setCallingUid(previousUid)
        }
    }

    @After
    fun disconnectPreview() {
        disconnectPreview?.binderDied()
    }

    @Test
    fun emptyDraftOffersBothSourcesAndKeepsLinkWhenReturningToThePicker() {
        compose.setContent { PageCreator("", { _, _ -> false }, {}) }
        compose.onNodeWithTag("page_link").assertDoesNotExist()
        compose.onNodeWithTag("page_demonstrate").assertIsDisplayed()
        compose.onNodeWithTag("page_web").performClick()
        compose.onNodeWithTag("page_link").performTextInput("https://example.org/books")
        compose.onNodeWithContentDescription("返回来源选择").performClick()
        compose.onNodeWithTag("page_web").performClick()
        compose.onNodeWithText("https://example.org/books").assertExists()
        compose.onNodeWithTag("page_trial").assertIsEnabled()
    }

    @Test
    fun pageSaveRequiresUserConfirmationAfterLaunch() {
        var saved: Pair<String, PageTarget>? = null
        compose.setContent {
            PageCreator("https://example.com/books", { name, page -> saved = name to page; true }, {})
        }
        compose.onNodeWithTag("page_title").assertDoesNotExist()
        compose.onNodeWithTag("page_save").assertDoesNotExist()
        compose.onNodeWithTag("page_trial").assertIsDisplayed().performClick()
        compose.onNodeWithText("系统打开原链接").performClick()
        val launched = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, launched.action)
        assertEquals("https://example.com/books", launched.dataString)
        compose.onNodeWithTag("page_save").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithTag("page_title").performScrollTo().performTextInput("我的书架")
        compose.onNodeWithTag("page_confirm").performScrollTo().performClick()
        compose.onNodeWithTag("page_save").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals("我的书架", saved?.first)
            assertEquals("https://example.com/books", saved?.second?.url)
        }
    }

    @Test
    fun closingAnUnverifiedPreviewKeepsTheDraftAndClearsPriorConfirmation() {
        compose.setContent { PageCreator("https://example.org/books", { _, _ -> false }, {}, "书架") }
        compose.onNodeWithTag("page_trial").assertIsDisplayed().performClick()
        compose.onNodeWithText("系统打开原链接").performClick()
        compose.onNodeWithTag("page_confirm").performScrollTo().performClick()
        compose.onNodeWithTag("page_trial").assertIsDisplayed().performClick()
        compose.onNodeWithText("使用此页").assertIsNotEnabled()
        compose.onNodeWithText("关闭").performClick()
        compose.onNodeWithText("书架").assertExists()
        compose.onNodeWithTag("page_save").assertDoesNotExist()
        compose.onNodeWithTag("page_trial").assertIsEnabled()
    }

    @Test
    fun verifiedLinkWithoutTitleUsesItsHost() {
        var savedTitle: String? = null
        compose.setContent {
            PageCreator("https://example.org/books", { title, _ -> savedTitle = title; true }, {})
        }
        compose.onNodeWithTag("page_trial").assertIsDisplayed().performClick()
        compose.onNodeWithText("系统打开原链接").performClick()
        compose.onNodeWithTag("page_save").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("我已看到要保存的页面").performScrollTo().performClick()
        compose.onNodeWithTag("page_save").assertIsDisplayed().performClick()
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
        connectPreview()
        compose.setContent { Column { PageCardContent(selected.value, source) {} } }
        for (id in listOf("book-card-a", "book-card-b")) {
            compose.runOnIdle { selected.value = id }
            compose.onNodeWithTag("open_preview_capture").performClick()
            val intent = shadowOf(compose.activity).nextStartedActivity
            assertEquals(id, intent.getStringExtra("card_id"))
            assertEquals(source.url, intent.getStringExtra("target_url"))
        }
    }

    @Test
    fun controlCardUsesTouchOnlyWhileConnectedAndRetainsSplitModeInDetails() {
        val page = PageTarget(null, 0L, controlActivity = "example.clock/example.clock.Main")
        val card = CardRecord("clock-card", "时钟", page = page)
        val state = UiFixture.state(emptyList()).copy(cards = listOf(card), groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        val face = compose.onNodeWithTag("open_control_clock-card")
        face.assertTextContains("分屏操作")
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        face.performClick()
        assertEquals(AppControlActivity::class.java.name, shadowOf(compose.activity).nextStartedActivity.component?.className)
        compose.runOnIdle { connectPreview() }
        face.assertTextContains("卡内触控")
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        face.performClick()
        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(LivePreviewActivity::class.java.name, intent.component?.className)
        assertEquals("example.clock", intent.getStringExtra("target_package"))
        assertEquals(card.id, intent.getStringExtra("card_id"))
        assertNull(intent.getStringExtra(PageRouteActivity.ROUTE))
        compose.onNodeWithText(card.title).performClick()
        compose.onNodeWithTag("open_control_touch").assertIsDisplayed()
        compose.onNodeWithTag("open_control_activity").assertIsDisplayed()
        compose.runOnIdle { disconnectPreview() }
        compose.onNodeWithTag("open_control_touch").assertDoesNotExist()
        compose.onNodeWithTag("open_control_activity").assertIsDisplayed()
    }

    @Test
    fun expandedWebCardKeepsItsControlsInsideAShortGrid() {
        val cards = (1..6).map { CardRecord("web-$it", "页面 $it", page = PageTarget("https://example.org/#$it", 100L)) }
        val state = UiFixture.state(emptyList()).copy(cards = cards, groups = emptyList())
        compose.setContent {
            Box(Modifier.height(540.dp)) { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        }
        compose.onNodeWithTag("preview_web-1").performScrollTo().performClick()
        val grid = compose.onNodeWithTag("space_list").getUnclippedBoundsInRoot()
        val close = compose.onNodeWithContentDescription("收起").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(close.top >= grid.top && close.bottom <= grid.bottom)
        compose.onNodeWithContentDescription("收起").performClick()
        compose.onNodeWithTag("preview_web-1").assertIsDisplayed()
    }

    @Test
    fun pinnedPageExpandsInSpaceAndKeepsItsExternalRouteInDetails() {
        connectPreview()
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
        compose.onNodeWithTag("card_materials").performScrollTo().performClick()
        compose.onNodeWithTag("default_cover").assertTextContains("实时应用（默认）")
    }

    @Test
    fun nativePageWithoutHelperUsesItsCardTitleAndKeepsTheRouteMarkerInDetails() {
        val route = PageRoute("com.google.android.documentsui", "Files", emptyList(), "Atlas-marker.txt")
        val card = CardRecord("files-page", "QAAtlas", page = PageTarget(null, 100L, route), pinOrder = 0)
        val state = UiFixture.state(emptyList()).copy(cards = listOf(card), groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithText("实时预览未连接").assertDoesNotExist()
        compose.onNodeWithText(card.title).assertIsDisplayed()
        compose.onNodeWithText(route.targetLabel, substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("已核对 · ${formatShortTimestamp(100L)}").assertIsDisplayed()
        compose.onNodeWithText("打开 Files").assertIsDisplayed().performClick()
        val shortcut = shadowOf(compose.activity).nextStartedActivity
        assertEquals(PageRouteActivity::class.java.name, shortcut.component?.className)
        assertEquals(route, Json.decodeFromString<PageRoute>(shortcut.getStringExtra(PageRouteActivity.ROUTE)!!))
        compose.onNodeWithContentDescription("放大").assertDoesNotExist()
        compose.onNodeWithText(card.title).performClick()
        compose.onNodeWithText("Files · Atlas-marker.txt").assertIsDisplayed()
        compose.onNodeWithTag("open_live_page").assertDoesNotExist()
        compose.onNodeWithTag("open_saved_page").performScrollTo().performClick()
        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(route, Json.decodeFromString<PageRoute>(intent.getStringExtra(PageRouteActivity.ROUTE)!!))
        compose.onNodeWithTag("card_materials").performScrollTo().performClick()
        compose.onNodeWithTag("default_cover").assertTextContains("页面入口（默认）")
    }

    @Test
    fun disconnectedTaskCoverKeepsFieldNameWithItsLastVerifiedValue() {
        val base = UiFixture.state(emptyList())
        val templateCard = base.cards.first { it.rule != null }
        val card = templateCard.copy(rule = templateCard.rule!!.copy(sourceId = "com.cainiao.wireless"),
            snapshot = CardSnapshot(listOf(FieldValue("count", "待取件数", "2")), 100L, "菜鸟"),
            run = RunInfo("refresh-again", RunPhase.FAILED, startedAt = 86_400_000L, endedAt = 86_401_000L))
        compose.setContent { CardDockApp(base.copy(cards = listOf(card), groups = emptyList()), UiFixture.actions(mutableListOf())) }
        compose.onNodeWithText("菜鸟", useUnmergedTree = true).assertIsDisplayed()
        val timestamp = compose.onNodeWithText("上次核验 · ${formatShortTimestamp(100L)}", useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val label = compose.onNodeWithText("待取件数", useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val value = compose.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val title = compose.onNodeWithText(card.title, useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(timestamp.bottom <= value.top && label.bottom <= value.top && value.bottom <= title.top)
        compose.onNodeWithText("刷新失败").assertIsDisplayed()
        compose.onNodeWithText("实时预览未连接").assertDoesNotExist()
        compose.onNodeWithTag("preview_${card.id}").performClick()
        compose.onNodeWithTag("card_materials").performScrollTo().performClick()
        compose.onNodeWithTag("default_cover").assertTextContains("核验结果（默认）")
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
