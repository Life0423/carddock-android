package com.life0423.carddock

import android.content.Intent
import android.util.Log
import com.life0423.carddock.ai.ModelSettings
import com.life0423.carddock.ui.taskNoticeIntentForDock
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.task.TaskNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 手机版在同一进程启用本机助手，并继续使用主线的空间容器。 */
class CardDockApplication : MikaApp(), TaskNotice.Host {
    lateinit var container: AppContainer
        private set

    override val manualShopping = true

    override fun taskNoticeIntent(notice: TaskNotice): Intent = taskNoticeIntentForDock(notice)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { ModelSettings(this@CardDockApplication).restorePhoneModel() }
                .onFailure { Log.w("CardDock", "手机助手模型配置未恢复") }
        }
    }
}
