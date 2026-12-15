package com.life0423.carddock.ui

import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup

/** 主对话的本机结果。卡片和卡组各用自己的 ID 空间，同名或同 ID 时也能分别打开。 */
internal data class SpaceAnswer(
    val text: String,
    val cards: Map<String, String> = emptyMap(),
    val groups: Map<String, String> = emptyMap(),
)

internal fun resultCounts(cards: Int, groups: Int) = listOfNotNull(
    "$cards 张卡片".takeIf { cards > 0 }, "$groups 个卡组".takeIf { groups > 0 },
).joinToString(" · ")

private val lookupPrefix = Regex("""^(?:请帮我|帮我|请)?\s*(查找|找一下|打开|查看)\s*""")

/** 全名优先，其次查名称片段。明确的查找、打开和查看比价都只走本机。 */
internal fun localSpaceAnswer(input: String, cards: List<CardRecord>, groups: List<CompareGroup>,
    hasPrices: (String) -> Boolean = { false }): SpaceAnswer? {
    fun CardRecord.named(name: String) = title.equals(name, true) || spaceTitle.equals(name, true)
    fun known(name: String) = cards.any { it.named(name) } || groups.any { it.name.equals(name, true) }
    // 先保留名称本身的问号，不能因清理句尾标点把本机查询转发给已获同意的模型。
    val command = if (known(input)) input else input.trimEnd('？', '?', '。')
    if (command == "空间概览") {
        val summary = buildString {
            append("共 ${cards.size} 张卡片")
            if (groups.isNotEmpty()) append(" · ${groups.size} 个卡组")
            val tasks = cards.count { it.rule != null || it.phoneRoute }
            val pinned = cards.count { it.pinOrder != null }
            if (tasks > 0) append(" · $tasks 张任务卡")
            if (pinned > 0) append(" · $pinned 张置顶")
        }
        return SpaceAnswer(summary, groups = groups.associate { it.id to it.name })
    }
    val listCards = command == "列出卡片"
    val listGroups = command == "列出卡组"
    // “查看待取包裹”本身就是模板卡名。先尝试全名，再解释操作前缀。
    val exactName = known(command)
    if (!exactName && command in listOf("查看比价", "继续比价", "比价记录")) {
        // 消息只保存卡组链接。价格修改或清空后，旧消息不能带出旧金额。
        val saved = groups.filter { hasPrices(it.id) }.associate { it.id to it.name }
        return if (saved.isEmpty()) SpaceAnswer("还没有比价记录。打开卡组，选择「随手比价」记下到手价。")
        else SpaceAnswer("有比价记录的卡组 · ${saved.size}", groups = saved)
    }
    val prefix = if (!exactName) lookupPrefix.find(input) else null
    val verb = prefix?.groupValues?.get(1)
    val search = verb != null && verb != "查看"
    val rawTerm = if (prefix == null) command else input.drop(prefix.value.length).trim()
    val term = if (known(rawTerm)) rawTerm else rawTerm.trimEnd('？', '?', '。')
    if (term.isBlank()) return if (search) SpaceAnswer("在“查找”后输入卡片、应用或卡组名称。") else null
    val partial = !search && !known(term)
    val foundCards = when {
        listGroups -> emptyList()
        listCards -> cards
        search && (verb != "打开" || !known(term)) -> cards.filter { it.matchesCardName(term) }
        partial -> cards.filter { it.title.contains(term, true) || it.spaceTitle.contains(term, true) }
        else -> cards.filter { it.named(term) }
    }.associate { it.id to it.spaceTitle }
    val foundGroups = when {
        listGroups -> groups
        listCards -> emptyList()
        else -> groups.filter { group ->
            (if (search || partial) group.name.contains(term, true) else group.name.equals(term, true)) ||
                group.memberCardIds.any { it in foundCards }
        }
    }.associate { it.id to it.name }
    if (foundCards.isEmpty() && foundGroups.isEmpty()) {
        return when {
            listCards -> SpaceAnswer("还没有卡片，可以先从模板建卡。")
            listGroups -> SpaceAnswer("还没有卡组。到首页点“＋”，选择“新建卡组”。")
            search -> SpaceAnswer("没有找到匹配的卡片或卡组。")
            else -> null
        }
    }
    return SpaceAnswer("找到 ${resultCounts(foundCards.size, foundGroups.size)}", foundCards, foundGroups)
}
