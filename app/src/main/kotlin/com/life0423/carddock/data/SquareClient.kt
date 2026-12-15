package com.life0423.carddock.data

import android.content.Context
import android.content.pm.ApplicationInfo
import com.life0423.carddock.BuildConfig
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
internal enum class SessionNotice { Expired, LocalSignOut }
internal class SquareHttpException(val status: Int, message: String) : IOException(message)

@Serializable
private data class SquareSession(
    val endpoint: String, val id: String, val name: String, val token: String, val expiresAt: Long? = null,
) {
    init { require(id.isNotBlank() && name.isNotBlank() && token.isNotBlank()) }
}

/** 只解析服务返回的身份和令牌，地址由客户端绑定。 */
@Serializable
private class SessionReply(val id: String, val name: String, val token: String)

@Serializable
private class AccountReply(val name: String)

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

/** 账号、广场和共享空间共用发行版本内置的服务。旧账号的加密会话只对原服务有效。 */
internal class SquareClient(
    context: Context,
    private val vault: PrivateCipherFile = PrivateCipherFile(File(context.noBackupFilesDir, "square-session.enc"), "carddock.square.v1"),
    serviceUrl: String = BuildConfig.SERVICE_URL,
) {
    private val prefs = context.getSharedPreferences("square-main-v1", Context.MODE_PRIVATE)
    private val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var restored = false
    private var session: SquareSession? = null
    private val service = if (serviceUrl.isBlank()) "" else checkedEndpoint(serviceUrl, debug)
    val loginAvailable = service.isNotBlank()
    // 0.1.11 及以前可手填地址。它只用于恢复旧会话或显式登录原账号，不覆盖新版本的默认去向。
    val previousEndpoint = prefs.getString("endpoint", null)?.takeIf { it.isNotBlank() }?.let {
        try { checkedEndpoint(it, debug) } catch (_: IllegalArgumentException) { null }
    }?.takeUnless { it == service }
    private val mutable = MutableStateFlow(SquareIdentity(service))
    val state = mutable.asStateFlow()
    var sessionNotice: SessionNotice? = null
        private set

    /** 无法解密时，用户可明确重新登录。仅跳过本次读取，成功登录才替换原会话文件。 */
    suspend fun restore(startFresh: Boolean = false, checkSession: Boolean = false) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!restored) {
                // 本机版无法重登，恢复旧会话会让用户把卡片带进退出后再也打不开的空间。
                // 保留原加密文件，交给支持登录的构建恢复。
                val saved = if (startFresh || !loginAvailable) null else vault.read()?.let { json.decodeFromString<SquareSession>(it) }
                val known = saved?.takeIf { it.endpoint.isNotBlank() && (it.endpoint == service || it.endpoint == previousEndpoint) }
                if (known != null && checkSession && !canResume(known)) {
                    vault.delete()
                    setSession(null, SessionNotice.Expired)
                } else setSession(known)
                restored = true
            }
        }
    }

    /** 启动期间只向内置服务核对一次，不把旧地址的凭据发往新服务。断网时沿用未到期的本机会话。 */
    private fun canResume(saved: SquareSession): Boolean {
        val unexpired = saved.expiresAt?.let { System.currentTimeMillis() < it } ?: true
        if (saved.endpoint != service || !unexpired) return unexpired
        return try {
            val response = send(service, "/account", null, saved.token, launchCheck = true)
            json.decodeFromString<AccountReply>(response).name == saved.name
        } catch (e: SquareHttpException) {
            e.status != 401
        } catch (_: IOException) {
            true
        } catch (_: kotlinx.serialization.SerializationException) {
            // 服务响应不完整，不能据此移除已有的登录。
            true
        }
    }

    /** 只接受 HTTPS 服务；在调试包中另可使用 adb reverse 转发到本机环回地址。 */
    companion object {
        fun checkedEndpoint(address: String, debug: Boolean): String {
            val uri = try { URI(address.trim().trimEnd('/')) } catch (_: java.net.URISyntaxException) {
                throw IllegalArgumentException("无效的服务地址")
            }
            val loopback = debug && uri.scheme == "http" && uri.host in setOf("127.0.0.1", "localhost")
            if (uri.host == null || uri.userInfo != null || uri.query != null || uri.fragment != null ||
                (uri.scheme != "https" && !loopback)) {
                throw IllegalArgumentException("需要 HTTPS")
            }
            // URI 接受空端口和越界端口，旧记录也需要校验。
            if ((uri.port != -1 && uri.port !in 1..65535) || uri.rawAuthority.endsWith(':')) {
                throw IllegalArgumentException("端口号应为 1 至 65535")
            }
            return uri.toString()
        }
    }

    /** 注册只向内置服务提交。原账号登录必须由用户单独选择，不能把新密码发送到旧地址。 */
    suspend fun signIn(name: String, password: String, register: Boolean, usePrevious: Boolean = false) {
        check(loginAvailable) { "账号服务尚未开放" }
        val origin = if (usePrevious) {
            require(!register)
            requireNotNull(previousEndpoint)
        } else service
        restore()
        withContext(Dispatchers.IO) {
            lock.withLock {
                check(session == null) { "请先退出当前账号" }
                val response = send(origin, if (register) "/account/register" else "/account/login",
                    buildJsonObject { put("name", name.trim()); put("password", password) }, null)
                saveSession(origin, response)
            }
        }
    }

    /** 服务端改密时撤销全部旧会话。锁内换入新令牌，保留当前设备的账号空间。 */
    suspend fun changePassword(oldPassword: String, newPassword: String) {
        restore()
        withContext(Dispatchers.IO) {
            lock.withLock {
                val current = checkNotNull(session)
                check(loginAvailable && current.endpoint == service)
                val response = sendAuthenticated(current, "/account/password", buildJsonObject {
                    put("current", oldPassword)
                    put("password", newPassword)
                })
                saveSession(service, response, current.id)
            }
        }
    }

    private fun saveSession(endpoint: String, response: String, expectedId: String? = null) {
        val data = json.decodeFromString<SessionReply>(response)
        require(expectedId == null || data.id == expectedId)
        // 与内测服务 issue_session 的 30 天一致。离线重启不能重新延长有效期。
        val next = SquareSession(endpoint, data.id, data.name, data.token,
            expiresAt = System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000)
        vault.write(json.encodeToString(next))
        setSession(next)
    }

    suspend fun signOut(deletePassword: String? = null) {
        check(deletePassword == null || loginAvailable) { "账号服务尚未开放" }
        restore()
        withContext(Dispatchers.IO) {
            lock.withLock {
                val current = session ?: return@withLock
                if (deletePassword == null) {
                    var confirmed = false
                    try {
                        send(current.endpoint, "/account/logout", buildJsonObject {}, current.token)
                        confirmed = true
                    } finally {
                        vault.delete()
                        setSession(null, if (confirmed) null else SessionNotice.LocalSignOut)
                    }
                } else {
                    sendAuthenticated(current, "/account/delete", buildJsonObject { put("current", deletePassword) })
                    prefs.edit().remove(key(current, "favorites")).remove(key(current, "downloads")).apply()
                    vault.delete()
                    setSession(null)
                }
            }
        }
    }

    private fun setSession(next: SquareSession?, notice: SessionNotice? = null) {
        session = next
        sessionNotice = notice
        mutable.value = SquareIdentity(next?.endpoint ?: service, next?.id, next?.name)
    }

    /** 云空间和协作调用此入口；凭据只发给当前配置端点，401 会清空该会话。 */
    suspend fun authenticatedRequest(path: String, body: JsonObject? = null): String {
        restore()
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val current = session ?: throw SquareHttpException(401, "请先登录")
                sendAuthenticated(current, path, body)
            }
        }
    }

    /** 调用方在同一会话锁内执行。401 表示会话失效，403 密码错误时保留当前登录。 */
    private fun sendAuthenticated(current: SquareSession, path: String, body: JsonObject?): String {
        try {
            return send(current.endpoint, path, body, current.token)
        } catch (e: SquareHttpException) {
            if (e.status == 401) {
                vault.delete()
                setSession(null, SessionNotice.Expired)
            }
            throw e
        }
    }


    suspend fun search(query: String, origin: String = state.value.endpoint): List<SquareEntry> = withContext(Dispatchers.IO) {
        check(origin == state.value.endpoint) { "登录信息已变化，请重试" }
        val path = "/templates?sort=latest&q=" + URLEncoder.encode(query, "UTF-8")
        json.decodeFromString(send(origin, path, null, null))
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

    private fun send(endpoint: String, path: String, body: JsonObject?, token: String?, launchCheck: Boolean = false): String {
        require(endpoint.isNotEmpty()) { "模板广场尚未开放" }
        require(path.startsWith("/") && !path.startsWith("//")) { "无效的服务路径" }
        val connection = URI.create(endpoint + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = if (launchCheck) 1_500 else 5_000
            connection.readTimeout = if (launchCheck) 1_500 else 10_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("X-CardDock-Display", "1")
            connection.setRequestProperty("X-CardDock-Recipe", "1")
            if (endpoint == BuildConfig.SERVICE_URL && BuildConfig.PREVIEW_CHANNEL.isNotEmpty()) {
                connection.setRequestProperty("X-CardDock-Preview", BuildConfig.PREVIEW_CHANNEL)
            }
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
