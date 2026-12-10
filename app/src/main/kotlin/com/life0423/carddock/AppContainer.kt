package com.life0423.carddock

import android.app.KeyguardManager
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    internal val coverWidgets by lazy { com.life0423.carddock.ui.CoverWidgets(appContext) }
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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

    val controller = PrototypeController(
        // applicationContext：文件跟进程走，不跟某个 Activity。
        store = AtomicFileCardStore(appContext, json),
        compiler = TemplateRuleCompiler(templates) { instructions, demand ->
            requestWorkspaceModel(appContext, instructions, demand)
        },
        engine = RuleEngine(routedDevice),
        templates = templates,
        scope = applicationScope,
        setDeviceScenario = device::setScenario,
        releaseCover = ::releaseCover,
        phoneCards = phoneCardSource(appContext),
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

    // 不阻塞构造。读成功才发布磁盘或种子；读失败则结束 loading，集合为空且不可写。
    init { applicationScope.launch {
        controller.initialize()
        controller.state.collect { state ->
            if (!state.loading) CardRefreshAlarms.sync(appContext, state.cards)
        }
    } }

    /** 只清理由预览生成的私有文件，用户选择的文档只释放本应用的长期读取授权。 */
    private suspend fun releaseCover(value: String) = withContext<Unit>(Dispatchers.IO) {
        val uri = Uri.parse(value)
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
