package com.life0423.carddock

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import com.life0423.carddock.ui.CardDockApp
import com.life0423.carddock.ui.pageLink

data class SharedPage(val url: String, val title: String)

/**
 * 把应用级控制器接进 Compose。控制器在 Application 里，旋转重建 Activity 不会新开一套会话。
 * 白色内容背景使用深色系统栏图标。
 */
class MainActivity : ComponentActivity() {
    companion object {
        internal const val PUBLISHED_ROUTE_ID = "publishedRouteId"
        internal const val SHOW_ROUTE_DRAFTS = "com.life0423.carddock.SHOW_ROUTE_DRAFTS"
        internal const val SHOW_ROUTE_SPACE = "com.life0423.carddock.SHOW_ROUTE_SPACE"
    }

    private val publishedRouteId = mutableStateOf<String?>(null)
    private val phoneDestination = mutableStateOf<String?>(null)
    private val sharedPage = mutableStateOf<SharedPage?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readSharedLink(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readSharedLink(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        val app = (application as CardDockApplication).container
        val controller = app.controller
        // 强停会移除系统闹钟。用户重新打开应用时重建，广播独立唤醒时仍可正常投递。
        if (savedInstanceState == null) lifecycleScope.launch {
            val data = controller.state.first { !it.loading }
            if (data.cardsReadable) app.reminders.sync(data.cards.mapNotNull { card ->
                card.rule?.reminderPlan()?.let { card.id to it }
            }.toMap(), reset = true)
        }
        setContent {
            val viewModel: CardDockViewModel = viewModel(factory = CardDockViewModel.factory(controller))
            val state = viewModel.state.collectAsStateWithLifecycle()
            CardDockApp(state = state.value, actions = viewModel.actions, sharedPage = sharedPage.value,
                phoneDestination = phoneDestination.value, publishedRouteId = publishedRouteId.value,
                consumeDestination = { phoneDestination.value = null; publishedRouteId.value = null },
                onShareConsumed = { sharedPage.value = null }, openAccessibilitySettings = {
                startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            })
        }
    }

    private fun readSharedLink(intent: Intent) {
        if (intent.action == SHOW_ROUTE_DRAFTS || intent.action == SHOW_ROUTE_SPACE) {
            publishedRouteId.value = intent.getStringExtra(PUBLISHED_ROUTE_ID)
            phoneDestination.value = intent.action
        }
        if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: return
        sharedPage.value = pageLink(text.toString())?.let { link ->
            SharedPage(link.toASCIIString(), intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.trim()?.take(40).orEmpty())
        }
    }
}
