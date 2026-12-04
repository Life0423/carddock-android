package com.life0423.carddock.data

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.model.CompareGroup
import org.junit.Assert.*
import org.junit.Test

class CloudSpacesTest {
    @Test fun remoteCardHasStableIdentityWithinItsAccountAndSpace() {
        val local = CardRecord("local-1", "甲")
        val sharedId = CloudCard.remoteId(local, "space-one")
        val received = CardRecord("device-two-9", "甲", cloud = CloudCardKey("space-one", sharedId))
        assertEquals(sharedId, CloudCard.remoteId(received, "space-one"))
        assertNotEquals(sharedId, CloudCard.remoteId(received, "space-two"))
    }
    @Test fun legacyCloudMembershipAndNewIndependentBoardsUseDistinctIds() {
        val ids = mapOf("localA" to "a", "localB" to "b")
        val remote = CompareGroup("remote", "显示器", listOf("a", "b"))
        val fresh = CompareGroup("new", "周末", ids.keys.toList())
        val old = fresh.copy(id = "import", legacyCloudMembers = ids.values.map { CloudCardKey("s", it) })
        assertEquals("remote", old.forCloud("s", ids, listOf(remote)).id)
        assertEquals("new", fresh.forCloud("s", ids, listOf(remote)).id)
        assertEquals("import", old.forCloud("other", ids, listOf(remote)).id)
        assertEquals("import", old.forCloud("s", ids, listOf(remote, remote.copy(id = "second"))).id)
        assertTrue(old.forCloud("s", ids, listOf(remote)).legacyCloudMembers.isEmpty())
    }
    @Test fun groupIsOnlyDisclosedWhenEveryMemberIsSelectedTogether() {
        val a = CloudCard("a", "甲", url = "https://example.org/a")
        val b = CloudCard("b", "乙", url = "https://example.org/b")
        val group = CompareGroup("g", "私有组名", listOf("b", "a"))
        val doc = CloudDocument(listOf(a, b), emptyList())
        assertTrue(doc.merge(listOf(a), listOf(group)).groups.isEmpty())
        val shared = doc.merge(listOf(a, b), listOf(group))
        assertEquals(listOf(group), shared.groups)
        val secondBoard = group.copy(id = "weekend", name = "周末")
        val both = shared.merge(listOf(a, b), listOf(secondBoard))
        assertEquals(listOf(group, secondBoard), both.groups)
        val renamed = group.copy(name = "重命名", memberCardIds = listOf("a", "b"))
        val restored = both.merge(listOf(a, b), listOf(renamed))
        assertEquals(listOf(renamed, secondBoard), restored.groups)
        assertEquals(restored, restored.merge(listOf(a, b), listOf(renamed)))
        assertTrue(shared.remove("b").groups.isEmpty())
        assertEquals(listOf(a), shared.remove("b").cards)
    }
}
