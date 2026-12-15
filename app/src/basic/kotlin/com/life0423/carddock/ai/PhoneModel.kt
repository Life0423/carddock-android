package com.life0423.carddock.ai

import android.content.Context

/** 基础包不加载手机助手的模型服务。 */
internal fun syncPhoneModel(context: Context, profile: String, config: ModelConfig?, restore: Boolean = false) = Unit
