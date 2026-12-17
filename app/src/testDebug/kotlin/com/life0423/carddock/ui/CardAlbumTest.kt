package com.life0423.carddock.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.life0423.carddock.core.model.CardRecord
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 只使用应用私有存储。换进程后同日仍不可重复计数。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CardAlbumTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun receiptsDistinguishStoredChangesFromStartupRefreshAndDemoReset() {
        val album = CardAlbum(context) { 20_000L }
        val original = CardRecord("clock", "时钟", coverUri = "content://test/cropped")
        val clock = mapOf(original.id to original)
        assertNull(cardReceipt(null, clock, album))
        assertNull(cardReceipt(clock, clock, album))
        assertNull(cardReceipt(clock, mapOf(original.id to original.copy(title = "闹钟")), album))
        assertNull(cardReceipt(emptyMap(), mapOf("starter-clock" to original.copy(id = "starter-clock")), album))
        val pair = clock + ("day" to CardRecord("day", "日历"))
        val added = requireNotNull(cardReceipt(emptyMap(), pair, album))
        assertTrue(added.acquired)
        assertEquals(2, added.count)
        album.reconcile(clock.keys, emptySet())
        album.used(original.id)
        val removed = requireNotNull(cardReceipt(clock, emptyMap(), album))
        assertFalse(removed.acquired)
        assertEquals(CardFinish.Green, removed.entry.face)
        assertEquals(original.id, removed.card.id)
        assertNull(removed.card.coverUri)
    }

    @Test fun onlyDistinctActiveDaysEarnFinishesAndTheSelectedFinishSurvives() {
        var day = 20_000L
        val album = CardAlbum(context) { day }
        album.reconcile(setOf("app", "task"), emptySet())
        assertEquals(CardFinish.White, album.entry("app").earned)
        assertEquals(day, album.entry("task").since)
        repeat(24) { album.used("app") }
        val reloaded = CardAlbum(context) { day }
        reloaded.used("app")
        assertEquals(1, reloaded.entry("app").days)
        assertEquals(CardFinish.Green, reloaded.entry("app").earned)
        reloaded.choose("app", CardFinish.Foil)
        assertEquals(CardFinish.Green, reloaded.entry("app").face)
        reloaded.choose("app", CardFinish.White)
        repeat(59) { day += 2; reloaded.used("app") }
        val full = CardAlbum(context) { day }
        assertEquals(CardFinish.Foil, full.entry("app").earned)
        assertEquals(CardFinish.White, full.entry("app").face)
        full.choose("app", null)
        assertEquals(CardFinish.Foil, full.entry("app").face)
        assertEquals(0, full.entry("task").days)
        assertEquals(20_000L, full.entry("app").since)
    }

    @Test fun eachFinishIsEarnedOnlyOnItsFirstEligibleDayAcrossRestarts() {
        var day = 20_000L
        val ids = setOf("app")
        var album = CardAlbum(context) { day }
        album.reconcile(ids, emptySet())
        val milestones = mapOf(0 to CardFinish.White, 1 to CardFinish.Green, 3 to CardFinish.Blue,
            7 to CardFinish.Purple, 14 to CardFinish.Gold, 30 to CardFinish.Red, 60 to CardFinish.Foil)
        for (count in 0..61) {
            if (count > 0) {
                day++
                album.used("app")
                album = CardAlbum(context) { day }
                album.used("app")
            }
            assertEquals(count, album.entry("app").days)
            assertEquals(milestones.filterKeys { it <= count }.values.last(), album.entry("app").face)
        }
        day -= 3
        album.used("app")
        assertEquals(61, album.entry("app").days)
    }

    @Test fun recoveringASavedSuggestionAfterRestartKeepsItsSavedState() {
        val album = CardAlbum(context)
        album.setAside(Starter.Meal, PickState.Saved)
        album.setAside(Starter.Meal, PickState.Broken)
        album.setAside(Starter.Sports, PickState.Broken)
        val other = CardAlbum(context)
        other.restore(Starter.Sports)
        other.restore(Starter.Meal)
        assertEquals(PickState.Available, other.pick(Starter.Sports).state)
        assertEquals(PickState.Saved, CardAlbum(context).pick(Starter.Meal).state)
    }

    @Test fun removingASuggestionNeverTouchesAnOwnedCardOrAnExistingGroup() {
        val album = CardAlbum(context)
        album.reconcile(setOf("clock"), setOf("group"))
        album.bind(Starter.Meal, "group")
        album.setAside(Starter.Parcels, PickState.Saved)
        album.place("clock", Placement.Stored)
        album.used("clock")
        album.setAside(Starter.Messages, PickState.Broken)
        val restored = CardAlbum(context)
        assertEquals("group", restored.pick(Starter.Meal).target)
        assertEquals(PickState.Broken, restored.pick(Starter.Messages).state)
        assertEquals(PickState.Saved, restored.pick(Starter.Parcels).state)
        assertEquals(Placement.Stored, restored.entry("clock").place)
        restored.setAside(Starter.Messages, PickState.Available)
        restored.reconcile(setOf("clock"), emptySet())
        assertEquals(PickState.Available, restored.pick(Starter.Meal).state)
        assertEquals(PickState.Available, restored.pick(Starter.Messages).state)
        assertEquals(1, restored.entry("clock").days)
        restored.reconcile(emptySet(), emptySet())
        assertEquals(0, CardAlbum(context).entry("clock").days)
    }
}
