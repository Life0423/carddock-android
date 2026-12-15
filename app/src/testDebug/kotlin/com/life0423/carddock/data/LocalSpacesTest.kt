package com.life0423.carddock.data

import android.app.Application
import android.content.Context
import com.life0423.carddock.DockEntry
import com.life0423.carddock.PendingPage
import com.life0423.carddock.SharedPage
import com.life0423.carddock.ShareInbox
import com.life0423.carddock.webProfileName
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.SpaceRecords
import com.life0423.carddock.ui.CardAlbum
import com.life0423.carddock.ui.PickState
import com.life0423.carddock.ui.Starter
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 用旧版原文件与真实偏好验证归属，重建目录对象代表进程重启。 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class LocalSpacesTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val guest = SquareIdentity("https://example.test")
    private val alice = guest.copy(accountId = "1", accountName = "旧名字")
    private val bob = guest.copy(accountId = "2", accountName = "旧名字")
    private val records = SpaceRecords(
        listOf("a", "b").map { CardRecord(it, "卡片 $it", page = PageTarget("https://example.test/$it", 0L)) },
        listOf(CompareGroup("one", "常用", listOf("a", "b"))),
    )

    private suspend fun select(who: SquareIdentity, choice: SpaceChoice = SpaceChoice.Auto) =
        LocalSpaces(context).select(who, choice)
    private suspend fun open(who: SquareIdentity, choice: SpaceChoice = SpaceChoice.Auto) =
        select(who, choice) as SpaceSelection.Open

    @Test fun takingTheCardsDoesNotTakeTheGuestsWebLogin() = runBlocking {
        val original = open(guest, SpaceChoice.Guest).space
        val imported = open(alice, SpaceChoice.Take).space
        val another = open(bob, SpaceChoice.Keep).space
        assertEquals(original, imported)
        assertNotEquals(webProfileName(original, guest), webProfileName(imported, alice))
        assertNotEquals(webProfileName(imported, alice), webProfileName(another, bob))
        assertEquals(webProfileName(imported, alice), webProfileName(open(alice).space, alice.copy(accountName = "新名字")))
        assertNotEquals(webProfileName(original, guest), webProfileName(open(guest, SpaceChoice.Guest).space, guest))
    }

    @Test fun externalShareWhileChoosingBelongsOnlyToTheSignedInAccount() {
        val share = PendingPage(SharedPage("https://example.test/private", "测试"))
        val choose = DockEntry.Choose(alice, SpaceSelection.Choose(1, 0))
        val pending = share.forIdentity(guest, DockEntry.Loading)!!.forIdentity(alice, choose)!!
        assertEquals(share.page, pending.forIdentity(alice.copy(accountName = "新名字"), choose)?.page)
        assertNull(pending.forIdentity(guest, DockEntry.Welcome))
        assertNull(pending.forIdentity(bob, DockEntry.Loading))
        assertNull(pending.forIdentity(alice.copy(endpoint = "https://other.test"), DockEntry.Loading))
    }

    @Test fun unacceptedSharesBindTogetherAndDoNotComeBackAfterSwitchingAccounts() {
        val inbox = ShareInbox()
        val first = SharedPage("https://example.test/a", "第一张")
        val second = SharedPage("https://example.test/b", "第二张")
        inbox.receive(first, guest, DockEntry.Welcome)
        inbox.receive(second, guest, DockEntry.Welcome)
        inbox.bind(alice, DockEntry.Loading)
        assertSame(first, inbox.next(alice, DockEntry.Loading))
        inbox.consumed(first)
        inbox.consumed(first)
        assertSame(second, inbox.next(alice, DockEntry.Loading))
        assertNull(inbox.next(bob, DockEntry.Loading))
        inbox.bind(bob, DockEntry.Loading)
        assertNull(inbox.next(alice, DockEntry.Loading))
    }

    @Test fun firstLaunchAndGuestResumeDoNotInventAnAccount() = runBlocking {
        assertEquals(SpaceSelection.Welcome, select(guest))
        val local = open(guest, SpaceChoice.Guest)
        assertEquals(LocalSpace.Original, local.space)
        assertEquals(local, open(guest))
        val first = open(alice)
        assertTrue(first.offerPack)
        assertTrue(first.space.preferences(context, "paper-album-v1").getBoolean("offer-on-home", false))
        assertNotEquals(local.space, first.space)
        assertEquals(SpaceSelection.Welcome, select(guest))
        assertEquals(first.copy(offerPack = false), open(alice))
    }

    @Test fun adoptingReassignsTheWholeSlotOnceWithoutCopyingOrDeleting() = runBlocking {
        AtomicFileCardStore(context, Json).saveSpace(records)
        val original = context.filesDir.resolve("cards-v1.json").readBytes()
        val album = context.getSharedPreferences("paper-album-v1", 0)
        album.edit().putBoolean("opened", true).commit()
        assertEquals(SpaceSelection.Choose(2, 1), select(alice))
        assertEquals(SpaceSelection.Choose(2, 1), select(alice))
        val bound = open(alice, SpaceChoice.Take)
        assertFalse(bound.offerPack)
        assertFalse(bound.space.preferences(context, "paper-album-v1").contains("offer-on-home"))
        assertArrayEquals(original, context.filesDir.resolve("cards-v1.json").readBytes())
        assertEquals(records, AtomicFileCardStore(context, Json, bound.space).loadSpace())
        assertTrue(bound.space.preferences(context, "paper-album-v1").getBoolean("opened", false))
        val fresh = open(guest, SpaceChoice.Guest)
        assertNotEquals(bound.space, fresh.space)
        assertNull(AtomicFileCardStore(context, Json, fresh.space).loadSpace())
        assertFalse(fresh.space.preferences(context, "paper-album-v1").contains("opened"))
        assertEquals(bound, open(alice.copy(accountName = "新名字")))
        assertNotEquals(bound.space, open(bob).space)
        assertNotEquals(bound.space, open(alice.copy(endpoint = "https://other.test")).space)
    }

    @Test fun keepLeavesGuestAvailableAndReturningOwnersNeverOverwriteTheirOwnCards() = runBlocking {
        AtomicFileCardStore(context, Json).saveSpace(records)
        assertTrue(select(alice) is SpaceSelection.Choose)
        val account = open(alice, SpaceChoice.Keep)
        assertTrue(account.offerPack)
        val own = records.cards.take(1)
        AtomicFileCardStore(context, Json, account.space).save(own)
        assertEquals(SpaceSelection.Welcome, select(guest))
        val visitor = open(guest, SpaceChoice.Guest)
        assertEquals(records, AtomicFileCardStore(context, Json, visitor.space).loadSpace())
        assertEquals(SpaceSelection.Choose(2, 1), select(bob))
        val other = open(bob, SpaceChoice.Take)
        assertEquals(visitor.space, other.space)
        assertEquals(account.space, open(alice).space)
        assertEquals(own, AtomicFileCardStore(context, Json, open(alice).space).load())
        assertEquals(records, AtomicFileCardStore(context, Json, open(bob).space).loadSpace())
    }

    @Test fun cancelledPackFavoritesAndLegacyDefaultsNeedNoImportDecision() = runBlocking {
        val album = CardAlbum(context)
        album.setAside(Starter.Parcels, PickState.Saved)
        assertEquals(SpaceSelection.Choose(0, 0), select(alice))
        album.setAside(Starter.Parcels, PickState.Available)
        assertTrue(open(alice).offerPack)
        context.getSharedPreferences("paper-album-v1", 0).edit().putString("pack:Parcels", "{}").apply()
        assertTrue(open(bob).offerPack)
    }

    @Test fun conversationsAloneAreWorthAskingAboutButDefaultEmptyPreferencesAreNot() = runBlocking {
        val chats = context.getSharedPreferences("assistant-main-dialog", 0)
        chats.edit().putStringSet("unread", emptySet()).commit()
        assertTrue(open(alice).offerPack)
        chats.edit().putString("history", "[{}]").commit()
        assertEquals(SpaceSelection.Choose(0, 0), select(bob))
        val account = open(bob, SpaceChoice.Take)
        assertTrue(account.space.preferences(context, "assistant-main-dialog").contains("history"))
        assertFalse(open(guest, SpaceChoice.Guest).space.preferences(context, "assistant-main-dialog").contains("history"))
    }

    @Test fun unownedQueuedActionsAloneMustNotBeOfferedAsImportableHistory() = runBlocking {
        val pending = java.io.File(context.filesDir, "dock-followups-v1.json")
        pending.writeText("[{}]")
        assertTrue(open(alice).offerPack)
        assertEquals("[{}]", pending.readText())
    }

    @Test fun assistantOverlayOnlyHistoryStillNeedsAnExplicitChoice() = runBlocking {
        val dir = java.io.File(context.filesDir, "dock-conversations")
        dir.mkdirs()
        java.io.File(dir, "chat.json").writeText("[{}]")
        assertEquals(SpaceSelection.Choose(0, 0), select(alice))
        assertNotEquals(LocalSpace.Original, open(alice, SpaceChoice.Keep).space)
        assertEquals(LocalSpace.Original, open(guest, SpaceChoice.Guest).space)
    }

    @Test fun aSharedPhotoGrantSurvivesUntilTheLastSpaceDropsTheReference() = runBlocking {
        val spaces = LocalSpaces(context)
        val image = "content://test/leaf"
        val a = open(alice).space
        val b = open(bob).space
        val store = AtomicFileCardStore(context, Json, b)
        store.save(listOf(records.cards.first().copy(coverUri = image)))
        assertTrue(spaces.referencedElsewhere(a, image))
        assertFalse(spaces.referencedElsewhere(b, image))
        store.save(emptyList())
        assertFalse(spaces.referencedElsewhere(a, image))
    }

    @Test fun unreadableOwnershipCannotReopenAdoptedFilesAsGuest() = runBlocking {
        AtomicFileCardStore(context, Json).saveSpace(records)
        open(alice, SpaceChoice.Take)
        val index = context.filesDir.resolve("local-spaces-v1.json")
        index.writeText("{}")
        assertTrue(runCatching { select(guest, SpaceChoice.Guest) }.isFailure)
        assertTrue(runCatching { select(bob) }.isFailure)
        assertEquals("{}", index.readText())
        assertEquals(records, AtomicFileCardStore(context, Json).loadSpace())
    }
}
