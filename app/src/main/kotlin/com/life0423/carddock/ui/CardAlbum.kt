package com.life0423.carddock.ui

import android.content.Context
import com.life0423.carddock.data.LocalSpace
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 以有效使用天数解锁卡面。所有等级共用同一张卡，切换外观不会改写内容。 */
internal enum class CardFinish(val label: String, val threshold: Int) {
    White("白卡", 0), Green("绿卡", 1), Blue("蓝卡", 3), Purple("紫卡", 7),
    Gold("金卡", 14), Red("红卡", 30), Foil("闪卡", 60)
}

/** 默认沿用原来“组内成员只在组内展示”的逻辑。收回只隐藏首页单卡，不拆组。 */
internal enum class Placement { Default, Shown, Stored }

@Serializable
internal data class AlbumEntry(
    val since: Long,
    val lastDay: Long? = null,
    val days: Int = 0,
    val selected: CardFinish? = null,
    val place: Placement = Placement.Default,
) {
    val earned get() = CardFinish.entries.last { days >= it.threshold }
    val face get() = selected?.takeIf { it.threshold <= days } ?: earned
    // 置顶来自真实卡片。即使之前已收回，从搜索或卡组中重新置顶也应立即显示。
    fun onDesk(inGroup: Boolean, pinned: Boolean) = pinned || when (place) {
        Placement.Default -> !inGroup
        Placement.Shown -> true
        Placement.Stored -> false
    }
}

/** 卡包提供可修改的应用组合，包名只用于匹配系统实际返回的启动入口。 */
internal enum class Starter(
    val title: String, val art: PaperArt, val sources: String, val packages: List<String>,
) {
    Meal("今天吃什么", PaperArt.Meal, "美团、京东秒送、淘宝闪购",
        listOf("com.sankuai.meituan", "com.jingdong.app.mall", "com.taobao.taobao")),
    Parcels("我的快递", PaperArt.Parcel, "菜鸟取件或淘宝物流",
        listOf("com.cainiao.wireless", "com.taobao.taobao")),
    Messages("消息中心", PaperArt.Letter, "微信、QQ",
        listOf("com.tencent.mm", "com.tencent.mobileqq")),
    Shopping("值得买吗", PaperArt.Order, "京东、淘宝、拼多多",
        listOf("com.jingdong.app.mall", "com.taobao.taobao", "com.xunmeng.pinduoduo")),
    Sports("去打球", PaperArt.Sports, "微信里的南望体育、地图、日历",
        listOf("com.tencent.mm", "com.autonavi.minimap", "com.android.calendar", "com.google.android.calendar")),
    Campus("校园日常", PaperArt.Books, "学习通、日历",
        listOf("com.chaoxing.mobile", "com.android.calendar", "com.google.android.calendar"));

    val group get() = this != Parcels
}

internal enum class PickState { Available, Saved, Broken, Active }

@Serializable
internal data class PackPick(
    val state: PickState = PickState.Available,
    val target: String? = null,
    val savedBeforeBreak: Boolean = false,
)

/** 仅供已挂载的应用界面使用，嵌入的组件编辑器和独立预览无需卡册。 */
internal val LocalAlbum = staticCompositionLocalOf<CardAlbum?> { null }

/**
 * 本机单独保存外观、首次收录日、最近有效日和累计天数。无需保存用户看过什么。
 * 与业务存储只通过 ID 关联，既有工作流、云分享和页面配置不随卡面发生变化。
 */
internal class CardAlbum(context: Context, space: LocalSpace = LocalSpace.Original, private val today: () -> Long = { LocalDate.now().toEpochDay() }) {
    private val prefs = space.preferences(context, "paper-album-v1")
    private val records = mutableStateMapOf<String, AlbumEntry>()
    private val picks = mutableStateMapOf<Starter, PackPick>()
    var deferred by mutableStateOf(prefs.getBoolean("deferred", false))
        private set
    var opened by mutableStateOf(prefs.getBoolean("opened", false))
        private set
    val offerOnHome get() = !opened && !deferred && prefs.getBoolean("offer-on-home", false)

    fun markPackShown() {
        if (prefs.contains("offer-on-home")) prefs.edit().remove("offer-on-home").apply()
    }

    init {
        prefs.all.forEach { (key, value) ->
            if (key.startsWith("card:") && value is String) {
                decode<AlbumEntry>(value)?.let { records[key.removePrefix("card:")] = it }
            }
        }
        Starter.entries.forEach { item ->
            prefs.getString("pack:${item.name}", null)?.let { raw ->
                decode<PackPick>(raw)?.let { picks[item] = it }
            }
        }
    }

    private inline fun <reified T> decode(value: String): T? = try {
        Json.decodeFromString<T>(value)
    } catch (_: SerializationException) {
        // 一张旧卡的外观损坏不影响其他记录，也不触碰真实卡片。
        null
    }

    fun entry(id: String): AlbumEntry = records[id] ?: AlbumEntry(today())
    fun pick(item: Starter): PackPick = picks[item] ?: PackPick()

    /** 仅在空间读完后对齐。删除、解散都只解除该推荐的绑定，不删除其他卡。 */
    fun reconcile(cards: Set<String>, groups: Set<String>) {
        val edit = prefs.edit()
        for (id in records.keys.toSet() - cards) {
            records.remove(id)
            edit.remove("card:$id")
        }
        for (id in cards - records.keys) {
            val entry = AlbumEntry(today())
            records[id] = entry
            edit.putString("card:$id", Json.encodeToString(entry))
        }
        edit.apply()
        for (item in Starter.entries) {
            val id = pick(item).target ?: continue
            if (id !in (if (item.group) groups else cards)) setAside(item, PickState.Available)
        }
    }

    private fun update(id: String, entry: AlbumEntry) {
        records[id] = entry
        prefs.edit().putString("card:$id", Json.encodeToString(entry)).apply()
    }

    /** 同一本地日无论重开多少次、从多少个卡组打开都只记一次。 */
    fun used(id: String) {
        val value = records[id] ?: return
        val day = today()
        if (value.lastDay == null || value.lastDay < day)
            update(id, value.copy(lastDay = day, days = value.days + 1))
    }

    fun choose(id: String, finish: CardFinish?) {
        val value = entry(id)
        if (finish == null || value.days >= finish.threshold) update(id, value.copy(selected = finish))
    }

    fun place(id: String, place: Placement) = update(id, entry(id).copy(place = place))

    fun defer() {
        deferred = true
        prefs.edit().putBoolean("deferred", true).apply()
    }

    fun unseal() {
        opened = true
        prefs.edit().putBoolean("opened", true).apply()
    }

    fun bind(item: Starter, id: String) = updatePick(item, PackPick(PickState.Active, id))

    fun setAside(item: Starter, state: PickState) {
        val saved = state == PickState.Broken && pick(item).state == PickState.Saved
        updatePick(item, PackPick(state, savedBeforeBreak = saved))
    }

    /** 立即撤销和下次从「找回建议」恢复，都还原碎卡前的收藏状态。 */
    fun restore(item: Starter) = setAside(item,
        if (pick(item).savedBeforeBreak) PickState.Saved else PickState.Available)

    private fun updatePick(item: Starter, pick: PackPick) {
        picks[item] = pick
        val key = "pack:${item.name}"
        if (pick.state == PickState.Available) prefs.edit().remove(key).apply()
        else prefs.edit().putString(key, Json.encodeToString(pick)).apply()
    }
}
