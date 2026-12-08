package com.life0423.carddock

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleStartEffect
import com.life0423.carddock.ui.CoverWidgets
import com.life0423.carddock.ui.LocalCoverWidgets
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.life0423.carddock.ui.CardDockApp
import com.life0423.carddock.ui.pageLink

data class SharedPage(val url: String, val title: String)

/**
 * 把应用级控制器接进 Compose。控制器在 Application 里，旋转重建 Activity 不会新开一套会话。
 * 白色内容背景使用深色系统栏图标。
 */
class MainActivity : ComponentActivity() {
    private val sharedPage = mutableStateOf<SharedPage?>(null)

    companion object {
        internal var resumedTaskId: Int? = null
            private set
    }

    override fun onResume() {
        super.onResume()
        resumedTaskId = taskId
    }

    override fun onPause() {
        if (resumedTaskId == taskId) resumedTaskId = null
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readSharedLink(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readSharedLink(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        val controller = (application as CardDockApplication).container.controller
        setContent {
            val viewModel: CardDockViewModel = viewModel(factory = CardDockViewModel.factory(controller))
            val state = viewModel.state.collectAsStateWithLifecycle()
            val widgets = remember { CoverWidgets(this) }
            if (widgets.ids.isNotEmpty()) {
                LifecycleStartEffect(widgets) {
                    widgets.startListening()
                    onStopOrDispose { widgets.host.stopListening() }
                }
                var previousCards by remember { mutableStateOf(emptySet<String>()) }
                LaunchedEffect(state.value.cards, state.value.loading) {
                    if (!state.value.loading) {
                        val cards = state.value.cards.map { it.id }.toSet()
                        (previousCards - cards).forEach(widgets::remove)
                        previousCards = cards
                    }
                }
            }
            CompositionLocalProvider(LocalCoverWidgets provides widgets) {
                CardDockApp(state = state.value, actions = viewModel.actions, sharedPage = sharedPage.value,
                    onShareConsumed = { sharedPage.value = null }, openAccessibilitySettings = {
                    startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
                })
            }
        }
    }

    private fun readSharedLink(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: return
        sharedPage.value = pageLink(text.toString())?.let { link ->
            SharedPage(link.toASCIIString(), intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.trim()?.take(40).orEmpty())
        }
    }
}
