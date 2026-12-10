package com.life0423.carddock.data

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.model.ComparisonFieldReading
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.CompareGroup
import org.junit.Assert.*
import org.junit.Test

class CloudSpacesTest {
    @Test fun comparisonSourceAndObservationsStayLocalEvenWhenCardHasAPortablePage() {
        val source = PageTarget("https://example.com/private", 12L)
        val evidence = ComparisonFieldReading("价格", "17元", "app", "测试来源", "私有对象", 12L)
        val local = CardRecord("a", "本机比较", page = source, comparisonReadings = listOf(evidence),
            comparisonExpectedObject = "私有计划对象")
        assertNull(CloudCard.from(local, emptyList(), "space"))
    }

    @Test fun remoteCardHasStableIdentityWithinItsAccountAndSpace() {
        val local = CardRecord("local-1", "甲")
        val sharedId = CloudCard.remoteId(local, "space-one")
        val received = CardRecord("device-two-9", "甲", cloud = CloudCardKey("space-one", sharedId))
        assertEquals(sharedId, CloudCard.remoteId(received, "space-one"))
        assertNotEquals(sharedId, CloudCard.remoteId(received, "space-two"))
    }
    @Test fun groupIsOnlyDisclosedWhenEveryMemberIsSelectedTogether() {
        val a = CloudCard("a", "甲", url = "https://example.org/a")
        val b = CloudCard("b", "乙", url = "https://example.org/b")
        val group = CompareGroup("g", "私有组名", listOf("b", "a"))
        val doc = CloudDocument(listOf(a, b), emptyList())
        assertTrue(doc.merge(listOf(a), listOf(group)).groups.isEmpty())
        val shared = doc.merge(listOf(a, b), listOf(group))
        assertEquals(listOf(group), shared.groups)
        val privateGroup = group.copy(id = "private", criterion = "私有判断标准")
        assertEquals(shared, shared.merge(listOf(a, b), listOf(privateGroup)))
        val localCopy = group.copy(id = "device-two", name = "重命名", memberCardIds = listOf("a", "b"))
        val duplicated = shared.copy(groups = listOf(group, group.copy(id = "old-duplicate")))
        val restored = duplicated.merge(listOf(a, b), listOf(localCopy))
        assertEquals(listOf(localCopy.copy(id = group.id)), restored.groups)
        assertEquals(restored, restored.merge(listOf(a, b), listOf(localCopy)))
        assertTrue(shared.remove("b").groups.isEmpty())
        assertEquals(listOf(a), shared.remove("b").cards)
    }
}
