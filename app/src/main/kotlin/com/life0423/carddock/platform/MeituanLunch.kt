package com.life0423.carddock.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import com.life0423.carddock.MainActivity
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 午餐与历史订单的目标、读数和打开方式均不同；分派时保留各自的只读能力。 */
internal const val LUNCH_SOURCE = "com.sankuai.meituan/lunch"
internal const val LUNCH_EXAMPLE = "工作日午餐控制在25元以内，少辣，优先附近商家"
internal val defaultLunch = LunchPreferences("25", "少辣", true)

internal data class LunchPreferences(val budget: String, val taste: String, val nearby: Boolean) {
    val key: String get() = listOf(budget, taste, if (nearby) "near" else "price").joinToString("|")
    val validBudget: Boolean get() = amount.matches(budget) && budget.toBigDecimal().signum() > 0
    val validTaste: Boolean get() = taste.length <= 30 && '|' !in taste
    val trimmedTaste = taste.trim()
    val prompt: String get() = "午餐预算${budget}元" + (if (trimmedTaste.isEmpty()) "" else "，口味：$trimmedTaste") +
        (if (nearby) "，优先附近商家" else "，价格优先")

    companion object {
        private val amount = Regex("""(?:[1-9]\d{0,3}|0)(?:\.\d{1,2})?""")

        fun fromKey(key: String): LunchPreferences? {
            val fields = key.split('|')
            if (fields.size != 3 || fields[2] !in setOf("near", "price")) return null
            return LunchPreferences(fields[0], fields[1], fields[2] == "near").takeIf { it.validBudget && it.validTaste }
        }

        /** 覆盖明确的预算、口味和排序语句。无法表达的限定保留在草稿，不能丢弃后继续试查。 */
        fun fromDemand(demand: String): LunchPreferences? {
            val parts = demand.trim().trimEnd('。').split(Regex("[，,；;]")).map(String::trim)
            val head = Regex("""(?:工作日)?(?:美团)?午餐\s*(?:预算|控制在|不超过)?\s*([0-9.]+)\s*元(?:以内|以下)?""")
                .matchEntire(parts.first()) ?: return null
            val near = parts.drop(1).any { it in setOf("优先附近商家", "附近优先", "附近优先推荐") }
            val tastes = parts.drop(1).filterNot { it in setOf("优先附近商家", "附近优先", "附近优先推荐", "价格优先") }
            if (tastes.size > 1) return null
            val phrase = tastes.singleOrNull().orEmpty()
            val taste = when {
                phrase.startsWith("口味") -> phrase.removePrefix("口味").trimStart(' ', '：', ':')
                phrase in setOf("少辣","不辣","微辣","麻辣","清淡","素食","酸甜","") -> phrase
                else -> return null
            }
            return fromKey("${head.groupValues[1]}|$taste|${if (near) "near" else "price"}")
        }
    }
}

private val lunchFields = linkedMapOf("meal" to "符合条件的餐品", "reviews" to "评价摘录", "reviewSummary" to "评价总结", "scope" to "筛选范围", "photo" to "来源图片")

internal fun lunchTemplate(prefs: LunchPreferences): TemplateDefinition {
    return TemplateDefinition("meituan-lunch", "按预算选午餐", "在美团选好菜单后点「读取此页」，按预算和口味比较可见餐品。", TemplateKind.DELIVERY,
        prefs.prompt, RuleSpec(id = "meituan-lunch-v1", sourceId = LUNCH_SOURCE, targetKey = prefs.key, steps = buildList {
            add(RuleStep.AssertTarget(prefs.key))
            lunchFields.forEach { (key, label) -> add(RuleStep.ReadField(key, key, label)) }
            add(RuleStep.RequireField("meal"))
        }))
}

internal data class LunchDish(val name: String, val price: BigDecimal, val taste: String, val shop: String?,
    val meters: BigDecimal?, val reviews: List<String>, val photo: String?)

/** 输入仅含同一正式应用可见节点的资源名、文字与父子关系。保留空值，不跨菜品借价、图片或评价。 */
internal data class LunchNode(val id: String, val text: String, val children: List<LunchNode> = emptyList()) {
    fun subtree(): Sequence<LunchNode> = sequence { yield(this@LunchNode); children.forEach { yieldAll(it.subtree()) } }
}

private val dishRows = setOf("layout_food_item", "ll_stickyfoodList_adapter_food_food")
private val distance = Regex("""(?:距(?:离)?(?:您|你)?)?\s*([0-9]+(?:\.[0-9]+)?)\s*(km|公里|m|米)""", RegexOption.IGNORE_CASE)
private val menuPrice = Regex("""[¥￥]?\s*([0-9]+(?:\.[0-9]{1,2})?)\s*元?""")
private val officialPhoto = Regex("""https://(?:[a-zA-Z0-9-]+\.)*(?:meituan\.net|meituan\.com)/[^\s]+""")

internal fun isLunchPhoto(url: String): Boolean = officialPhoto.matches(url)

internal fun visibleLunchDishes(root: LunchNode): List<LunchDish> {
    val all = root.subtree().toList()
    val rows = all.filter { it.id in dishRows }
    // 单店菜单共享页头的距离；多个店名时只能使用商品行内自己的绑定。
    val shops = all.filter { it.id == "poi_name" }.map { it.text }.filter(String::isNotBlank).distinct()
    val shop = shops.singleOrNull()
    val shopDistances = if (shop == null) emptyList() else all.filter { it.id == "shop_distance" }.map { it.text }.distinct()
    return rows.mapNotNull { row ->
        val items = row.subtree().toList()
        if (items.drop(1).any { it.id in dishRows } || items.any { it.text in setOf("已售罄","售罄","已售完") }) return@mapNotNull null
        fun single(vararg ids: String) = items.filter { it.id in ids }.map { it.text }.filter(String::isNotBlank).distinct().singleOrNull()
        val name = single("txt_food_name", "txt_stickyfoodList_adapter_food_name") ?: return@mapNotNull null
        if (items.any { it.id == "txt_food_price_unit" && it.text.contains("起") }) return@mapNotNull null
        val price = single("txt_food_price", "txt_stickyfoodList_adapter_food_price_fix")?.let(menuPrice::matchEntire)
            ?.groupValues?.get(1)?.toBigDecimal() ?: return@mapNotNull null
        val dist = (single("shop_distance", "poi_item_distance", "txt_poiList_adapter_distance") ?: shopDistances.singleOrNull())
            ?.let(distance::matchEntire)
        val meters = dist?.let { it.groupValues[1].toBigDecimal() * if (it.groupValues[2].lowercase() in setOf("km","公里")) BigDecimal(1000) else BigDecimal.ONE }
        LunchDish(name, price, items.filter { it.id in setOf("txt_food_attrs","txt_food_spec","txt_food_other_information") }
            .joinToString(" ") { it.text }, single("poi_name") ?: shop, meters,
            items.filter { it.id in setOf("comment_content","commentContent") }.map { it.text }.filter(String::isNotBlank).distinct(),
            single("img_food_pic","img_stickydish_pic")?.takeIf(::isLunchPhoto))
    }.distinct()
}

/** 从同一餐品实际展示的原句摘取主题，正反意见与原句中的否定词同时保留。 */
private fun reviewSummary(dish: LunchDish): String {
    val excerpts = dish.reviews.take(2).map { it.take(100) }
    if (excerpts.isEmpty()) return "${dish.name}：未取得评价"
    val topics = mapOf("口味" to Regex("味|辣|鲜|咸|甜|淡|香|筋道|油腻|酸|脆|嫩"),
        "分量" to Regex("份量|分量|量足|量少|吃饱|吃不饱"), "送达" to Regex("配送|送达|送餐|骑手"))
    val clauses = excerpts.flatMap { it.split(Regex("[，。！？；,!?;]")) }.map(String::trim).filter(String::isNotEmpty).distinct()
    val notes = topics.mapNotNull { (label, words) ->
        clauses.filter(words::containsMatchIn).takeIf { it.isNotEmpty() }?.let { found ->
            "$label「${found.joinToString("／")}」"
        }
    }
    return "${dish.name}（据 ${excerpts.size} 条可见摘录）：" +
        notes.ifEmpty { listOf("评价提到「${excerpts.joinToString("／")}」") }.joinToString("；")
}

internal fun lunchSnapshot(prefs: LunchPreferences, dishes: List<LunchDish>): DeviceResponse {
    val underBudget = dishes.filter { it.price <= prefs.budget.toBigDecimal() }
    val taste = prefs.trimmedTaste
    val matching = underBudget.filter { dish -> taste.isEmpty() || taste in dish.name || taste in dish.taste }
    if (matching.isEmpty()) return DeviceResponse.Failed("当前可见菜单没有同时标明这次预算和口味的餐品。")
    val ranked = if (prefs.nearby) matching.sortedWith(compareBy<LunchDish> { it.meters == null }.thenBy { it.meters }.thenBy { it.price })
        else matching.sortedBy { it.price }
    val chosen = ranked.take(3)
    return DeviceResponse.Ready(DeviceSnapshot(sourceId = LUNCH_SOURCE, targetKey = prefs.key, sourceLabel = "美团 · 当前可见菜单",
        fields = mapOf("meal" to chosen.joinToString("\n") { dish -> buildString {
            append("${dish.name} · ¥${dish.price.toPlainString()}")
            dish.shop?.let { append(" · $it") }
            dish.meters?.let { append(" · ${it.stripTrailingZeros().toPlainString()} 米") }
        } }, "reviews" to chosen.joinToString("\n") { dish ->
            if (dish.reviews.isEmpty()) "${dish.name}：未取得评价" else "${dish.name}（同一餐品行可见 ${dish.reviews.size} 条，节选）："+
                dish.reviews.take(2).joinToString(" / ") { it.take(100) }
        }, "reviewSummary" to (if (chosen.any { it.reviews.isNotEmpty() }) chosen.joinToString("\n", transform = ::reviewSummary) else "未取得评价"),
        "scope" to "当前菜单 ${dishes.size} 项有明确现价；按 ¥${prefs.budget} 以内" +
            (if (taste.isEmpty()) "" else "、菜名或规格含「$taste」") +
            (if (prefs.nearby) "筛选。优先按已显示的距离排序，缺距离的排在后面。" else "筛选，按现价排序。") +
            "菜单价不含未核验的配送费或优惠。", "photo" to (chosen.first().photo ?: "未取得"))))
}

/** 仅在用户发起的本次试查期间读取美团；不点击餐品、购物车或支付，不跨行拼接证据。 */
internal suspend fun inspectLunch(context: Context, target: String): DeviceResponse {
    val prefs = LunchPreferences.fromKey(target) ?: return DeviceResponse.Failed("午餐规则参数无效。")
    val launch = context.packageManager.getLaunchIntentForPackage(MEITUAN_PACKAGE)
        ?: return DeviceResponse.NeedsUser("请先安装美团，再试运行午餐模板。")
    val service = CardDockAccessibilityService.instance ?: return pageReadingRequired
    // 返回表单后无障碍根可能为空；从已恢复的卡坞按桌面入口重新打开美团自己的任务。
    if (MainActivity.resumedTaskId == null) return DeviceResponse.NeedsUser("请回到卡坞后重新选菜单。")
    try {
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
    } catch (_: ActivityNotFoundException) {
        return DeviceResponse.NeedsUser("未能打开美团，请确认已安装美团后重试。")
    } catch (_: SecurityException) {
        return DeviceResponse.NeedsUser("系统限制了跳转，请在卡坞前台重新选菜单。")
    }
    val entered = withTimeoutOrNull(10_000) {
        // 切换应用时获取无障碍窗口可能要等来源进程响应。
        while (withContext(Dispatchers.IO) { service.activePackage() } != MEITUAN_PACKAGE) delay(150)
        true
    }
    if (entered != true) return DeviceResponse.NeedsUser("未能进入美团，请回到卡坞重新选菜单。")

    val selected = service.awaitLunchSelection()
    if (CardDockAccessibilityService.instance !== service) return pageReadingRequired
    val result = if (selected == true) service.readLunchMenu(prefs)
        else DeviceResponse.NeedsUser("已取消选菜单，预算和口味已保留。")
    if (selected != null && service.activePackage() == MEITUAN_PACKAGE) service.returnToCardDock()
    return result
}

@Suppress("DEPRECATION")
private fun CardDockAccessibilityService.readLunchMenu(prefs: LunchPreferences): DeviceResponse {
    var login = false
    var verification = false
    fun read(node: AccessibilityNodeInfo): LunchNode? = try {
        if (node.packageName?.toString() != MEITUAN_PACKAGE) null
        else if (node.isPassword) { login = true; null }
        else {
            val visible = node.isVisibleToUser
            val label = if (visible && !node.isEditable) (node.text ?: node.contentDescription)?.toString().orEmpty().trim() else ""
            if (label == "身份核实" || label == "请拖动下方滑块完成拼图") verification = true
            if (label in setOf("手机号登录","登录/注册","获取验证码")) login = true
            LunchNode(if (visible) node.viewIdResourceName.orEmpty().substringAfterLast('/') else "", label,
                (0 until node.childCount).mapNotNull { i -> node.getChild(i)?.let(::read) })
        }
    } finally { node.recycle() }
    val page = rootInActiveWindow?.let(::read)
    if (verification) return DeviceResponse.NeedsUser("请在美团完成身份核实，回到卡坞后重新选菜单。")
    if (login) return DeviceResponse.NeedsUser("请在美团完成登录后重新选菜单。")
    val dishes = page?.let(::visibleLunchDishes).orEmpty()
    return if (dishes.isEmpty()) DeviceResponse.NeedsUser("此页未找到同时显示菜名和现价的餐品，请重新选菜单。")
        else lunchSnapshot(prefs, dishes)
}
