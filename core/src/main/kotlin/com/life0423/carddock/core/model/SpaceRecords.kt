package com.life0423.carddock.core.model

import kotlinx.serialization.Serializable

/** condition 区分必须一致的样本条件与用于并排查看的指标。 */
@Serializable
data class CompareGroupField(val name: String, val condition: Boolean = false)

/** 字段的来源由取证入口填写。缺少读数时不制造占位值。 */
@Serializable
data class ComparisonFieldReading(
    val field: String, val value: String, val packageName: String, val appName: String,
    val objectLabel: String, val observedAt: Long,
)

/** 保存有序卡片引用及比较口径；同一卡可参加多个组。 */
@Serializable
data class CompareGroup(
    val id: String,
    val name: String,
    val memberCardIds: List<String>,
    val criterion: String = "",
    val fields: List<CompareGroupField> = emptyList(),
)

/** 单个空间的原子保存单元。卡片顺序与各组内的成员顺序分别保存。 */
data class SpaceRecords(
    val cards: List<CardRecord>,
    val groups: List<CompareGroup> = emptyList(),
)
