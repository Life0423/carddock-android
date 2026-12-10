package com.life0423.carddock.data

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.util.UUID

@Serializable
internal data class CloudCard(
    val id: String, val title: String, val category: String? = null,
    val rule: RuleSpec? = null, val url: String? = null,
) {
    companion object {
        fun remoteId(card: CardRecord, scope: String): String = card.cloud?.takeIf { it.scope == scope }?.id
            ?: UUID.nameUUIDFromBytes((scope + "/" + card.id).toByteArray(Charsets.UTF_8)).toString()

        fun from(card: CardRecord, catalog: List<TemplateDefinition>, scope: String): CloudCard? {
            if (card.comparisonReadings.isNotEmpty()) return null
            val rule = card.rule?.takeIf { SkillFile.portableTemplate(it, catalog) != null }
            val url = card.page?.url
            if (rule == null && url == null) return null
            return CloudCard(remoteId(card, scope), card.title, card.category, rule, url)
        }
    }

    fun asTemplate(catalog: List<TemplateDefinition>): TemplateDefinition {
        val skill = SkillFile.export(title, requireNotNull(rule))
        return SkillFile.import(skill.byteInputStream(), catalog)
    }
}

@Serializable
internal data class CloudDocument(val cards: List<CloudCard>, val groups: List<CompareGroup>) {
    fun merge(selected: List<CloudCard>, localGroups: List<CompareGroup>): CloudDocument {
        val combined = (cards + selected).associateBy { it.id }
        val selectedIds = selected.map { it.id }.toSet()
        val addedGroups = localGroups.filter { g -> g.fields.isEmpty() && g.criterion.isEmpty() && g.memberCardIds.all { it in selectedIds } }
        // 云端只承载普通卡片组合。相同组合可能是云组取回后重新分享。
        val merged = groups.distinctBy { it.memberCardIds.toSet() }.associateBy { it.id }.toMutableMap()
        for (group in addedGroups) {
            val id = merged[group.id]?.id ?: merged.values.firstOrNull {
                it.memberCardIds.toSet() == group.memberCardIds.toSet()
            }?.id ?: group.id
            merged[id] = group.copy(id = id)
        }
        return CloudDocument(combined.values.toList(), merged.values.toList())
    }

    fun remove(id: String) = CloudDocument(cards.filterNot { it.id == id }, groups.mapNotNull { group ->
        val ids = group.memberCardIds - id
        group.copy(memberCardIds = ids).takeIf { ids.size >= 2 }
    })
}

@Serializable
internal data class CloudMember(val name: String, val role: String)

@Serializable
internal data class CloudSpace(
    val id: String, val name: String, val revision: Int, val role: String,
    val document: CloudDocument = CloudDocument(emptyList(), emptyList()),
    val members: List<CloudMember> = emptyList(),
)

internal suspend fun SquareClient.cloudSpaces(): List<CloudSpace> =
    Json.decodeFromString(authenticatedRequest("/spaces"))

internal suspend fun SquareClient.newSpace(name: String): CloudSpace =
    Json.decodeFromString(authenticatedRequest("/spaces", buildJsonObject { put("name", name) }))

internal suspend fun SquareClient.readSpace(id: String): CloudSpace =
    Json.decodeFromString(authenticatedRequest("/spaces/${UUID.fromString(id)}"))

internal suspend fun SquareClient.saveSpace(space: CloudSpace, doc: CloudDocument): CloudSpace {
    authenticatedRequest("/spaces/${UUID.fromString(space.id)}/sync", buildJsonObject {
        put("revision", space.revision)
        put("document", Json.encodeToJsonElement(doc))
    })
    return readSpace(space.id)
}

internal suspend fun SquareClient.updateMember(space: CloudSpace, name: String, role: String): CloudSpace {
    authenticatedRequest("/spaces/${UUID.fromString(space.id)}/members", buildJsonObject {
        put("name", name.trim())
        put("role", role)
    })
    return readSpace(space.id)
}
