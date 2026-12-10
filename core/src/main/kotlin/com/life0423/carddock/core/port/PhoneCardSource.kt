package com.life0423.carddock.core.port

import com.life0423.carddock.core.model.CardRecord
import kotlinx.coroutines.flow.Flow

enum class PhoneCardAction { REFRESH, CANCEL, DELETE }

/** 手机助手持有原路线与每次回执，空间仅保存可展示的卡片投影。 */
interface PhoneCardSource {
    val cards: Flow<List<CardRecord>>
    suspend fun refreshInBackground(id: String) {}
    suspend fun perform(id: String, action: PhoneCardAction, taskId: String?)
}
