package com.life0423.carddock.data

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep

/** 卡面、对话和对比表只显示文字读数。图片仍由来源详情读取，规则可把 photo 改名后输出。 */
internal fun CardSnapshot.textReadings(rule: RuleSpec?): List<FieldValue> = fields.filter { field ->
    field.key != "photo" && field.value.isNotBlank() &&
        !field.value.startsWith("data:", ignoreCase = true) &&
        !field.value.startsWith("file:", ignoreCase = true) &&
        !field.value.startsWith("content:", ignoreCase = true) &&
        rule?.steps.orEmpty().none { it is RuleStep.ReadField && it.sourceField == "photo" && it.outputKey == field.key }
}

internal val CardRecord.textReadings: List<FieldValue>
    get() {
        val readings = snapshot?.textReadings(rule).orEmpty()
        // 旧版重放结果可能用了 text1 等系统控件名。只修正展示，不重写历史快照。
        val label = guidedComparison?.valueLabel ?: return readings
        return readings.map { if (it.key == "value" && it.label != label) it.copy(label = label) else it }
    }
