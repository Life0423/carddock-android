package com.life0423.carddock

import android.content.Intent
import android.util.Log
import com.life0423.carddock.ai.ModelSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.life0423.carddock.platform.RoutePriceSubscriptions
import com.life0423.carddock.ui.taskNoticeIntentForDock
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.task.TaskNotice

/** 使用同一 APK 的手机执行服务与订阅，主界面仍由卡坞启动。 */
open class PhoneApplication : MikaApp(), TaskNotice.Host {
    override val manualShopping = true
    override fun taskNoticeIntent(notice: TaskNotice): Intent = taskNoticeIntentForDock(notice)
    private lateinit var subscriptions: RoutePriceSubscriptions
    override fun onCreate() {
        super.onCreate()
        subscriptions = RoutePriceSubscriptions(this)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { ModelSettings(this@PhoneApplication).migratePhone() }
                .onFailure { Log.w("CardDock", "旧模型配置未同步，用户可在设置中重新保存") }
        }
    }
}
