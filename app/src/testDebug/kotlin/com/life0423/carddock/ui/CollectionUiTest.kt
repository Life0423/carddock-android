package com.life0423.carddock.ui

import android.app.Activity
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.RunInfo
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.demo.TemplateCatalog
import com.life0423.carddock.platform.embedding.CardActivityHost
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 在真实 Compose 树上操作。验证收录、启用与拖动时机，不能把点击预览算作业务成功。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CollectionUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val events = mutableListOf<String>()
    private val base = UiFixture.state(TemplateCatalog.templates)
    private val empty = base.copy(cards = emptyList(), groups = emptyList())
    private val apps = listOf("book", "clock").map { id ->
        CardRecord(id, id, page = PageTarget(null, 0L, controlActivity = "$id/.Main"))
    }
    private fun tag(id: String) = ui.onNodeWithTag(id)
    // 选择器在 IO 线程查询桌面入口。PAUSED 模式下还需派发 Android 主线程消息，不能只推进 Compose 帧。
    private fun waitForPickerEntry(id: String) {
        try {
            ui.waitUntil(5000) {
                shadowOf(Looper.getMainLooper()).idle()
                ui.onAllNodesWithTag(id).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (timeout: ComposeTimeoutException) {
            ui.captureScreen("missing_picker_$id")
            throw AssertionError("应用选择器未显示 $id，见 missing_picker_$id.png", timeout)
        }
    }

    private fun album() = CardAlbum(ui.activity)
    private fun openAlbum() {
        tag("tab_profile").performClick()
        tag("my_album").performScrollTo().performClick()
    }

    @Test fun invitationCanBeDeferredAndThePackRemainsOnProfile() {
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        tag("starter_invitation").performClick()
        tag("pack_skip").performClick()
        tag("starter_invitation").assertDoesNotExist()
        ui.onNodeWithTag("tab_profile").performClick()
        tag("my_pack").performScrollTo().performClick()
        tag("sealed_pack").assertIsDisplayed()
        ui.runOnIdle {
            assertFalse(album().opened)
            assertTrue(album().deferred)
            assertTrue(events.isEmpty())
        }
    }

    @Test fun firstGroupKeepsTheUnopenedPackDiscoverableUntilDismissed() {
        val group = CompareGroup("first", "日常", apps.map { it.id })
        ui.setContent { CardDockApp(base.copy(cards = apps, groups = listOf(group)), UiFixture.actions(events)) }
        tag("starter_invitation").assertIsDisplayed()
        ui.onNodeWithContentDescription("稍后在我的卡包中查看").performClick()
        tag("starter_invitation").assertDoesNotExist()
        tag("cover_book").assertIsDisplayed()
    }

    @Test fun saveShatterUndoAndRestoreManageSuggestionsOnly() {
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        tag("starter_invitation").performClick()
        tag("sealed_pack").performTouchInput { swipeUp() }
        tag("save_pick").performClick()
        ui.runOnIdle { assertEquals(PickState.Saved, album().pick(Starter.Meal).state) }
        tag("shatter_pick").performClick()
        tag("undo_shatter").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(PickState.Saved, album().pick(Starter.Meal).state) }
        ui.onNodeWithText("1 / 6").assertIsDisplayed()
        tag("pack_pages").performTouchInput { swipe(centerRight * .78f, centerLeft + Offset(width * .22f, 0f), 360) }
        ui.onNodeWithText("单卡").assertIsDisplayed()
        ui.onNodeWithText("2 / 6").assertIsDisplayed()
        tag("shatter_pick").performScrollTo().performClick()
        ui.runOnIdle {
            val broken = Starter.entries.filter { album().pick(it).state == PickState.Broken }
            assertEquals(listOf(Starter.Parcels), broken)
        }
        tag("recover_picks").performClick()
        tag("recover_Parcels").performClick()
        ui.onNodeWithText("我的卡册").performClick()
        tag("pending_Meal").assertIsDisplayed().performClick()
        tag("suggestion_Meal").assertIsDisplayed()
        ui.runOnIdle {
            assertTrue(album().opened)
            assertEquals(PickState.Available, album().pick(Starter.Parcels).state)
            assertTrue(events.isEmpty())
            assertNull(shadowOf(ui.activity).nextStartedActivity)
        }
    }

    private fun installEntry(pkg: String, label: String = pkg): String {
        val pm = shadowOf(ui.activity.packageManager)
        val target = ComponentName(pkg, "$pkg.Main")
        val info = pm.addActivityIfNotPresent(target).apply {
            exported = true
            enabled = true
            applicationInfo.enabled = true
            nonLocalizedLabel = label
        }
        pm.addOrUpdateActivity(info)
        pm.addIntentFilterForActivity(target, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        return target.flattenToString()
    }

    /** 列表只能预告当前用户可选的桌面组件。选中应用后仍只保存入口。 */
    @Test fun firstApplicationGroupPreselectsTheOriginalCardAndKeepsItsDestination() {
        val clock = installEntry("clock", "时钟")
        installEntry("book", "阅读")
        val route = PageRoute("clock", "时钟", emptyList(), "闹钟")
        val first = CardRecord("wake", "早起", page = PageTarget(null, 10, route, controlActivity = clock))
        val space = mutableStateOf(empty.copy(cards = listOf(first)))
        val actions = UiFixture.actions(events).copy(saveAppGroup = { name, selected ->
            assertEquals(listOf("wake", null), selected.map { it.cardId })
            space.value = empty.copy(cards = listOf(first, apps[0]),
                groups = listOf(CompareGroup("daily", name, listOf(first.id, "book"))))
            "daily"
        })
        ui.setContent { CardDockApp(space.value, actions) }
        tag("first_group").assertTextContains("用这张建组").performClick()
        waitForPickerEntry("quick_app_clock")
        tag("quick_app_clock").assertIsOn()
        tag("quick_group_next").assertIsNotEnabled()
        tag("quick_app_book").performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_name").assertTextContains("早起 · 阅读")
        ui.onNodeWithText("复用「早起」").assertExists()
        tag("quick_group_next").performClick()
        tag("member_wake").assertIsSelected()
        tag("preview_back").performClick()
        tag("space_switch").assertTextEquals("卡坞")
    }

    @Test fun groupsPageAfterCreatingFromInstalledAppsReturnsToItsOwnList() {
        installEntry("clock", "时钟")
        installEntry("book", "阅读")
        val space = mutableStateOf(empty)
        val actions = UiFixture.actions(events).copy(saveAppGroup = { name, _ ->
            space.value = empty.copy(cards = apps, groups = listOf(CompareGroup("new", name, apps.map { it.id })))
            "new"
        })
        ui.setContent { CardDockApp(space.value, actions) }
        tag("space_switch").performClick()
        tag("space_Groups").performClick()
        ui.onNodeWithText("选择应用建组").performClick()
        waitForPickerEntry("quick_app_clock")
        tag("quick_app_book").performClick()
        tag("quick_app_clock").performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_next").performClick()
        tag("member_book").assertIsSelected()
        tag("preview_back").performClick()
        tag("space_switch").assertTextEquals("卡组")
    }

    @Test fun appPickerHintsAtVisibleWidgetsWithoutBindingOrChangingTheEntry() {
        val widgets = CoverWidgets(ui.activity)
        val clock = installEntry("example.clock", "时钟")
        val reader = installEntry("example.reader", "阅读")
        val camera = installEntry("example.camera", "相机")
        fun register(pkg: String, category: Int, features: Int = 0) {
            val info = AppWidgetProviderInfo().apply {
                provider = ComponentName(pkg, "$pkg.Tile")
                widgetCategory = category
                widgetFeatures = features
            }
            shadowOf(widgets.manager).addInstalledProvidersForProfile(android.os.Process.myUserHandle(), info)
        }
        register("example.clock", AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)
        register("example.reader", AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER)
        register("example.camera", AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD)
        val saves = mutableListOf<PageTarget>()
        ui.setContent {
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                PageCreator("", { _, page -> saves += page; true }, {}, entry = PageEntry.Application)
            }
        }
        ui.waitUntil(5000) { ui.onAllNodesWithText("有小组件").fetchSemanticsNodes().isNotEmpty() }
        tag("control_$clock").assertTextContains("有小组件")
        tag("control_$reader").assertTextEquals("阅读")
        tag("control_$camera").assertTextEquals("相机").performClick()
        ui.onNodeWithText("添加后可选组件做封面").assertDoesNotExist()
        ui.onNodeWithText("重选").performClick()
        tag("control_$clock").performClick()
        ui.onNodeWithText("添加后可选组件做封面").assertIsDisplayed()
        tag("save_control_page").performClick()
        ui.runOnIdle {
            assertEquals(listOf(PageTarget(null, 0L, controlActivity = clock)), saves)
            assertTrue(widgets.ids.isEmpty())
            assertNull(shadowOf(ui.activity).nextStartedActivityForResult)
        }
    }

    @Test fun addingAndClosingAnAppDoesNotCountUntilItActuallyOpens() {
        val component = installEntry("example.clock")
        val space = mutableStateOf(empty)
        val actions = UiFixture.actions(events).copy(savePage = { name, page ->
            assertEquals(component, page.controlActivity)
            assertNull(page.route)
            space.value = empty.copy(cards = listOf(CardRecord("daily", name, page = page)))
            true
        })
        ui.setContent { CardDockApp(space.value, actions) }
        tag("first_page").performClick()
        tag("create_app").performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("control_$component").fetchSemanticsNodes().isNotEmpty() }
        tag("control_$component").performClick()
        tag("save_control_page").performClick()
        tag("preview_daily").assertIsDisplayed()
        ui.runOnIdle {
            assertEquals(0, album().entry("daily").days)
            assertNull(shadowOf(ui.activity).nextStartedActivity)
        }
        for ((code, days) in listOf(Activity.RESULT_CANCELED to 0, Activity.RESULT_OK to 1,
            CardActivityHost.RESULT_OPENED_EXTERNALLY to 1)) {
            tag("preview_daily").performClick()
            ui.waitForIdle()
            val launch = shadowOf(ui.activity).nextStartedActivityForResult
            assertEquals(component, launch.intent.getStringExtra("component"))
            ui.runOnIdle { ui.activity.activityResultRegistry.dispatchResult(launch.requestCode, code, null) }
            tag("preview_daily").assertIsDisplayed()
            ui.runOnIdle { assertEquals(days, album().entry("daily").days) }
        }
    }

    @Test fun savingAnApplicationFromFilteredResultsRevealsTheNewCard() {
        val component = installEntry("example.clock")
        val before = apps.first()
        val space = mutableStateOf(empty.copy(cards = listOf(before)))
        ui.setContent { CardDockApp(space.value, UiFixture.actions(events).copy(savePage = { title, page ->
            space.value = empty.copy(cards = listOf(before, CardRecord("added", title, page = page)))
            true
        })) }
        ui.onNodeWithContentDescription("搜索卡片").performClick()
        tag("space_search").performTextInput("book")
        tag("open_creator").performClick()
        tag("create_app").performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("control_$component").fetchSemanticsNodes().isNotEmpty() }
        tag("control_$component").performClick()
        tag("save_control_page").performClick()
        tag("preview_added").assertIsDisplayed()
        tag("space_search").assertDoesNotExist()
        tag("stack_hint").assertIsDisplayed()
        // 新增定位结束后，用户的下一次搜索应在离开再进入首页时保留。
        ui.onNodeWithContentDescription("搜索卡片").performClick()
        tag("space_search").performTextInput("book")
        tag("tab_profile").performClick()
        ui.waitForIdle()
        tag("tab_space").performClick()
        tag("space_search").assertTextContains("book")
        tag("preview_added").assertDoesNotExist()
    }

    @Test fun appPickerRevealsAStoredCardAndMakesCopiesOnlyOnExplicitRequest() {
        val component = installEntry("example.clock", "时钟")
        val saved = CardRecord("alarm", "起床", page = PageTarget(null, 0L, controlActivity = component))
        val local = album()
        local.reconcile(setOf(saved.id), emptySet())
        local.place(saved.id, Placement.Stored)
        local.used(saved.id)
        ui.setContent {
            CardDockApp(empty.copy(cards = listOf(saved)), UiFixture.actions(events).copy(savePage = { title, target ->
                assertEquals("时钟", title)
                assertEquals(component, target.controlActivity)
                events += "saved"
                true
            }))
        }
        fun choose() {
            tag("open_creator").performClick()
            tag("create_app").performClick()
            ui.waitUntil(5000) { ui.onAllNodesWithTag("control_$component").fetchSemanticsNodes().isNotEmpty() }
            tag("control_$component").performClick()
        }
        choose()
        ui.onNodeWithText("已有「起床」").assertIsDisplayed()
        ui.mainClock.autoAdvance = false
        try {
            tag("reveal_control_page").assertTextContains("将已有卡片放回首页").performClick()
            ui.mainClock.advanceTimeBy(1440)
            ui.onNodeWithText("卡片已归位").assertIsDisplayed()
            ui.onNodeWithText("获得新卡").assertDoesNotExist()
            ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
            ui.mainClock.advanceTimeBy(64)
            tag("card_receipt").assertDoesNotExist()
        } finally {
            ui.mainClock.autoAdvance = true
        }
        tag("preview_alarm").assertIsDisplayed()
        ui.runOnIdle {
            assertEquals(Placement.Shown, album().entry(saved.id).place)
            assertEquals(1, album().entry(saved.id).days)
            assertEquals(CardFinish.Green, album().entry(saved.id).face)
            assertTrue(events.isEmpty())
            assertNull(shadowOf(ui.activity).nextStartedActivity)
        }
        choose()
        tag("reveal_control_page").assertTextContains("定位已有卡片")
        tag("save_control_page").assertTextContains("另建一张").performClick()
        ui.runOnIdle { assertEquals(listOf("saved"), events) }
    }

    @Test fun locateExistingApplicationAlsoFindsAnOffscreenPersonalizedCover() {
        val component = installEntry("example.clock", "时钟")
        val saved = CardRecord("alarm", "起床", page = PageTarget(null, 0L, controlActivity = component),
            coverUri = "android.resource://${ui.activity.packageName}/drawable/demo_canal")
        val before = (1..18).map { i ->
            CardRecord("entry$i", "应用 $i", page = PageTarget(null, 0L, controlActivity = "app.$i/.Main"),
                pinOrder = i.takeIf { i < 3 })
        }
        ui.setContent { CardDockApp(empty.copy(cards = before + saved), UiFixture.actions(events)) }
        tag("preview_alarm").assertDoesNotExist()
        tag("open_creator").performClick()
        tag("create_app").performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("control_$component").fetchSemanticsNodes().isNotEmpty() }
        tag("control_$component").performClick()
        tag("reveal_control_page").performClick()
        tag("preview_alarm").assertIsDisplayed()
        ui.runOnIdle { assertTrue(events.isEmpty()) }
    }

    @Test fun singleAppConfirmationCannotSaveAnEntryDisabledWhileAway() {
        val component = installEntry("example.clock", "时钟")
        val target = requireNotNull(ComponentName.unflattenFromString(component))
        ui.setContent { CardDockApp(empty, UiFixture.actions(events)) }
        tag("first_page").performClick()
        tag("create_app").performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("control_$component").fetchSemanticsNodes().isNotEmpty() }
        tag("control_$component").performClick()
        tag("save_control_page").assertIsDisplayed()
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        val pm = shadowOf(ui.activity.packageManager)
        pm.addOrUpdateActivity(pm.addActivityIfNotPresent(target).apply { exported = false })
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.waitUntil(5000) { ui.onAllNodesWithText("原应用入口已不可用，请重新选择。").fetchSemanticsNodes().isNotEmpty() }
        tag("save_control_page").assertDoesNotExist()
        assertTrue(events.isEmpty())
    }

    @Test fun parcelSuggestionCanShowAnExistingStoredEntryWithoutMakingACopy() {
        val pkg = Starter.Parcels.packages.first()
        val component = installEntry(pkg)
        val saved = CardRecord("parcel", "自定取件入口", page = PageTarget(null, 0L, controlActivity = component))
        val other = saved.copy(id = "duplicate", title = "第二个入口")
        val local = album()
        local.reconcile(setOf(saved.id, other.id), emptySet())
        local.place(saved.id, Placement.Stored)
        local.used(saved.id)
        local.unseal()
        val actions = UiFixture.actions(events).copy(saveWidgetPage = { _, _ -> error("不应复制已有的入口") })
        ui.setContent { CardDockApp(empty.copy(cards = listOf(saved, other)), actions) }
        tag("tab_profile").performClick()
        tag("my_pack").performScrollTo().performClick()
        ui.onNodeWithContentDescription("下一张建议").performClick()
        tag("activate_pick").performClick()
        waitForPickerEntry("quick_app_$pkg")
        tag("quick_group_next").performClick()
        ui.onNodeWithText("复用已收录的「自定取件入口」，保留原名称和使用记录。").assertExists()
        tag("quick_group_next").performClick()
        tag("preview_parcel").assertIsDisplayed()
        ui.runOnIdle {
            val updated = album()
            assertEquals(saved.id, updated.pick(Starter.Parcels).target)
            assertEquals(Placement.Shown, updated.entry(saved.id).place)
            assertEquals(1, updated.entry(saved.id).days)
            assertTrue(events.isEmpty())
            assertNull(shadowOf(ui.activity).nextStartedActivity)
        }
    }

    @Test fun changingSuggestedAppsUpdatesOnlyAnAutomaticName() {
        listOf("app.one", "app.two", "app.three").forEach(::installEntry)
        val restore = StateRestorationTester(ui)
        restore.setContent {
            AppGroupPicker(Starter.Meal.title, starter = Starter.Meal, save = { _, _ -> error("不应保存") },
                onSaved = {}, onExisting = null, onClose = {})
        }
        waitForPickerEntry("quick_app_app.one")
        ui.onNodeWithText("未找到推荐应用").assertIsDisplayed()
        ui.onNodeWithText("美团、京东、淘宝").assertIsDisplayed()
        ui.onNodeWithText("至少选 2 个应用").assertIsDisplayed()
        tag("quick_app_app.one").assertIsDisplayed().assertIsOff()
        tag("quick_group_next").assertIsNotEnabled()
        tag("quick_group_other").assertDoesNotExist()
        tag("quick_app_app.one").performClick()
        tag("quick_app_app.two").performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_name").assertTextContains("app.one · app.two")
        ui.onNodeWithContentDescription("返回").performClick()
        tag("quick_app_app.two").performClick()
        tag("quick_app_app.three").performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_name").assertTextContains("app.one · app.three").performTextReplacement("我的常用")
        restore.emulateSavedInstanceStateRestore()
        waitForPickerEntry("quick_group_name")
        tag("quick_group_name").assertTextContains("我的常用")
        ui.onNodeWithContentDescription("返回").performClick()
        tag("quick_app_app.one").assertIsOn()
        tag("quick_app_app.three").assertIsOn()
        tag("quick_app_app.two").performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_name").assertTextContains("我的常用")
    }

    @Test fun losingTheOnlyCustomEntryRequiresConfirmationAndRebuildsTheName() = restoreMealWithoutExtra(null)

    @Test fun losingTheOnlyCustomEntryKeepsTheEditedName() = restoreMealWithoutExtra("我的午餐")

    /** 确认页恢复时自选入口不再对外开放。即使剩下两项满足推荐，也要重新确认后才能激活。 */
    private fun restoreMealWithoutExtra(customName: String?) {
        val meal = Starter.Meal
        val entries = listOf(installEntry(meal.packages[0], "美团"), installEntry(meal.packages[1], "京东"))
        val extra = requireNotNull(ComponentName.unflattenFromString(installEntry("app.other", "日历")))
        val restore = StateRestorationTester(ui)
        restore.setContent {
            AppGroupPicker(meal.title, starter = meal, save = { name, apps ->
                assertEquals(entries, apps.map { it.activity })
                events += name
                "lunch"
            }, onSaved = {}, onExisting = null, onClose = {}, onActivate = { events += it })
        }
        waitForPickerEntry("quick_group_other")
        tag("quick_group_other").performClick()
        tag("quick_app_app.other").performClick()
        tag("quick_group_next").performClick()
        tag("link_starter").assertIsOff()
        tag("quick_group_name").assertTextContains("美团 · 京东 · 日历")
        if (customName != null) tag("quick_group_name").performTextReplacement(customName)

        val pm = shadowOf(ui.activity.packageManager)
        pm.addOrUpdateActivity(pm.addActivityIfNotPresent(extra).apply { exported = false })
        restore.emulateSavedInstanceStateRestore()
        ui.waitUntil(5000) { ui.onAllNodes(hasTestTag("quick_group_next") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        tag("quick_group_name").assertDoesNotExist()
        meal.packages.take(2).forEach { tag("quick_app_$it").assertIsOn() }
        tag("quick_app_app.other").assertDoesNotExist()
        tag("quick_group_next").assertTextContains("下一步").performClick()
        val expected = customName ?: meal.title
        tag("quick_group_name").assertTextContains(expected)
        tag("link_starter").assertDoesNotExist()
        ui.runOnIdle { assertTrue(events.isEmpty()) }
        tag("quick_group_next").assertTextContains("保存卡组").performClick()
        ui.runOnIdle { assertEquals(listOf(expected, "lunch"), events) }
    }

    @Config(qualifiers = "zh-rCN-w320dp-h640dp-port-xxhdpi")
    @Test fun partialMealKeepsTheSearchAndRenumbersSelectionsAcrossFilters() {
        val jd = installEntry("com.jingdong.app.mall", "京东")
        val calendar = installEntry("app.calendar", "日历")
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.5f)) {
                AppGroupPicker(Starter.Meal.title, starter = Starter.Meal, save = { name, entries ->
                    assertEquals(listOf(calendar, jd), entries.map { it.activity })
                    events += name
                    "day"
                }, onSaved = {}, onExisting = null, onClose = {})
            }
        }
        waitForPickerEntry("quick_app_com.jingdong.app.mall")
        ui.onNodeWithText("推荐应用 · 本机可用 1 个").assertIsDisplayed()
        ui.onNodeWithText("未找到 美团、淘宝").assertIsDisplayed()
        tag("quick_app_com.jingdong.app.mall").assertIsOn()
        tag("quick_app_app.calendar").assertIsOff()
        tag("quick_group_other").assertDoesNotExist()
        tag("quick_group_next").assertIsNotEnabled()
        val search = tag("quick_group_search")
        search.performTextReplacement("日历")
        search.performImeAction()
        tag("quick_app_app.calendar").assertIsDisplayed().performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_name").assertTextContains("京东 · 日历")
        ui.onNodeWithContentDescription("返回").performClick()
        search.assertTextContains("日历")
        tag("quick_selected_com.jingdong.app.mall").assertTextContains("1 · 京东").performClick()
        tag("quick_selected_app.calendar").assertTextContains("1 · 日历")
        tag("quick_group_next").assertIsNotEnabled()
        ui.onNodeWithContentDescription("清空搜索").performClick()
        tag("quick_app_com.jingdong.app.mall").assertIsOff().performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_name").assertTextContains("日历 · 京东")
        ui.runOnIdle { assertTrue(events.isEmpty()) }
        tag("quick_group_next").performClick()
        ui.runOnIdle {
            assertEquals(listOf("日历 · 京东"), events)
            assertNull(shadowOf(ui.activity).nextStartedActivity)
        }
    }

    @Test fun sportsRouteHintRequiresTheSelectedWeChatEntry() {
        checkRouteHint(Starter.Sports, "com.tencent.mm", "微信", "南望体育")
    }

    @Test fun campusRouteHintRequiresTheSelectedChaoxingEntry() {
        checkRouteHint(Starter.Campus, "com.chaoxing.mobile", "学习通", "学习通卡片中设置直达页面")
    }

    /** 即使同名应用仍被选中，也不能把它当成原来的直达来源。 */
    private fun checkRouteHint(starter: Starter, pkg: String, label: String, hint: String) {
        installEntry(pkg, label)
        installEntry("com.android.calendar", "日历")
        installEntry("app.other", label)
        ui.setContent {
            AppGroupPicker(starter.title, starter = starter, save = { _, _ -> error("不应保存") },
                onSaved = {}, onExisting = null, onClose = {})
        }
        waitForPickerEntry("quick_app_$pkg")
        tag("quick_app_$pkg").assertIsOn()
        tag("quick_app_com.android.calendar").assertIsOn()
        ui.onNodeWithText("直达", substring = true).assertDoesNotExist()
        tag("quick_group_next").performClick()
        ui.onNodeWithText(hint, substring = true).assertIsDisplayed()
        ui.onNodeWithContentDescription("返回").performClick()
        tag("quick_app_$pkg").performClick()
        tag("quick_group_next").assertIsNotEnabled()
        tag("quick_group_other").performClick()
        tag("quick_app_app.other").assertIsOff().performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_name").assertTextContains("日历 · $label")
        ui.onNodeWithText("直达", substring = true).assertDoesNotExist()
    }

    @Test fun pickingOtherAppsDoesNotTurnAnOrdinaryGroupIntoAMealComparison() = saveCustomSuggestion(false)

    @Test fun userCanStillChooseToActivateAStarterWithOtherApps() = saveCustomSuggestion(true)

    private fun saveCustomSuggestion(activate: Boolean) {
        val entries = listOf("app.one", "app.two").map(::installEntry)
        val space = mutableStateOf(empty)
        val actions = UiFixture.actions(events).copy(saveAppGroup = { name, selected ->
            assertEquals(entries, selected.map { it.activity })
            events += name
            space.value = empty.copy(cards = apps, groups = listOf(CompareGroup("other", name, apps.map { it.id })))
            "other"
        })
        ui.setContent { CardDockApp(space.value, actions) }
        tag("example_deck").performClick()
        tag("example_create").performClick()
        waitForPickerEntry("quick_app_app.one")
        tag("quick_group_other").assertDoesNotExist()
        tag("quick_app_app.one").performClick()
        tag("quick_app_app.two").performClick()
        tag("quick_group_next").performClick()
        tag("link_starter").assertIsOff()
        if (activate) tag("link_starter").performClick().assertIsOn()
        tag("quick_group_next").performClick()
        if (activate) tag("group_prices").assertIsDisplayed() else tag("group_destination").assertIsDisplayed()
        ui.runOnIdle {
            assertEquals(listOf("app.one · app.two"), events)
            assertEquals(if (activate) "other" else null, album().pick(Starter.Meal).target)
        }
    }

    @Test fun ordinaryPairStartsWithAnEditableNameAndRespectsChanges() {
        installEntry("app.one", "时钟")
        installEntry("app.two", "日历")
        ui.setContent {
            AppGroupPicker("", save = { _, _ -> error("不应保存") }, onSaved = {}, onExisting = null, onClose = {})
        }
        waitForPickerEntry("quick_app_app.one")
        tag("quick_app_app.one").performClick()
        tag("quick_app_app.two").performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_name").assertTextContains("时钟 · 日历").performTextReplacement("早安")
        tag("link_starter").assertDoesNotExist()
        ui.onNodeWithContentDescription("返回").performClick()
        tag("quick_group_next").performClick()
        tag("quick_group_name").assertTextContains("早安")
    }

    @Test fun mealGuideAndStarterShareRecommendationsAndTheConfirmedGroup() {
        val packages = Starter.Meal.packages.take(2)
        val installed = packages.map(::installEntry)
        val space = mutableStateOf(empty)
        val actions = UiFixture.actions(events).copy(saveAppGroup = { name, entries ->
            assertEquals(installed, entries.map { it.activity })
            events += name
            space.value = empty.copy(cards = apps, groups = listOf(CompareGroup("lunch", name, apps.map { it.id })))
            "lunch"
        })
        ui.setContent { CardDockApp(space.value, actions) }
        tag("example_deck").performClick()
        tag("example_create").assertIsDisplayed().performClick()
        tag("quick_group_search").assertIsDisplayed()
        waitForPickerEntry("quick_app_${packages.first()}")
        packages.forEach { tag("quick_app_$it").assertIsOn() }
        tag("quick_group_next").performClick()
        ui.runOnIdle { assertNull(album().pick(Starter.Meal).target) }
        tag("quick_group_next").performClick()
        tag("member_book").assertIsSelected()
        ui.runOnIdle {
            assertEquals("lunch", album().pick(Starter.Meal).target)
            assertFalse(album().opened)
        }
        tag("preview_back").performClick()
        tag("tab_profile").performClick()
        tag("replay_guide").performScrollTo().performClick()
        tag("example_create").assertTextContains("打开已建卡组").performClick()
        tag("member_book").assertIsSelected()
        ui.runOnIdle { assertEquals(listOf(Starter.Meal.title), events) }
    }

    @Test fun starterMatchesOnlyInstalledAppsAndRequiresConfirmationToSave() {
        val sources = Starter.Meal.packages.take(2)
        val components = sources.map(::installEntry)
        val space = mutableStateOf(empty)
        val actions = UiFixture.actions(events).copy(saveAppGroup = { name, entries ->
            events += name
            assertEquals(components, entries.map { it.activity })
            space.value = empty.copy(cards = apps, groups = listOf(CompareGroup("a", name, apps.map { it.id })))
            "a"
        })
        ui.setContent { CardDockApp(space.value, actions) }
        tag("starter_invitation").performClick()
        tag("unseal").performClick()
        tag("activate_pick").performClick()
        waitForPickerEntry("quick_app_${sources.first()}")
        sources.forEach { tag("quick_app_$it").assertIsOn() }
        tag("quick_app_${Starter.Meal.packages.last()}").assertDoesNotExist()
        tag("quick_app_${sources.first()}").performClick()
        tag("quick_group_next").assertIsNotEnabled()
        tag("quick_app_${sources.last()}").performClick()
        sources.forEach { tag("quick_app_$it").performClick() }
        tag("quick_group_next").performClick()
        ui.runOnIdle {
            assertTrue(events.isEmpty())
            assertEquals(PickState.Available, album().pick(Starter.Meal).state)
        }
        tag("quick_group_next").performClick()
        tag("member_book").assertIsSelected()
        tag("preview_back").performClick()
        tag("tab_profile").performClick()
        tag("my_pack").performScrollTo().performClick()
        tag("shatter_pick").assertDoesNotExist()
        ui.onNodeWithText("book、clock").assertIsDisplayed()
        ui.onNodeWithText(Starter.Meal.sources).assertDoesNotExist()
        ui.runOnIdle {
            assertEquals(listOf("今天吃什么"), events)
            assertEquals("a", album().pick(Starter.Meal).target)
            assertNull(shadowOf(ui.activity).nextStartedActivity)
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-port-xxhdpi")
    fun smallAlbumKeepsTheOpenAndPlaceActionsAboveTheBottomEdge() {
        ui.setContent { CardDockApp(empty.copy(cards = apps), UiFixture.actions(events)) }
        openAlbum()
        tag("owned_book").performClick()
        fun verifyButtons() {
            val bottom = tag("album_screen").getUnclippedBoundsInRoot().bottom
            listOf("change_placement", "album_open").forEach { id ->
                val box = tag(id).assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue("$id · $box 超出卡册 $bottom", box.bottom <= bottom)
            }
        }
        verifyButtons()
        tag("album_flip").performClick()
        verifyButtons()
        tag("finish_Foil").performScrollTo().performClick()
        verifyButtons()
    }

    @Test fun storingAndShowingAMemberDoesNotDuplicateItOrChangeItsGroups() {
        val groups = listOf("a", "b").map { CompareGroup(it, "分组$it", apps.map { card -> card.id }) }
        ui.setContent { CardDockApp(base.copy(cards = apps, groups = groups), UiFixture.actions(events)) }
        tag("preview_book").assertDoesNotExist()
        openAlbum()
        tag("owned_book").performClick()
        tag("album_flip").performClick()
        ui.onNodeWithText("分组a、分组b").assertIsDisplayed()
        tag("finish_Foil").performScrollTo().performClick()
        tag("apply_finish").assertDoesNotExist()
        tag("change_placement").assertIsDisplayed().performClick()
        tag("collection_back").performClick()
        tag("collection_back").performClick()
        tag("tab_space").performClick()
        tag("preview_book").performScrollTo().assertIsDisplayed()
        tag("preview_a").performScrollTo().assertIsDisplayed()
        tag("preview_b").performScrollTo().assertIsDisplayed()
        openAlbum()
        tag("owned_book").performClick()
        tag("change_placement").assertIsDisplayed().performClick()
        tag("collection_back").performClick()
        tag("collection_back").performClick()
        tag("tab_space").performClick()
        tag("preview_book").assertDoesNotExist()
        ui.runOnIdle {
            assertEquals(Placement.Stored, album().entry("book").place)
            assertEquals(CardFinish.White, album().entry("book").face)
            assertTrue(events.isEmpty())
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w392dp-h760dp-port-xxhdpi")
    fun largeTextShowsUpgradeProgressAndActionsTogetherOnTallPhones() {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.4f)) {
                CardDockApp(empty.copy(cards = apps), UiFixture.actions(events))
            }
        }
        openAlbum()
        tag("owned_book").performClick()
        val progress = tag("apply_finish").assertIsDisplayed().getUnclippedBoundsInRoot()
        val actions = tag("change_placement").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("升级选项 $progress 应完整显示在操作区 $actions 上方", progress.bottom <= actions.top)
        tag("album_open").assertIsDisplayed()
    }

    @Test fun storingAPinnedCardUnpinsItAndPinningItAgainReturnsItToTheDesk() {
        val card = apps.first()
        val pinned = empty.copy(cards = listOf(card.copy(pinOrder = 1)))
        val space = mutableStateOf(pinned)
        val actions = UiFixture.actions(events).copy(togglePin = { id ->
            assertEquals(card.id, id)
            space.value = empty.copy(cards = listOf(card))
        })
        ui.setContent { CardDockApp(space.value, actions) }
        openAlbum()
        tag("owned_book").performClick()
        ui.onNodeWithText("取消置顶并收回").assertIsDisplayed().performClick()
        ui.onNodeWithText("放到首页").assertExists()
        tag("collection_back").performClick()
        tag("collection_back").performClick()
        tag("tab_space").performClick()
        tag("preview_book").assertDoesNotExist()
        ui.runOnIdle { space.value = pinned }
        tag("preview_book").assertIsDisplayed()
    }

    @Test fun unreadableSpaceDoesNotPruneLocalFinishes() {
        val album = album()
        album.reconcile(setOf("book"), emptySet())
        album.used("book")
        ui.setContent { CardDockApp(empty.copy(collectionLoadFailed = true), UiFixture.actions(events)) }
        ui.runOnIdle { assertEquals(1, album().entry("book").days) }
    }

    @Test fun onlyViewingVerifiedResultsCountsNotAutomaticRefreshOrAFailedRun() {
        val ok = UiFixture.card
        val failed = ok.copy(id = "failed", run = RunInfo("fail", RunPhase.FAILED))
        ui.setContent { CardDockApp(empty.copy(cards = listOf(ok, failed)), UiFixture.actions(events)) }
        ui.runOnIdle { assertEquals(0, album().entry(ok.id).days) }
        tag("preview_failed").performClick()
        tag("preview_back").performClick()
        repeat(2) {
            tag("preview_${ok.id}").performClick()
            tag("preview_back").performClick()
        }
        ui.runOnIdle {
            assertEquals(1, album().entry(ok.id).days)
            assertEquals(0, album().entry("failed").days)
        }
    }

    @Test fun backgroundUpdateOfAnOpenDetailDoesNotEarnADayButSuccessfulManualRefreshDoes() {
        val ok = UiFixture.card
        val space = mutableStateOf(empty.copy(cards = listOf(ok.copy(snapshot = null, run = null))))
        val actions = UiFixture.actions(events).copy(refreshCard = {
            space.value = empty.copy(cards = listOf(ok.copy(run = RunInfo("manual", RunPhase.SUCCEEDED))))
        })
        ui.setContent { CardDockApp(space.value, actions) }
        tag("preview_${ok.id}").performClick()
        tag("refresh_${ok.id}").assertExists()
        ui.runOnIdle { space.value = empty.copy(cards = listOf(ok.copy(run = RunInfo("auto", RunPhase.SUCCEEDED)))) }
        ui.runOnIdle { assertEquals(0, album().entry(ok.id).days) }
        tag("refresh_${ok.id}").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(1, album().entry(ok.id).days) }
    }

    @Test fun manualRetryCanSucceedWithAnEarlierScheduledCheckStillPending() {
        val ok = UiFixture.card
        val pending = ok.copy(snapshot = null, run = RunInfo("scheduled", RunPhase.NEEDS_USER), refreshPendingAt = 123L)
        val space = mutableStateOf(empty.copy(cards = listOf(pending)))
        val actions = UiFixture.actions(events).copy(resumeCard = {
            space.value = empty.copy(cards = listOf(pending.copy(run = RunInfo("retry", RunPhase.QUEUED))))
        })
        ui.setContent { CardDockApp(space.value, actions) }
        tag("preview_${ok.id}").performClick()
        tag("resume_${ok.id}").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(0, album().entry(ok.id).days) }
        ui.runOnIdle { space.value = empty.copy(cards = listOf(ok.copy(run = RunInfo("retry", RunPhase.SUCCEEDED)))) }
        ui.runOnIdle { assertEquals(1, album().entry(ok.id).days) }
    }

    @Test fun restoringAnOpenDetailDoesNotTurnBackgroundWorkIntoUsage() {
        val ok = UiFixture.card
        val space = mutableStateOf(empty.copy(cards = listOf(ok.copy(snapshot = null, run = null))))
        val restore = StateRestorationTester(ui)
        restore.setContent { CardDockApp(space.value, UiFixture.actions(events)) }
        tag("preview_${ok.id}").performClick()
        ui.runOnIdle { space.value = empty.copy(cards = listOf(ok.copy(run = RunInfo("auto", RunPhase.SUCCEEDED)))) }
        ui.runOnIdle { assertEquals(0, album().entry(ok.id).days) }
        restore.emulateSavedInstanceStateRestore()
        tag("preview_back").assertIsDisplayed()
        ui.runOnIdle { assertEquals(0, album().entry(ok.id).days) }
        tag("preview_back").performClick()
        tag("preview_${ok.id}").performClick()
        ui.runOnIdle { assertEquals(1, album().entry(ok.id).days) }
    }

    @Test fun openingTheOriginalTaskChatFromAnAlbumDetailRevealsIt() {
        val card = UiFixture.card
        AssistantConversations(ui.activity.application).store(
            TaskCreationThread("original", cardId = card.id, coverStepDone = true).reply("这是之前的建卡记录"))
        ui.setContent { CardDockApp(empty.copy(cards = listOf(card)), UiFixture.actions(events)) }
        openAlbum()
        tag("owned_${card.id}").performClick()
        tag("album_open").assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription("任务卡设置").performClick()
        ui.onNodeWithText("建卡会话").performClick()
        tag("album_screen").assertDoesNotExist()
        ui.onNodeWithText("这是之前的建卡记录").assertIsDisplayed()
    }

    @Test fun assistantPickerForPlainAppsReturnsToSelectionThenRestoresOriginalQuestion() {
        ui.setContent { CardDockApp(empty.copy(cards = apps), UiFixture.actions(events)) }
        tag("space_switch").performClick()
        tag("space_Groups").performClick()
        ui.onNodeWithText("助手对比").performClick()
        tag("compare_prompt").performTextInput("适合午休的应用")
        ui.onNodeWithText("选择已有卡片").performScrollTo().performClick()
        tag("group_name").performTextInput("待选")
        apps.forEach { tag("select_${it.id}").performClick() }
        tag("compare_selected").performClick()
        tag("compare_prompt").assertTextContains("对比book、clock，重点看")
        ui.onNodeWithContentDescription("返回").performClick()
        tag("group_name").assertTextContains("待选")
        apps.forEach { tag("select_${it.id}").assertIsOn() }
        ui.onNodeWithContentDescription("关闭").performClick()
        tag("compare_prompt").assertTextContains("适合午休的应用")
        ui.onNodeWithContentDescription("返回").performClick()
        tag("space_switch").assertTextContains("卡组")
        ui.runOnIdle { assertTrue(events.isEmpty()) }
    }

    @Test fun groupsPageComparisonRestoresItsNameAndMembersWhenReturning() {
        ui.setContent { CardDockApp(empty.copy(cards = apps), UiFixture.actions(events)) }
        tag("space_switch").performClick()
        tag("space_Groups").performClick()
        ui.onNodeWithText("选择卡片对比").performClick()
        tag("group_name").performTextInput("午休")
        apps.forEach { tag("select_${it.id}").performClick() }
        tag("compare_selected").performClick()
        tag("compare_prompt").assertTextContains("对比book、clock，重点看")
        ui.onNodeWithContentDescription("返回").performClick()
        tag("group_name").assertTextContains("午休")
        apps.forEach { tag("select_${it.id}").assertIsOn() }
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.onNodeWithText("选择卡片对比").performClick()
        apps.forEach { tag("select_${it.id}").assertIsOff() }
        ui.runOnIdle { assertTrue(events.isEmpty()) }
    }

    private fun drag(from: String, to: String, hold: Long = 650L) {
        val start = tag("preview_$from").fetchSemanticsNode().boundsInRoot.center
        val end = tag("preview_$to").fetchSemanticsNode().boundsInRoot.center
        ui.onRoot().performTouchInput {
            down(start)
            advanceEventTime(hold)
            moveBy(Offset(1f, 0f))
            moveTo(end, 160)
            up()
        }
    }

    @Test fun draggingAboveAPartlyVisibleFirstRowCancelsInsteadOfSelectingIt() {
        val cards = List(18) { apps.first().copy(id = "slot$it", title = "时钟 $it") }
        ui.setContent { CardDockApp(empty.copy(cards = cards), UiFixture.actions(events)) }
        val list = tag("space_list")
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 156f) }
        val top = list.fetchSemanticsNode().boundsInRoot.top
        val clipped = tag("preview_slot0").fetchSemanticsNode()
        assertTrue(clipped.positionInRoot.y < top && clipped.boundsInRoot.bottom > top)
        val start = tag("preview_slot5").fetchSemanticsNode().boundsInRoot.center
        ui.onRoot().performTouchInput {
            down(start)
            advanceEventTime(650)
            moveBy(Offset(1f, 0f))
            moveTo(Offset(clipped.boundsInRoot.center.x, top - 5f), 120)
            up()
        }
        tag("group_name").assertDoesNotExist()
        ui.runOnIdle { assertTrue(events.isEmpty()) }
    }

    @Test fun secondCardIntroducesStackingWithATapAlternativeAndACloseButton() {
        val space = mutableStateOf(empty.copy(cards = apps.take(1)))
        ui.setContent { CardDockApp(space.value, UiFixture.actions(events)) }
        tag("stack_hint").assertDoesNotExist()
        ui.runOnIdle { space.value = empty.copy(cards = apps) }
        tag("stack_hint").performClick()
        apps.forEach { tag("select_${it.id}").assertIsOn() }
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.onNodeWithContentDescription("收起叠卡提示").performClick()
        tag("tab_profile").performClick()
        tag("tab_space").performClick()
        tag("stack_hint").assertDoesNotExist()
        ui.runOnIdle { assertTrue(events.isEmpty()) }
    }

    @Test fun draggingAnAppOntoAnotherNeedsConfirmationAndKeepsTheDragOrder() {
        ui.setContent { CardDockApp(empty.copy(cards = apps), UiFixture.actions(events)) }
        drag("book", "clock", hold = 60)
        tag("group_name").assertDoesNotExist()
        drag("clock", "book")
        apps.forEach { tag("select_${it.id}").assertIsOn() }
        tag("prepare_flow").assertDoesNotExist()
        tag("compare_selected").assertIsEnabled()
        tag("save_group").assertIsNotEnabled()
        ui.runOnIdle {
            assertTrue(events.isEmpty())
            assertNull(shadowOf(ui.activity).nextStartedActivity)
        }
        tag("group_name").performTextInput("生活")
        tag("compare_selected").performClick()
        tag("compare_prompt").assertTextContains("对比clock、book，重点看")
        ui.onNodeWithContentDescription("返回").performClick()
        tag("group_name").assertTextContains("生活")
        ui.runOnIdle { assertTrue(events.isEmpty()) }
        tag("save_group").performClick()
        ui.runOnIdle { assertEquals(listOf("group:create:生活:clock, book"), events) }
    }

    @Test fun draggingTwoTaskCardsPrefillsAWorkflowAndDoesNotRunIt() {
        ui.setContent { CardDockApp(base, UiFixture.actions(events)) }
        val ids = base.cards.map { it.id }
        drag(ids[1], ids[0])
        tag("prepare_flow").performClick()
        // 任务卡在底层仍显示同名标题，只对流程里的可选步骤断言。
        base.cards.forEach { ui.onNode(hasText(it.title) and isToggleable()).assertIsOn() }
        tag("workflow_name").performTextInput("下班")
        ui.onNodeWithText("保存流程").performClick()
        ui.onNodeWithText("执行流程").assertIsDisplayed()
        ui.runOnIdle { assertTrue(events.isEmpty()) }
    }
}
