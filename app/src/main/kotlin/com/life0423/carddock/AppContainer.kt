package com.life0423.carddock

import android.app.KeyguardManager
import android.os.PowerManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.util.Log
import com.life0423.carddock.ai.TemplateRuleCompiler
import com.life0423.carddock.ai.requestWorkspaceModel
import com.life0423.carddock.core.engine.RuleEngine
import com.life0423.carddock.core.session.PrototypeController
import com.life0423.carddock.data.AtomicFileCardStore
import com.life0423.carddock.data.LocalSpace
import com.life0423.carddock.data.LocalSpaces
import com.life0423.carddock.data.SpaceChoice
import com.life0423.carddock.data.SpaceSelection
import com.life0423.carddock.data.SquareIdentity
import com.life0423.carddock.demo.DemoDeviceGateway
import com.life0423.carddock.demo.TemplateCatalog
import com.life0423.carddock.platform.CardDockAccessibilityService
import com.life0423.carddock.platform.navigationRequired
import com.life0423.carddock.platform.pageReadingPrompt
import com.life0423.carddock.platform.CardRefreshAlarms
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.CainiaoDeviceGateway
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.fanqieShelf
import com.life0423.carddock.platform.inspectShelf
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.defaultLunch
import com.life0423.carddock.platform.inspectLunch
import com.life0423.carddock.platform.lunchTemplate
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.platform.MeituanDeviceGateway
import com.life0423.carddock.platform.routes.PAGE_FIELD_SOURCE
import com.life0423.carddock.platform.routes.PageFieldTarget
import com.life0423.carddock.platform.routes.PageRouteService
import com.life0423.carddock.platform.signalSource
import com.life0423.carddock.core.port.DeviceGateway
import com.life0423.carddock.core.port.DeviceResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** 切页事件常早于详情内容。只在同一可见来源内短暂复读两次，切出来源即停止。 */
internal suspend fun readScheduledPage(visible: () -> Boolean, read: suspend () -> DeviceResponse): DeviceResponse {
    val waiting = DeviceResponse.NeedsUser("等待解锁并回到对应的来源页面。", waitingForPage = true)
    var result: DeviceResponse = waiting
    for (pause in listOf(0L, 600L, 1400L)) {
        if (pause > 0) delay(pause)
        if (!visible()) return waiting
        result = read()
        if (!visible()) return waiting
        if (result !is DeviceResponse.NeedsUser || !result.waitingForPage) return result
    }
    return result
}

/**
 * The single composition root: replace adapters here without changing UI or the rule engine.
 *
 * scope 用 Main.immediate，这是控制器要求的串行调度器。immediate 让已经在主线程上的点击不必再投递一圈。
 * SupervisorJob 让初始化失败不会取消其余子任务。
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val spaces = LocalSpaces(appContext)
    private val current = MutableStateFlow<DockEntry>(DockEntry.Loading)
    internal val entry = current.asStateFlow()
    internal val workspace get() = (current.value as? DockEntry.Ready)?.workspace
    internal var afterLogin = DockLanding.Home
    val controller get() = checkNotNull(workspace).controller
    internal val coverWidgets get() = checkNotNull(workspace).widgets
    // 演示文件给人读，所以排版。未知字段显式拒绝，避免以后多出来的键被静默丢掉。
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = false }
    private val device = DemoDeviceGateway()
    private val nativeDevice = CainiaoDeviceGateway()
    private val meituanDevice = MeituanDeviceGateway(appContext)
    private val templates = TemplateCatalog.templates + listOf(cainiaoEmptyTemplate, cainiaoSummaryTemplate, lunchTemplate(defaultLunch), fanqieShelf)
    private val routedDevice = object : DeviceGateway {
        override suspend fun inspect(sourceId: String, targetKey: String): DeviceResponse =
            when (sourceId) {
                CAINIAO_PACKAGE, FANQIE_PACKAGE -> when {
                    appContext.packageManager.getLaunchIntentForPackage(sourceId) == null -> {
                        val name = if (sourceId == CAINIAO_PACKAGE) "菜鸟" else "番茄免费小说"
                        DeviceResponse.NeedsUser("请先安装${name}，再试运行。")
                    }
                    sourceId == CAINIAO_PACKAGE -> nativeDevice.inspect(sourceId, targetKey)
                    else -> inspectShelf(targetKey)
                }
                LUNCH_SOURCE -> inspectLunch(appContext, targetKey)
                MEITUAN_PACKAGE -> meituanDevice.inspect(sourceId, targetKey)
                PAGE_FIELD_SOURCE -> PageRouteService.instance?.readField(Json.decodeFromString<PageFieldTarget>(targetKey), targetKey)
                    ?: navigationRequired(appContext)
                else -> device.inspect(sourceId, targetKey)
            }.let { response ->
                // 手动选取的字段由页面导航读取，保留该服务的独立恢复提示。
                if (sourceId != PAGE_FIELD_SOURCE && response is DeviceResponse.NeedsUser && response.requiresPageReading)
                    pageReadingPrompt(appContext) else response
            }
    }

    internal val square = com.life0423.carddock.data.SquareClient(appContext)

    private fun controllerFor(space: LocalSpace, scope: CoroutineScope) = PrototypeController(
        store = AtomicFileCardStore(appContext, json, space),
        compiler = TemplateRuleCompiler(templates) { instructions, demand ->
            requestWorkspaceModel(appContext, instructions, demand)
        },
        engine = RuleEngine(routedDevice),
        templates = templates,
        scope = scope,
        setDeviceScenario = device::setScenario,
        releaseCover = { value -> releaseCover(space, value) },
        phoneCards = phoneCardSource(appContext, space),
        // 与手动网关隔离，定时读取不得唤起其他应用、点击、展开或切换页面。
        scheduledEngine = RuleEngine(object : DeviceGateway {
            override suspend fun inspect(sourceId: String, targetKey: String): DeviceResponse {
                if (TemplateCatalog.templates.any { it.rule.sourceId == sourceId }) return device.inspect(sourceId, targetKey)
                val field = if (sourceId == PAGE_FIELD_SOURCE) Json.decodeFromString<PageFieldTarget>(targetKey) else null
                return readScheduledPage({ sourceVisible(sourceId, field?.route?.packageName) }) {
                    when {
                        sourceId == CAINIAO_PACKAGE -> nativeDevice.inspectPage(sourceId, targetKey, visibleOnly = true)
                        sourceId == FANQIE_PACKAGE -> inspectShelf(targetKey, visibleOnly = true)
                        sourceId == MEITUAN_PACKAGE -> meituanDevice.inspectVisible(targetKey)
                        field != null -> PageRouteService.instance?.readVisibleField(field, targetKey)
                            ?: navigationRequired(appContext).copy(waitingForPage = true)
                        else -> DeviceResponse.NeedsUser("这项任务需要手动刷新。")
                    }
                }
            }
        }),
        canReadInBackground = { card ->
            val source = card.rule?.sourceId
            TemplateCatalog.templates.any { it.rule.sourceId == source } || sourceVisible(source, card.signalSource())
        },
    )

    private fun sourceVisible(source: String?, fieldPackage: String?): Boolean = unlocked() && when (source) {
        CAINIAO_PACKAGE, FANQIE_PACKAGE, MEITUAN_PACKAGE -> CardDockAccessibilityService.instance?.activePackage() == source
        PAGE_FIELD_SOURCE -> PageRouteService.instance?.isVisibleSource(fieldPackage) == true
        else -> false
    }

    private fun unlocked() = appContext.getSystemService(PowerManager::class.java).isInteractive &&
        !appContext.getSystemService(KeyguardManager::class.java).isDeviceLocked

    private val pageWait = mutableMapOf<String?, Job>()

    /** 来源切页后稍等内容布局稳定，只处理当前空间里确有到期记录的卡。 */
    internal fun retryScheduled(sourceId: String? = null, afterWindowChange: Boolean = false) {
        val active = workspace ?: return
        val controller = active.controller
        if (controller.state.value.cards.none { it.refreshDeferred && (sourceId == null || it.rule?.sourceId == sourceId) }) return
        if (!afterWindowChange) {
            active.scope.launch { controller.retryPendingScheduledRefresh(sourceId) }
            return
        }
        // 同一窗口可能连续替换多块内容。合并这段时间内的事件，避免一直重置等待时间。
        if (pageWait[sourceId]?.isActive == true) return
        pageWait[sourceId] = active.scope.launch {
            delay(500)
            pageWait.remove(sourceId)
            controller.retryPendingScheduledRefresh(sourceId)
        }
    }

    init {
        // 此过滤器只接收系统保护的 USER_PRESENT。旧版系统不需要 AndroidX 的应用私有广播权限。
        appContext.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_USER_PRESENT) retryScheduled()
            }
        }, IntentFilter(Intent.ACTION_USER_PRESENT))

        // 从未启用过账号的本机包直接进入原空间。装过账号版的设备仍须读取归属。
        if (!square.loginAvailable && square.previousEndpoint == null && !spaces.hasIndex) {
            mount(square.state.value, SpaceSelection.Open(LocalSpace.Original))
        } else observeSession()
    }

    /** 加密会话先于任何空间读取。退出和服务返回 401 都经过同一条路径。 */
    private fun observeSession(startFresh: Boolean = false) = applicationScope.launch {
        try {
            square.restore(startFresh, checkSession = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            current.value = DockEntry.Failed(restoringLogin = true)
            return@launch
        }
        var prompt = startFresh || square.sessionNotice != null
        square.state.collect { identity ->
            if (prompt && identity.accountId == null && square.loginAvailable) {
                prompt = false
                current.value = DockEntry.Welcome
                return@collect
            }
            val choice = if (identity.accountId == null && !square.loginAvailable) SpaceChoice.Guest else SpaceChoice.Auto
            resolve(identity, choice)
        }
    }

    internal fun restartLogin() {
        if ((current.value as? DockEntry.Failed)?.restoringLogin != true) return
        current.value = DockEntry.Loading
        observeSession(startFresh = true)
    }

    internal fun choose(choice: SpaceChoice) {
        val stage = current.value
        val valid = when (stage) {
            DockEntry.Welcome -> choice == SpaceChoice.Guest
            is DockEntry.Choose -> stage.identity == square.state.value && (choice == SpaceChoice.Take || choice == SpaceChoice.Keep)
            is DockEntry.Failed -> choice == SpaceChoice.Auto
            else -> false
        }
        if (!valid) return
        if (stage is DockEntry.Failed && stage.restoringLogin) {
            current.value = DockEntry.Loading
            observeSession()
        } else applicationScope.launch { resolve(square.state.value, choice) }
    }

    private suspend fun resolve(identity: SquareIdentity, choice: SpaceChoice) {
        workspace?.close()
        pageWait.clear()
        PageRouteService.instance?.watchPending(emptyList())
        CardDockAccessibilityService.instance?.watchPending(emptyList())
        current.value = DockEntry.Loading
        CardRefreshAlarms.disarm(appContext)
        val selection = try {
            spaces.select(identity, choice)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            current.value = DockEntry.Failed(restoringLogin = false)
            return
        }
        if (identity != square.state.value) return
        when (selection) {
            SpaceSelection.Welcome -> {
                afterLogin = DockLanding.Home
                current.value = DockEntry.Welcome
            }
            is SpaceSelection.Choose -> current.value = DockEntry.Choose(identity, selection)
            is SpaceSelection.Open -> mount(identity, selection)
        }
    }

    private fun mount(identity: SquareIdentity, selection: SpaceSelection.Open) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = controllerFor(selection.space, scope)
        val landing = when {
            identity.accountId == null -> DockLanding.Home
            afterLogin != DockLanding.Home -> afterLogin
            selection.offerPack -> DockLanding.Pack
            else -> DockLanding.Home
        }
        afterLogin = DockLanding.Home
        val active = DockWorkspace(appContext, identity, selection.space, controller, scope, landing)
        current.value = DockEntry.Ready(active)
        scope.launch {
            controller.initialize()
            launch { controller.retryPendingScheduledRefresh() }
            controller.state.collect { state ->
                if (!state.loading && !state.collectionLoadFailed) active.signals.sync(state.cards)
                val rows = if (state.collectionLoadFailed) emptyList() else state.cards
                PageRouteService.instance?.watchPending(rows)
                CardDockAccessibilityService.instance?.watchPending(rows)
                if (!state.loading) CardRefreshAlarms.sync(appContext, state.cards, active.space)
            }
        }
    }

    /** 只清理由预览生成的私有文件，用户选择的文档只释放本应用的长期读取授权。 */
    private suspend fun releaseCover(owner: LocalSpace, value: String) = withContext<Unit>(Dispatchers.IO) {
        val uri = Uri.parse(value)
        if (uri.scheme == "content") {
            try {
                if (spaces.referencedElsewhere(owner, value)) return@withContext
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Log.w("CardDock", "无法确认其他空间的引用，保留原文档授权")
                return@withContext
            }
        }
        try {
            when (uri.scheme) {
                "content" -> appContext.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                "file" -> uri.path?.let(::File)?.takeIf { it.parentFile == File(appContext.filesDir, "mika-covers") }?.delete()
                else -> Unit
            }
        } catch (_: SecurityException) {
            Log.w("CardDock", "封面读取授权已失效")
        }
    }
}
