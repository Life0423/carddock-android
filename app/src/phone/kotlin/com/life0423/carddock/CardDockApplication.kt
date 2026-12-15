package com.life0423.carddock

import android.content.Intent
import android.util.Log
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.data.LocalSpace
import com.life0423.carddock.ui.taskNoticeIntentForDock
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.task.DockRoutes
import com.wangzan101.mika.task.TaskNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** 手机版在同一进程启用本机助手，并继续使用主线的空间容器。 */
class CardDockApplication : MikaApp(), TaskNotice.Host, DockRoutes.Host {
    lateinit var container: AppContainer
        private set

    override val manualShopping = true

    // 冷启动时卡片和模型各自恢复。两者都在当前空间就绪才允许派发到期的助手路线。
    @Volatile private var restored: DockWorkspace? = null
    internal fun assistantReady(space: LocalSpace): Boolean {
        val active = restored ?: return false
        return active === container.workspace && active.space == space
    }

    // 会话恢复前的后台回执不能访问可能已归入账号的旧版路线。
    override val routePrefix: String
        get() = (if (::container.isInitialized) container.workspace?.space?.prefix else null) ?: DockRoutes.Host.DETACHED

    override val serviceProfile: String?
        get() = if (::container.isInitialized) container.workspace?.serviceProfile else null

    override fun bindAssistant(activity: androidx.activity.ComponentActivity) = activity.bindWorkspace() != null

    override fun taskNoticeIntent(notice: TaskNotice): Intent = taskNoticeIntentForDock(notice)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CoroutineScope(Dispatchers.Main.immediate).launch {
            container.entry.collect {
                bindAssistantSpace()
                capsule.bindSpace()
                taskState.runs.value.forEach { run -> run.cancelIfDetached() }
            }
        }
        CoroutineScope(Dispatchers.Main.immediate).launch {
            container.entry.collectLatest { stage ->
                restored = null
                if (stage is DockEntry.Ready) {
                    runCatching { ModelSettings(this@CardDockApplication).restorePhoneModel() }
                        .onFailure {
                            if (it is kotlinx.coroutines.CancellationException) throw it
                            Log.w("CardDock", "手机助手模型配置未恢复")
                        }.getOrElse { return@collectLatest }
                    restored = stage.workspace
                    // 解锁后调试连接可能晚于系统广播恢复。只在当前空间内接续未启动的计划。
                    phone.hub.shell.collect { if (it != null) container.retryScheduled() }
                }
            }
        }
    }
}
