package com.life0423.carddock.data

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.core.rule.RuleValidator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive

/** main 和 dev 共用 v1 版本号。仅在 dev 的外层扩展已完整归档时，允许读取其公共展示字段。 */
internal fun migrateVersionOne(json: Json, raw: JsonObject, catalog: List<TemplateDefinition>): CardRecord {
    val rule = raw["rule"] as? JsonObject ?: return json.decodeFromJsonElement(raw)
    val kind = raw["kind"]?.jsonPrimitive?.content
    val dev = kind in devKinds || raw.keys.any { it in devCardKeys } || rule.keys.any { it in devRuleKeys } ||
        (raw["snapshot"] as? JsonObject)?.containsKey("evidenceDigest") == true ||
        (raw["run"] as? JsonObject)?.keys?.any { it == "appPrice" || it == "missingCapability" } == true

    val hasBinding = raw["localTarget"]?.let { it != JsonNull } == true ||
        raw["pickupEntry"]?.let { it != JsonNull } == true || raw["opensPickupList"] == JsonPrimitive(true)
    val supported = if (hasBinding) null else supportedLegacyTemplate(json, rule, catalog)
    if (!dev) {
        val card = json.decodeFromJsonElement<CardRecord>(raw)
        return if (supported != null) card else card.copy(rule = null, legacyDev = raw)
    }

    val projection = JsonObject(raw + mapOf(
        "kind" to (if (kind in devKinds) supported?.kind?.name?.let(::JsonPrimitive) ?: JsonNull else raw.getValue("kind")),
        "rule" to JsonNull,
    ))
    return devDisplayJson.decodeFromJsonElement<CardRecord>(projection).copy(
        rule = supported?.rule,
        legacyDev = raw,
    )
}

/** dev 的空默认配置可以省略。仅完整接受当前支持的动作、来源、目标与字段组合。 */
internal fun supportedLegacyTemplate(json: Json, rule: JsonObject, catalog: List<TemplateDefinition>): TemplateDefinition? {
    val common = JsonObject(rule.filterNot { (key, value) -> key in devRuleKeys && value == JsonNull })
    if (common.keys.any { it in devRuleKeys }) return null
    val saved = json.decodeFromJsonElement<RuleSpec>(common)
    val template = SkillFile.portableTemplate(saved, catalog) ?: return null
    if (RuleValidator.validate(saved) != null) return null
    val fields = template.rule.steps.filterIsInstance<RuleStep.ReadField>().map { it.sourceField }
    if (!saved.steps.filterIsInstance<RuleStep.ReadField>().all { it.sourceField in fields }) return null
    return template.copy(rule = saved)
}

private val devDisplayJson = Json { ignoreUnknownKeys = true }
private val devKinds = setOf("SHOPPING", "REMINDER", "QUERY")
private val devRuleKeys = setOf("countRoute", "reminderRoute", "orderPath", "monitorComparison", "officialAction", "meal", "localReminder")
private val devCardKeys = setOf(
    "localTarget", "appPrice", "priceVerificationFailed", "previousRule", "favorite", "sourceTemplateId",
    "sourceTemplateRevision", "display", "pickupEntry", "opensPickupList", "theme",
)
