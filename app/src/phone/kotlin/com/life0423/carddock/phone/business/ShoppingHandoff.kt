package com.life0423.carddock.phone.business

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.accessibility.AccessibilityNodeInfo
import com.life0423.carddock.MainActivity
import com.life0423.carddock.platform.CardDockAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

internal const val SHOP_MEAL = "com.mcdonalds.gma.cn"
internal const val SHOP_BOOKS = "com.taobao.taobao"

/** 价格为官方一份加购按钮的原始金额，配餐来自商品摘要中的完整选项。 */
@Serializable
internal data class MealQuote(val store: String, val product: String, val choices: List<String>, val price: String)

private val cartLabel = Regex("""[¥￥]\s*([0-9]+(?:\.\d{1,2})?)\s*加入购物车""")
private val listingLabel = Regex("""^(.+?)\s+[¥￥]?\d+(?:\.\d{1,2})?元(?:\s|$)""")
private val bookUrl = Regex("""https://(?:e\.tb\.cn/h\.[A-Za-z0-9_-]{4,80}|item\.taobao\.com/item\.htm\?id=[1-9][0-9]{5,19})(?=$|[\s，。！、】)）])""")

/** 分享文案须含唯一的官方商品地址。屏幕核对通过后才向用户展示这个地址。 */
internal fun bookShareCandidate(text: String): String? = bookUrl.findAll(text).map { it.value }.distinct().singleOrNull()

internal fun Context.openBookLink(link: String): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(SHOP_BOOKS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }

internal fun DetailWindow.storeName(): String? = nodes.filter { it.visible && it.id == "$SHOP_MEAL:id/tv_address" }
    .map { it.label }.distinct().singleOrNull()?.takeIf { it.isNotBlank() &&
        it !in setOf("选择餐厅", "请选择门店", "正在定位") && !it.startsWith("定位中") }

/** 绑定同店取餐菜单、详情标题、完整已选摘要与一份实时价。 */
internal fun DetailWindow.mealQuote(store: String): MealQuote? {
    if (source != SHOP_MEAL || password) return null
    val visible = nodes.filter { it.visible }
    if (storeName()?.let { it != store } == true) return null
    val product = visible.singleOrNull { it.id == "$SHOP_MEAL:id/tv_product_name" &&
        nodes.getOrNull(it.parent)?.id == "$SHOP_MEAL:id/ll_product_title" }?.label ?: return null
    if (visible.singleOrNull { it.id == "$SHOP_MEAL:id/tv_count" }?.label != "1") return null
    val selections = visible.filter { it.id == "$SHOP_MEAL:id/tv_product_label_name" }
        .map { it.label.replace("\n", "") }.sorted()
    if (selections.isEmpty() || selections.any(String::isBlank)) return null
    val cart = visible.singleOrNull { it.id == "$SHOP_MEAL:id/tv_add_cart" } ?: return null
    val price = cartLabel.matchEntire(cart.label.replace('\u00a0', ' '))?.groupValues?.get(1) ?: return null
    return MealQuote(store, product, selections, price)
}

/** 只分派给原版核验过的加购容器，确认从属于它的价格文字仍相同。 */
@Suppress("DEPRECATION")
private fun CardDockAccessibilityService.addMealOnce(confirmed: MealQuote): Boolean {
    val root = rootInActiveWindow ?: return false
    try {
        if (AccessibilityNodeInfo.obtain(root).readDetailFrame(SHOP_MEAL).mealQuote(confirmed.store) != confirmed) return false
        val buttons = root.findAccessibilityNodeInfosByViewId("$SHOP_MEAL:id/rl_add_cart")
        try {
            val button = buttons.singleOrNull { it.isVisibleToUser && it.isEnabled && it.isClickable } ?: return false
            val labels = button.findAccessibilityNodeInfosByViewId("$SHOP_MEAL:id/tv_add_cart")
            try {
                val amount = labels.singleOrNull { it.isVisibleToUser && it.isEnabled }?.text?.toString()
                    ?.replace('\u00a0', ' ')?.let(cartLabel::matchEntire)?.groupValues?.get(1)
                return amount == confirmed.price && button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } finally { labels.forEach { it.recycle() } }
        } finally { buttons.forEach { it.recycle() } }
    } finally { root.recycle() }
}

/** 只有明确提交的关键词和完整同一商品行才能生成候选。搜索页的推荐区不作为商品详情。 */
internal fun DetailWindow.bookListings(keyword: String): Map<String, DetailNode> {
    if (source != SHOP_BOOKS || password || nodes.none { it.visible && it.id == "$SHOP_BOOKS:id/searchEdit" && it.label == keyword } ||
        nodes.none { it.visible && "筛选" in it.label }) return emptyMap()
    val terms = keyword.replace(Regex("(小说|图书|读物|中文版|英文版)"), " $1 ").trim().split(Regex("\\s+"))
    return nodes.filter { it.visible && it.clickable }.mapNotNull { row ->
        listingLabel.find(row.label)?.groupValues?.get(1)?.takeIf { name -> terms.all(name::contains) }?.let { it to row }
    }.groupBy({ it.first }, { it.second }).mapNotNull { (name, rows) -> rows.singleOrNull()?.let { name to it } }.toMap()
}

/** dev 淘宝详情的首个价格后的主标题，排除推荐区的同名商品。 */
internal fun DetailWindow.mainBookTitle(): String? {
    if (source != SHOP_BOOKS || password || nodes.none { it.visible && it.id == "$SHOP_BOOKS:id/tt_detail_nav_bar_share_icon" }) return null
    val price = nodes.indexOfFirst { it.visible && it.label in setOf("¥", "￥") }
    if (price < 0) return null
    return nodes.drop(price + 1).firstOrNull { row ->
        val holder = nodes.getOrNull(row.parent)
        val module = holder?.let { nodes.getOrNull(it.parent) }
        val timed = module?.let { nodes.getOrNull(it.parent) }
        val section = timed?.let { nodes.getOrNull(it.parent) }
        row.visible && !row.clickable && row.role == "android.view.View" && row.label.length >= 12 &&
            holder?.role == "android.widget.FrameLayout" && module?.id == "$SHOP_BOOKS:id/ll_dinamicx_container" &&
            timed?.id == "$SHOP_BOOKS:id/ll_dinamicx_with_time_container" &&
            section?.let { nodes.getOrNull(it.parent)?.id } == "$SHOP_BOOKS:id/rv_main_screen_container"
    }?.label
}

internal fun Context.openShoppingSource(pkg: String, keyword: String? = null): Boolean {
    val intent = if (keyword == null) packageManager.getLaunchIntentForPackage(pkg) ?: return false else
        Intent(Intent.ACTION_VIEW, Uri.parse("https://s.taobao.com/search").buildUpon().appendQueryParameter("q", keyword).build()).setPackage(pkg)
    return try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        if (keyword != null) openShoppingSource(pkg) else false
    } catch (_: SecurityException) {
        false
    }
}

/** 用户从最近任务回到卡坞时交付最后一帧搭配。写入确认只能在本次连续的官方前台操作中使用。 */
internal suspend fun CardDockAccessibilityService.readShoppingMeal(
    confirmed: MealQuote?, onSelection: (MealQuote) -> Unit,
): String {
    var store: String? = null
    var entered = false
    var last: MealQuote? = null
    var before: MealCartCounts? = null
    return withTimeoutOrNull(120_000) {
        while (CardDockAccessibilityService.instance === this@readShoppingMeal) {
            delay(240)
            val page = observeDetail(SHOP_MEAL) ?: continue
            if (page.source != SHOP_MEAL) {
                if (!entered) continue
                val captured = last
                if (page.source == packageName && confirmed == null && captured != null) {
                    onSelection(captured)
                    return@withTimeoutOrNull "已核对官方商品、搭配与价格。"
                }
                // 最近任务属于系统桌面，回卡坞途中可短暂成为活动窗。
                if (confirmed == null && page.source != packageName) continue
                return@withTimeoutOrNull "已结束核对。请从同店到店取餐菜单进入商品详情。"
            }
            entered = true
            if (page.isLogin()) return@withTimeoutOrNull "请在麦当劳完成登录后重试。"
            if (page.nodes.none { it.visible }) continue
            val mode = page.nodes.singleOrNull { it.visible && it.id == "$SHOP_MEAL:id/tv_buy_type" }?.label
            if (mode != null) store = page.storeName().takeIf { mode == "到店取餐" }
            if (confirmed != null && store != null && store != confirmed.store)
                return@withTimeoutOrNull "门店已变化，请重新核对。"
            if (confirmed != null && mode == "到店取餐" && store == confirmed.store && page.mealQuote(confirmed.store) == null) {
                val total = menuCartCount(page)
                if (total != null && total != before?.total) {
                    before = readMealBag(confirmed, total, close = true)
                        ?: return@withTimeoutOrNull "未能核对加购前的购物袋明细，请重新核对搭配。"
                }
            }
            val selection = store?.let(page::mealQuote)
            last = selection
            if (confirmed != null && selection != null) {
                if (selection != confirmed) return@withTimeoutOrNull "商品、搭配或实时价已变化，请重新核对。"
                val baseline = before ?: return@withTimeoutOrNull "未取得同店购物袋的初始件数，请从到店取餐菜单重试。"
                if (!addMealOnce(confirmed)) return@withTimeoutOrNull "加购未确认受理，请查看官方购物车。"
                val after = readMealBag(confirmed, baseline.total + 1, close = false)
                return@withTimeoutOrNull if (after?.matching == baseline.matching + 1)
                    "官方购物车已核对：${confirmed.product} 同一搭配由 ${baseline.matching} 份增至 ${after.matching} 份。"
                else "已发出一次加购，未核对到相同搭配增加 1 份。请在官方购物车查看。"
            }
        }
        "页面读取已断开。"
    } ?: "已结束等待，请重新核对到店取餐门店及一份完整搭配。"
}

/** 搜索只取可见候选。用户选择后重新匹配该行，只点一次，读回同一详情并留在官方应用。 */
internal suspend fun CardDockAccessibilityService.readShoppingBooks(
    keyword: String, count: Int, selected: String?, onDetail: (String) -> Unit = {}, onResults: (List<String>) -> Unit,
): String {
    var clicked = false
    var entered = false
    return withTimeoutOrNull(45_000) {
        while (CardDockAccessibilityService.instance === this@readShoppingBooks) {
            delay(250)
            val page = observeDetail(SHOP_BOOKS) ?: continue
            if (page.source != SHOP_BOOKS) {
                if (entered && page.source != null) return@withTimeoutOrNull "已离开淘宝。"
                continue
            }
            entered = true
            if (page.isLogin()) return@withTimeoutOrNull "请先在淘宝完成登录。"
            if (clicked) {
                val detail = page.mainBookTitle() ?: continue
                if (detail.filterNot(Char::isWhitespace) != selected?.filterNot(Char::isWhitespace))
                    return@withTimeoutOrNull "详情标题与所选商品不一致，请在淘宝核对。"
                onDetail(detail)
                return@withTimeoutOrNull "请从这件商品的官方分享菜单复制链接，再回卡坞核验。"
            }
            val rows = page.bookListings(keyword)
            if (selected == null && rows.isNotEmpty()) {
                val names = rows.keys.take(count)
                onResults(names)
                startActivity(Intent(this@readShoppingBooks, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                return@withTimeoutOrNull "已核对 ${names.size} 条可见商品。"
            }
            if (selected != null && rows.isNotEmpty()) {
                val row = rows[selected] ?: return@withTimeoutOrNull "商品已离开当前结果，请重新查找。"
                if (!tapDetail(SHOP_BOOKS, row)) return@withTimeoutOrNull "无法在官方列表打开该商品。"
                clicked = true
            }
        }
        "页面读取已断开。"
    } ?: "未在淘宝当前页面核对到目标，可在官方应用继续查找。"
}

/** 先读到独立搜索页，再复开用户粘贴的链接；旧商品详情不能充当复开回执。 */
internal suspend fun CardDockAccessibilityService.verifyBookLink(
    query: String, expected: String, link: String, onVerified: () -> Unit,
): String {
    var opened = false
    return withTimeoutOrNull(35_000) {
        while (CardDockAccessibilityService.instance === this@verifyBookLink) {
            delay(250)
            val page = observeDetail(SHOP_BOOKS) ?: continue
            if (page.source != SHOP_BOOKS) continue
            if (page.isLogin()) return@withTimeoutOrNull "请先在淘宝完成登录。"
            if (!opened) {
                if (page.bookListings(query).isEmpty() || page.mainBookTitle() != null) continue
                if (!openBookLink(link)) return@withTimeoutOrNull "无法在官方淘宝打开分享链接。"
                opened = true
            } else {
                val title = page.mainBookTitle() ?: continue
                if (title != expected) return@withTimeoutOrNull "分享链接打开了不同的商品，未保存链接。"
                onVerified()
                startActivity(Intent(this@verifyBookLink, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                return@withTimeoutOrNull "分享链接已复开，官方详情标题一致。"
            }
        }
        "页面读取已断开。"
    } ?: "未能从分享链接复开并核对商品详情。"
}
