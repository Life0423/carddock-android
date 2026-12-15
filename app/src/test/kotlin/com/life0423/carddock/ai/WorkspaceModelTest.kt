package com.life0423.carddock.ai

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkspaceModelTest {
    @Test
    fun groupReplyMustMapToDistinctCardsInTheProvidedScope() {
        val scope = listOf("first", "second", "third")
        assertEquals(
            WorkspaceProposal("换机备选", listOf("second", "first")),
            decodeWorkspaceProposal("""{"name":" 换机备选 ","cards":[2,1]}""", scope),
        )
        assertNull(decodeWorkspaceProposal("""{"name":"候选","cards":[2,2]}""", scope))
        assertNull(decodeWorkspaceProposal("""{"name":"候选","cards":[1,9]}""", scope))
        assertNull(decodeWorkspaceProposal("""{"name":"候选","cards":[1]}""", scope))
    }

    @Test
    fun explicitCreationRequiresUnambiguousExactTitlesAndName() {
        val phone = CardRecord("p", "小平板")
        val book = CardRecord("b", "山和海")
        val cards = listOf(phone, book, CardRecord("m", "山"), CardRecord("s", "海"))
        assertEquals(WorkspaceProposal("周末", listOf("b", "p")),
            explicitGroup("把「山和海」和「小平板」建成「周末」。", cards))
        assertEquals(WorkspaceProposal("换机", listOf("p", "m")),
            explicitGroup("把小平板和山建成换机", cards))
        assertNull(explicitGroup("把山和海和小平板建成周末", cards))
        assertNull(explicitGroup("找齐平板建成换机", cards))
        assertNull(explicitGroup("把小平板和不存在的卡建成换机", cards))
        assertNull(explicitGroup("把小平板和山建成换机", cards + phone.copy(id = "other")))
    }

    @Test
    fun duplicatePickerKeepsIdsAcrossDraftRestoreRenameAndReordering() {
        val first = CardRecord("id-a", "出行安排")
        val second = first.copy(id = "id-b")
        val literal = CardRecord("id-c", "出行安排 · 1")
        val cards = listOf(second, literal, first)
        val labels = assistantCardLabels(cards, emptyMap())
        assertEquals(listOf("出行安排 · 2", "出行安排 · 3", literal.title), listOf(first, second, literal).map { labels[it.id] })
        val chosen = listOf(second, first).associate { labels.getValue(it.id) to it.id }
        val restored = Json.decodeFromString<Map<String, String>>(Json.encodeToString(chosen))
        val changed = listOf(first.copy(title = "新标题"), literal, second)
        assertEquals(labels, assistantCardLabels(changed, restored))
        val command = "把「出行安排 · 3」和「出行安排 · 2」建成「行程」。"
        assertEquals(WorkspaceProposal("行程", listOf(second.id, first.id)), explicitGroup(command, changed, restored))
        assertNull(explicitGroup(command, listOf(first, literal, second.copy(id = "replacement")), restored))
        assertNull(explicitGroup("把「出行安排 · 2」和「新标题」建成行程", changed, restored))
    }

    @Test
    fun earlierSelectionRemainsBoundWhenAnotherCardTakesItsName() {
        val selected = CardRecord("stable", "餐单")
        val trip = CardRecord("trip", "行程")
        val names = mapOf("餐单" to selected.id)
        val replacement = CardRecord("other", "餐单")
        val cards = listOf(selected, trip, replacement)
        assertEquals("餐单", assistantCardLabels(cards, names)[selected.id])
        assertEquals("餐单 · 1", assistantCardLabels(cards, names)[replacement.id])
        assertEquals(WorkspaceProposal("外出", listOf(selected.id, trip.id)),
            explicitGroup("把「餐单」和「行程」建成外出", cards, names))
        assertNull(explicitGroup("把「餐单」和「行程」建成外出", listOf(replacement, trip), names))
    }

    @Test
    fun comparisonsNeverTreatPhotosOrDocumentLocationsAsReadings() {
        val live = withField("order", FieldValue("result", "结果", "已取件"))
        val photo = withField("image", FieldValue("photo", "照片", "https://sample.invalid/a.jpg"))
        val file = withField("file", FieldValue("result", "结果", "content://local/42"))
        val inline = withField("data", FieldValue("image", "图片", "data:image/png;base64,test"))
        val renamed = withField("renamed", FieldValue("cover", "图", "https://sample.invalid/b.png"))
            .copy(rule = requireNotNull(photo.rule).copy(steps = listOf(RuleStep.ReadField("photo", "cover", "图"))))
        val metrics = comparisonMetrics(listOf(live, photo, file, inline, renamed))
        assertEquals(listOf("结果"), metrics.map { it.label })
        assertNull(metrics.single().value(file))
        assertEquals("已取件", metrics.single().value(live))
    }

    @Test
    fun comparisonReadsLocalSnapshotsOnlyAndLeavesMissingFieldsEmpty() {
        val delivery = withField("delivery", FieldValue("status", "配送状态", "已完成"))
        val parcels = withField("parcels", FieldValue("status", "待取状态", "暂无待取"))
        val metrics = comparisonMetrics(listOf(delivery, parcels))
        assertEquals(listOf("配送状态", "待取状态"), metrics.map { it.label })
        assertEquals("暂无待取", metrics[1].value(parcels))
        assertNull(metrics[1].value(delivery))
        assertNull(metrics[1].value(withField("blank", FieldValue("status", "待取状态", ""))))
        assertEquals(listOf(metrics[1].id, metrics[0].id), decodeMetricSelection("""{"metrics":[2,9,1,2]}""", metrics))
    }

    @Test
    fun contextHidesOrderNumbersRoutesAndLinks() {
        assertEquals(
            "订单 （已隐藏） 路由 （已隐藏） 链接 （已隐藏）",
            modelText("订单 12345678901234567 路由 1234567890123456789 链接 https://example.com/order/123"),
        )
        assertEquals("小米平板 6 128GB", modelText("小米平板 6 128GB"))
        assertEquals("订单尾号：（已隐藏）", modelText("订单尾号：1234"))
        assertEquals("取件码 （已隐藏） 或取件码：（已隐藏）", modelText("取件码 8-26-1088 或取件码：A3-6281"))
    }

    private fun withField(id: String, field: FieldValue) = CardRecord(
        id = id, title = id, kind = TemplateKind.DELIVERY,
        rule = RuleSpec(id = id, sourceId = "demo", targetKey = id, steps = emptyList()),
        snapshot = CardSnapshot(listOf(field), fetchedAt = 0L),
    )
}
