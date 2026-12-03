package com.life0423.carddock.phone.business

import android.view.accessibility.AccessibilityNodeInfo
import com.life0423.carddock.platform.CardDockAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal data class MealCartCounts(val total: Int, val matching: Int)

/** 购物车总件数取自官方菜单；系统未暴露数量时保留未知。 */
internal fun menuCartCount(window: DetailWindow): Int? {
    val nodes = window.nodes
    if (nodes.any { it.visible && it.id == "$SHOP_MEAL:id/tv_total_price" && it.label == "未选购餐品" }) return 0
    // 每个菜单商品也有 tv_tip_number。总数只取购物袋角标。
    return nodes.singleOrNull { it.visible && it.id == "$SHOP_MEAL:id/tv_tip_number" &&
        nodes.getOrNull(it.parent)?.id == "$SHOP_MEAL:id/cl_tip_number" }?.label?.toIntOrNull()
}

/** 明细按购物袋行归属。仅在已读数量合计与袋上件数相符时返回相同搭配的份数。 */
internal fun cartSelectionCount(frame: DetailWindow, target: MealQuote, total: Int): Int? {
    val nodes = frame.nodes
    val list = nodes.indexOfFirst { it.visible && it.id == "$SHOP_MEAL:id/rc_car_list" }
    if (list < 0) return null
    var counted = 0
    var matching = 0
    for ((index, row) in nodes.withIndex()) {
        if (!row.visible || row.parent != list || row.id != "$SHOP_MEAL:id/root_view") continue
        val fields = nodes.visibleSubtree(index).map { it.value }
        fun label(id: String) = fields.singleOrNull { it.id == "$SHOP_MEAL:id/$id" }?.label
        val quantity = label("tv_count")?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        counted += quantity
        if (label("tv_product_name") != target.product) continue
        val summary = label("tv_customize_info") ?: return null
        // 选项名本身可能含加号，例如“中杯怡泉+C”。逐个消耗完整配餐名。
        var remaining = "$summary+"
        val choices = target.choices.sortedByDescending { it.length }.toMutableList()
        while (choices.isNotEmpty()) {
            val name = choices.firstOrNull { remaining.startsWith("$it+") } ?: break
            remaining = remaining.removePrefix("$name+")
            choices.remove(name)
        }
        if (choices.isEmpty() && remaining.isEmpty()) matching += quantity
    }
    return matching.takeIf { counted == total }
}

/** 仅在确认过的同店取餐菜单切换购物袋，避免把商品行的小角标当成购物袋。 */
@Suppress("DEPRECATION")
private fun CardDockAccessibilityService.toggleBag(store: String): Boolean {
    val root = rootInActiveWindow ?: return false
    try {
        val page = AccessibilityNodeInfo.obtain(root).readDetailFrame(SHOP_MEAL)
        if (page.password || page.source != SHOP_MEAL || page.storeName() != store ||
            page.nodes.singleOrNull { it.visible && it.id == "$SHOP_MEAL:id/tv_buy_type" }?.label != "到店取餐") return false
        val controls = root.findAccessibilityNodeInfosByViewId("$SHOP_MEAL:id/rl_shop_package")
        return try {
            controls.singleOrNull { it.isVisibleToUser && it.isEnabled && it.isClickable }
                ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        } finally { controls.forEach { it.recycle() } }
    } finally { root.recycle() }
}

/** 从同店菜单读取已确认搭配的实际份数；加购前收起明细，加购后保留官方回执。 */
internal suspend fun CardDockAccessibilityService.readMealBag(meal: MealQuote, expected: Int, close: Boolean): MealCartCounts? =
    withTimeoutOrNull(9_000) {
        var requested = false
        while (CardDockAccessibilityService.instance === this@readMealBag) {
            delay(200)
            val page = observeDetail(SHOP_MEAL) ?: continue
            if (page.source != SHOP_MEAL || page.password) return@withTimeoutOrNull null
            val mode = page.nodes.singleOrNull { it.visible && it.id == "$SHOP_MEAL:id/tv_buy_type" }?.label
            if (mode != "到店取餐" || page.storeName() != meal.store || menuCartCount(page) != expected) continue
            if (expected == 0) return@withTimeoutOrNull MealCartCounts(0, 0)
            if (page.nodes.any { it.visible && it.id == "$SHOP_MEAL:id/rc_car_list" }) {
                val matching = cartSelectionCount(page, meal, expected) ?: continue
                if (close && !toggleBag(meal.store)) return@withTimeoutOrNull null
                return@withTimeoutOrNull MealCartCounts(expected, matching)
            }
            if (!requested) {
                if (!toggleBag(meal.store)) return@withTimeoutOrNull null
                requested = true
            }
        }
        null
    }
