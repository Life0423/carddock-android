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

/** 按账号与空间还原看板来源。旧版只有成员线索，仅在远端有唯一对应组时采用。 */
internal fun CompareGroup.forCloud(scope: String, cardIds: Map<String, String>, remote: List<CompareGroup>): CompareGroup {
    val origin = cloud?.takeIf { it.scope == scope }?.id
    val legacy = legacyCloudMembers.takeIf { it.isNotEmpty() && it.first().scope == scope }
    val previous = if (origin == null && legacy != null && remote.none { it.id == id }) {
        val originalIds = legacy.map { it.id }.toSet()
        remote.singleOrNull { it.memberCardIds.toSet() == originalIds }?.id
    } else null
    return copy(id = origin ?: previous ?: id, memberCardIds = memberCardIds.map(cardIds::getValue),
        cloud = null, legacyCloudMembers = emptyList())
}

@Serializable
internal data class CloudDocument(val cards: List<CloudCard>, val groups: List<CompareGroup>) {
    fun merge(selected: List<CloudCard>, localGroups: List<CompareGroup>): CloudDocument {
        val combined = (cards + selected).associateBy { it.id }
        val selectedIds = selected.map { it.id }.toSet()
        val addedGroups = localGroups.filter { g -> g.memberCardIds.all { it in selectedIds } }
        // 看板以来源 ID 更新；相同成员也可以组成不同用途的看板。
        val merged = (groups + addedGroups).associateBy { it.id }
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
