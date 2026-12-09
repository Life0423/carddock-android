package com.life0423.carddock.core.session

import com.life0423.carddock.core.engine.RuleEngine
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.RunPhase
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.port.CardStore
import com.life0423.carddock.core.port.PhoneCardAction
import com.life0423.carddock.core.port.PhoneCardSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import com.life0423.carddock.core.port.RuleCompiler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
            loading = collection.loading, cards = collection.cards, groups = collection.groups, templates = templates,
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
        runWorkflowStep = step@{ id ->
            if (resetting) return@step false
            val previous = cards.find(id)?.run?.id
            val work = runs.start(id) ?: return@step false
            try { work.join() } finally { if (work.isActive) work.cancel() }
            cards.find(id)?.run?.let { it.id != previous && it.phase == RunPhase.SUCCEEDED } == true
        },
        cancelCard = { if (!dispatchPhone(it, PhoneCardAction.CANCEL)) runs.cancel(it) },
        resumeCard = {
            if (!resetting) {
                // 继续会把场景拨回正常再读。否则若仍停在接管、读取失败或错目标，这次刷新不会核验通过。
                changeScenario(DemoScenario.NORMAL)
                runs.start(it)
            }
        },
        deleteCard = { id ->
            if (!dispatchPhone(id, PhoneCardAction.DELETE)) scope.launch {
                // 先等待普通任务停止，再移除卡片。
                runs.cancelAndJoin(id)
                if (cards.update { it.filterNot { card -> card.id == id } }) notify("卡片已移除")
            }
        },
        changeScenario = ::changeScenario,
        resetDemo = ::reset,
        dismissNotice = { notice.value = null },
        createGroup = ::createGroup,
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
        savePage = { title, target -> savePage(title, target) != null },
        saveWidgetPage = ::savePage,
        saveWidgetCard = ::saveWidgetCard,
        trialPreparedTemplate = { creator.trial(it) },
    )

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

    /** 建组只收纳独立卡片，在最早被选卡位置插入有序成员，未选卡相对顺序不变。 */
    private fun createGroup(name: String, memberIds: List<String>) {
        if (resetting) return
        scope.launch {
            cards.updateSpace { current ->
                val title = name.trim()
                val selected = memberIds.toSet()
                val available = current.cards.map { it.id }.toSet() - current.groups.flatMap { it.memberCardIds }.toSet()
                if (title.isEmpty() || title.length > 30) {
                    notify("对比组名称需为 1～30 个字符")
                    return@updateSpace current
                }
                if (selected.size < 2 || selected.size != memberIds.size || !available.containsAll(selected)) {
                    notify("请选择至少 2 张不同的独立卡片")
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
                notify("对比组名称需为 1～30 个字符")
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
                                snapshot = receipt.snapshot,
                                run = receipt.run,
                            )
                        }
                    } + receipts.filterNot { it.id in existing }
                }
            }
        }
    }

    /** 停止和移除由手机助手确认，空间随回执更新。 */
    private fun dispatchPhone(id: String, action: PhoneCardAction): Boolean {
        val card = cards.find(id)?.takeIf { it.phoneRoute } ?: return false
        val source = phoneCards
        if (source == null) notify("请在手机版打开这张路线卡。")
        else scope.launch {
            try {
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
