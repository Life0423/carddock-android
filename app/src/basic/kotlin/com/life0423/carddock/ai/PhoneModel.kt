package com.life0423.carddock.ai

import android.content.Context

/** 基础包无法访问增强版提供方；下次覆盖装回增强版时应用最新改动，包括删除。 */
internal fun phoneModel(context: Context, config: ModelConfig?) {
    context.getSharedPreferences("carddock_model_bridge", Context.MODE_PRIVATE).edit().putBoolean("pending", true).apply()
}
