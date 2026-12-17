package com.life0423.carddock.core.session

import com.life0423.carddock.core.engine.RuleEngine
import com.life0423.carddock.core.model.CardRefreshSchedule
import com.life0423.carddock.core.rule.RuleSpec
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.model.GuidedComparison
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.CompareGroupField
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.port.CardStore
import com.life0423.carddock.core.port.PhoneCardAction
import com.life0423.carddock.core.port.PhoneCardSource
import com.life0423.carddock.core.port.PhoneDispatch
import com.life0423.carddock.core.port.RuleCompiler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.util.UUID

/**
 * Application-scoped coordinator. Actions and work on [scope] must share one serial dispatcher.
 * It contains no Android types, so lifecycle, storage and devices can be replaced independently.
 *
 * 动作和 [scope] 上的控制器工作必须跑在同一个串行调度器上。生产用 Dispatchers.Main.immediate。
 * 只是换成同一个多线程调度器，例如 Dispatchers.Default，并不能串行化这些写入。
 * 初始化标志、重置标志和创建代际是普通变量，没有多线程保护。
 */
class PrototypeController(
    store: CardStore,
    compiler: RuleCompiler,
    engine: RuleEngine,
    private val templates: List<TemplateDefinition>,
    private val scope: CoroutineScope,
    private val setDeviceScenario: (DemoScenario) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    releaseCover: suspend (String) -> Unit = {},
    private val phoneCards: PhoneCardSource? = null,
    private val scheduledEngine: RuleEngine = engine,
    private val canReadInBackground: (CardRecord) -> Boolean = { false },
) {
    private val notice = MutableStateFlow<String?>(null)
    private val scenario = MutableStateFlow(DemoScenario.NORMAL)
    // 构造属性按顺序初始化，runs 这时还不存在。查找放到 init，initialize 只会在构造完成之后调用。
    private var liveJob: (String) -> Boolean = { false }
    private val cards = CardCollection(store, ::notify, now, releaseCover) { liveJob(it) }
    // 试运行和卡片刷新共用这一把锁，同一时刻只有一次设备读取。
    private val lane = Mutex()
    private val runs = RunCoordinator(cards, engine, lane, scope, now, newId)

    init {
        liveJob = runs::hasLiveJob
    }

    private val creator = CreationController(compiler, engine, cards, lane, scope, now, newId, ::notify)
    private var initialized = false
    // 重置完成前拒绝打开、刷新和继续，避免新的读取插进种子卡替换之前。
    private var resetting = false

    // Eagerly：应用 scope 一直订阅，不依赖界面是否在收集。初始值只有模板，卡片要等 initialize。
    val state: StateFlow<PrototypeState> = combine(cards.state, creator.draft, scenario, notice) {
            collection, draft, selectedScenario, message ->
        PrototypeState(
            loading = collection.loading, cards = collection.cards, groups = collection.groups, templates = templates,
            draft = draft, scenario = selectedScenario, notice = message, collectionLoadFailed = collection.loadFailed,
        )
    }.stateIn(scope, SharingStarted.Eagerly, PrototypeState(templates = templates))

    val actions = PrototypeActions(
        openCreator = { if (!resetting && !cards.state.value.loading) creator.open(it) },
        openCloudRule = { template, key, id, category ->
            if (!resetting && !cards.state.value.loading) creator.openCloud(template, key, id, category)
        },
        saveCloudPage = { title, target, key, id, category ->
            if (resetting || title.isBlank()) false else cards.update { current ->
                val existing = current.firstOrNull { it.id == id }
                if (existing == null) current + CardRecord(newId(), title.trim().take(40), page = target, cloud = key, category = category)
                else current.map { if (it.id == existing.id) it.copy(title = title.trim().take(40), page = target, cloud = key, category = category) else it }
            }
        },
        applyRule = creator::applyRule,
        selectTemplate = { creator.applyRule(it, replacePrompt = true) },
        changeRuleFieldLabel = creator::changeRuleFieldLabel,
        editRule = { id ->
            if (!resetting) cards.find(id)?.let(creator::openEditor)
        },
        closeCreator = creator::close,
        changePrompt = creator::changePrompt,
        changeTitle = creator::changeTitle,
        trialDraft = {
            // 演示里的接管没有真实设备操作，只是把场景拨回正常再读一次。不拨的话仍会得到需要接管。
            if (creator.draft.value?.phase == RunPhase.NEEDS_USER) changeScenario(DemoScenario.NORMAL)
            creator.trial()
        },
        saveDraft = creator::save,
        refreshCard = { if (!resetting && !dispatchPhone(it, PhoneCardAction.REFRESH)) runs.start(it) },
        saveGuidedTask = ::saveGuidedTask,
        setRefreshSchedule = { id, schedule -> scope.launch {
            cards.update { current -> current.map { card ->
                if (card.id == id && (card.rule != null || card.phoneRoute) && card.refreshSchedule != schedule)
                    card.copy(refreshSchedule = schedule, refreshPendingAt = null, refreshDeferred = false)
                else card
            } }
        } },
        runWorkflowStep = step@{ id ->
            if (resetting) return@step false
            val previous = cards.find(id)?.run?.id
            val work = runs.start(id) ?: return@step false
            try { work.join() } finally { if (work.isActive) work.cancel() }
            cards.find(id)?.run?.let { it.id != previous && it.phase == RunPhase.SUCCEEDED } == true
        },
        markResultSeen = { id ->
            if (cards.find(id)?.unreadResult == true) scope.launch {
                cards.update { rows -> rows.map { if (it.id == id) it.copy(unreadResult = false) else it } }
            }
        },
        cancelCard = { id ->
            if (cards.find(id)?.refreshDeferred == true) scope.launch { claimDeferred(id) }
            if (!dispatchPhone(id, PhoneCardAction.CANCEL)) runs.cancel(id)
        },
        resumeCard = {
            if (!resetting) {
                // 继续会把场景拨回正常再读。否则若仍停在接管、读取失败或错目标，这次刷新不会核验通过。
                changeScenario(DemoScenario.NORMAL)
                runs.start(it)
            }
        },
        deleteCard = { id ->
            if (!dispatchPhone(id, PhoneCardAction.DELETE)) scope.launch {
                if (deleteLocalCard(id)) notify("卡片已移除")
            }
        },
        changeScenario = ::changeScenario,
        resetDemo = ::reset,
        dismissNotice = { notice.value = null },
        createGroup = ::createGroup,
        saveCompareGroup = ::saveCompareGroup,
        saveAppGroup = { name, apps -> saveAppGroup(newId(), apps, newName = name.trim()) },
        addGroupApps = { id, apps -> saveAppGroup(id, apps) },
        reorderGroup = ::reorderGroup,
        renameGroup = ::renameGroup,
        renameCard = { id, name -> scope.launch {
            val title = name.trim()
            if (title.length !in 1..40) {
                notify("卡片名称需为 1～40 个字符")
                return@launch
            }
            cards.update { current -> current.map { if (it.id == id) it.copy(title = title) else it } }
        } },
        removeGroupMember = ::removeGroupMember,
        dissolveGroup = ::dissolveGroup,
        togglePin = { id -> scope.launch {
            cards.update { current ->
                val nextPin = (current.mapNotNull { it.pinOrder }.maxOrNull() ?: 0) + 1
                current.map { card ->
                    if (card.id == id) card.copy(pinOrder = if (card.pinOrder == null) nextPin else null) else card
                }
            }
        } },
        addAttachment = { id, attachment -> scope.launch {
            cards.update { current -> current.map { card ->
                if (card.id == id) card.copy(attachments = card.attachments.filterNot { it.uri == attachment.uri } + attachment) else card
            } }
        } },
        removeAttachment = { id, uri -> scope.launch {
            cards.update { current -> current.map { card ->
                if (card.id == id) card.copy(attachments = card.attachments.filterNot { it.uri == uri }) else card
            } }
        } },
        setCategory = { id, category -> scope.launch {
            cards.update { current -> current.map { card ->
                if (card.id == id) card.copy(category = category?.trim()?.takeIf { it.isNotEmpty() }) else card
            } }
        } },
        saveCover = ::setCardCover,
        savePage = { title, target -> savePage(title, target) != null },
        setAppCardRoute = { id, route ->
            if (resetting) false else cards.update { current ->
                current.map { card ->
                    val page = card.page
                    val component = page?.controlActivity ?: page?.embeddedActivity
                    val source = component?.substringBefore('/') ?: page?.route?.packageName
                    if (card.id == id && page != null && source == route.packageName)
                        card.copy(page = page.copy(route = route, verifiedAt = now()))
                    else card
                }
            }
        },
        saveWidgetPage = ::savePage,
        saveWidgetCard = ::saveWidgetCard,
        trialPreparedTemplate = { creator.trial(it) },
        confirmTemplateMatch = { creator.trial(approvedPrompt = it) },
    )

    private suspend fun setCardCover(id: String, uri: String?) = cards.update { current ->
        current.map { if (it.id == id) it.copy(coverUri = uri) else it }
    }

    /** 同一会话重试保存仍指向同一张卡；未核验的证据只留在会话里。 */
    private suspend fun saveGuidedTask(thread: String, title: String, demand: String, rule: RuleSpec,
                                       baseline: CardSnapshot, comparison: GuidedComparison): String? {
        if (resetting || thread.isBlank() || title.isBlank()) return null
        val snapshot = comparison.compare(null, baseline) ?: return null
        val id = "guided:$thread"
        val card = CardRecord(id, title.trim().take(40), TemplateKind.PAGE, rule, snapshot,
            originalPrompt = demand, guidedComparison = comparison)
        cards.update { entries -> if (entries.any { it.id == id }) entries else entries + card }
        return cards.find(id)?.id
    }

    /** 页面卡与任务卡共享空间提交；页面打开不经过任务引擎。 */
    private suspend fun savePage(title: String, target: PageTarget): String? {
        if (resetting || title.isBlank()) return null
        val card = CardRecord(id = newId(), title = title.trim().take(40), page = target)
        return if (cards.update { it + card }) card.id else null
    }

    /** 授权组件提供封面，创建时还没有任务核验结果。 */
    private suspend fun saveWidgetCard(templateId: String): String? {
        if (resetting) return null
        val template = templates.firstOrNull { it.id == templateId } ?: return null
        val card = CardRecord(id = newId(), title = template.title, kind = template.kind,
            rule = template.rule, originalPrompt = template.examplePrompt)
        return if (cards.update { it + card }) card.id else null
    }

    /** 只有最后确认才写入卡片和组；相同会话再次提交不会复制成员或覆盖已保存结果。 */
    private suspend fun saveCompareGroup(sessionId: String, name: String, criterion: String, fields: List<CompareGroupField>,
                                         memberIds: List<String>, newCards: List<CardRecord>): String? {
        if (resetting || sessionId.isBlank()) return null
        val id = "compare:$sessionId"
        cards.updateSpace { current ->
            if (current.groups.any { it.id == id }) return@updateSpace current
            val title = name.trim()
            val selected = memberIds.toSet()
            val existing = current.cards.mapTo(mutableSetOf()) { it.id }
            val added = newCards.map { it.id }
            if (title.isEmpty() || title.length > 30 || selected.size < 2 || selected.size != memberIds.size ||
                added.toSet() != selected - existing || added.size != added.distinct().size ||
                newCards.any { it.id.isBlank() || it.title.isBlank() || it.comparisonReadings.isEmpty() || it.snapshot == null }) {
                notify("请检查对比组名称、成员和已确认的来源读数。")
                return@updateSpace current
            }
            current.copy(cards = current.cards + newCards, groups = current.groups +
                CompareGroup(id, title, memberIds, criterion.trim(), fields))
        }
        return cards.state.value.groups.find { it.id == id }?.id
    }

    /**
     * newName 非空时新建卡组，否则按原组 ID 增补。一次提交卡和组，失败时不留下零散卡片。
     * 默认只复用未设直达的本地应用卡。从指定卡片发起时按 ID 引用原卡，保留直达与组件。
     */
    private suspend fun saveAppGroup(groupId: String, apps: List<AppShortcut>, newName: String? = null): String? {
        val minimum = if (newName == null) 1 else 2
        if (resetting || (newName != null && newName.length !in 1..30) || apps.size < minimum ||
            apps.distinctBy { it.activity }.size != apps.size || apps.any { it.label.isBlank() }) return null

        val saved = cards.updateSpace { space ->
            val group = if (newName != null) CompareGroup(groupId, newName, emptyList()) else {
                val current = space.groups.find { it.id == groupId } ?: return@updateSpace space
                val members = current.memberCardIds.map(space.cards.associateBy { it.id }::getValue)
                if (!current.canEditApps(members)) return@updateSpace space
                val existing = members.plainAppEntries()
                if (apps.any { it.activity in existing }) return@updateSpace space
                current
            }
            val added = mutableListOf<CardRecord>()
            val entries = space.cards.plainAppEntries()
            val memberIds = apps.map { app ->
                if (app.cardId != null) {
                    val original = space.cards.find { it.id == app.cardId } ?: return@updateSpace space
                    if (newName == null || original.groupAppPackage() != app.activity.substringBefore('/')) {
                        return@updateSpace space
                    }
                    original.id
                } else {
                    entries[app.activity]?.id ?: CardRecord(
                        id = newId(), title = app.label.trim().take(40),
                        page = PageTarget(null, 0L, controlActivity = app.activity),
                    ).also(added::add).id
                }
            }
            val updated = group.copy(memberCardIds = group.memberCardIds + memberIds)
            val groups = if (newName != null) space.groups + updated else space.groups.map {
                if (it.id == groupId) updated else it
            }
            space.copy(cards = space.cards + added, groups = groups)
        }
        return groupId.takeIf { saved }
    }

    /** 排序只能提交同一批成员的排列，不移动首页、置顶项或其他组里的同一张卡。 */
    private suspend fun reorderGroup(groupId: String, memberIds: List<String>): Boolean {
        if (resetting) return false
        return cards.updateSpace { space ->
            val group = space.groups.find { it.id == groupId } ?: return@updateSpace space
            if (memberIds.size != group.memberCardIds.size || memberIds.toSet() != group.memberCardIds.toSet()) {
                return@updateSpace space
            }
            val members = memberIds.map(space.cards.associateBy { it.id }::getValue)
            if (!group.canEditApps(members)) return@updateSpace space
            space.copy(groups = space.groups.map {
                if (it.id == groupId) it.copy(memberCardIds = memberIds.toList()) else it
            })
        }
    }

    /** 快速建组保持原有的首页排列，组内顺序以本组引用为准。 */
    private fun createGroup(name: String, memberIds: List<String>) {
        if (resetting) return
        scope.launch {
            cards.updateSpace { current ->
                val title = name.trim()
                val selected = memberIds.toSet()
                val available = current.cards.map { it.id }.toSet()
                if (title.isEmpty() || title.length > 30) {
                    notify("卡组名称需为 1～30 个字符")
                    return@updateSpace current
                }
                if (selected.size < 2 || selected.size != memberIds.size || !available.containsAll(selected)) {
                    notify("请选择至少 2 张不同的卡片")
                    return@updateSpace current
                }
                val byId = current.cards.associateBy { it.id }
                val first = current.cards.indexOfFirst { it.id in selected }
                val ordered = current.cards.take(first) + memberIds.map { byId.getValue(it) } +
                    current.cards.drop(first).filterNot { it.id in selected }
                current.copy(cards = ordered, groups = current.groups + CompareGroup(newId(), title, memberIds.toList()))
            }
        }
    }

    /** 重命名不触碰成员身份、规则、快照或位置。 */
    private fun renameGroup(groupId: String, name: String) {
        if (resetting) return
        scope.launch {
            val title = name.trim()
            if (title.isEmpty() || title.length > 30) {
                notify("卡组名称需为 1～30 个字符")
                return@launch
            }
            cards.updateSpace { current ->
                current.copy(groups = current.groups.map { if (it.id == groupId) it.copy(name = title) else it })
            }
        }
    }

    /** 移出者紧随原组；不足两名时解散关系，保留全部卡片。 */
    private fun removeGroupMember(groupId: String, cardId: String) {
        if (resetting) return
        scope.launch {
            cards.updateSpace { current ->
                val group = current.groups.find { it.id == groupId } ?: return@updateSpace current
                if (cardId !in group.memberCardIds) return@updateSpace current
                val remaining = group.memberCardIds.filterNot { it == cardId }
                val members = group.memberCardIds.toSet()
                val first = current.cards.indexOfFirst { it.id in members }
                val byId = current.cards.associateBy { it.id }
                val ordered = current.cards.take(first) + (remaining + cardId).map { byId.getValue(it) } +
                    current.cards.drop(first).filterNot { it.id in members }
                current.copy(cards = ordered, groups = current.groups.mapNotNull {
                    if (it.id != groupId) it else if (remaining.size < 2) null else it.copy(memberCardIds = remaining)
                })
            }
        }
    }

    /** 解散只删除关系；成员已按显示顺序保存在 cards 中，无需复制或删除 Skill。 */
    private fun dissolveGroup(groupId: String) {
        if (resetting) return
        scope.launch {
            cards.updateSpace { current -> current.copy(groups = current.groups.filterNot { it.id == groupId }) }
        }
    }

    /** 只执行一次。重复调用直接返回，避免再次用磁盘或种子盖掉已经在跑的内存状态。 */
    suspend fun initialize() {
        if (initialized) return
        initialized = true
        cards.initialize(emptyList())
        val source = phoneCards ?: return
        scope.launch {
            source.cards.catch { notify("暂时无法读取手机路线，已保留上次结果。") }.collect { receipts ->
                val byId = receipts.associateBy { it.id }
                cards.update { current ->
                    val existing = current.mapTo(mutableSetOf()) { it.id }
                    current.mapNotNull { card ->
                        if (!card.phoneRoute) card else byId[card.id]?.let { receipt ->
                            card.copy(
                                title = if (card.title == card.phoneDefaultTitle) receipt.title else card.title,
                                phoneDefaultTitle = receipt.phoneDefaultTitle,
                                refreshDeferred = card.refreshDeferred && receipt.run?.id == card.run?.id,
                                unreadResult = if (receipt.run?.phase == RunPhase.SUCCEEDED) card.unreadAfter(receipt.snapshot)
                                    else card.unreadResult,
                                refreshPendingAt = card.refreshPendingAt?.takeUnless { since ->
                                    receipt.run?.phase == RunPhase.SUCCEEDED &&
                                        receipt.snapshot != null && receipt.snapshot != card.snapshot && receipt.snapshot.fetchedAt >= since
                                },
                                snapshot = receipt.snapshot,
                                run = receipt.run,
                            )
                        }
                    } + receipts.filterNot { it.id in existing }
                }
            }
        }
    }

    /** 先记下这次到期的检查。来源不可用或执行中断时保留旧结果，只由核验成功的回执清除。 */
    suspend fun scheduledRefresh(id: String, expected: CardRefreshSchedule) {
        if (resetting) return
        val marked = cards.update { current -> current.map { card ->
            if (card.id == id && card.refreshSchedule == expected) card.copy(refreshPendingAt = now(), refreshDeferred = true) else card
        } }
        if (!marked) return
        runScheduledCandidate(id)
    }

    /** 解锁、服务恢复或来源窗口可见时只处理仍待条件的到期记录。旧版本的失败不自动重跑。 */
    suspend fun retryPendingScheduledRefresh(sourceId: String? = null) {
        val pending = cards.state.value.cards.filter {
            it.refreshDeferred && (sourceId == null || it.rule?.sourceId == sourceId)
        }
        for (card in pending) runScheduledCandidate(card.id)
    }

    /** 认领动作在已有的卡片存储锁内提交。成功回执到达以前保留待检查时间。 */
    private suspend fun claimDeferred(id: String): Boolean = cards.update { rows -> rows.map {
        if (it.id == id && it.refreshDeferred) it.copy(refreshDeferred = false) else it
    } }

    private suspend fun runScheduledCandidate(id: String) {
        val card = cards.find(id) ?: return
        if (resetting || !card.refreshDeferred || card.refreshSchedule == null || card.refreshPendingAt == null) return
        if (card.phoneRoute) {
            if (phoneCards != null && phoneCards.backgroundAvailable() && claimDeferred(id)) {
                val outcome = try {
                    phoneCards.refreshInBackground(id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // 不能判定是否已经启动时保留待检查时间，避免重连后重复派发。
                    notify(error.localizedMessage ?: "未能确认手机助手是否接单，请查看路线回执。")
                    return
                }
                // 持久化期间可能重新锁屏或断连。仅恢复同一次、尚未接单的补查。
                if (outcome == PhoneDispatch.WAITING) cards.update { rows -> rows.map { row ->
                    if (row.id == id && row.refreshSchedule == card.refreshSchedule &&
                        row.refreshPendingAt == card.refreshPendingAt && row.run == card.run)
                        row.copy(refreshDeferred = true) else row
                } }
            }
            return
        }
        if (card.rule == null || !canReadInBackground(card)) return
        // 普通任务由 RunCoordinator 在排队写盘的同一步认领，一张卡同一时刻只会有一个读取任务。
        val work = runs.start(id, scheduledEngine) ?: return
        try { work.join() } finally { if (work.isActive) work.cancel() }
    }

    /** 小窗与主界面共用的本机删除操作。先停止任务，再等待写盘，供独立确认窗口判断是否提交。 */
    suspend fun deleteLocalCard(id: String): Boolean {
        if (cards.find(id)?.phoneRoute != false) return false
        runs.cancelAndJoin(id)
        return cards.update { it.filterNot { card -> card.id == id } }
    }

    /** 停止和移除由手机助手确认，空间随回执更新。 */
    private fun dispatchPhone(id: String, action: PhoneCardAction): Boolean {
        val card = cards.find(id)?.takeIf { it.phoneRoute } ?: return false
        val source = phoneCards
        if (source == null) notify("请在手机版打开这张路线卡。")
        else scope.launch {
            try {
                if (action == PhoneCardAction.REFRESH && card.refreshDeferred) claimDeferred(id)
                source.perform(id, action, card.run?.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify(error.localizedMessage ?: "手机助手暂时不可用。")
            }
        }
        return true
    }

    /** 用户主动重置演示时，放入两张待运行的示例卡。 */
    private fun initialCards(): List<CardRecord> = templates.take(2).map { template ->
        CardRecord(
            id = "starter-${template.id}", title = template.title,
            kind = template.kind, rule = template.rule,
        )
    }

    /** 先写入网关再发布到界面。同一次调用里紧接着的刷新会读到新场景。 */
    private fun changeScenario(value: DemoScenario) {
        setDeviceScenario(value)
        scenario.value = value
    }

    private fun reset(afterReset: (Set<String>) -> Unit) {
        if (resetting) return
        resetting = true
        creator.close()
        scope.launch {
            try {
                // 替换前停掉并等全部运行结束。否则还在通道里的读取会继续占锁，重置后的试运行要排在它后面。
                runs.cancelAll()
                val (kept, replaced) = cards.state.value.cards.partition { it.phoneRoute }
                if (cards.replace(initialCards() + kept)) {
                    afterReset(replaced.mapTo(mutableSetOf()) { it.id })
                    changeScenario(DemoScenario.NORMAL)
                    notify("已重置当前空间的本机卡片")
                }
            } finally {
                // 无论替换是否成功都要解开，否则界面会一直拒绝打开和刷新。
                resetting = false
            }
        }
    }

    private fun notify(message: String) { notice.value = message }
}
