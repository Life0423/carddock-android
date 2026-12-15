package com.life0423.carddock

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.content.Context
import android.content.Intent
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
import com.life0423.carddock.core.port.DeviceGateway
import com.life0423.carddock.core.port.DeviceResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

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
                    ?: DeviceResponse.NeedsUser("请在「我的」启用卡坞页面导航，再读取所选字段。")
                else -> device.inspect(sourceId, targetKey)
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
        // 带路卡定时只读取已在屏幕上的来源；手动刷新才使用可导航的 routedDevice。
        visibleFieldEngine = RuleEngine(object : DeviceGateway {
            override suspend fun inspect(sourceId: String, targetKey: String): DeviceResponse {
                if (sourceId != PAGE_FIELD_SOURCE || !appContext.getSystemService(PowerManager::class.java).isInteractive ||
                    appContext.getSystemService(KeyguardManager::class.java).isDeviceLocked)
                    return DeviceResponse.NeedsUser("请解锁并打开已确认的来源页，再检查。")
                return PageRouteService.instance?.readVisibleField(Json.decodeFromString<PageFieldTarget>(targetKey), targetKey)
                    ?: DeviceResponse.NeedsUser("本次待检查，页面导航未开启。")
            }
        }),
        canReadInBackground = { source ->
            when (source) {
                CAINIAO_PACKAGE, FANQIE_PACKAGE -> appContext.getSystemService(PowerManager::class.java).isInteractive &&
                    !appContext.getSystemService(KeyguardManager::class.java).isDeviceLocked &&
                    CardDockAccessibilityService.instance?.activePackage() == source
                else -> TemplateCatalog.templates.any { it.rule.sourceId == source }
            }
        },
    )

    init {
        // 监听用户亲自解锁事件，对锁屏期间延后的待检查卡片在不抢占前台的前提下补查一次。
        val unlockReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != Intent.ACTION_USER_PRESENT) return
                val active = workspace ?: return
                active.scope.launch {
                    active.controller.state.first { !it.loading }
                    active.controller.retryPendingScheduledRefresh()
                }
            }
        }
        val unlockFilter = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(unlockReceiver, unlockFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appContext.registerReceiver(unlockReceiver, unlockFilter)
        }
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
            controller.state.collect { state ->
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
