package com.life0423.carddock.ai

import android.content.Context
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.data.PrivateCipherFile
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.KeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** UI 只读地址与模型名。密钥仅在保存和发送模型请求时存在。 */
internal data class ModelSummary(val endpoint: String, val model: String)

@Serializable
internal class ModelConfig(val endpoint: String, val model: String, val key: String) {
    override fun toString(): String = "ModelConfig(已隐藏)"
}

/** 使用 Android Keystore 的 AES-GCM 密钥，加密整份配置并原子写入私有目录。 */
internal class ModelSettings(private val context: Context) {
    private val container = (context.applicationContext as? CardDockApplication)?.container
    private val owner = container?.workspace
    // 私人密钥不随游客卡片转移。旧版的 model-v1.enc 未记录归属，保留原件，不自动使用。
    private val profile = owner?.serviceProfile
    private val alias = "carddock.model.v1.$profile"
    private val file = PrivateCipherFile(File(context.filesDir, "$profile-model-v1.enc"), alias)
    private val active get() = owner != null && owner === container?.workspace
    private fun currentProfile() = profile?.takeIf { active } ?: throw IOException("空间已切换")

    suspend fun load(): ModelConfig? = withContext(Dispatchers.IO) {
        access.withLock { if (active) file.read()?.let { Json.decodeFromString<ModelConfig>(it) } else null }
    }

    suspend fun restorePhoneModel() = withContext(Dispatchers.IO) {
        access.withLock {
            syncPhoneModel(context, currentProfile(), file.read()?.let { Json.decodeFromString<ModelConfig>(it) }, restore = true)
        }
    }

    suspend fun save(endpoint: String, model: String, key: String): ModelSummary = withContext(Dispatchers.IO) {
        val address = URI.create(endpoint.trim().trimEnd('/'))
        require(address.scheme == "https" && address.host != null && address.userInfo == null &&
            address.query == null && address.fragment == null && model.isNotBlank() && key.isNotBlank() &&
            key.none { it.isWhitespace() || it.isISOControl() })
        val config = ModelConfig(address.toASCIIString(), model.trim(), key)
        access.withLock {
            val scope = currentProfile()
            file.write(Json.encodeToString(ModelConfig.serializer(), config))
            syncPhoneModel(context, scope, config)
        }
        ModelSummary(config.endpoint, config.model)
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        access.withLock {
            syncPhoneModel(context, currentProfile(), null)
            file.delete()
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
        }
    }

    private companion object {
        // 助手读取配置时可能正好切换到设置页。读取不可移除写入中的 AtomicFile 临时文件。
        val access = Mutex()
    }
}
