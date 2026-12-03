package com.life0423.carddock.phone.business

import android.content.Context
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.port.DeviceResponse

/** 基础安装包只注册自带的读取模板。 */
internal val phoneBusinessTemplates = emptyList<TemplateDefinition>()
internal val phoneBusinessSources = emptySet<String>()
@Suppress("UNUSED_PARAMETER")
internal fun jdParameterDemand(demand: String): TemplateDefinition? = null
@Suppress("UNUSED_PARAMETER")
internal fun portableMonitorTemplate(source: String, key: String, catalog: List<TemplateDefinition>): TemplateDefinition? = null
@Suppress("UNUSED_PARAMETER")
internal fun sameSkuComparison(members: List<CardRecord>): String? = null
@Suppress("UNUSED_PARAMETER")
internal suspend fun inspectPhoneBusiness(context: Context, sourceId: String, targetKey: String): DeviceResponse =
    DeviceResponse.NeedsUser("这项读取需要增强版。")
