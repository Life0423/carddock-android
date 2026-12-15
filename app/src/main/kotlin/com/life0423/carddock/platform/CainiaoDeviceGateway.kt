package com.life0423.carddock.platform

import com.life0423.carddock.core.port.DeviceGateway
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal const val CAINIAO_PACKAGE = "com.cainiao.wireless"
internal const val CAINIAO_EMPTY_TARGET = "cainiao.pickup.empty"
internal const val CAINIAO_SLIDER_PROMPT = "拖动下方滑块完成验证"

/** 一次窗口观察，只含当前可见标签；不保留 Android 节点或账号信息。 */
internal data class CainiaoObservation(
    val packageName: String?, val labels: Set<String>, val password: Boolean,
    val counts: Set<Int> = emptySet(), val stations: Set<String> = emptySet(), val codes: Set<String> = emptySet(),
)
internal const val CAINIAO_PENDING_TARGET = "cainiao.pickup.summary"

/** 件数须由来源明示。不能把当前屏上可见的包裹行数当作总数。 */
internal val pickupCountText = Regex("""(?:待取(?:包裹|快递)?[：:]?\s*([1-9]\d{0,2})\s*(?:个|件)(?:包裹|快递)?|(?:共)?([1-9]\d{0,2})\s*(?:个|件)(?:包裹|快递)待取)""")
internal val stationText = Regex("""(?:取件位置|取件地点|驿站名称|取件驿站)[：:]\s*(.{1,70})""")
internal val pickupCodeText = Regex("""取件码[：:]\s*([A-Za-z0-9]+(?:[-－][A-Za-z0-9]+){0,3})""")

internal enum class CainiaoPage { OTHER, AUTH, EMPTY, PENDING, UNKNOWN }

/** 移植自 experiments/mika-android 的 CainiaoEvidence：明确标题和空状态缺一不可。 */
internal fun classifyCainiaoPage(page: CainiaoObservation): CainiaoPage {
    if (page.packageName != CAINIAO_PACKAGE) return CainiaoPage.OTHER
    val labels = page.labels
    if (page.password || CAINIAO_SLIDER_PROMPT in labels || "手机号登录" in labels || "登录/注册" in labels ||
        ("登录" in labels && labels.any { it.contains("手机号") || it.contains("验证码") })) return CainiaoPage.AUTH
    if ("取包裹" !in labels || "我的" in labels) return CainiaoPage.UNKNOWN
    return when {
        "暂无待取包裹" in labels && page.counts.isEmpty() && page.codes.isEmpty() -> CainiaoPage.EMPTY
        "暂无待取包裹" !in labels && page.counts.size == 1 -> CainiaoPage.PENDING
        else -> CainiaoPage.UNKNOWN
    }
}

/** 用户主动读取后等待手动切页；不启动应用、不点击、不读取历史缓存。 */
class CainiaoDeviceGateway internal constructor(
    private val connected: () -> Boolean,
    private val observe: (Boolean) -> CainiaoObservation?,
) : DeviceGateway {
    constructor() : this(
        { CardDockAccessibilityService.instance != null },
        { details -> CardDockAccessibilityService.instance?.observe(details) },
    )

    override suspend fun inspect(sourceId: String, targetKey: String): DeviceResponse =
        inspectPage(sourceId, targetKey, visibleOnly = false)

    /** 定时补查只看这一刻的窗口，不占用设备通道等待用户切页。 */
    internal suspend fun inspectPage(sourceId: String, targetKey: String, visibleOnly: Boolean): DeviceResponse {
        if (sourceId != CAINIAO_PACKAGE || targetKey !in setOf(CAINIAO_EMPTY_TARGET, CAINIAO_PENDING_TARGET)) {
            return DeviceResponse.Failed("当前规则的菜鸟目标无法识别。")
        }
        return withTimeoutOrNull(20_000) {
            var result: DeviceResponse? = null
            while (result == null) {
                if (!connected()) return@withTimeoutOrNull if (visibleOnly)
                    DeviceResponse.NeedsUser("等待读取服务连接。", waitingForPage = true) else pageReadingRequired
                val page = observe(targetKey == CAINIAO_PENDING_TARGET)
                when (page?.let(::classifyCainiaoPage)) {
                    CainiaoPage.AUTH -> result = DeviceResponse.NeedsUser("请在菜鸟完成登录或验证，打开「取包裹」后回卡坞重新读取。")
                    CainiaoPage.EMPTY -> result = DeviceResponse.Ready(DeviceSnapshot(
                        sourceId = CAINIAO_PACKAGE,
                        targetKey = targetKey,
                        fields = if (targetKey == CAINIAO_EMPTY_TARGET) mapOf("status" to "暂无待取包裹")
                            else mapOf("status" to "暂无待取包裹", "count" to "0", "details" to "无待取包裹"),
                        sourceLabel = "菜鸟 · 当前页面",
                    ))
                    CainiaoPage.PENDING -> if (targetKey == CAINIAO_PENDING_TARGET) {
                        val details = buildList {
                            if (page.stations.isNotEmpty()) add("页面列出的驿站：" + page.stations.joinToString("、"))
                            if (page.codes.isNotEmpty()) add("页面列出的取件码：" + page.codes.joinToString("、"))
                        }.joinToString("\n").ifEmpty { "来源未显示驿站或取件码" }
                        result = DeviceResponse.Ready(DeviceSnapshot(sourceId, targetKey,
                            mapOf("status" to "有待取包裹", "count" to page.counts.single().toString(), "details" to details),
                            "菜鸟 · 当前取包裹页"))
                    } else if (visibleOnly) result = DeviceResponse.NeedsUser("当前有待取包裹，这张卡只核验空状态。")
                    else -> Unit
                }
                if (result == null) {
                    if (visibleOnly) return@withTimeoutOrNull DeviceResponse.NeedsUser(
                        "等待菜鸟「取包裹」页可见。", waitingForPage = true)
                    delay(250)
                }
            }
            result
        } ?: DeviceResponse.NeedsUser("未核验到规则所需的待取状态。请重新读取，并在 20 秒内切到菜鸟“取包裹”页。")
    }
}
