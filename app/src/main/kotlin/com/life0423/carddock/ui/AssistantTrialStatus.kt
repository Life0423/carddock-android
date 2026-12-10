package com.life0423.carddock.ui

/** 仅供建卡会话展示。evidence 来自真实回执，能否保存取决于独立复验的状态。 */
internal data class AssistantTrialStatus(
    val phase: String, val evidence: String?, val issue: String?,
    val canVerify: Boolean, val canSave: Boolean, val cardId: String?, val running: Boolean = false, val sourcePackage: String? = null,
)
