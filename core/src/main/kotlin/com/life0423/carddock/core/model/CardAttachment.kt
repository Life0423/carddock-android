package com.life0423.carddock.core.model

import kotlinx.serialization.Serializable

/** 系统文件选择器授予的本机文档引用。文件时间来自提供方，未知时只展示关联时间。 */
@Serializable
data class CardAttachment(
    val uri: String,
    val name: String,
    val mime: String,
    val addedAt: Long,
    val modifiedAt: Long? = null,
)
