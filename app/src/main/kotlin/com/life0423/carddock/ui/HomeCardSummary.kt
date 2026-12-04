package com.life0423.carddock.ui

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.APPLE_STORE
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val frameClock = DateTimeFormatter.ofPattern("HH:mm:ss")

/** 首页只读一项已核验的结果。页面截图的时间单独来自实际帧，与任务的核验时间无关。 */
internal fun CardRecord.homeSummary(frameTime: Long?): String {
    if (page != null) return when {
        frameTime != null -> {
            val time = if (android.text.format.DateUtils.isToday(frameTime))
                frameClock.format(Instant.ofEpochMilli(frameTime).atZone(ZoneId.systemDefault())) else formatShortTimestamp(frameTime)
            "上次画面 · $time"
        }
        coverUri != null -> "已保存页面"
        else -> "点封面预览"
    }
    val phase = latestPhase()
    val fields = snapshot?.fields.orEmpty()
    // 自定义规则可重命名输出字段；按来源键选取件数量或状态，取件码和地址留在详情。
    val mappings = rule?.steps.orEmpty().filterIsInstance<RuleStep.ReadField>()
    fun value(key: String): String? {
        val output = mappings.firstOrNull { it.sourceField == key }?.outputKey ?: key
        return fields.firstOrNull { it.key == output }?.value?.takeIf { it.isNotBlank() }
    }
    val reading = when {
        kind == TemplateKind.EXPRESS -> value("count")?.let { if (it.toIntOrNull() != null) "待取 $it 件" else it } ?: value("status")
        kind == TemplateKind.DELIVERY -> value("status") ?: value("arrival") ?: value("meal")
        rule?.sourceId == APPLE_STORE && value("price") != null -> "官网价 ${value("price")}"
        phoneRoute -> value("price") ?: value("result")?.lineSequence()
            ?.map { it.trim().trim('*', '#', ' ') }
            ?.firstOrNull { it.isNotBlank() && !it.startsWith("本次结果") && !it.contains("包名") } ?: "已核验".takeIf { snapshot != null }
        else -> (value("price") ?: fields.firstOrNull { it.value.isNotBlank() }?.value)
            ?.lineSequence()?.map { it.trim().trim('*', '#', ' ') }?.firstOrNull { it.isNotBlank() }
    }
    val summary = when {
        phase == RunPhase.SUCCEEDED -> reading ?: phase.label()
        reading != null -> "${phase.label()} · 上次 ${reading}"
        legacyDev != null && rule == null -> "旧版仅查看"
        else -> phase.label()
    }
    return if (rule?.sourceId?.startsWith("demo.") == true) "演示 · $summary" else summary
}
