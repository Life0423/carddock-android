package com.life0423.carddock.platform

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.life0423.carddock.MainActivity
import com.life0423.carddock.core.port.DeviceGateway
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val MEITUAN_PACKAGE = "com.sankuai.meituan"
private val ASSISTED_VERSIONS = setOf("12.68.402", "12.71.202")
private val routePattern = Regex("[0-9]{19}")
internal val meituanOrderNumberPattern = Regex("[0-9]{15,30}")

/** 路由值和可见订单号码分别用于跳转和核验。只持久化在设备内的规则目标中。 */
internal class MeituanOrderTarget private constructor(val route: String, val orderNumber: String, val delivery: Boolean) {
    val key: String get() = (if (delivery) "delivery:" else "") + "$route:$orderNumber"

    fun openIntent(): Intent? = if (route.isEmpty()) null else Intent(Intent.ACTION_VIEW,
        Uri.Builder().scheme("imeituan").authority("www.meituan.com").path("/waimaiorder")
            .appendQueryParameter("oid", route).build(),
    ).setPackage(MEITUAN_PACKAGE)

    enum class Field { ORDER_NUMBER, ROUTE }

    companion object {
        fun parse(route: String, orderNumber: String, delivery: Boolean = false,
                  onInvalid: (Field) -> Unit = {}): MeituanOrderTarget? {
            val trimmedRoute = route.trim()
            val normalizedNumber = orderNumber.filterNot(Char::isWhitespace)
            val invalid = when {
                !meituanOrderNumberPattern.matches(normalizedNumber) -> Field.ORDER_NUMBER
                trimmedRoute.isNotEmpty() && !routePattern.matches(trimmedRoute) -> Field.ROUTE
                else -> null
            }
            if (invalid != null) {
                onInvalid(invalid)
                return null
            }
            return MeituanOrderTarget(trimmedRoute, normalizedNumber, delivery)
        }

        fun fromKey(key: String): MeituanOrderTarget? {
            val payload = key.removePrefix("delivery:")
            return parse(payload.substringBefore(':'), payload.substringAfter(':', ""), payload != key)
        }
    }
}

/** 迁移 Mika 实验中的前台订单链路。规则只传入目标，App 内导航限制在此处。 */
internal class MeituanDeviceGateway(private val context: Context) : DeviceGateway {

    /** 补查不调用跳转或展开动作。两次连续核验同一订单才产生结果。 */
    internal suspend fun inspectVisible(targetKey: String): DeviceResponse {
        val order = MeituanOrderTarget.fromKey(targetKey)?.takeIf { it.key == targetKey }
            ?: return DeviceResponse.Failed("订单配置无效，请重新创建卡片。")
        val service = CardDockAccessibilityService.instance ?: return pageReadingPrompt(context)
        return readVisibleOrder(order) {
            withContext(Dispatchers.IO) {
                if (CardDockAccessibilityService.instance !== service) MeituanPage.OUTSIDE
                else service.inspectMeituanPage(order.orderNumber, allowExpansion = false, delivery = order.delivery)
            }
        }
    }
    @Suppress("DEPRECATION")
    override suspend fun inspect(sourceId: String, targetKey: String): DeviceResponse {
        if (sourceId != MEITUAN_PACKAGE) return DeviceResponse.Failed("订单来源与美团不一致。")
        val order = MeituanOrderTarget.fromKey(targetKey)?.takeIf { it.key == targetKey }
            ?: return DeviceResponse.Failed("订单配置无效，请重新创建卡片。")
        val version = try {
            context.packageManager.getPackageInfo(MEITUAN_PACKAGE, 0).versionName
        } catch (_: PackageManager.NameNotFoundException) {
            return DeviceResponse.NeedsUser("请先安装并登录美团，再核验这笔订单。")
        }
        val service = CardDockAccessibilityService.instance ?: return pageReadingPrompt(context)
        val task = context.getSystemService(ActivityManager::class.java).appTasks.firstOrNull {
            it.taskInfo?.baseIntent?.component?.className == MainActivity::class.java.name
        } ?: return DeviceResponse.NeedsUser("请回到卡坞后再试。")
        if (!service.awaitCardDock()) return DeviceResponse.NeedsUser("请留在卡坞页面，再开始核验。")

        try {
            val link = order.openIntent()
            val launch = link ?: context.packageManager.getLaunchIntentForPackage(MEITUAN_PACKAGE)
                ?: return DeviceResponse.NeedsUser("请先安装可打开的美团客户端。")
            task.startActivity(context, launch, null)
            val page = awaitMeituanOrder(link != null && version in ASSISTED_VERSIONS, retryFromHome = {
                if (service.activePackage() == MEITUAN_PACKAGE) {
                    service.returnToCardDock()
                    if (service.awaitCardDock()) task.startActivity(context, launch, null)
                }
            }) { allowExpansion ->
                // 跨应用查询可能等待来源进程响应，不能阻塞卡坞主线程。
                withContext(Dispatchers.IO) {
                    if (CardDockAccessibilityService.instance !== service) null
                    else service.inspectMeituanPage(order.orderNumber, allowExpansion, order.delivery)
                }
            } ?: return pageReadingPrompt(context)
            if (CardDockAccessibilityService.instance !== service) return pageReadingPrompt(context)
            val result = page.orderResponse(order)
            if (page == MeituanPage.NEEDS_LOGIN || page == MeituanPage.NEEDS_USER ||
                page == MeituanPage.NEEDS_JUMP_APPROVAL || page == MeituanPage.OPENING_AD) return result
            if (service.activePackage() == MEITUAN_PACKAGE) service.returnToCardDock()
            else if (result is DeviceResponse.Ready) return DeviceResponse.NeedsUser("已离开美团订单页，请回卡坞重新核验。")
            if (result is DeviceResponse.Ready && !service.awaitCardDock()) {
                return DeviceResponse.NeedsUser("订单已核对，但系统未返回卡坞。请手动返回后重试。")
            }
            return result
        } catch (_: ActivityNotFoundException) {
            return DeviceResponse.Failed("美团未接收订单跳转，请核对安装版本。")
        } catch (_: SecurityException) {
            return DeviceResponse.NeedsUser("系统限制了应用跳转，请在卡坞前台重试并确认手机提示。")
        }
    }
}

/**
 * 跳转确认和启动广告最多等待 30 秒，进入美团后另留 1 分钟打开详情。
 * observe 仅在允许展开时收到 true，返回 null 表示服务已断开。超时提示只取最后一页。
 */
internal suspend fun awaitMeituanOrder(
    assisted: Boolean,
    retryFromHome: suspend () -> Unit,
    observe: suspend (allowExpansion: Boolean) -> MeituanPage?,
): MeituanPage? {
    var page: MeituanPage? = MeituanPage.OUTSIDE
    withTimeoutOrNull(30_000L) {
        do {
            delay(250)
            page = observe(false)
        } while (page == MeituanPage.OUTSIDE || page == MeituanPage.NEEDS_JUMP_APPROVAL || page == MeituanPage.OPENING_AD)
    } ?: return page

    var previous: MeituanPage? = null
    var expanded = false
    var homeReads = 0
    var retried = false
    val finished = withTimeoutOrNull(60_000L) {
        while (true) {
            val current = page
            homeReads = if (current == MeituanPage.HOME) homeReads + 1 else 0
            when (current) {
                null, MeituanPage.NEEDS_LOGIN, MeituanPage.NEEDS_USER -> break
                // 刚跳转时可能短暂露出先前的详情；两次完整核验必须连续一致，不跨帧拼字段。
                is MeituanPage.Verified -> if (current == previous) break
                MeituanPage.EXPANDED -> expanded = true
                MeituanPage.HOME -> if (assisted && !retried && homeReads == 8) {
                    retried = true
                    retryFromHome()
                }
                else -> Unit
            }
            previous = current
            delay(250)
            page = observe(assisted && !expanded)
        }
    }
    return if (finished == null && page is MeituanPage.Verified) MeituanPage.WAITING else page
}

/** 仅等待页面就绪。错单、登录与确认不能因为再次解锁被自动重试。 */
internal suspend fun readVisibleOrder(order: MeituanOrderTarget, read: suspend () -> MeituanPage): DeviceResponse {
    val first = read()
    val last = if (first is MeituanPage.Verified) { delay(250); read() } else first
    return when {
        last is MeituanPage.Verified && last == first -> last.orderResponse(order)
        last == MeituanPage.NEEDS_LOGIN || last == MeituanPage.NEEDS_USER ||
            last == MeituanPage.NEEDS_JUMP_APPROVAL || last == MeituanPage.WRONG_ORDER -> last.orderResponse(order)
        else -> DeviceResponse.NeedsUser("等待美团对应的订单详情页可见。", waitingForPage = true)
    }
}

/** 只为稳定匹配的订单生成快照。系统确认、广告及敏感操作均交由用户自行处理。 */
internal fun MeituanPage.orderResponse(order: MeituanOrderTarget): DeviceResponse = when (this) {
    is MeituanPage.Verified -> DeviceResponse.Ready(DeviceSnapshot(
        sourceId = MEITUAN_PACKAGE, targetKey = order.key, fields = fields,
        sourceLabel = if (order.delivery) "美团 · 配送订单详情" else "美团 · 历史订单",
    ))
    MeituanPage.NEEDS_LOGIN -> DeviceResponse.NeedsUser("请在美团核对账号并完成登录或验证，再回卡坞重试。")
    MeituanPage.NEEDS_USER -> DeviceResponse.NeedsUser("请自行处理美团的确认页面，再回卡坞重新核验。")
    MeituanPage.NEEDS_JUMP_APPROVAL -> DeviceResponse.NeedsUser("仍在等待系统的跨应用跳转确认。请自行处理提示后回卡坞重试。")
    MeituanPage.OPENING_AD -> DeviceResponse.NeedsUser("美团广告仍在显示。请自行关闭广告或等它结束，再回卡坞重试。")
    MeituanPage.OUTSIDE -> DeviceResponse.NeedsUser("未检测到美团前台页面。请检查手机的跳转提示，回卡坞重试。")
    MeituanPage.WRONG_ORDER -> DeviceResponse.Failed("当前订单号码与卡片不一致，请核对账号和完整订单号后重试。")
    MeituanPage.HOME -> DeviceResponse.NeedsUser("美团停在首页。请重试并在 1 分钟内打开对应订单，展开「订单信息」。")
    MeituanPage.WAITING, MeituanPage.EXPANDED -> DeviceResponse.NeedsUser(
        "未能核对唯一的订单号和状态。请重试，在美团打开该笔" +
            (if (order.delivery) "配送订单" else "已完成订单") + "详情并展开「订单信息」。")
}

private suspend fun CardDockAccessibilityService.awaitCardDock() = withTimeoutOrNull(1_500) {
    while (activePackage() != packageName) delay(100)
    true
} == true

internal fun CardDockAccessibilityService.returnToCardDock() {
    startActivity(Intent(this, MainActivity::class.java).addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
    ))
}
