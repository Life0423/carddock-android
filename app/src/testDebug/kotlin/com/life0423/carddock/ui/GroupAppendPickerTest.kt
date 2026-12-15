package com.life0423.carddock.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.life0423.carddock.core.session.AppShortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 通过系统入口查询和真实选择弹窗，核对增补时的提交内容与回调时机。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class GroupAppendPickerTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val clock = AppShortcut("app.clock/app.clock.Main", "时钟")
    private val calendar = AppShortcut("app.calendar/app.calendar.Main", "日历")
    private val notes = AppShortcut("app.notes/app.notes.Main", "便签")
    private var members = setOf(clock.activity)
    private val attempts = mutableListOf<Pair<String, List<AppShortcut>>>()
    private var result: String? = "day"
    private val saved = mutableListOf<String>()
    private var closed = false
    private fun tag(id: String) = ui.onNodeWithTag(id)
    private val next get() = tag("quick_group_next")

    /** 注册可启动的桌面入口，恢复后仍由选择器重新查询。 */
    private fun openPicker(): StateRestorationTester {
        val pm = shadowOf(ui.activity.packageManager)
        for (app in listOf(clock, calendar, notes)) {
            val target = requireNotNull(ComponentName.unflattenFromString(app.activity))
            val info = pm.addActivityIfNotPresent(target).apply {
                exported = true
                enabled = true
                applicationInfo.enabled = true
                nonLocalizedLabel = app.label
            }
            pm.addOrUpdateActivity(info)
            pm.addIntentFilterForActivity(target, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        val restore = StateRestorationTester(ui)
        restore.setContent {
            AppGroupPicker("日常", save = { name, apps -> attempts += name to apps; result },
                onSaved = { saved += it }, onExisting = null, onClose = { closed = true },
                savedTitles = mapOf(calendar.activity to "课表", notes.activity to notes.label), existingMembers = members)
        }
        awaitList()
        return restore
    }

    private fun awaitList() {
        ui.waitUntil(5000) { ui.onAllNodesWithTag("quick_app_app.clock").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun search(term: String) {
        val field = tag("quick_group_search")
        field.performTextReplacement(term)
        field.performImeAction()
    }

    @Test fun existingMemberIsDisabledAndOnlyNewEntriesAreSavedInSelectionOrder() {
        // 同包的另一个入口不能挡住当前可启动的日历。
        members = members + "app.calendar/app.calendar.Other"
        openPicker()
        val member = tag("quick_app_app.clock")
        member.assertTextContains("已在组内").assertIsNotEnabled().performTouchInput { click(center) }
        member.assertIsOff()
        next.assertIsNotEnabled()
        tag("quick_app_app.calendar").performClick()
        next.assertIsEnabled()
        search("便签")
        tag("quick_app_app.notes").performClick()
        next.performClick()
        tag("quick_group_name").assertDoesNotExist()
        ui.onNodeWithText("添加到「日常」").assertIsDisplayed()
        ui.onNodeWithText("复用「课表」").assertIsDisplayed()
        ui.onNodeWithText("复用「便签」").assertDoesNotExist()
        ui.runOnIdle { assertTrue(attempts.isEmpty()) }
        next.assertTextContains("确认添加").performClick()
        ui.runOnIdle {
            assertEquals(listOf("日常" to listOf(calendar, notes)), attempts)
            assertEquals(listOf("day"), saved)
        }
    }

    @Test fun emptyMemberSetAllowsOneAppThroughRestoreAndRetry() {
        members = emptySet()
        result = null
        val restore = openPicker()
        tag("quick_app_app.clock").performClick()
        next.performClick()
        restore.emulateSavedInstanceStateRestore()
        ui.waitUntil(5000) { ui.onAllNodesWithText("添加到「日常」").fetchSemanticsNodes().isNotEmpty() }
        next.performClick()
        ui.onNodeWithText("没有保存成功，请重试。").assertIsDisplayed()
        ui.onNodeWithText("时钟").assertIsDisplayed()
        ui.runOnIdle {
            assertTrue(saved.isEmpty())
            assertFalse(closed)
            result = "day"
        }
        next.assertTextContains("确认添加").performClick()
        ui.runOnIdle {
            assertEquals(List(2) { "日常" to listOf(clock) }, attempts)
            assertEquals(listOf("day"), saved)
        }
    }

    @Test fun restoredSelectionDropsNewMembersAndRequiresConfirmationAgain() {
        val restore = openPicker()
        tag("quick_app_app.calendar").performClick()
        tag("quick_app_app.notes").performClick()
        next.performClick()
        ui.runOnIdle { members = members + calendar.activity }
        restore.emulateSavedInstanceStateRestore()
        awaitList()
        tag("quick_app_app.calendar").assertIsNotEnabled().assertIsOff()
        tag("quick_app_app.notes").assertIsOn()
        next.assertTextContains("下一步").performClick()
        next.performClick()
        ui.runOnIdle { assertEquals(listOf("日常" to listOf(notes)), attempts) }
    }

    @Test fun backKeepsSearchAndSelectionAndClosingDoesNotSubmit() {
        openPicker()
        search("日历")
        tag("quick_app_app.calendar").performClick()
        next.performClick()
        ui.onNodeWithContentDescription("返回").performClick()
        tag("quick_group_search").assertTextContains("日历")
        tag("quick_app_app.calendar").assertIsOn()
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.runOnIdle {
            assertTrue(closed)
            assertTrue(attempts.isEmpty())
            assertTrue(saved.isEmpty())
        }
    }
}
