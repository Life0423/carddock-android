package com.life0423.carddock.ui

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 主对话支持离线检索，卡片 ID 与卡组 ID 可以相同。 */
class SpaceLookupTest {
    private val cards = listOf(CardRecord("post", "查看待取包裹"), CardRecord("shop", "京东"))
    private val groups = listOf(CompareGroup("post", "取件", cards.map { it.id }))
    private fun answer(text: String) = localSpaceAnswer(text, cards, groups)

    @Test fun commandsListTheRequestedTypeAndRespectWholeNames() {
        val both = SpaceAnswer("找到 1 张卡片 · 1 个卡组", mapOf("post" to "查看待取包裹"), mapOf("post" to "取件"))
        assertEquals(both, answer("查看待取包裹"))
        assertEquals(both, answer("查找 包裹"))
        assertEquals(both, answer("包裹"))
        assertEquals(both, answer("打开待取"))
        assertEquals(both, answer("取"))
        assertEquals(answer("取件"), answer("件"))
        assertEquals(SpaceAnswer("找到 1 个卡组", groups = mapOf("post" to "取件")), answer("打开取件"))
        assertEquals(answer("列出卡组"), answer("取件"))
        assertEquals(mapOf("post" to "取件"), answer("空间概览")?.groups)
        assertEquals(cards.associate { it.id to it.title }, answer("列出卡片")?.cards)
        assertEquals(emptyMap<String, String>(), answer("列出卡片")?.groups)
        assertEquals("没有找到匹配的卡片或卡组。", answer("查找全新卡片")?.text)
        assertNull(answer("取件时要带什么"))
    }

    @Test fun exactNameWinsOverCardsContainingItAndDoesNotLoseQuestionMarks() {
        val more = cards + CardRecord("long", "京东秒送") + CardRecord("question", "吃饭吗？")
        assertEquals(setOf("shop"), localSpaceAnswer("京东", more, emptyList())?.cards?.keys)
        assertEquals(setOf("shop"), localSpaceAnswer("请打开京东", more, emptyList())?.cards?.keys)
        assertEquals(setOf("shop", "long"), localSpaceAnswer("查找京东", more, emptyList())?.cards?.keys)
        assertEquals(setOf("question"), localSpaceAnswer("吃饭吗？", more, emptyList())?.cards?.keys)
        assertEquals(setOf("long"), localSpaceAnswer("秒送", more, emptyList())?.cards?.keys)
    }

    @Test fun previousHistoryKeepsItsCardLinksWhenUpgrading() {
        val old = """{"text":"找到 1 张卡片","mine":false,"time":4,"cardLinks":{"post":"查看待取包裹"}}"""
        val message = Json.decodeFromString<CardMessage>(old)
        assertEquals(mapOf("post" to "查看待取包裹"), message.cardLinks)
        assertEquals(emptyMap<String, String>(), message.groupLinks)
    }

    @Test fun clearRequestsUseLocalMatchesOrReportMissingCardsAndRespectActualNames() {
        assertEquals(answer("包裹"), answer("帮我找一下包裹？"))
        assertEquals(answer("包裹"), answer("请打开 包裹"))
        assertEquals(answer("京东"), answer("帮我打开京东"))
        assertEquals("没有找到匹配的卡片或卡组。", answer("打开小红书")?.text)
        val literal = cards + CardRecord("shortcut", "帮我打开京东")
        assertEquals(setOf("shortcut"), localSpaceAnswer("帮我打开京东", literal, groups)?.cards?.keys)
        assertNull(answer("京东是什么时候成立的？"))
    }
}
