package com.life0423.carddock.data

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 空间名只取自本机。空前缀沿用旧版的卡片文件和偏好名，带入时不搬文件。 */
@Serializable
internal data class LocalSpace(val id: String) {
    init {
        require(id.isEmpty() || UUID.fromString(id).toString() == id)
    }

    val prefix get() = if (id.isEmpty()) "" else "space-$id-"
    fun name(base: String) = prefix + base
    fun preferences(context: Context, base: String): SharedPreferences =
        context.getSharedPreferences(name(base), Context.MODE_PRIVATE)

    companion object {
        val Original = LocalSpace("")
        fun fresh() = LocalSpace(UUID.randomUUID().toString())
    }
}

internal enum class SpaceChoice { Auto, Guest, Take, Keep }

internal sealed interface SpaceSelection {
    data object Welcome : SpaceSelection
    data class Choose(val cards: Int, val groups: Int) : SpaceSelection
    data class Open(val space: LocalSpace, val offerPack: Boolean = false) : SpaceSelection
}

/** 归属、游客位置和是否续用游客一次提交。缺失字段或重复归属都不能降级为旧版游客。 */
@Serializable
private data class SpaceIndex(
    val guest: LocalSpace,
    val resumeGuest: Boolean,
    val accounts: Map<String, LocalSpace>,
) {
    init {
        require(guest !in accounts.values && accounts.values.toSet().size == accounts.size)
    }
}

/** 仅由 AppContainer 串行调用。目录不含口令、会话和卡片内容，不依赖网络。 */
internal class LocalSpaces(private val context: Context) {
    private val index = CollectionFile(File(context.filesDir, "local-spaces-v1.json"))
    private val indexLock = Mutex()
    val hasIndex get() = index.baseFile.exists() || File(index.baseFile.path + ".bak").exists()

    /** 恢复已有空间；只有首次登录且游客有内容时，才交给用户决定归属。 */
    suspend fun select(identity: SquareIdentity, choice: SpaceChoice): SpaceSelection = withContext(Dispatchers.IO) {
        indexLock.withLock { selectSpace(identity, choice) }
    }

    private suspend fun selectSpace(identity: SquareIdentity, choice: SpaceChoice): SpaceSelection {
        val before = read()
        if (identity.accountId == null) {
            if (choice == SpaceChoice.Guest && !before.resumeGuest) write(before.copy(resumeGuest = true))
            return if (choice == SpaceChoice.Guest || before.resumeGuest)
                SpaceSelection.Open(before.guest) else SpaceSelection.Welcome
        }

        // 账号名可以改变或在注销后复用，旧服务和新服务也可能颁发相同的 ID。
        val key = MessageDigest.getInstance("SHA-256")
            .digest("${identity.endpoint}\u0000${identity.accountId}".encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
        val next = before.copy(resumeGuest = false)
        before.accounts[key]?.let {
            if (before.resumeGuest) write(next)
            return SpaceSelection.Open(it)
        }

        if (choice == SpaceChoice.Auto) {
            val local = AtomicFileCardStore(context, Json, before.guest).loadSpace()
            val cards = local?.cards.orEmpty().size
            if (cards > 0 || hasOtherContent(before.guest)) {
                if (before.resumeGuest) write(next)
                return SpaceSelection.Choose(cards, local?.groups.orEmpty().size)
            }
        }
        val take = choice == SpaceChoice.Take
        val selected = if (take) before.guest else LocalSpace.fresh()
        // 从收藏或共享空间登录会先回到业务页。展示过卡包才取消邀请，切号或重启也不丢。
        if (!take) selected.preferences(context, "paper-album-v1").edit().putBoolean("offer-on-home", true).apply()
        write(next.copy(
            guest = if (take) LocalSpace.fresh() else before.guest,
            accounts = before.accounts + (key to selected),
        ))
        return SpaceSelection.Open(selected, offerPack = !take)
    }

    /** 系统按应用授予文档读取权。同一张照片在多个空间使用时，最后一处移除后才释放授权。 */
    suspend fun referencedElsewhere(owner: LocalSpace, uri: String): Boolean = withContext(Dispatchers.IO) {
        val directory = indexLock.withLock { read() }
        (directory.accounts.values + directory.guest).any { space ->
            space != owner && AtomicFileCardStore(context, Json, space).load().orEmpty().any { card ->
                card.coverUri == uri || card.attachments.any { it.uri == uri }
            }
        }
    }

    /** 空白空间的提示开关、空列表与未读标记不应打断新用户。 */
    private fun hasOtherContent(space: LocalSpace): Boolean {
        if (File(context.filesDir, space.name("dock-conversations")).list()?.any { it.endsWith(".json") } == true) return true
        fun prefs(name: String) = space.preferences(context, name)
        // 旧卡册用默认对象 {} 标记已取消的收藏，单独的拆包、跳过记录也无需带入。
        if (prefs("paper-album-v1").all.any { (key, value) ->
            key.startsWith("pack:") && value is String && value != "{}" && value.isNotBlank()
        }) return true
        val stores = listOf("assistant-main-dialog", "card-conversations-v1", "card-chat-drafts",
            "task-creation-chats-v1", "compare-creation-v1", "card-workflows-v1", "space-categories",
            "space-assistant", "assistant-directory", "mika_route_cards_v1", "mika_free_templates")
        return stores.any { name -> prefs(name).all.values.any { value ->
            when (value) {
                is String -> value.isNotBlank() && value != "[]" && value != "{}"
                is Set<*> -> value.isNotEmpty()
                else -> false
            }
        } }
    }

    private fun read(): SpaceIndex {
        val bytes = try {
            index.readFully()
        } catch (e: FileNotFoundException) {
            if (hasIndex) throw e
            return SpaceIndex(LocalSpace.Original, false, emptyMap())
        }
        return Json.decodeFromString<SpaceIndex>(bytes.decodeToString())
    }

    private fun write(value: SpaceIndex) {
        val bytes = Json.encodeToString(value).encodeToByteArray()
        val output = index.startWrite()
        try {
            output.write(bytes)
            output.fd.sync()
            index.finishWrite(output)
        } catch (e: IOException) {
            index.failWrite(output)
            throw e
        }
        if (!index.readFully().contentEquals(bytes)) throw IOException("无法确认本机空间归属")
    }
}
