package com.life0423.carddock.ui

import android.app.Application
import com.life0423.carddock.data.LocalSpace
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 即便两个空间有相同卡片 ID，也不能读写对方的对话、外观、裁切和比价草稿。 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SpacePreferencesTest {
    @Test fun relatedStoresStayWithTheirOriginalSpace() {
        val app = RuntimeEnvironment.getApplication()
        val a = LocalSpace.Original
        val b = LocalSpace.fresh()
        val album = CardAlbum(app, a)
        album.reconcile(setOf("card"), emptySet())
        album.used("card")
        album.setAside(Starter.Meal, PickState.Saved)
        val notes = mapOf("card" to PriceNote(1499, 1))
        PriceBook(app, a).save("group", notes)
        CompareDrafts(app, a).save(CompareDraft("draft", name = "旧版草稿"))
        val crop = ViewportCrop(.1f, .1f, .7f, .8f)
        ViewportCropStore(app, a).set("card", crop)
        val one = AssistantConversations(app, a)
        one.updateCards(setOf("card"))
        one.append(null, "第一段对话", true)
        one.append("card", "站点", false)
        one.drafts.edit().putString("card", "待发送").commit()
        one.store(TaskCreationThread("task"))

        val two = AssistantConversations(app, b)
        two.updateCards(setOf("card"))
        assertTrue(two.messages(null).isEmpty())
        assertTrue(two.messages("card").isEmpty())
        assertTrue(two.unread.isEmpty())
        assertTrue(two.creations.isEmpty())
        assertFalse(two.drafts.contains("card"))
        assertEquals(PickState.Available, CardAlbum(app, b).pick(Starter.Meal).state)
        assertEquals(0, CardAlbum(app, b).entry("card").days)
        assertFalse(PriceBook(app, b).hasRound("group"))
        assertTrue(CompareDrafts(app, b).history().isEmpty())
        assertNull(ViewportCropStore(app, b)["card"])
        two.append(null, "第二段对话", true)
        CardAlbum(app, b).reconcile(emptySet(), emptySet())
        PriceBook(app, b).retain(emptyList())

        assertEquals("第一段对话", AssistantConversations(app, a).messages(null).single().text)
        assertEquals("第二段对话", AssistantConversations(app, b).messages(null).single().text)
        assertEquals(1, CardAlbum(app, a).entry("card").days)
        assertEquals(PickState.Saved, CardAlbum(app, a).pick(Starter.Meal).state)
        assertEquals(notes, PriceBook(app, a).read("group"))
        assertEquals("旧版草稿", CompareDrafts(app, a).load("draft").name)
        assertEquals(crop, ViewportCropStore(app, a)["card"])
    }
}
