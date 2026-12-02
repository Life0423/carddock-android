package com.life0423.carddock.phone.business

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 核对官方商品字段在加购确认和交接之前如何归属到同一商品。 */
class ShoppingHandoffTest {
    private fun node(pkg: String, id: String, label: String = "", parent: Int = -1,
                     clickable: Boolean = false, role: String? = null) =
        DetailNode(parent, "$pkg:id/$id", role, label, true, clickable = clickable)

    @Test fun onePortionFromTheSelectedStoreUsesTheOfficialPriceAndCompleteSelection() {
        val nodes = listOf(node(SHOP_MEAL, "ll_product_title"),
            node(SHOP_MEAL, "tv_product_name", "炸鸡随心配1+1", 0), node(SHOP_MEAL, "tv_address", "测试餐厅"),
            node(SHOP_MEAL, "tv_product_label_name", "炸鸡"), node(SHOP_MEAL, "tv_product_label_name", "中杯饮料"),
            node(SHOP_MEAL, "tv_count", "1"), node(SHOP_MEAL, "tv_add_cart", "¥19.90 加入购物车"))
        val page = DetailWindow(SHOP_MEAL, nodes, false)
        assertEquals(MealQuote("测试餐厅", "炸鸡随心配1+1", listOf("中杯饮料", "炸鸡"), "19.90"), page.mealQuote("测试餐厅"))
        assertNull(page.mealQuote("另一餐厅"))
        assertNull(page.copy(password = true).mealQuote("测试餐厅"))
        assertNull(page.copy(nodes = nodes.map { if (it.id?.endsWith("/tv_count") == true) it.copy(label = "2") else it }).mealQuote("测试餐厅"))
    }

    @Test fun bookHandoffRequiresTheSubmittedQueryAUniqueRowAndTheOfficialDetailTitle() {
        val title = "正版《示例书名》悬疑小说单册"
        val row = node(SHOP_BOOKS, "item", "$title 26.50元 包邮", clickable = true)
        val results = DetailWindow(SHOP_BOOKS, listOf(node(SHOP_BOOKS, "searchEdit", "悬疑小说"),
            node(SHOP_BOOKS, "filter", "筛选"), row, row.copy(label = "数学练习册 30元 包邮")), false)
        assertEquals(listOf(title), results.bookListings("悬疑小说").keys.toList())
        assertEquals(emptyMap<String, DetailNode>(), results.bookListings("科幻小说"))
        assertEquals(emptyMap<String, DetailNode>(), results.copy(nodes = results.nodes + row).bookListings("悬疑小说"))
        assertNull(results.mainBookTitle())
        val detail = DetailWindow(SHOP_BOOKS, listOf(node(SHOP_BOOKS, "tt_detail_nav_bar_share_icon"),
            node(SHOP_BOOKS, "price", "¥"), node(SHOP_BOOKS, "rv_main_screen_container"),
            node(SHOP_BOOKS, "section", parent = 2), node(SHOP_BOOKS, "ll_dinamicx_with_time_container", parent = 3),
            node(SHOP_BOOKS, "ll_dinamicx_container", parent = 4),
            node(SHOP_BOOKS, "holder", parent = 5, role = "android.widget.FrameLayout"),
            node(SHOP_BOOKS, "title", title, parent = 6, role = "android.view.View")), false)
        assertEquals(title, detail.mainBookTitle())
        assertNull(detail.copy(password = true).mainBookTitle())
    }
}
