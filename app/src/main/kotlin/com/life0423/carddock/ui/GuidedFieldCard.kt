package com.life0423.carddock.ui

import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.GuidedComparison
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.platform.routes.PageFieldTarget

/** 只接收从起点复验后的目标。读数及时间来自来源页，不取模型答复里的文本。 */
internal suspend fun saveGuidedField(actions: PrototypeActions, conversationId: String, title: String, demand: String,
                                     target: PageFieldTarget, value: String, observedAt: Long,
                                     comparison: GuidedComparison): String? {
    val label = if (comparison == GuidedComparison.LATEST_CHAPTER) "最新章" else target.resourceId.substringAfterLast('/')
    val snapshot = CardSnapshot(listOf(FieldValue("value", label, value)), observedAt,
        "${target.route.appName} · ${target.route.targetLabel}")
    return actions.saveGuidedTask(conversationId, title, demand, target.template().rule, snapshot, comparison)
}
