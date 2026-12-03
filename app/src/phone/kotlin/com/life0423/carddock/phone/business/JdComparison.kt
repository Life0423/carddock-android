package com.life0423.carddock.phone.business

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.rule.RuleStep

/** 用已成功核验的来源键找回数值，规则允许重排字段或改输出名。 */
internal fun sameSkuComparison(members: List<CardRecord>): String? {
    val cards = members.filter { it.rule?.sourceId == JD_PACKAGE && JdProduct.entries.any { product -> product.sku == it.rule?.targetKey } }
    if (cards.size != 2) return null
    val readings = cards.map { card ->
        val fields = card.snapshot?.fields?.associate { it.key to it.value }.orEmpty()
        card.rule!!.steps.filterIsInstance<RuleStep.ReadField>().associate { it.sourceField to fields[it.outputKey] }
    }
    if (readings.any { row -> listOf("sku","variant","amount","currency","basis","discount").any { row[it].isNullOrBlank() } })
        return "两张京东卡需先核验完整的规格与展示价。"
    val (first, second) = readings
    if (cards.indices.any { i -> JdProduct.entries.none { it.sku == cards[i].rule?.targetKey &&
            it.sku == readings[i]["sku"] && readings[i]["variant"] in setOf(it.variant, it.currentVariant) } })
        return "商品或规格与卡片目标不符，请重新核验。"
    if (first["sku"] == second["sku"] && first["variant"] != second["variant"]) return "京东已变更这款商品的规格文案，请重新核验两张卡。"
    if (listOf("currency","basis","discount").any { first[it] != second[it] } || first["currency"] != "CNY" || first["discount"] == "未标明")
        return "两次展示价需标明相同的人民币价格口径和优惠条件。"
    val amounts = readings.map { it["amount"]?.toBigDecimalOrNull() ?: return "展示价缺少有效金额。" }
    val gap = (amounts[0] - amounts[1]).abs().stripTrailingZeros().toPlainString()
    val subject = if (first["sku"] == second["sku"]) "同规格展示价" else "两款商品展示价"
    return "${subject}相差 ¥$gap（${first["basis"]}）。${cards[0].title} ¥${amounts[0].toPlainString()}，${cards[1].title} ¥${amounts[1].toPlainString()}。"
}
