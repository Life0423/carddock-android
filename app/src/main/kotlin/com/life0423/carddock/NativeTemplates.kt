package com.life0423.carddock

import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.MeituanOrderTarget

/** 首个真机模板仅证明明确空状态，不把未发现取件码当作没有包裹。 */
val cainiaoEmptyTemplate = TemplateDefinition(
    id = "cainiao-empty", title = "核验无待取件", kind = TemplateKind.EXPRESS,
    description = "核验菜鸟取包裹页的明确空状态。先在我的中启用页面读取，试运行后 20 秒内手动切到目标页，再返回确认保存。",
    examplePrompt = "核验菜鸟暂无待取包裹",
    rule = RuleSpec(
        id = "cainiao-empty-v1", sourceId = "com.cainiao.wireless", targetKey = "cainiao.pickup.empty",
        steps = listOf(
            RuleStep.AssertTarget("cainiao.pickup.empty"),
            RuleStep.ReadField("status", "status", "待取状态"),
            RuleStep.RequireField("status"),
        ),
    ),
)

/** 可重复执行的待取摘要，具体取件信息只留在本机结果里。 */
internal val cainiaoSummaryTemplate = TemplateDefinition(
    id = "cainiao-summary", title = "查看待取包裹", kind = TemplateKind.EXPRESS,
    description = "读取取包裹页明确显示的件数、驿站和取件码。结果保存在本机，试运行时请打开菜鸟对应页面。",
    examplePrompt = "查看菜鸟待取包裹和取件信息",
    rule = RuleSpec(id = "cainiao-summary-v1", sourceId = cainiaoEmptyTemplate.rule.sourceId,
        targetKey = com.life0423.carddock.platform.CAINIAO_PENDING_TARGET,
        steps = listOf(RuleStep.AssertTarget(com.life0423.carddock.platform.CAINIAO_PENDING_TARGET),
            RuleStep.ReadField("count", "count", "待取件数"), RuleStep.RequireField("count"),
            RuleStep.ReadField("details", "details", "取件信息"))),
)

internal const val MEITUAN_HISTORY = "美团历史订单"
internal const val MEITUAN_DELIVERY = "美团配送进度"

/** 每张卡保存自己的订单绑定，确认前仍走同一个试运行通道。 */
internal fun meituanOrderTemplate(order: MeituanOrderTarget) = TemplateDefinition(
    id = if (order.delivery) "meituan-delivery" else "meituan-history",
    catalogCategory = if (order.delivery) com.life0423.carddock.core.model.TemplateCategory.FOOD else com.life0423.carddock.core.model.TemplateCategory.BILL,
    title = if (order.delivery) MEITUAN_DELIVERY else MEITUAN_HISTORY, kind = TemplateKind.DELIVERY,
    description = "打开并核验同一笔美团外卖订单。", examplePrompt = if (order.delivery) MEITUAN_DELIVERY else MEITUAN_HISTORY,
    rule = RuleSpec(
        id = if (order.delivery) "meituan-delivery-v1" else "meituan-history-v1", sourceId = MEITUAN_PACKAGE, targetKey = order.key,
        steps = buildList {
            add(RuleStep.AssertTarget(order.key))
            add(RuleStep.ReadField("status", "status", "订单状态"))
            add(RuleStep.RequireField("status"))
            if (order.delivery) {
                add(RuleStep.ReadField("arrival", "arrival", "预计送达"))
                add(RuleStep.ReadField("distance", "distance", "骑手距离"))
            }
        },
    ),
)
