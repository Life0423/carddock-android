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
    get() = snapshot?.textReadings(rule).orEmpty()
