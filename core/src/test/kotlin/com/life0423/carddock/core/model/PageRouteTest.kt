package com.life0423.carddock.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRouteTest {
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
