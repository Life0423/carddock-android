package com.life0423.carddock.ui

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.data.CloudCard
import com.life0423.carddock.demo.DELIVERY_SOURCE
import com.life0423.carddock.demo.EXPRESS_SOURCE
import com.life0423.carddock.demo.TRAVEL_SOURCE
import com.life0423.carddock.platform.CAINIAO_EMPTY_TARGET
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE

/** 应用模板的默认文案和纸艺封面。安装状态仍由 TemplateReadiness 单独判断。 */
internal enum class TemplateCover(val source: String, val title: String, val art: PaperArt) {
    Empty("菜鸟", "核验无待取件", PaperArt.Letter),
    Parcels("菜鸟", "查看待取包裹", PaperArt.Parcel),
    Lunch("美团外卖", "按预算选午餐", PaperArt.Meal),
    Books("番茄小说", "找完结未读书", PaperArt.Books),
    Order("美团外卖", "美团外卖订单", PaperArt.Order),
}

private val RuleSpec.appCover: TemplateCover?
    get() = when (sourceId) {
        CAINIAO_PACKAGE -> if (targetKey == CAINIAO_EMPTY_TARGET) TemplateCover.Empty else TemplateCover.Parcels
        LUNCH_SOURCE -> TemplateCover.Lunch
        FANQIE_PACKAGE -> TemplateCover.Books
        MEITUAN_PACKAGE -> TemplateCover.Order
        else -> null
    }

internal val TemplateDefinition.catalogCover: TemplateCover?
    get() = rule.appCover

/** 模板列表、选择器和保存后的任务用同一张插画。来源比标题稳定，也能区分同类的演示和真实任务。 */
private fun RuleSpec?.taskArt(kind: TemplateKind?): PaperArt? = this?.appCover?.art ?: when (this?.sourceId) {
    EXPRESS_SOURCE -> PaperArt.Pickup
    DELIVERY_SOURCE -> PaperArt.Courier
    TRAVEL_SOURCE -> PaperArt.Train
    else -> when (kind) {
        TemplateKind.EXPRESS -> PaperArt.Parcel
        TemplateKind.DELIVERY -> PaperArt.Meal
        TemplateKind.TRAVEL -> PaperArt.Map
        TemplateKind.READING -> PaperArt.Books
        TemplateKind.PAGE, null -> null
    }
}

internal val TemplateDefinition.catalogArt: PaperArt
    get() = rule.taskArt(kind) ?: PaperArt.Checklist

/** 共享只带规则或网址，沿用来源插画，既不用上传个人封面，也不用请求第三方图片。 */
internal val CloudCard.sharedArt: PaperArt
    get() = rule.taskArt(null) ?: if (url != null) PaperArt.Globe else PaperArt.Checklist

/** 应用和网页卡的配图由页面内容决定，保留原来的封面优先级。 */
internal val CardRecord.templateArt: PaperArt?
    get() = if (page == null) rule.taskArt(kind) else null
