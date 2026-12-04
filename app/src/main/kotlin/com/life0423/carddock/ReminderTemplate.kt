package com.life0423.carddock

import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.port.DeviceResponse
import com.life0423.carddock.core.port.DeviceSnapshot
import com.life0423.carddock.core.rule.LocalReminder
import com.life0423.carddock.core.rule.RuleSpec
import kotlinx.serialization.json.Json
import java.time.ZonedDateTime

internal const val REMINDER_SOURCE = "carddock.reminder"

/** 计划随本机规则保存。只有用户确认将卡片存入空间后才登记系统提醒。 */
internal fun LocalReminder.asTemplate(): TemplateDefinition {
    val key = Json.encodeToString(LocalReminder.serializer(), this)
    return TemplateDefinition("local-reminder", subject, label, TemplateKind.PAGE, "$label 提醒我$subject",
        nativeRule("local-reminder", REMINDER_SOURCE, key, "subject" to "提醒事项", "time" to "计划时间"),
        catalogCategory = com.life0423.carddock.core.model.TemplateCategory.CALENDAR)
}

internal fun RuleSpec.reminderPlan(): LocalReminder? =
    if (sourceId == REMINDER_SOURCE) Json.decodeFromString<LocalReminder>(targetKey) else null

internal fun previewReminder(key: String): DeviceResponse {
    val plan = Json.decodeFromString<LocalReminder>(key)
    if (plan.enabled && plan.next(ZonedDateTime.now()) == null) return DeviceResponse.NeedsUser("时间已过，请修改提醒。")
    return DeviceResponse.Ready(DeviceSnapshot(REMINDER_SOURCE, key,
        mapOf("subject" to plan.subject, "time" to (if (plan.enabled) plan.label else "已暂停 · ${plan.label}")), "手机本地提醒计划"))
}
