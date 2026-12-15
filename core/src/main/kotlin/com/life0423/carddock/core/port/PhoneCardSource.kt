package com.life0423.carddock.core.port

import com.life0423.carddock.core.model.CardRecord
import kotlinx.coroutines.flow.Flow

enum class PhoneCardAction { REFRESH, CANCEL, DELETE }

/** 手机助手持有原路线与每次回执，空间仅保存可展示的卡片投影。 */
interface PhoneCardSource {
    val cards: Flow<List<CardRecord>>
    /** 仅在满足亮屏、解锁和助手连接条件时启动后台刷新；返回是否实际发起。 */
    suspend fun refreshInBackground(id: String): Boolean = false
    suspend fun perform(id: String, action: PhoneCardAction, taskId: String?)
}
