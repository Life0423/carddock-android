package com.life0423.carddock.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.life0423.carddock.bindWorkspace
import com.life0423.carddock.ui.theme.CardDockTheme
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.remote.RemoteTaskService
import com.wangzan101.mika.quit.MikaQuit

/** 试查和回执浮出主线页面；关闭后回到原来的模板或空间。 */
internal class MikaTasksActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        MikaQuit.resume(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bindWorkspace() ?: return
        val tasks = RemoteTaskService((application as MikaApp).remoteTasks.localTasks)
        setContent {
            CardDockTheme {
                RouteScreen(tasks, intent.getStringExtra("routeId"), intent.getBooleanExtra("askParameters", false), ::finish)
            }
        }
    }
}
