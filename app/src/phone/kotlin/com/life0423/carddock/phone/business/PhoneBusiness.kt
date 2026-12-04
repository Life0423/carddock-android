package com.life0423.carddock.phone.business

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.inspector.WindowInspector
import android.accessibilityservice.AccessibilityService
import com.life0423.carddock.core.model.TemplateCategory
import com.life0423.carddock.core.model.defaultCategory
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.ui.MikaTasksActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal const val LATEST_SOURCE = "com.sankuai.meituan/latest"
private const val TAOBAO = "com.taobao.taobao"
private const val MCD = "com.mcdonalds.gma.cn"
private const val FILES = "com.android.filemanager"
private const val AGENDA = "com.bbk.calendar"
private const val JD_ROUTE = "com.jingdong.app.mall/parameter-route"
private val bookTitle = Regex("""^(.+?)\s+[¥￥]?\d+(?:\.\d{1,2})?元(?:\s|$)""")

/** 专项核验也生成普通规则，保存、重跑、取消和导出均经过主应用同一引擎。 */
internal val phoneBusinessTemplates = buildList {
    fun template(id: String, name: String, description: String, source: String, target: String,
        kind: TemplateKind, vararg fields: Pair<String,String>, category: TemplateCategory = kind.defaultCategory()) {
        add(TemplateDefinition(id, name, description, kind, name, RuleSpec(id = id, sourceId = source,
            targetKey = target, steps = buildList {
                add(RuleStep.AssertTarget(target))
                fields.forEach { (key, label) -> add(RuleStep.ReadField(key, key, label)) }
                add(RuleStep.RequireField(fields.first().first))
            }), catalogCategory = category))
    }
    template("meituan-latest", "查看美团最近一笔已完成外卖", "在近一个月的外卖列表核对下单时间，并打开最新一笔核验详情。",
        LATEST_SOURCE, MEITUAN_LATEST, TemplateKind.DELIVERY, "status" to "订单状态", "orderTime" to "下单时间", category = TemplateCategory.BILL)
    template("meituan-latest-total", "核对最近一笔美团外卖合计", "核对最近已完成外卖的订单信息与同一详情内的人民币合计。",
        LATEST_SOURCE, MEITUAN_AMOUNT, TemplateKind.DELIVERY, "total" to "订单合计（元）", "orderTime" to "下单时间", category = TemplateCategory.BILL)
    template("meituan-monthly-paid", "统计近一个月美团外卖原实付", "逐单核对已完成外卖，按订单号去重。需要反查支付时，请在美团打开我的账单。",
        LATEST_SOURCE, MONTHLY_ORDERS, TemplateKind.DELIVERY, "paid" to "退款前原实付（元）", "orders" to "订单数", "period" to "核对期间", category = TemplateCategory.BILL)
    template("official-pickup-code", "打开菜鸟官方取件身份码", "从菜鸟入口打开官方身份码并交还该页面；卡片只记录是否核验到官方页面。",
        PICKUP_SOURCE, "pickup-code", TemplateKind.EXPRESS, "page" to "官方页面")
    template("file-visible-count", "查看文件管理的文件页中安装包的数量", "定位 vivo 文件管理的文件页，读取安装包分类同行的实际数量。",
        FILES, COUNT_TARGET, TemplateKind.PAGE, "quantity" to "安装包数量", category = TemplateCategory.FILE)
    template("calendar-next-reminder", "查看今天下一次日历提醒", "在 vivo 日历今日分组逐项核对日程名称、开始时间与提前提醒设置。",
        AGENDA, "visible-reminder", TemplateKind.PAGE, "名称" to "日程名称", "通知时间" to "通知时间", category = TemplateCategory.CALENDAR)
    JdProduct.entries.forEach { product ->
        template("jd-price-${product.sku}", "核对${product.titlePrefix}京东展示价",
            "试运行后在京东打开「${product.currentVariant}」，从商品分享复制链接并返回卡坞。以该 SKU 当前详情及公开页为准。",
            JD_PACKAGE, product.sku, TemplateKind.PAGE, "amount" to "展示价格", "currency" to "币种",
            "basis" to "价格口径", "discount" to "已标明优惠", "variant" to "核验规格", "sku" to "SKU", "title" to "商品名称", category = TemplateCategory.PRICE)
    }
    template("jd-monitor-comparison", "对比海信 GX 与华硕 ROG 显示器", "重读两款京东公开商品页，按已核验规格生成选购建议。在选购工具中可指定用途、重点和预算。",
        JD_PACKAGE, MONITOR_PAIR, TemplateKind.PAGE, "advice" to "选购建议", "hisense" to "海信 GX", "rog" to "华硕 ROG", "check" to "待核对条件", category = TemplateCategory.PRICE)
    template("jd-product-route", "按京东商品和规格创建核价路线", "为其他京东商品填写链接或名称、规格和价格口径，进入本机参数路线试运行。",
        JD_ROUTE, "product-price", TemplateKind.PAGE, "amount" to "核验价格", category = TemplateCategory.PRICE)
    template("taobao-visible-books", "查找淘宝当前可见的悬疑小说", "试运行后切到淘宝「悬疑小说」搜索结果，读取标题明确匹配的商品行。",
        TAOBAO, "悬疑小说", TemplateKind.READING, "titles" to "可见商品标题")
    template("mcd-visible-menu", "查看麦当劳当前门店可见菜单", "试运行后打开官方 App 的到店取餐菜单，核对门店并读取当前可见商品。",
        MCD, "pickup-menu", TemplateKind.DELIVERY, "items" to "可见商品", "store" to "当前门店")
}
internal val phoneBusinessSources = phoneBusinessTemplates.map { it.rule.sourceId }.toSet()

/** 非预置商品保持用户原句进入参数路线，避免模型将其他商品替换成任一款固定 SKU。 */
internal fun jdParameterDemand(demand: String): TemplateDefinition? {
    if ("京东" !in demand || listOf("价", "多少钱").none { it in demand }) return null
    val template = phoneBusinessTemplates.single { it.rule.sourceId == JD_ROUTE }
    val key = "product-price/$demand"
    return template.copy(examplePrompt = demand, rule = template.rule.copy(targetKey = key,
        steps = template.rule.steps.map { if (it is RuleStep.AssertTarget) RuleStep.AssertTarget(key) else it }))
}

/** 只路由到已注册的专项规则。调用者发起的一次试运行结束后不保留节点或剪贴板内容。 */
internal suspend fun inspectPhoneBusiness(context: Context, sourceId: String, targetKey: String): DeviceResponse {
    if (sourceId == JD_ROUTE && (targetKey == "product-price" || targetKey.startsWith("product-price/"))) {
        val goal = targetKey.substringAfter("product-price/", "在京东核验指定商品、规格和当前展示价")
        context.startActivity(Intent(context, MikaTasksActivity::class.java).putExtra("routes", true)
            .putExtra("goal", goal).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return DeviceResponse.NeedsUser("请在参数路线中核对目标、试运行并保存。")
    }
    if (sourceId == JD_PACKAGE) monitorConditions(targetKey)?.let { return compareMonitors(context, it) }
    if (phoneBusinessTemplates.none { it.rule.sourceId == sourceId && it.rule.targetKey == targetKey })
        return DeviceResponse.Failed("这条专项规则的来源或目标不匹配。")
    val service = CardDockAccessibilityService.instance ?: return DeviceResponse.NeedsUser("请先启用卡坞页面读取，再试运行。")
    if (sourceId in setOf(FILES, AGENDA, PICKUP_SOURCE)) {
        val pkg = if (sourceId == PICKUP_SOURCE) CAINIAO_PACKAGE else sourceId
        val open = context.packageManager.getLaunchIntentForPackage(pkg) ?: return DeviceResponse.NeedsUser("本机未找到此模板对应的来源应用。")
        context.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val connected = { CardDockAccessibilityService.instance === service }
        val observe = { service.observeDetail(pkg) }
        return when (sourceId) {
            PICKUP_SOURCE -> openOfficialPickup(service)
            FILES -> readVisibleCount(pkg, "文件", "安装包", connected, observe) { node, area -> service.tapDetail(pkg, node, area) }
            else -> {
                val agenda = UpcomingReminder(pkg)
                var result = agenda.readOne(connected, observe) { service.tapDetail(pkg, it) }
                while (result is DeviceResponse.Ready && agenda.hasMore) {
                    if (service.activePackage() != pkg || !service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
                        return DeviceResponse.NeedsUser("无法从该日程详情返回本机日历列表。")
                    result = agenda.readOne(connected, observe) { service.tapDetail(pkg, it) }
                }
                result
            }
        }
    }
    if (sourceId == JD_PACKAGE) {
        return JdGateway(context) { WindowInspector.getGlobalWindowViews().any { it.hasWindowFocus() } }.inspect(targetKey)
    }
    if (sourceId == LATEST_SOURCE) {
        val route = Uri.Builder().scheme("imeituan").authority("www.meituan.com").path("/msc")
            .appendQueryParameter("appId", "003f9bc374244937").appendQueryParameter("targetPath", "/pages/order/index").build()
        fun openOrders(): Boolean = try {
            context.startActivity(Intent(Intent.ACTION_VIEW, route).setPackage(MEITUAN_PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) { false }
        val observe = { service.observeDetail(MEITUAN_PACKAGE) }
        val tap = { node: DetailNode -> service.tapDetail(MEITUAN_PACKAGE, node) }
        val connected = { CardDockAccessibilityService.instance === service }
        if (targetKey == MONTHLY_ORDERS) {
            val scan = OrderCollection(sourceId, java.time.ZonedDateTime.now(), emptyList())
            var frame: DetailWindow? = null
            val read = { observe()?.also { frame = it } }
            val tapOrder = { node: DetailNode ->
                val area = frame?.orderActionBounds(node)
                area != null && service.tapDetail(MEITUAN_PACKAGE, node, area)
            }
            do {
                if (scan.needsReceipt) {
                    val launcher = context.packageManager.getLaunchIntentForPackage(MEITUAN_PACKAGE)
                        ?: return DeviceResponse.NeedsUser("无法打开美团账单入口。")
                    context.startActivity(launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else if (!openOrders()) return DeviceResponse.NeedsUser("无法打开美团订单页。")
                val answer = scan.runWindow(connected, read, tapOrder, service::advanceOrders, null,
                    tapReceipt = { node -> read()?.exposesReceiptTarget(node) == true && tapOrder(node) })
                if (answer !== nextOrderWindow) return answer
            } while (connected())
            return DeviceResponse.NeedsUser("页面读取已断开。")
        }
        if (!openOrders()) return DeviceResponse.NeedsUser("无法打开美团订单页，请确认已安装官方美团。")
        return LatestTakeout({ CardDockAccessibilityService.instance === service }, observe, tap,
            { node -> observe()?.filterSelection(node) }, tap).inspect(targetKey)
    }
    return withTimeoutOrNull(25_000) {
        while (CardDockAccessibilityService.instance === service) {
            val page = service.observeDetail(sourceId)
            if (page?.source == sourceId) {
                if (page.isLogin()) return@withTimeoutOrNull DeviceResponse.NeedsUser("请先在来源 App 完成登录。")
                val fields = if (sourceId == TAOBAO) visibleBooks(page, targetKey) else pickupMenu(page)
                if (fields != null) return@withTimeoutOrNull DeviceResponse.Ready(DeviceSnapshot(
                    sourceId, targetKey, fields, if (sourceId == TAOBAO) "淘宝 · 当前搜索页" else "麦当劳 · 到店取餐菜单"))
            }
            delay(350)
        }
        null
    } ?: DeviceResponse.NeedsUser(if (sourceId == TAOBAO) "未在淘宝搜索结果核验到匹配书名的可见商品行。" else "未核验到门店、到店取餐模式及同页商品行。")
}

/** 复用 dev 的搜索框、筛选区和包含标价的可点商品行，屏外商品不计入结果。 */
internal fun visibleBooks(page: DetailWindow, keyword: String): Map<String,String>? {
    val nodes = page.nodes.filter { it.visible }
    if (nodes.none { it.id == "$TAOBAO:id/searchEdit" && it.label == keyword } ||
        nodes.none { "筛选" in it.label }) return null
    val titles = nodes.filter { it.clickable }.mapNotNull { bookTitle.find(it.label)?.groupValues?.get(1) }
        .filter { "悬疑" in it && "小说" in it }.distinct()
    return if (titles.isEmpty()) null else mapOf("titles" to titles.joinToString("\n"))
}

/** 商品名与左侧分类同名资源，通过 rl_item 父节点限定真正的商品行。 */
internal fun pickupMenu(page: DetailWindow): Map<String,String>? {
    val visible = page.nodes.filter { it.visible && it.label.isNotBlank() }
    val store = visible.filter { it.id == "$MCD:id/tv_address" }.map { it.label }.distinct().singleOrNull()
        ?.takeUnless { it in setOf("选择餐厅", "请选择门店", "正在定位") || it.startsWith("定位中") } ?: return null
    if (visible.singleOrNull { it.id == "$MCD:id/tv_buy_type" }?.label != "到店取餐") return null
    val names = visible.filter { it.id == "$MCD:id/tv_name" && page.nodes.getOrNull(it.parent)?.id == "$MCD:id/rl_item" }
        .map { it.label }.distinct()
    return if (names.isEmpty()) null else mapOf("items" to names.joinToString("\n"), "store" to store)
}
