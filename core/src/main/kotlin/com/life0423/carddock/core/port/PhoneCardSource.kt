package com.life0423.carddock.core.port

import com.life0423.carddock.core.model.CardRecord
import kotlinx.coroutines.flow.Flow

enum class PhoneCardAction { REFRESH, CANCEL, DELETE }

/** 只有派发前条件暂失可以等待重连。需要填参、前台打开或已在运行时均不得重复派发。 */
enum class PhoneDispatch { STARTED, WAITING, SKIPPED }

/** 手机助手持有原路线与每次回执，空间仅保存可展示的卡片投影。 */
interface PhoneCardSource {
    val cards: Flow<List<CardRecord>>
    /** 解锁及手机助手连接恢复后再尝试，未满足条件时不派发。 */
    fun backgroundAvailable(): Boolean = true
    suspend fun refreshInBackground(id: String): PhoneDispatch = PhoneDispatch.SKIPPED
    suspend fun perform(id: String, action: PhoneCardAction, taskId: String?)
}
