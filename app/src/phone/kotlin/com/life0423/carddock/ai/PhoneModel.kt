package com.life0423.carddock.ai

import android.content.Context
import com.wangzan101.mika.settings.ProviderStore

internal fun phoneModel(context: Context, config: ModelConfig?) {
    val bridge = context.getSharedPreferences("carddock_model_bridge", Context.MODE_PRIVATE)
    if (config == null) {
        bridge.getString("provider", null)?.let(ProviderStore.get(context)::removeProvider)
        bridge.edit().remove("pending").remove("provider").apply()
        return
    }
    val store = com.wangzan101.mika.settings.ProviderStore.get(context)
    val provider = store.connect("卡坞模型", com.wangzan101.mika.settings.ProviderConfig.Kind.OpenAiCompat,
        config.endpoint, config.key, emptyList(), untested = true)
    val caps = com.wangzan101.mika.settings.ProviderPresets.forBaseUrl(config.endpoint)?.capabilities
        ?: com.wangzan101.mika.core.model.Capabilities(true, false, 64_000, false)
    check(store.use(com.wangzan101.mika.core.model.ModelRole.Main, provider.id, config.model, caps))
    bridge.getString("provider", null)?.takeIf { it != provider.id }?.let(store::removeProvider)
    bridge.edit().remove("pending").putString("provider", provider.id).apply()
}
