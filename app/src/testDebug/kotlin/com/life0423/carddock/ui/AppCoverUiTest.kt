package com.life0423.carddock.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.height
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.testing.UiFixture
import com.life0423.carddock.demo.TemplateCatalog
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 操作真实 Compose 界面确认配图贯穿建卡、首页、卡组和卡册，不改变入口和使用天数。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class AppCoverUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val events = mutableListOf<String>()
    private val empty = UiFixture.state(TemplateCatalog.templates).copy(cards = emptyList(), groups = emptyList())

    private fun install(id: String, label: String, category: Int = ApplicationInfo.CATEGORY_UNDEFINED): CardRecord {
        val manager = shadowOf(ui.activity.packageManager)
        val component = ComponentName("example.$id", "example.$id.Launcher")
        val info = manager.addActivityIfNotPresent(component).apply {
            enabled = true
            exported = true
            applicationInfo.category = category
            applicationInfo.enabled = true
            nonLocalizedLabel = label
        }
        manager.addOrUpdateActivity(info)
        manager.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        })
        return CardRecord(id, label, page = PageTarget(null, 0L, controlActivity = component.flattenToString()))
    }

    private fun expectArt(art: PaperArt, parent: String? = null) {
        val image = hasTestTag("paper_art_${art.name}")
        val query = if (parent == null) image else image and hasAnyAncestor(hasTestTag(parent))
        try {
            ui.waitUntil(7_000) { ui.onAllNodes(query, true).fetchSemanticsNodes().isNotEmpty() }
        } catch (timeout: ComposeTimeoutException) {
            ui.captureScreen("missing_${art.name}")
            throw AssertionError("未绘制 ${art.name}，预期位置 $parent，见 missing_${art.name}.png", timeout)
        }
        ui.onAllNodes(query, true)[0].assertIsDisplayed()
    }

    @Test fun previewTracksReselectionAndTheSavedCardUsesTheSamePicture() {
        val source = install("player", "月光", ApplicationInfo.CATEGORY_AUDIO)
        val camera = install("camera", "相机")
        val space = mutableStateOf(empty)
        val actions = UiFixture.actions(events).copy(savePage = { title, page ->
            assertEquals(source.title, title)
            assertEquals(source.page, page)
            space.value = empty.copy(cards = listOf(source))
            true
        })
        ui.setContent { CardDockApp(space.value, actions) }
        ui.onNodeWithTag("first_page").performClick()
        ui.onNodeWithTag("create_app").performClick()
        val first = "control_${camera.page?.controlActivity}"
        ui.waitUntil(5_000) { ui.onAllNodesWithTag(first).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag(first).performClick()
        expectArt(PaperArt.Camera)
        ui.onNodeWithText("重选").performClick()
        ui.onNodeWithTag("control_${source.page?.controlActivity}").performClick()
        expectArt(PaperArt.Music)
        ui.onNodeWithTag("save_control_page").performClick()
        expectArt(PaperArt.Music, "preview_player")
        assertNull(shadowOf(ui.activity).nextStartedActivity)
        assertEquals(0, CardAlbum(ui.activity).entry(source.id).days)
    }

    @Test fun unknownAppIsPrintedWithoutOverwritingPersonalTitleOrNeedingTheNetwork() {
        val mystery = install("quiet", "松风")
        val other = install("forest", "微光实验室的第七个小工具")
        val cards = mutableStateOf(listOf(mystery, other))
        ui.setContent { CardDockApp(empty.copy(cards = cards.value), UiFixture.actions(events)) }
        val mount = stationeryFor("example.quiet")
        expectArt(mount, "preview_quiet")
        val imprint = hasTestTag("paper_imprint") and hasAnyAncestor(hasTestTag("preview_quiet"))
        ui.waitUntil(7_000) { ui.onAllNodes(imprint, true).fetchSemanticsNodes().isNotEmpty() }
        ui.runOnIdle { cards.value = listOf(other, mystery.copy(title = "我的松林")) }
        ui.onNodeWithTag("preview_quiet").assertTextContains("我的松林")
        expectArt(mount, "preview_quiet")
        ui.onNodeWithTag("tab_profile").performClick()
        ui.onNodeWithTag("my_album").performScrollTo().performClick()
        ui.onNodeWithTag("owned_quiet").performScrollTo().performClick()
        expectArt(mount, "album_flip")
        assertNull(shadowOf(ui.activity).nextStartedActivity)
        assertTrue(events.isEmpty())
    }

    @Test fun mixedGroupStillExposesTheFourthIconAndOpensItsSavedTarget() {
        val cards = listOf(install("clock", "时钟"), install("files", "文件"), install("chat", "聊天"),
            install("school", "校园").copy(page = PageTarget(null, 0L,
                PageRoute("example.school", "校园", emptyList(), "南望体育"), controlActivity = "example.school/.Launcher")))
        val group = CompareGroup("work", "每一天", cards.map { it.id })
        ui.setContent { CardDockApp(empty.copy(cards = cards, groups = listOf(group)), UiFixture.actions(events)) }
        expectArt(PaperArt.Portfolio, "preview_work")
        expectArt(PaperArt.Clock, "deck_inserts")
        expectArt(PaperArt.Files, "deck_inserts")
        ui.onNodeWithTag("cover_school").assertIsDisplayed().performClick()
        ui.onNodeWithTag("member_school").assertIsSelected()
        expectArt(PaperArt.Sports, "focus_school")
        ui.onNodeWithTag("preview_back").performClick()
        ui.onNodeWithTag("cover_clock").performClick()
        expectArt(PaperArt.Clock, "focus_clock")
        assertTrue(events.isEmpty())
        assertNull(shadowOf(ui.activity).nextStartedActivity)
    }

    @Test fun customizedPackUsesTheSavedMembersAndAvoidsRepeatingAnAutomaticName() {
        val cards = listOf(install("clock", "时钟"), install("files", "文件"))
        val group = CompareGroup("work", "时钟 · 文件", cards.map { it.id })
        CardAlbum(ui.activity).apply {
            unseal()
            bind(Starter.Meal, group.id)
        }
        ui.setContent { CardDockApp(empty.copy(cards = cards, groups = listOf(group)), UiFixture.actions(events)) }
        ui.onNodeWithTag("tab_profile").performClick()
        ui.onNodeWithTag("my_pack").performScrollTo().performClick()
        ui.onNodeWithText("时钟 · 文件").assertIsDisplayed()
        ui.onNodeWithText("2 张卡片").assertIsDisplayed()
        ui.onNodeWithText("时钟、文件").assertDoesNotExist()
        expectArt(PaperArt.Portfolio, "suggestion_Meal")
        expectArt(PaperArt.Clock, "deck_inserts")
        expectArt(PaperArt.Files, "deck_inserts")
        ui.onNodeWithTag("activate_pick").performClick()
        ui.onNodeWithTag("member_clock").assertIsSelected()
    }

    @Test fun mixedGroupPortraitAndPriceButtonHaveSeparateSpace() {
        val cards = listOf(install("time", "时钟"), install("date", "日历"))
        val group = CompareGroup("today", "时钟 · 日历", cards.map { it.id })
        PriceBook(ui.activity).save(group.id, mapOf("time" to PriceNote(1500, 1_000L)))
        ui.setContent { CardDockApp(empty.copy(cards = cards, groups = listOf(group)), UiFixture.actions(events)) }
        expectArt(PaperArt.Clock, "deck_inserts")
        val picture = ui.onNodeWithTag("deck_inserts", true).getUnclippedBoundsInRoot()
        val action = ui.onNodeWithTag("resume_prices_today").getUnclippedBoundsInRoot()
        assertTrue("$picture vs $action", picture.bottom <= action.top)
    }

    @Test fun neighboringCardsAlignWithLongChineseTitlesAndDirectPageSubtitles() {
        val short = install("short", "Clock")
        val long = install("long", "微光实验室的第七个小工具")
        val route = PageRoute("example.short", "Clock", emptyList(), "下午的闹钟")
        val cards = mutableStateOf(listOf(short, long))
        ui.setContent { CardDockApp(empty.copy(cards = cards.value), UiFixture.actions(events)) }
        fun bounds(id: String) = ui.onNodeWithTag("preview_$id").getUnclippedBoundsInRoot()
        val twoLineHeight = bounds("long").height
        assertTrue(bounds("short").right <= bounds("long").left)
        assertEquals(twoLineHeight, bounds("short").height)
        ui.runOnIdle { cards.value = listOf(short, long.copy(title = "流光")) }
        assertTrue(bounds("short").height < twoLineHeight)
        assertEquals(bounds("long").height, bounds("short").height)
        ui.runOnIdle { cards.value = listOf(short.copy(page = short.page!!.copy(route = route)), long.copy(title = "流光")) }
        ui.onNodeWithTag("preview_short").assertTextContains("下午的闹钟").assertTextContains("Clock")
        assertEquals(bounds("short").height, bounds("long").height)
    }

    @Test fun switchingPhotoKeepsTheSlotAndRestoresTheAutomaticCover() {
        val first = install("clock", "Clock")
        val second = install("camera", "相机")
        val slot = mutableStateOf(first)
        ui.setContent { CardDockApp(empty.copy(cards = listOf(slot.value, second)), UiFixture.actions(events)) }
        val tile = ui.onNodeWithTag("preview_clock")
        expectArt(PaperArt.Clock, "preview_clock")
        val before = tile.getUnclippedBoundsInRoot()
        val uri = "android.resource://${ui.activity.packageName}/drawable/demo_canal"
        ui.runOnIdle { slot.value = first.copy(coverUri = uri) }
        val image = hasTestTag("paper_photo") and hasAnyAncestor(hasTestTag("preview_clock"))
        ui.waitUntil(5_000) { ui.onAllNodes(image, true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(before, tile.getUnclippedBoundsInRoot())
        ui.onNodeWithTag("paper_art_Clock", true).assertDoesNotExist()
        ui.runOnIdle { slot.value = first }
        expectArt(PaperArt.Clock, "preview_clock")
        ui.onNode(image, true).assertDoesNotExist()
        assertEquals(before, tile.getUnclippedBoundsInRoot())
        assertTrue(events.isEmpty())
    }

    @Test fun groupThemeIncludesTheFifthMembersDeclaredCategoryInEitherOrder() {
        val audio = (1..5).map { install("player$it", "流泉 $it", ApplicationInfo.CATEGORY_AUDIO) }
        val other = install("viewer", "山风", ApplicationInfo.CATEGORY_IMAGE)
        val members = mutableStateOf(audio.take(4))
        ui.setContent {
            val group = CompareGroup("sounds", "Daily", members.value.map { it.id })
            CardDockApp(empty.copy(cards = members.value, groups = listOf(group)), UiFixture.actions(events))
        }
        expectArt(PaperArt.Music, "preview_sounds")
        ui.runOnIdle { members.value = audio }
        expectArt(PaperArt.Music, "preview_sounds")
        ui.runOnIdle { members.value = audio.reversed() }
        expectArt(PaperArt.Music, "preview_sounds")
        ui.runOnIdle { members.value = audio.take(4) + other }
        expectArt(PaperArt.Portfolio, "preview_sounds")
        expectArt(PaperArt.Music, "deck_inserts")
        expectArt(PaperArt.Photos, "deck_inserts")
        ui.runOnIdle { members.value = audio.take(4) }
        expectArt(PaperArt.Music, "preview_sounds")
    }

    @Test fun manualCropRemainsOnThePhotographInPairedWideAndPinnedLayouts() {
        val photo = "android.resource://${ui.activity.packageName}/drawable/demo_canal"
        val camera = install("crop", "河畔").copy(coverUri = photo, page = PageTarget(null, 0L,
            PageRoute("example.crop", "相机", emptyList(), "路边")))
        val partner = camera.copy(id = "control", title = "全图")
        val offset = ViewportCrop(.05f, .1f, .52f, .78f)
        val store = ViewportCropStore(ui.activity)
        store.set(camera.id, offset)
        val pinned = camera.copy(id = "pinned", pinOrder = 0)
        store.set(pinned.id, offset)
        val panorama = camera.copy(id = "wide")
        store.set(panorama.id, ViewportCrop.WIDE_2_1)
        val cards = listOf(pinned, camera, partner, panorama, install("fifth", "茶"))
        ui.setContent { CardDockApp(empty.copy(cards = cards), UiFixture.actions(events)) }
        ui.waitUntil(7_000) { ui.onAllNodesWithTag("paper_photo", true).fetchSemanticsNodes().size == 4 }
        fun bounds(id: String) = ui.onNodeWithTag("preview_$id").getUnclippedBoundsInRoot()
        assertTrue(bounds("crop").right <= bounds("control").left)
        assertEquals(bounds("crop").height, bounds("control").height)
        assertEquals(bounds("pinned").right, bounds("wide").right)
        ui.captureScreen("paper_custom_crops")
    }
}
