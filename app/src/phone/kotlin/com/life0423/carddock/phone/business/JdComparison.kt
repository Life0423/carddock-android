package com.life0423.carddock.phone.business

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.rule.RuleStep

/** 用已成功核验的来源键找回数值，规则允许重排字段或改输出名。 */
internal fun sameSkuComparison(members: List<CardRecord>): String? {
    val cards = members.filter { it.rule?.sourceId == JD_PACKAGE }
    if (cards.size != 2) return null
    val readings = cards.map { card ->
        val fields = card.snapshot?.fields?.associate { it.key to it.value }.orEmpty()
        card.rule!!.steps.filterIsInstance<RuleStep.ReadField>().associate { it.sourceField to fields[it.outputKey] }
    }
    if (readings.any { row -> listOf("sku","variant","amount","currency","basis","discount").any { row[it].isNullOrBlank() } })
        return "两张京东卡需先核验完整的规格与展示价。"
    val (first, second) = readings
    if (cards.indices.any { cards[it].rule?.targetKey != readings[it]["sku"] } ||
        first["sku"] != second["sku"] || first["variant"] != second["variant"]) return "这两张京东卡的 SKU 或规格不同。"
    if (listOf("currency","basis","discount").any { first[it] != second[it] } || first["currency"] != "CNY")
        return "两次展示价的币种、价格口径或优惠条件不同。"
    val amounts = readings.map { it["amount"]?.toBigDecimalOrNull() ?: return "展示价缺少有效金额。" }
    val gap = (amounts[0] - amounts[1]).abs().stripTrailingZeros().toPlainString()
    return "同规格展示价相差 ¥$gap（${first["basis"]}）。${cards[0].title} ¥${amounts[0].toPlainString()}，${cards[1].title} ¥${amounts[1].toPlainString()}。"
}
