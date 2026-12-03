package com.life0423.carddock.data

import android.content.Context
import android.content.pm.ApplicationInfo
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.core.rule.RuleValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.UUID

internal data class SquareIdentity(val endpoint: String, val accountId: String? = null, val accountName: String? = null)
internal class SquareHttpException(val status: Int, message: String) : IOException(message)

@Serializable
private data class SquareSession(val endpoint: String, val id: String, val name: String, val token: String)

@Serializable
internal data class SquareField(val key: String, val label: String)

@Serializable
internal data class SquareRecipeField(val key: String, val output: String, val label: String, val required: Boolean)

private fun RuleSpec.publicFields(): List<SquareRecipeField> {
    val required = steps.filterIsInstance<RuleStep.RequireField>().map { it.outputKey }.toSet()
    return steps.filterIsInstance<RuleStep.ReadField>().map {
        SquareRecipeField(it.sourceField, it.outputKey, it.label, it.outputKey in required)
    }
}

/** 根据本机能力核对可公开的字段，来源、目标及核验步骤都来自本机目录。 */
private fun RuleSpec.accepts(fields: List<SquareRecipeField>): Boolean {
    val known = publicFields()
    val allowed = known.map { it.key }.toSet()
    val required = known.filter { it.required }.map { it.key }
    return fields.size in 1..15 && fields.distinctBy { it.output }.size == fields.size &&
        fields.all { it.key in allowed && it.output.codePointCount(0, it.output.length) in 1..80 &&
            it.label.codePointCount(0, it.label.length) in 1..80 && it.output == it.output.trim() && it.label == it.label.trim() } &&
        fields.filter { it.required }.map { it.key }.containsAll(required)
}

internal class SquarePublication private constructor(
    val base: TemplateDefinition, val fields: List<SquareRecipeField>, val custom: Boolean,
) {
    companion object {
        fun from(rule: RuleSpec, catalog: List<TemplateDefinition>): SquarePublication? {
            val base = catalog.firstOrNull { it.rule.sourceId == rule.sourceId && it.rule.targetKey == rule.targetKey } ?: return null
            val fields = rule.publicFields()
            if (RuleValidator.validate(rule) != null || !base.rule.accepts(fields)) return null
            val original = base.rule.publicFields()
            val legacy = fields.size == original.size && fields.zip(original).all { (field, standard) ->
                field.label.length <= 16 && field.copy(label = standard.label) == standard
            }
            return SquarePublication(base, fields, !legacy)
        }
    }
}

@Serializable
internal data class SquareEntry(
    val id: String, val author: String, val version: Int, val title: String, val description: String,
    val capability: String, val downloads: Int, val display: List<SquareField> = emptyList(),
    val recipe: List<SquareRecipeField>? = null,
) {
    /** 旧模板沿用展示名称；含字段编排的模板要求本机能够完整重建它。 */
    fun template(catalog: List<TemplateDefinition>): TemplateDefinition? {
        val base = catalog.firstOrNull { it.id == capability } ?: return null
        if (recipe != null) {
            if (!base.rule.accepts(recipe)) return null
            val steps = buildList {
                add(RuleStep.AssertTarget(base.rule.targetKey))
                for (field in recipe) {
                    add(RuleStep.ReadField(field.key, field.output, field.label))
                    if (field.required) add(RuleStep.RequireField(field.output))
                }
            }
            return base.copy(title = title, description = description, rule = base.rule.copy(steps = steps))
        }
        val labels = display.associate { it.key to it.label }
        val steps = base.rule.steps.map { step ->
            if (step is RuleStep.ReadField && step.outputKey in labels) step.copy(label = labels.getValue(step.outputKey)) else step
        }
        return base.copy(title = title, description = description, rule = base.rule.copy(steps = steps))
    }
}

/** 广场和云空间共用自部署端点及其加密会话。请求沿用 dev 的 /account、/templates 与 Bearer 协议。 */
internal class SquareClient(
    context: Context,
    private val vault: PrivateCipherFile = PrivateCipherFile(File(context.noBackupFilesDir, "square-session.enc"), "carddock.square.v1"),
) {
    private val prefs = context.getSharedPreferences("square-main-v1", Context.MODE_PRIVATE)
    private val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var restored = false
    private var session: SquareSession? = null
    private val mutable = MutableStateFlow(SquareIdentity(prefs.getString("endpoint", "").orEmpty()))
    val state = mutable.asStateFlow()

    suspend fun restore() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!restored) {
                val saved = vault.read()?.let { json.decodeFromString<SquareSession>(it) }
                setSession(saved?.takeIf { it.endpoint == mutable.value.endpoint })
                restored = true
            }
        }
    }

    suspend fun configure(address: String) {
        val origin = checkedEndpoint(address, debug)
        withContext(Dispatchers.IO) {
            lock.withLock {
                if (origin != mutable.value.endpoint) {
                    vault.delete()
                    prefs.edit().putString("endpoint", origin).commit()
                    session = null
                    mutable.value = SquareIdentity(origin)
                    restored = true
                }
            }
        }
    }

    /** 只接受 HTTPS 服务；在调试包中另可使用 adb reverse 转发到本机环回地址。 */
    companion object {
        fun checkedEndpoint(address: String, debug: Boolean): String {
            val uri = try { URI(address.trim().trimEnd('/')) } catch (_: java.net.URISyntaxException) {
                throw IllegalArgumentException("服务器地址无效")
            }
            require(uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null &&
                (uri.scheme == "https" || (debug && uri.scheme == "http" && uri.host in setOf("127.0.0.1", "localhost")))) {
                "请输入 HTTPS 服务器地址；调试版可连接本机环回地址"
            }
            return uri.toString()
        }
    }

    suspend fun signIn(name: String, password: String, register: Boolean) {
        restore()
        withContext(Dispatchers.IO) {
            lock.withLock {
                val origin = mutable.value.endpoint
                val data = json.parseToJsonElement(send(origin, if (register) "/account/register" else "/account/login",
                    buildJsonObject { put("name", name.trim()); put("password", password) }, null)).jsonObject
                val next = SquareSession(origin, data.getValue("id").jsonPrimitive.content,
                    data.getValue("name").jsonPrimitive.content, data.getValue("token").jsonPrimitive.content)
                vault.write(json.encodeToString(next))
                setSession(next)
            }
        }
    }

    suspend fun signOut(deletePassword: String? = null) {
        restore()
        withContext(Dispatchers.IO) {
            lock.withLock {
                val current = session ?: return@withLock
                if (deletePassword == null) {
                    try { send(current.endpoint, "/account/logout", buildJsonObject {}, current.token) }
                    finally { vault.delete(); setSession(null) }
                } else {
                    send(current.endpoint, "/account/delete", buildJsonObject { put("current", deletePassword) }, current.token)
                    prefs.edit().remove(key(current, "favorites")).remove(key(current, "downloads")).apply()
                    vault.delete()
                    setSession(null)
                }
            }
        }
    }

    private fun setSession(next: SquareSession?) {
        session = next
        mutable.value = SquareIdentity(mutable.value.endpoint, next?.id, next?.name)
    }

    /** 云空间和协作调用此入口；凭据只发给当前配置端点，401 会清空该会话。 */
    suspend fun authenticatedRequest(path: String, body: JsonObject? = null): String {
        restore()
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val current = session ?: throw SquareHttpException(401, "请先登录")
                try { send(current.endpoint, path, body, current.token) }
                catch (e: SquareHttpException) {
                    if (e.status == 401) { vault.delete(); setSession(null) }
                    throw e
                }
            }
        }
    }

    suspend fun search(query: String, popular: Boolean = false): List<SquareEntry> = withContext(Dispatchers.IO) {
        val path = "/templates?sort=${if (popular) "popular" else "latest"}&q=" + URLEncoder.encode(query, "UTF-8")
        json.decodeFromString(send(state.value.endpoint, path, null, null))
    }

    suspend fun publish(cardId: String, title: String, description: String, publication: SquarePublication, version: Int) {
        authenticatedRequest("/templates", buildJsonObject {
            put("localId", cardId); put("title", title); put("description", description)
            put("capability", publication.base.id); put("version", version)
            if (publication.custom) put("recipe", json.encodeToJsonElement(publication.fields))
            else put("display", json.encodeToJsonElement(publication.fields.map { SquareField(it.output, it.label) }))
        })
    }

    suspend fun unpublish(entry: SquareEntry) {
        authenticatedRequest("/templates/${UUID.fromString(entry.id)}/unpublish", buildJsonObject {})
    }

    suspend fun download(entry: SquareEntry): SquareEntry {
        val id = UUID.fromString(entry.id)
        val owner = state.value
        val latest = json.decodeFromString<SquareEntry>(authenticatedRequest("/templates/$id/download", buildJsonObject {}))
        require(latest.id == entry.id) { "服务端返回了不同的模板" }
        updateLibrary(owner, "downloads", latest, false)
        return latest
    }

    fun favorites(): List<SquareEntry> = library("favorites")
    fun downloads(): List<SquareEntry> = library("downloads")
    fun toggleFavorite(entry: SquareEntry) = updateLibrary(state.value, "favorites", entry, favorites().any { it.id == entry.id })

    // 同名账号和不同服务器不能共享私有收藏及下载列表。
    private fun key(owner: SquareSession, list: String) = "${owner.endpoint}|${owner.id}|$list"
    private fun library(list: String): List<SquareEntry> {
        val owner = session ?: return emptyList()
        return json.decodeFromString(prefs.getString(key(owner, list), "[]") ?: "[]")
    }

    private fun updateLibrary(identity: SquareIdentity, list: String, item: SquareEntry, remove: Boolean) {
        val owner = session
        check(owner != null && owner.id == identity.accountId && owner.endpoint == identity.endpoint) { "登录信息已变化，请重试" }
        val entries = library(list).filterNot { it.id == item.id }
        prefs.edit().putString(key(owner, list), json.encodeToString(if (remove) entries else entries + item)).apply()
    }

    private fun send(endpoint: String, path: String, body: JsonObject?, token: String?): String {
        require(endpoint.isNotEmpty()) { "请先配置广场服务器" }
        require(path.startsWith("/") && !path.startsWith("//")) { "无效的服务路径" }
        val connection = URI.create(endpoint + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 10_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("X-CardDock-Display", "1")
            connection.setRequestProperty("X-CardDock-Recipe", "1")
            token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().encodeToByteArray()) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val raw = connection.errorStream?.bufferedReader()?.use { it.readText() }
                val error = raw?.let { runCatching { json.parseToJsonElement(it).jsonObject["message"]?.jsonPrimitive?.content }.getOrNull() }
                throw SquareHttpException(status, error ?: "服务请求失败（$status）")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally { connection.disconnect() }
    }
}
