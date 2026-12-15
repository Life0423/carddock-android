package com.life0423.carddock.platform

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.platform.routes.savedFieldTarget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 原生任务和它的应用卡共享同一个来源，规则标识未必就是包名。 */
internal fun RuleSpec.nativeSourcePackage(): String? = when (sourceId) {
    CAINIAO_PACKAGE, MEITUAN_PACKAGE, FANQIE_PACKAGE -> sourceId
    LUNCH_SOURCE -> MEITUAN_PACKAGE
    else -> null
}

/** 只有设备上已保存的明确来源可选，入口、路线、组件不一致时不猜包名。 */
internal fun CardRecord.signalSource(): String? {
    val page = page ?: return rule?.nativeSourcePackage() ?: rule?.savedFieldTarget()?.route?.packageName
    if (page.url != null) return null
    val entry = (page.controlActivity ?: page.embeddedActivity)?.let {
        ComponentName.unflattenFromString(it)?.packageName ?: return null
    }
    return listOfNotNull(entry, page.route?.packageName, page.widget?.packageName)
        .distinct().singleOrNull()?.takeIf { it.isNotBlank() }
}

/** 只保存所选来源、提醒时间和用户明确关联的卡片 ID，通知不参与任务核验。 */
@Serializable
internal data class CardSignal(
    val source: String,
    val enabledAt: Long? = null,
    val lastPost: Long = 0,
    val unread: Boolean = false,
    val linkedTask: String? = null,
)

/** 随当前身份挂载。本地偏好与可分享的卡片数据分开，带入游客卡时不继承提醒授权。 */
internal class CardSignals(context: Context, profile: String) {
    private val prefs = context.getSharedPreferences("$profile-card-signals", Context.MODE_PRIVATE)
    private val settings = mutableStateMapOf<String, CardSignal>().apply {
        for ((id, raw) in prefs.all) if (raw is String) {
            try { put(id, Json.decodeFromString<CardSignal>(raw)) }
            catch (_: SerializationException) { /* 无法确认来源时保持关闭。 */ }
        }
    }
    private var cards by mutableStateOf(emptyMap<String, CardRecord>())

    fun option(card: CardRecord): CardSignal? = settings[card.id]?.takeIf { it.source == card.signalSource() }

    fun linked(card: CardRecord): CardRecord? = cards[option(card)?.linkedTask]?.takeIf {
        it.rule != null && it.snapshot != null && it.signalSource() == card.signalSource()
    }

    fun candidates(card: CardRecord): List<CardRecord> {
        val source = card.signalSource() ?: return emptyList()
        val page = card.page ?: return emptyList()
        if (page.widget != null) return emptyList()
        return cards.values.filter { it.rule != null && it.snapshot != null && it.signalSource() == source }
    }

    /** 删除卡片、更换来源、移除关联任务后不沿用旧选择。 */
    fun sync(rows: List<CardRecord>) {
        cards = rows.associateBy { it.id }
        for ((id, option) in settings.toMap()) {
            val current = cards[id]
            if (current?.signalSource() != option.source) save(id, null)
            else if (option.linkedTask != null && linked(current) == null) save(id, option.copy(linkedTask = null))
        }
    }

    fun configure(card: CardRecord, enabled: Boolean, task: String?, now: Long = System.currentTimeMillis()) {
        val source = card.signalSource() ?: return
        if (cards[card.id]?.signalSource() != source) return
        val before = option(card) ?: CardSignal(source)
        val next = if (enabled) before.copy(enabledAt = before.enabledAt ?: now) else CardSignal(source)
        save(card.id, next.copy(linkedTask = task?.takeIf { id -> candidates(card).any { it.id == id } }))
    }

    fun accepts(source: String) = settings.values.any { it.source == source && it.enabledAt != null }

    /** 收到的是来源事件，不能据此认定具体订单或包裹有变化。相同时间的重复投递只记一次。 */
    fun posted(source: String, at: Long) {
        for ((id, option) in settings.toMap()) {
            val since = option.enabledAt ?: continue
            if (option.source != source || at <= since || at <= option.lastPost) continue
            if (cards[id]?.signalSource() == source) save(id, option.copy(lastPost = at, unread = true))
        }
    }

    fun seen(card: CardRecord) {
        val option = option(card) ?: return
        if (option.unread) save(card.id, option.copy(unread = false))
    }

    private fun save(id: String, option: CardSignal?) {
        if (option?.enabledAt == null && option?.linkedTask == null) {
            settings.remove(id)
            prefs.edit().remove(id).apply()
        } else {
            settings[id] = option
            prefs.edit().putString(id, Json.encodeToString(option)).apply()
        }
    }
}

internal fun Context.noticeAccess(): Boolean = if (Build.VERSION.SDK_INT >= 27)
    getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(ComponentName(this, CardNoticeListener::class.java))
else packageName in NotificationManagerCompat.getEnabledListenerPackages(this)

/** 系统可发送所有应用的回调。这里只取当前用户的包名和发布时间，不访问标题、正文、附件或跳转动作。 */
class CardNoticeListener : NotificationListenerService() {
    override fun onListenerConnected() { connected = this }
    override fun onListenerDisconnected() { if (connected === this) connected = null }
    override fun onDestroy() {
        onListenerDisconnected()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (connected !== this || sbn.user != Process.myUserHandle() || sbn.packageName == packageName) return
        val container = (application as CardDockApplication).container
        val active = container.workspace ?: return
        val source = sbn.packageName
        if (active.identity != container.square.state.value || !active.signals.accepts(source)) return
        if (!sbn.isClearable || sbn.isOngoing) return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 ||
            sbn.notification.category == Notification.CATEGORY_PROMO) return
        val at = sbn.postTime
        // 冷启动已选定空间时等卡片读回。协程只带包名、时间，退出该空间即取消。
        active.scope.launch {
            val state = active.controller.state.first { !it.loading }
            if (state.collectionLoadFailed || connected !== this@CardNoticeListener || !noticeAccess()) return@launch
            if (active.identity != container.square.state.value || active !== container.workspace) return@launch
            active.signals.sync(state.cards)
            active.signals.posted(source, at)
        }
    }

    companion object {
        internal var connected by mutableStateOf<CardNoticeListener?>(null)
            private set
    }
}
