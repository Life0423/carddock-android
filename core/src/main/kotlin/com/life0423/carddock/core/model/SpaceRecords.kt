package com.life0423.carddock.core.model

import kotlinx.serialization.Serializable

/** 对比组仅保存有序卡片引用；成员仍各自持有规则和结果。 */
@Serializable
data class CompareGroup(
    val id: String,
    val name: String,
    val memberCardIds: List<String>,
    val cloud: CloudCardKey? = null,
    /** 旧版取回时未记录看板 ID，保留当时的云成员用于识别唯一的原组。 */
    val legacyCloudMembers: List<CloudCardKey> = emptyList(),
)

/** 单个空间的原子保存单元。cards 的顺序同时决定首页位置，各看板独立保存成员顺序。 */
data class SpaceRecords(
    val cards: List<CardRecord>,
    val groups: List<CompareGroup> = emptyList(),
)
