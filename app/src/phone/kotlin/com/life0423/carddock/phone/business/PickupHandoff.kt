package com.life0423.carddock.phone.business

import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.CardDockAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal const val PICKUP_SOURCE = "$CAINIAO_PACKAGE/official-pickup"
private val officialEntries = listOf("出库码", "取件身份码", "驿站身份码", "身份码")

/** 在官方页面显示身份码，仅保留入口及刷新状态。条码、二维码和身份字段不进入快照。 */
internal suspend fun openOfficialPickup(service: CardDockAccessibilityService): DeviceResponse {
    var opened = false
    return withTimeoutOrNull(20_000) {
        while (CardDockAccessibilityService.instance === service) {
            val window = service.observeDetail(CAINIAO_PACKAGE) { text ->
                when {
                    text in officialEntries || text in setOf("取包裹","我的","登录","手机号登录","登录/注册") -> text
                    text.startsWith("点击可") && text.endsWith("刷新") && text.length <= 12 -> "身份码刷新提示"
                    listOf("申请授权","同意授权","身份码授权","已失效","已过期","加载失败","网络异常","验证码").any(text::contains) -> "待处理"
                    else -> ""
                }
            }
            if (window?.source == CAINIAO_PACKAGE) {
                val rows = window.nodes.filter { it.visible }
                val labels = rows.map { it.label }.toSet()
                if (window.isLogin() || "待处理" in labels)
                    return@withTimeoutOrNull DeviceResponse.NeedsUser("请在菜鸟完成授权、登录或刷新后重试。")
                val home = "取包裹" in labels && "我的" in labels
                if (!home && "身份码" in labels && "身份码刷新提示" in labels)
                    return@withTimeoutOrNull DeviceResponse.Ready(DeviceSnapshot(PICKUP_SOURCE, "pickup-code",
                        mapOf("page" to "已打开官方身份码页"), "菜鸟 · 官方身份码页"))
                if (home && !opened) {
                    val entry = officialEntries.firstNotNullOfOrNull { title -> rows.singleOrNull { it.label == title } }
                    if (entry != null) opened = service.tapDetail(CAINIAO_PACKAGE, entry)
                }
            }
            delay(300)
        }
        null
    } ?: DeviceResponse.NeedsUser("未核验到菜鸟官方身份码与刷新提示，请在官方 App 打开身份码后重试。")
}
