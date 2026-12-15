package com.life0423.carddock.ai

import android.content.Context
import com.wangzan101.mika.task.DockRoutes
import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.settings.ProviderConfig
import com.wangzan101.mika.settings.ProviderPresets
import com.wangzan101.mika.settings.ProviderStore

/** 将用户在「我的」保存的模型交给同进程助手，恢复时复用已同步的配置。 */
internal fun syncPhoneModel(context: Context, profile: String, config: ModelConfig?, restore: Boolean = false) {
    val bridge = context.getSharedPreferences("$profile-model-bridge", Context.MODE_PRIVATE)
    val previous = bridge.getString("provider", null)
    if (config == null && previous == null) return
    val store = ProviderStore.get(context)
    if ((context.applicationContext as DockRoutes.Host).serviceProfile != profile) return
    if (restore && config != null && previous != null && store.hasKey(previous) && !bridge.getBoolean("pending", false)) return
    if (config == null) {
        previous?.let(store::removeProvider)
        bridge.edit().clear().apply()
        return
    }
    bridge.edit().putBoolean("pending", true).apply()
    val provider = store.connect("卡坞模型", ProviderConfig.Kind.OpenAiCompat,
        config.endpoint, config.key, emptyList(), untested = true)
    val capabilities = ProviderPresets.forBaseUrl(config.endpoint)?.capabilities ?: Capabilities(true, false, 64_000, false)
    if (!store.use(ModelRole.Main, provider.id, config.model, capabilities)) {
        store.removeProvider(provider.id)
        error("手机助手无法使用此模型")
    }
    previous?.takeIf { it != provider.id }?.let(store::removeProvider)
    bridge.edit().remove("pending").putString("provider", provider.id).apply()
}
