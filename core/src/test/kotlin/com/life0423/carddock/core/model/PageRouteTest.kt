package com.life0423.carddock.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRouteTest {
    @Test fun tabMustBeSelectedEvenWhenItsTextIsAlwaysVisible() {
        val route = PageRoute("org.example.reader", "阅读", listOf(PageNavigationStep("书架", isTab = true)),
            targetLabel = "书架", targetIsTab = true)
        val labels = setOf("书城", "书架")
        assertFalse(route.matches("阅读", labels))
        assertFalse(route.matches("阅读", labels, tabs = mapOf("书城" to true, "书架" to false)))
        assertTrue(route.matches("阅读", labels, tabs = mapOf("书城" to false, "书架" to true)))
        val specific = route.copy(windowTitle = "我的阅读", secondLabel = "书城")
        assertFalse(specific.matches("其他页面", labels, tabs = mapOf("书架" to true, "书城" to false)))
        assertFalse(specific.matches("我的阅读", labels, tabs = mapOf("书架" to true, "收藏" to false)))
        assertTrue(specific.matches("我的阅读", labels, tabs = mapOf("书架" to true, "书城" to false)))
        assertTrue(kotlinx.serialization.json.Json.decodeFromString<PageRoute>(
            """{"packageName":"org.example.reader","appName":"阅读","steps":[{"label":"详情"}],"targetLabel":"书架"}"""
        ).matches("阅读", labels))
    }

    @Test
    fun adjacentPageWithTheSameLabelDoesNotMatch() {
        val route = PageRoute("com.android.settings", "Settings", listOf(PageNavigationStep("Network & internet")),
            targetLabel = "Internet", windowTitle = "Network & internet")
        assertTrue(route.matches("Network & internet", setOf("Internet", "Calls & SMS")))
        assertFalse(route.matches("Internet", setOf("Internet", "Saved networks")))
        assertFalse(route.matches("Network & internet", setOf("Loading")))
        assertFalse(route.matches("Settings", setOf("Network & internet", "Internet")))
        assertTrue(route.matches("Settings", setOf("Network & internet", "Internet"), setOf("Network & internet")))
    }

    @Test
    fun genericAppTitleAlsoRequiresTheUserSelectedSecondLabel() {
        val route = PageRoute("org.example.reader", "书架", listOf(PageNavigationStep("继续")),
            targetLabel = "章节三", windowTitle = "书架", secondLabel = "示例书名")
        assertFalse(route.matches("书架", setOf("章节三", "另一本书")))
        assertTrue(route.matches("书架", setOf("章节三", "示例书名")))
    }
}
