package com.life0423.carddock.core.session

import com.life0423.carddock.core.engine.RuleEngine
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.port.PhoneCardSource
import com.life0423.carddock.core.port.PhoneCardAction
import com.life0423.carddock.core.port.PhoneStepResult
import com.life0423.carddock.core.port.CardStore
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
    now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    releaseCover: suspend (String) -> Unit = {},
    private val phoneCards: PhoneCardSource? = null,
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
            loading = collection.loading, cardsReadable = collection.readable, cards = collection.cards, groups = collection.groups, templates = templates,
            draft = draft, scenario = selectedScenario, notice = message,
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
        refreshCard = { id ->
            if (!resetting && !dispatchPhone(id, PhoneCardAction.REFRESH)) runs.start(id)
        },
        runWorkflowStep = { refreshStoredCard(it) },
        runPhoneWorkflowStep = { id, receipt, resume ->
            try {
                phoneCards?.workflowStep(id, receipt, resume) ?: PhoneStepResult.FAILED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify(error.localizedMessage ?: "手机路线服务暂时不可用。")
                PhoneStepResult.FAILED
            }
        },
        stopPhoneWorkflowStep = { id, receipt -> phoneCards?.perform(id, PhoneCardAction.CANCEL_WORKFLOW, receipt) },
        cancelCard = { id -> if (!dispatchPhone(id, PhoneCardAction.CANCEL)) runs.cancel(id) },
        resumeCard = {
            if (!resetting) {
                // 继续会把场景拨回正常再读。否则若仍停在接管、读取失败或错目标，这次刷新不会核验通过。
                changeScenario(DemoScenario.NORMAL)
                runs.start(it)
            }
        },
        deleteCard = { id ->
            if (!dispatchPhone(id, PhoneCardAction.DELETE)) scope.launch {
                // 先取消并等到协程结束再移除。不等的话，这次读取仍占着与试运行共用的通道。
                runs.cancelAndJoin(id)
                if (cards.update { it.filterNot { card -> card.id == id } }) notify("卡片已移除")
            }
        },
        changeScenario = ::changeScenario,
        resetDemo = ::reset,
        dismissNotice = { notice.value = null },
        createGroup = { name, ids -> saveBoard(name, ids) },
        createBoard = { id, name, ids -> saveBoard(name, ids, draftId = id) },
        importBoard = { name, ids, origin -> saveBoard(name, ids, origin = origin) },
        updateBoardMembers = { id, ids -> saveBoard(null, ids, editingId = id) },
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
        setCover = { id, uri -> scope.launch {
            cards.update { current -> current.map { if (it.id == id) it.copy(coverUri = uri) else it } }
        } },
        savePage = ::savePage,
        openSpaceTemplate = { if (!resetting && !cards.state.value.loading) creator.open(it, fromSpacePicker = true) },
        createAndRunTemplate = { template, created ->
            if (!resetting) creator.createAndRun(template, { id -> runs.start(id) }, created)
        },
        trialPreparedTemplate = { creator.trial(it) },
    )

    /** 等待本次刷新独立完成。系统核价用 onVerified 记录这一次确实写入的快照。 */
    suspend fun refreshStoredCard(id: String, onVerified: (CardRecord) -> Unit = {}): Boolean {
        if (resetting) return false
        val previous = cards.find(id)?.run?.id
        val work = runs.start(id) ?: return false
        try { work.join() } finally { if (work.isActive) work.cancel() }
        val card = cards.find(id) ?: return false
        if (card.run?.phase != RunPhase.SUCCEEDED || card.run.id == previous) return false
        onVerified(card)
        return true
    }

    /** 页面卡与任务卡共享空间提交；页面打开不经过任务引擎。 */
    private suspend fun savePage(title: String, target: PageTarget): Boolean {
        if (resetting || title.isBlank()) return false
        return cards.update { it + CardRecord(id = newId(), title = title.trim().take(40), page = target) }
    }

    /** 创建、取回及调整看板均写入有序引用；同一张原卡可以出现在多个看板中。 */
    private fun saveBoard(name: String?, memberIds: List<String>, editingId: String? = null,
        origin: com.life0423.carddock.core.model.CloudCardKey? = null, draftId: String? = null) {
        if (resetting) return
        scope.launch {
            cards.updateSpace { current ->
                // 一个命名草稿只生成一个看板，快速重复点击或失败后重试均沿用草稿 ID。
                if (draftId != null && current.groups.any { it.id == draftId }) return@updateSpace current
                if (origin != null && current.groups.any { it.cloud == origin }) return@updateSpace current
                val existing = editingId?.let { id -> current.groups.find { it.id == id } }
                val title = name?.trim() ?: existing?.name ?: return@updateSpace current
                if (title.length !in 1..30) {
                    notify("看板名称需为 1～30 个字符")
                    return@updateSpace current
                }
                val available = current.cards.map { it.id }.toSet()
                if (memberIds.size < 2 || memberIds.distinct().size != memberIds.size || !available.containsAll(memberIds)) {
                    notify("请选择至少两张不同的卡片")
                    return@updateSpace current
                }
                if (existing == null) current.copy(groups = current.groups + CompareGroup(draftId ?: newId(), title, memberIds.toList(), origin))
                else current.copy(groups = current.groups.map { if (it.id == editingId) it.copy(memberCardIds = memberIds.toList()) else it })
            }
        }
    }

    /** 重命名不触碰成员身份、规则、快照或位置。 */
    private fun renameGroup(groupId: String, name: String) {
        if (resetting) return
        scope.launch {
            val title = name.trim()
            if (title.isEmpty() || title.length > 30) {
                notify("看板名称需为 1～30 个字符")
                return@launch
            }
            cards.updateSpace { current ->
                current.copy(groups = current.groups.map { if (it.id == groupId) it.copy(name = title) else it })
            }
        }
    }

    /** 只移除本看板的引用；不足两张时解散本看板。 */
    private fun removeGroupMember(groupId: String, cardId: String) {
        if (resetting) return
        scope.launch {
            cards.updateSpace { current ->
                val group = current.groups.find { it.id == groupId } ?: return@updateSpace current
                if (cardId !in group.memberCardIds) return@updateSpace current
                val remaining = group.memberCardIds.filterNot { it == cardId }
                current.copy(groups = current.groups.mapNotNull {
                    if (it.id != groupId) it else if (remaining.size < 2) null else it.copy(memberCardIds = remaining)
                })
            }
        }
    }

    /** 解散只删除关系；成员继续保留在空间和其他看板中。 */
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
        cards.initialize(initialCards())
        val source = phoneCards ?: return
        scope.launch {
            source.cards.catch { notify("手机路线回执暂时无法读取，已保留上次结果。") }.collect { receipts ->
                val byId = receipts.associateBy { it.id }
                cards.update { current ->
                    val existing = current.mapTo(mutableSetOf()) { it.id }
                    current.mapNotNull { card ->
                        if (!card.phoneRoute) card else byId[card.id]?.let { receipt ->
                            card.copy(snapshot = receipt.snapshot, run = receipt.run, phoneWorkflowAllowed = receipt.phoneWorkflowAllowed,
                                phoneTone = receipt.phoneTone, phoneDefaultTitle = receipt.phoneDefaultTitle,
                                title = if (card.title == card.phoneDefaultTitle) receipt.title else card.title)
                        }
                    } + receipts.filterNot { it.id in existing }
                }
            }
        }
    }

    /** 手机卡操作交给持有回执的服务，直到它确认删除才从空间撤下。 */
    private fun dispatchPhone(id: String, action: PhoneCardAction): Boolean {
        val card = cards.find(id)?.takeIf { it.phoneRoute } ?: return false
        val source = phoneCards
        if (source == null) notify("此卡需在含手机执行服务的版本中操作。")
        else scope.launch {
            try {
                source.perform(id, action, card.run?.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify(error.localizedMessage ?: "手机路线服务暂时不可用。")
            }
        }
        return true
    }

    /** 前两张模板作为种子，不带快照，界面上是待运行。 */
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

    private fun reset() {
        if (resetting) return
        resetting = true
        creator.close()
        scope.launch {
            try {
                // 替换前停掉并等全部运行结束。否则还在通道里的读取会继续占锁，重置后的试运行要排在它后面。
                runs.cancelAll()
                if (cards.replace(initialCards() + cards.state.value.cards.filter { it.phoneRoute })) {
                    changeScenario(DemoScenario.NORMAL)
                    notify("已重置演示，可以重新开始")
                }
            } finally {
                // 无论替换是否成功都要解开，否则界面会一直拒绝打开和刷新。
                resetting = false
            }
        }
    }

    private fun notify(message: String) { notice.value = message }
}
