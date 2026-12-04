package com.life0423.carddock.data

import android.content.Context
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.SpaceRecords
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.demo.TemplateCatalog
import com.life0423.carddock.core.port.CardStore
import com.life0423.carddock.core.rule.RuleValidator
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject

/**
 * 把卡片集合写到应用私有目录的 cards-v1.json。
 * 每个 AppContainer 都会 new 一个实例。实例自己的锁挡不住另一个实例，
 * finishWrite 之后的字节校验会读到对方刚换上的内容。
 * 所以同一进程里按规范化路径共用一把锁，读和写都走它。
 * load 也要占这把锁：openRead 在正式文件还在时会删掉未完成的 .new。
 */
class AtomicFileCardStore(
    context: Context,
    private val json: Json,
    private val catalog: List<TemplateDefinition> = TemplateCatalog.templates,
) : CardStore {
    private val file = CollectionFile(File(context.applicationContext.filesDir, FILE_NAME))
    private val lock = lockFor(file.baseFile)

    /**
     * 没有正式文件也没有 .bak 时返回 null，表示第一次启动。
     * 其它读失败或版本不对直接抛出，调用方不得当成空集合。
     */
    override suspend fun load(): List<CardRecord>? = loadSpace()?.cards

    /** v1 没有组，v2 没有页面、置顶和自选封面。缺失字段由默认值补齐。 */
    override suspend fun loadSpace(): SpaceRecords? = withContext(Dispatchers.IO) {
        lock.withLock {
            currentCoroutineContext().ensureActive()
            val text = try {
                file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (missing: FileNotFoundException) {
                // openRead gets the first chance to recover a previous AtomicFile backup.
                if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return@withLock null
                throw missing
            }
            currentCoroutineContext().ensureActive()
            val stored = json.decodeFromString<StoredCards>(text)
            if (stored.version !in 1..STORAGE_VERSION) throw IOException("Unsupported card storage version: ${stored.version}")
            val cards = stored.cards.map { raw ->
                if (stored.version == 1) migrateVersionOne(json, raw, catalog)
                else {
                    val card = json.decodeFromJsonElement<CardRecord>(raw)
                    val archived = card.legacyDev
                    if (card.rule != null || archived == null) card else {
                        // 基础版已保存过的归档，在增强版首次具备该来源时恢复执行入口，保留改名和组织关系。
                        val restored = migrateVersionOne(json, archived, catalog)
                        card.copy(rule = restored.rule, kind = restored.kind)
                    }
                }
            }
            val groups = if (stored.version < 6 && stored.groups.isNotEmpty()) {
                val byId = cards.associateBy { it.id }
                stored.groups.map { group ->
                    val keys = group.memberCardIds.mapNotNull { byId[it]?.cloud }
                    if (keys.size == group.memberCardIds.size && keys.map { it.scope }.distinct().size == 1)
                        group.copy(legacyCloudMembers = keys) else group
                }
            } else stored.groups
            val space = SpaceRecords(cards, groups)
            validate(space)
            space
        }
    }

    /**
     * 校验通过后才写。取消或写失败走 failWrite，只丢掉未完成的 .new。
     * finishWrite 之后只确认字节，失败只抛异常，不回滚已经换上的正式文件。
     */
    override suspend fun save(cards: List<CardRecord>) = saveSpace(SpaceRecords(cards))

    /** 卡片和组放在同一次 AtomicFile 提交内，不存在只写完半个组的状态。 */
    override suspend fun saveSpace(space: SpaceRecords) = withContext(Dispatchers.IO) {
        lock.withLock {
            currentCoroutineContext().ensureActive()
            validate(space)
            val records = space.cards.map { json.encodeToJsonElement(it).jsonObject }
            val bytes = json.encodeToString(StoredCards(STORAGE_VERSION, records, space.groups)).toByteArray(Charsets.UTF_8)
            currentCoroutineContext().ensureActive()
            val output = file.startWrite()
            try {
                output.write(bytes)
                // 同步失败发生在替换正式文件之前，旧内容还在。
                output.fd.sync()
                currentCoroutineContext().ensureActive()
                file.finishWrite(output)
            } catch (cancelled: CancellationException) {
                file.failWrite(output)
                throw cancelled
            } catch (error: Exception) {
                file.failWrite(output)
                throw error
            }
            // finishWrite 返回后不再 failWrite。1.15.0 的 failWrite 只删除 .new，不删除正式文件，也不能把已换上的内容滚回去。
            if (!baseFileHas(bytes)) {
                throw IOException("Atomic card replacement did not complete")
            }
        }
    }

    /** 仅在正式文件可读且字节一致时确认成功。false 可能是未提交，也可能只是无法确认，不能据此回滚。 */
    private fun baseFileHas(bytes: ByteArray): Boolean {
        val base = file.baseFile
        if (!base.isFile) return false
        return try {
            base.readBytes().contentEquals(bytes)
        } catch (_: IOException) {
            false
        }
    }

    /** 空白 id、空标题、重复 id 或规则不合法都拒绝整份集合，避免坏数据进内存后再被写回去。 */
    private fun validate(space: SpaceRecords) {
        val ids = mutableSetOf<String>()
        for (card in space.cards) {
            if (card.id.isBlank() || card.title.isBlank() || !ids.add(card.id)) {
                throw IOException("Invalid or duplicate card identity")
            }
            val rule = card.rule
            if ((rule == null && card.page == null && card.legacyDev == null && !card.phoneRoute) ||
                (rule != null && (card.page != null || card.kind == null)) ||
                (card.phoneRoute && (rule != null || card.page != null))) {
                throw IOException("Invalid card target")
            }
            card.page?.let { target ->
                if ((target.url == null) == (target.route == null)) throw IOException("Invalid page target")
            }
            rule?.let(RuleValidator::validate)?.let { throw IOException("Invalid stored rule: ${it.code}") }
        }
        val groupIds = mutableSetOf<String>()
        for (group in space.groups) {
            val assigned = mutableSetOf<String>()
            if (group.id.isBlank() || !groupIds.add(group.id) || group.name.isBlank() || group.name.length > 30 ||
                group.memberCardIds.size < 2 || group.memberCardIds.any { it !in ids || !assigned.add(it) }) {
                throw IOException("Invalid comparison group or member reference")
            }
        }
    }

    @Serializable
    private data class StoredCards(
        val version: Int,
        val cards: List<JsonObject>,
        val groups: List<CompareGroup> = emptyList(),
    )

    private companion object {
        const val FILE_NAME = "cards-v1.json"
        const val STORAGE_VERSION = 6
        private val locks = ConcurrentHashMap<String, Mutex>()

        /**
         * 先规范化路径，同一文件不会因为 ./ 或父目录别名拿到两把锁。最终文件本身是符号链接不在支持范围：写入会替换链接，锁可能分裂。生产只用自己创建的普通文件。
         * 固定私有文件的锁随进程保留。路径规范化失败时按绝对路径降级，只串行单次 load 或 save。
         * 这不是跨进程锁，也不把多个控制器收成一次快照事务。
         */
        private fun lockFor(base: File): Mutex {
            val key = try {
                base.canonicalPath
            } catch (_: IOException) {
                base.absolutePath
            }
            return locks.computeIfAbsent(key) { Mutex() }
        }
    }
}
