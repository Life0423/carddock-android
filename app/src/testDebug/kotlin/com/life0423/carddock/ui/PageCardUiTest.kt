package com.life0423.carddock.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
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
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ActivityScenario
import com.life0423.carddock.CardDockApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.RunInfo
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.platform.mika.LivePreviewHandoff
import com.life0423.carddock.platform.embedding.CardActivityHost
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
    fun newMenuOpensWebFormAndSearchableAppListDirectly() {
        compose.setContent { CardDockApp(UiFixture.state(emptyList()).copy(cards = emptyList()), UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("first_page").performClick()
        listOf("添加网页", "添加应用", "添加小组件", "创建任务卡", "创建对比组").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onNodeWithTag("create_web").performClick()
        compose.onNodeWithTag("page_link").performTextInput("https://example.org/books")
        compose.onNodeWithTag("page_trial").assertIsEnabled()
        compose.onNodeWithTag("page_demonstrate").assertDoesNotExist()
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNodeWithTag("open_creator").performClick()
        compose.onNodeWithTag("create_app").performClick()
        compose.onNodeWithTag("control_app_search").assertIsDisplayed()
        listOf("打开并操作应用", "在卡坞窗口打开", "直达应用内页面").forEach {
            compose.onNodeWithText(it).assertDoesNotExist()
        }
        compose.onNodeWithTag("page_link").assertDoesNotExist()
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
    fun materialsEditorReadsTheActualCardAndOffersTheExistingControls() {
        val controller = (compose.activity.application as CardDockApplication).container.controller
        var id: String? = null
        compose.runOnIdle {
            compose.activity.lifecycleScope.launch {
                controller.state.first { !it.loading }
                id = controller.actions.saveWidgetPage("时钟", PageTarget(null, 0L, controlActivity = "example.clock/example.clock.Main"))
            }
        }
        compose.waitUntil(5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            id != null
        }
        val editor = Intent(compose.activity, CardMaterialsActivity::class.java).putExtra(CardActivityHost.CARD_ID, id)
        ActivityScenario.launch<CardMaterialsActivity>(editor).use { scenario ->
            compose.onNodeWithText("封面与资料").assertIsDisplayed()
            compose.onNodeWithText("移除页面卡").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("从这页建读取任务").assertDoesNotExist()
            lateinit var activity: CardMaterialsActivity
            scenario.onActivity { activity = it }
            compose.onNodeWithContentDescription("关闭封面与资料").performClick()
            compose.runOnIdle { assertTrue(activity.isFinishing) }
        }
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
    fun routeOnlyCardOpensTheSavedTargetFromItsFaceWithOrWithoutDebugPreview() {
        val source = ComponentName("example.reader", "example.reader.Library")
        val pm = shadowOf(compose.activity.packageManager)
        pm.addActivityIfNotPresent(source)
        pm.addIntentFilterForActivity(source, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        val route = PageRoute(source.packageName, "阅读", emptyList(), "已收藏")
        val card = CardRecord("reading", "我的书架", page = PageTarget(null, 100L, route), pinOrder = 0)
        val state = UiFixture.state(emptyList()).copy(cards = listOf(card), groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        val host = shadowOf(compose.activity)
        for (connected in listOf(false, true)) {
            if (connected) compose.runOnIdle { connectPreview() }
            compose.onNodeWithTag("preview_reading").performClick()
            compose.waitForIdle()
            val opened = host.nextStartedActivityForResult
            assertEquals(CardActivityHost::class.java.name, opened.intent.component?.className)
            assertEquals(source, ComponentName.unflattenFromString(requireNotNull(opened.intent.getStringExtra("component"))))
            assertEquals(route, Json.decodeFromString<PageRoute>(requireNotNull(opened.intent.getStringExtra(PageRouteActivity.ROUTE))))
            assertEquals(opened.intent, host.nextStartedActivity)
            assertNull(host.nextStartedActivity)
            compose.runOnIdle { compose.activity.activityResultRegistry.dispatchResult(opened.requestCode, Activity.RESULT_CANCELED, null) }
        }
    }

    @Test
    fun routeOnlyCardWithMissingSourceDoesNotSilentlyLaunchAnotherApp() {
        val route = PageRoute("example.missing", "阅读", emptyList(), "已收藏")
        val card = CardRecord("missing", "我的书架", page = PageTarget(null, 100L, route))
        val state = UiFixture.state(emptyList()).copy(cards = listOf(card), groups = emptyList())
        compose.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        compose.onNodeWithTag("preview_missing").performClick()
        compose.onNodeWithTag("card_materials").assertExists()
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        compose.onNodeWithTag("preview_back").performClick()
        compose.onNodeWithTag("preview_missing").assertIsDisplayed()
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
    fun savingAnAppDestinationReturnsToTheWindowWithTheNewRoute() {
        val page = PageTarget(null, 0L, controlActivity = "com.android.settings/.Settings")
        val card = mutableStateOf(CardRecord("my-app", "设置", page = page))
        val route = PageRoute("com.android.settings", "设置", emptyList(), "网络")
        val actions = UiFixture.actions(mutableListOf()).copy(setAppCardRoute = { id, result ->
            assertEquals("my-app", id)
            card.value = card.value.copy(page = page.copy(route = result))
            true
        })
        compose.setContent {
            CardDockApp(UiFixture.state(emptyList()).copy(cards = listOf(card.value), groups = emptyList()), actions)
        }
        val host = shadowOf(compose.activity)
        compose.onNodeWithTag("preview_my-app").performClick()
        compose.waitForIdle()
        val initial = host.nextStartedActivityForResult
        assertEquals(CardActivityHost::class.java.name, initial.intent.component?.className)
        assertNull(initial.intent.getStringExtra(PageRouteActivity.ROUTE))
        assertEquals(initial.intent, host.nextStartedActivity)
        fun recordFrom(window: org.robolectric.shadows.ShadowActivity.IntentForResult): org.robolectric.shadows.ShadowActivity.IntentForResult {
            compose.runOnIdle { compose.activity.activityResultRegistry.dispatchResult(window.requestCode, CardActivityHost.RESULT_RECORD_ROUTE, null) }
            compose.waitForIdle()
            val result = host.nextStartedActivityForResult
            assertEquals(result.intent, host.nextStartedActivity)
            return result
        }
        val first = recordFrom(initial)
        assertEquals("com.android.settings", first.intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME))
        assertNull(first.intent.getStringExtra(PageRouteActivity.ROUTE))
        compose.runOnIdle { compose.activity.activityResultRegistry.dispatchResult(first.requestCode, Activity.RESULT_CANCELED, null) }
        compose.waitForIdle()
        assertNull(card.value.page?.route)
        val reopened = host.nextStartedActivityForResult
        assertEquals(reopened.intent, host.nextStartedActivity)
        val next = recordFrom(reopened)
        compose.runOnIdle { compose.activity.activityResultRegistry.dispatchResult(next.requestCode, Activity.RESULT_OK,
            Intent().putExtra(PageRouteActivity.ROUTE, Json.encodeToString(PageRoute.serializer(), route))) }
        compose.waitForIdle()
        val opened = host.nextStartedActivity
        assertEquals(CardActivityHost::class.java.name, opened.component?.className)
        assertEquals(route, Json.decodeFromString<PageRoute>(requireNotNull(opened.getStringExtra(PageRouteActivity.ROUTE)) { opened.toString() }))
    }

    @Test
    fun routeCardDetailsDoNotOfferAFieldReadingTask() {
        val route = PageRoute("com.android.settings", "设置", emptyList(), "网络", secondLabel = "互联网")
        val card = CardRecord("network-page", "网络", page = PageTarget(null, 100L, route))
        compose.setContent { Column { CardDetail(card, UiFixture.actions(mutableListOf())) } }
        compose.onNodeWithText("从这页建读取任务").assertDoesNotExist()
        compose.onNodeWithTag("card_materials").assertExists()
    }
}
