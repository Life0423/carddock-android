package com.life0423.carddock.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.GuidedComparison
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.RunInfo
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.CardSignals
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.platform.routes.PageRouteService
import com.life0423.carddock.ui.theme.CardDockTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** 从首页点进真实卡片，检查授权、摘要、原入口和已读回写。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardSignalUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val entry = CardRecord("entry", "菜鸟", page = PageTarget(null, 1, controlActivity = "$CAINIAO_PACKAGE/.Launcher"))
    private val task = CardRecord("parcel", "学校包裹", rule = cainiaoSummaryTemplate.rule,
        kind = cainiaoSummaryTemplate.kind, unreadResult = true, snapshot = CardSnapshot(listOf(
            FieldValue("count", "待取件数", "2"), FieldValue("details", "取件信息", "南门站 3-222-7410")), 20, "菜鸟"))
    private val signals by lazy { CardSignals(ui.activity, "ui").apply { sync(listOf(entry, task)) } }

    @Test @Config(sdk = [28]) fun olderAndroidExplainsManualFieldChecks() {
        val page = task.copy(rule = task.rule!!.copy(sourceId = PAGE_FIELD_SOURCE))
        assertTrue(refreshExplanation(page).contains("需要手动刷新"))
    }

    @Test fun enablingIsVoluntaryAndLinkingDoesNotRequirePermission() {
        ui.setContent { CardDockTheme { CardSignalDialog(entry, signals) {} } }
        ui.onNodeWithTag("notice_enabled").assertIsOff().performClick()
        ui.onNodeWithText("保存").assertIsNotEnabled()
        ui.onNodeWithText("前往系统授权").assertExists()
        assertNull(shadowOf(ui.activity).nextStartedActivity)
        assertNull(signals.option(entry))
        ui.onNodeWithTag("notice_enabled").performClick()
        ui.onNodeWithText(task.title).performClick()
        ui.onNodeWithText("保存").assertIsEnabled().performClick()
        ui.runOnIdle {
            assertEquals(task, signals.linked(entry))
            assertFalse(signals.accepts(CAINIAO_PACKAGE))
        }
    }

    @Test fun notificationIsNotAReadingAndOnlyViewingClearsIt() {
        signals.configure(entry, true, task.id, 25)
        signals.posted(CAINIAO_PACKAGE, 30)
        val seen = mutableListOf<String>()
        val state = UiFixture.state(emptyList()).copy(cards = listOf(entry))
        ui.setContent {
            CompositionLocalProvider(LocalCardSignals provides signals) {
                CardDockApp(state, UiFixture.actions(mutableListOf()).copy(markResultSeen = { seen.add(it) }))
            }
        }
        ui.onNodeWithText("有新通知 · 待核实").assertIsDisplayed()
        ui.onNodeWithContentDescription("有新通知，尚未核实").assertIsDisplayed()
        ui.onNodeWithText("3-222-7410", substring = true).assertDoesNotExist()
        assertTrue(seen.isEmpty())
        assertTrue(signals.option(entry)!!.unread)
        ui.onNodeWithTag("preview_entry").performClick()
        // 首页和摘要不能同时占用同一个共享元素，设备上会卡在半展开、拦住设置按钮。
        ui.onNodeWithTag("preview_entry").assertDoesNotExist()
        ui.onNodeWithContentDescription("卡面与提醒").performTouchInput { click() }
        ui.onNodeWithText("只显示入口").assertIsDisplayed()
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithText("来源应用有通知", substring = true).assertIsDisplayed()
        ui.onNodeWithText("南门站 3-222-7410").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("remove_parcel").assertDoesNotExist()
        ui.runOnIdle {
            assertFalse(signals.option(entry)!!.unread)
            assertEquals(listOf(task.id), seen)
            assertEquals(task.snapshot, signals.linked(entry)?.snapshot)
        }
        ui.onNodeWithText("打开应用窗口").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals("entry", shadowOf(ui.activity).nextStartedActivity.getStringExtra("cardId"))
    }

    @Test fun deletingAnAppSummaryTargetsTheEntryAndKeepsTheLinkedTask() {
        signals.configure(entry, false, task.id)
        val events = mutableListOf<String>()
        ui.setContent {
            CompositionLocalProvider(LocalCardSignals provides signals) {
                CardDockTheme { CardWindow(rememberCardWindow(entry), UiFixture.actions(events), {}) }
            }
        }
        ui.onNodeWithText("南门站 3-222-7410").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("delete_${task.id}").assertDoesNotExist()
        ui.onNodeWithTag("delete_${entry.id}").performClick()
        ui.onNodeWithText("「菜鸟」将从卡坞和卡册移除", substring = true).assertIsDisplayed()
        ui.onNodeWithTag("confirm_remove_${entry.id}").performClick()
        assertEquals(listOf("delete:${entry.id}"), events)
        assertNull(shadowOf(ui.activity).nextStartedActivity)
    }

    @Test fun homeMasksSensitiveFieldsAndShowsOnlyTheVerifiedCount() {
        val state = UiFixture.state(emptyList()).copy(cards = listOf(task))
        val seen = mutableListOf<String>()
        ui.setContent {
            CardDockApp(state, UiFixture.actions(mutableListOf()).copy(markResultSeen = { seen.add(it) }))
        }
        ui.onNodeWithText("2 件待取").assertIsDisplayed()
        ui.onNodeWithContentDescription("核验结果有变化").assertIsDisplayed()
        ui.onNodeWithText("3-222-7410", substring = true).assertDoesNotExist()
        assertTrue(seen.isEmpty())
        ui.onNodeWithTag("preview_parcel").performClick()
        ui.onNodeWithText("南门站 3-222-7410").performScrollTo().assertIsDisplayed()
        assertEquals(listOf(task.id), seen)
    }

    @Test fun sameNoticeForEntryAndTaskAppearsOnceAndExpiresAfterNewReading() {
        signals.configure(entry, true, task.id, 25)
        signals.configure(task, true, null, 25)
        signals.posted(CAINIAO_PACKAGE, 30)
        ui.setContent {
            CompositionLocalProvider(LocalCardSignals provides signals) {
                CardDockTheme { CardWindow(rememberCardWindow(entry), UiFixture.actions(mutableListOf()), {}) }
            }
        }
        ui.onNodeWithText("来源应用有通知", substring = true).assertIsDisplayed()
        ui.onNodeWithText("上次核验 · 待取件数").assertIsDisplayed()
        ui.runOnIdle {
            assertFalse(signals.option(entry)!!.unread)
            assertFalse(signals.option(task)!!.unread)
            signals.sync(listOf(entry, task.copy(snapshot = task.snapshot!!.copy(fetchedAt = 40))))
        }
        ui.onNodeWithText("来源应用有通知", substring = true).assertDoesNotExist()
        ui.onNodeWithText("上次核验 · 待取件数").assertDoesNotExist()
        ui.onNodeWithText("待取件数").assertIsDisplayed()
    }

    @Test fun incomingNoticeCannotMakePreviousGuidedCheckLookCurrent() {
        val card = parcel("待取件数：2")
        signals.sync(listOf(card))
        signals.configure(card, true, null, 55)
        ui.setContent {
            CompositionLocalProvider(LocalCardSignals provides signals) {
                CardDockTheme { CardWindow(rememberCardWindow(card), UiFixture.actions(mutableListOf()), {}) }
            }
        }
        ui.onNodeWithText("已检查").assertIsDisplayed()
        ui.runOnIdle { signals.posted("test.source", 60) }
        ui.onNodeWithText("来源应用有通知", substring = true).assertIsDisplayed()
        ui.onNodeWithText("上次核验 · 所选内容").assertIsDisplayed()
        ui.onNodeWithText("已检查").assertDoesNotExist()
    }

    @Test fun newerVerifiedValueTakesPriorityOverAnEarlierUnseenNotification() {
        signals.configure(entry, true, task.id, 25)
        signals.posted(CAINIAO_PACKAGE, 30)
        val state = UiFixture.state(emptyList()).copy(cards = listOf(entry))
        ui.setContent {
            CompositionLocalProvider(LocalCardSignals provides signals) {
                CardDockApp(state, UiFixture.actions(mutableListOf()))
            }
        }
        ui.onNodeWithText("有新通知 · 待核实").assertIsDisplayed()
        val updated = task.copy(snapshot = task.snapshot!!.copy(fetchedAt = 40))
        ui.runOnIdle { signals.sync(listOf(entry, updated)) }
        ui.onNodeWithText("有新通知 · 待核实").assertDoesNotExist()
        ui.onNodeWithContentDescription("核验结果有变化").assertIsDisplayed()
        ui.runOnIdle { signals.sync(listOf(entry, updated.copy(unreadResult = false))) }
        ui.onNodeWithContentDescription("核验结果有变化").assertDoesNotExist()
        ui.onNodeWithText("2 件待取").assertIsDisplayed()
    }

    @Test fun unlinkingClosesDetailWithoutOpeningTheSource() {
        signals.configure(entry, false, task.id)
        var closed = false
        ui.setContent {
            CompositionLocalProvider(LocalCardSignals provides signals) {
                CardDockTheme { CardWindow(rememberCardWindow(entry), UiFixture.actions(mutableListOf()), { closed = true }) }
            }
        }
        ui.onNodeWithContentDescription("卡面与提醒").performClick()
        ui.onNodeWithText("只显示入口").performClick()
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle {
            assertNull(signals.linked(entry))
            assertNull(shadowOf(ui.activity).nextStartedActivity)
            assertTrue(closed)
        }
    }

    @Test fun groupMemberShowsExactlyOnePreviewAndKeepsTheNamedRoute() {
        val route = PageRoute(CAINIAO_PACKAGE, "菜鸟", listOf(PageNavigationStep("包裹")), "校内驿站")
        val first = entry.copy(title = "学校", page = entry.page!!.copy(route = route))
        val other = CardRecord("other", "日历", page = PageTarget(null, 1, controlActivity = "example.calendar/.Main"))
        val group = CompareGroup("daily", "日常", listOf(first.id, other.id))
        val cards = listOf(first, other, task)
        signals.sync(cards)
        signals.configure(first, false, task.id)
        val state = UiFixture.state(emptyList()).copy(cards = cards, groups = listOf(group))
        val seen = mutableListOf<String>()
        val actions = UiFixture.actions(mutableListOf()).copy(markResultSeen = { seen.add(it) })
        ui.setContent {
            CompositionLocalProvider(LocalCardSignals provides signals) { CardDockApp(state, actions) }
        }
        ui.onNodeWithTag("cover_entry").performClick()
        ui.onNodeWithTag("focus_entry").performClick()
        ui.onNodeWithTag("manage_group").assertDoesNotExist()
        ui.onNodeWithText("打开校内驿站").performScrollTo().assertIsDisplayed()
        ui.runOnIdle { assertEquals(listOf(task.id), seen) }
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("focus_entry").assertIsDisplayed()
        ui.runOnIdle { assertNull(shadowOf(ui.activity).nextStartedActivity) }
    }

    @Test fun linkingWhileAnAppWindowIsOpenDoesNotOverlayOrMarkAnotherTaskRead() {
        val seen = mutableListOf<String>()
        val actions = UiFixture.actions(mutableListOf()).copy(markResultSeen = { seen.add(it) })
        ui.setContent {
            CompositionLocalProvider(LocalCardSignals provides signals) {
                CardDockTheme { CardWindow(rememberCardWindow(entry), actions, {}) }
            }
        }
        ui.waitForIdle()
        assertEquals("entry", shadowOf(ui.activity).nextStartedActivity.getStringExtra("cardId"))
        ui.runOnIdle { signals.configure(entry, false, task.id) }
        ui.onNodeWithTag("card_parcel").assertDoesNotExist()
        ui.runOnIdle { assertTrue(seen.isEmpty()) }
    }

    @Test fun guidedCheckOpensSettingsUntilTheNavigationServiceReallyConnects() {
        val card = parcel("待取件数：2").copy(run = RunInfo("id", RunPhase.NEEDS_USER,
            "请先在无障碍设置中开启「卡坞 · 页面导航」。", requiresPageService = true))
        val service = Robolectric.buildService(PageRouteService::class.java).create()
        try {
            ui.setContent {
                CardDockTheme { CardWindow(rememberCardWindow(card), UiFixture.actions(mutableListOf()), {}) }
            }
            ui.onNodeWithText("打开无障碍设置").assertIsDisplayed().performClick()
            ui.waitForIdle()
            assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS,
                shadowOf(ui.activity).nextStartedActivity.action)
            ui.onNodeWithText("重新核验").assertDoesNotExist()
            ui.runOnIdle { ReflectionHelpers.callInstanceMethod<Unit>(service.get(), "onServiceConnected") }
            ui.onNodeWithText("打开无障碍设置").assertDoesNotExist()
            ui.onNodeWithText("页面导航已重新连接，请再试一次。").assertIsDisplayed()
            ui.onNodeWithText("重新核验").assertIsDisplayed()
            ui.onNodeWithText("待取件数：2").assertIsDisplayed()
        } finally { service.destroy() }
    }

    @Test fun loginHandoffDoesNotAskForUnrelatedAccessibilityAccess() {
        val card = task.copy(run = RunInfo("id", RunPhase.NEEDS_USER, "请在菜鸟登录"))
        ui.setContent {
            CardDockTheme { CardWindow(rememberCardWindow(card), UiFixture.actions(mutableListOf()), {}) }
        }
        ui.onNodeWithText("打开无障碍设置").assertDoesNotExist()
        ui.onNodeWithText("请在菜鸟登录").assertIsDisplayed()
        ui.onNodeWithText("重新核验").assertIsDisplayed()
    }

    private fun parcel(value: String): CardRecord {
        val route = PageRoute("test.source", "测试站", listOf(PageNavigationStep("我的包裹")), "包裹详情")
        val target = PageFieldTarget(route, "test.source:id/count", "校园自提点")
        return CardRecord("guided", "测试站 · 校园自提点", rule = target.template().rule,
            kind = target.template().kind, guidedComparison = GuidedComparison.FIELD_CHANGE,
            snapshot = CardSnapshot(listOf(FieldValue("value", "text1", value)), 50, "测试站 · 校园自提点"))
    }

    @Test fun guidedParcelKeepsItsRouteShortcutAndUsesThePaperCoverWithoutRevealingCodes() {
        val card = parcel("待取件数：2")
        for (value in listOf("取件码：123", "待取件数：2 取件码 528", "待取件数：108888", "13800000000")) {
            assertEquals("已核验 · 查看详情", parcel(value).faceSummary())
        }
        val state = UiFixture.state(emptyList()).copy(cards = listOf(card), groups = emptyList())
        ui.setContent { CardDockApp(state, UiFixture.actions(mutableListOf())) }
        ui.onNodeWithText("2 件待取").assertIsDisplayed()
        ui.onNodeWithTag("source_guided").assertHasClickAction()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("paper_art_Parcel", useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("preview_guided").performClick()
        ui.onNodeWithText("text1").assertDoesNotExist()
        ui.onNodeWithText("所选内容").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("待取件数：2").performScrollTo().assertIsDisplayed()
    }
}
