package com.life0423.carddock.core.port

import com.life0423.carddock.core.model.CardRecord
import kotlinx.coroutines.flow.Flow

/** 手机服务拥有路线和执行回执。空间只保存可显示的投影以及用户设置的分组、封面等信息。 */
interface PhoneCardSource {
    val cards: Flow<List<CardRecord>>
    suspend fun perform(id: String, action: PhoneCardAction, taskId: String?)
}

enum class PhoneCardAction { REFRESH, CANCEL, DELETE }
