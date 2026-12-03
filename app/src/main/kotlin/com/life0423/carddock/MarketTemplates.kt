package com.life0423.carddock

import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep

/** 公开标价榜与单配置跟踪共用已核验目录。跟踪只随空间卡启停。 */
internal val displayRankTemplate = TemplateDefinition("apple-display-rank", "官网配置价格榜",
    "Apple 中国大陆两个显示器系列，按配置标价从低到高排列。", TemplateKind.SHOPPING, "查看苹果官网显示器价格榜",
    nativeRule("apple-rank-v1", com.life0423.carddock.platform.APPLE_STORE, com.life0423.carddock.platform.PRICE_RANK,
        "ranking" to "价格最低的三个配置", "scope" to "榜单范围", "basis" to "价格来源"))

internal fun watchTemplate(offer: com.life0423.carddock.platform.DisplayOffer) = TemplateDefinition(
    "apple-watch-" + offer.part.substringBefore('/'), "${offer.model} · ${offer.part.substringBefore('/')}",
    "${offer.configuration}。添加到空间后每天核对官网标价，降价时提醒。", TemplateKind.SHOPPING,
    "跟踪 ${offer.part} 的官网标价", watchRule(offer.part))

internal fun watchRule(part: String) = nativeRule("apple-watch-v1", com.life0423.carddock.platform.APPLE_STORE, part,
    "price" to "官网标价", "variant" to "商品配置", "part" to "订货号", "basis" to "价格来源")

/** 所有指定字段均需通过非空核验后才会提交。 */
internal fun nativeRule(id: String, source: String, target: String, vararg fields: Pair<String, String>) =
    RuleSpec(id = id, sourceId = source, targetKey = target, steps = buildList {
        add(RuleStep.AssertTarget(target))
        fields.forEach { (key, label) ->
            add(RuleStep.ReadField(key, key, label))
            add(RuleStep.RequireField(key))
        }
    })
