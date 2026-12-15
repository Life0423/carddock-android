package com.life0423.carddock

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.ViewModel
import com.life0423.carddock.ui.LocalCoverWidgets
import com.life0423.carddock.ui.LocalCardSignals
import com.life0423.carddock.ui.LocalDockLanding
import com.life0423.carddock.ui.LocalDockSpace
import com.life0423.carddock.ui.LocalPageSession
import com.life0423.carddock.ui.EntryScreen
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.life0423.carddock.ui.CardDockApp
import com.life0423.carddock.ui.pageLink
import com.life0423.carddock.data.SquareIdentity

data class SharedPage(val url: String, val title: String)

/** 冷启动的分享等待首次身份确定。已收下链接的账号退出时丢弃，不跨空间预填标题或网址。 */
internal data class PendingPage(val page: SharedPage, val owner: SquareIdentity? = null) {
    fun forIdentity(identity: SquareIdentity, stage: DockEntry): PendingPage? = when {
        owner == null -> if (identity.accountId != null || stage is DockEntry.Ready) copy(owner = identity) else this
        identity.accountId == owner.accountId && identity.endpoint == owner.endpoint -> this
        else -> null
    }
}

/** 选择空间或编辑上一张卡时，临时保留新分享。旋转时沿用，不把未接收的链接写入磁盘。 */
internal class ShareInbox : ViewModel() {
    private var queue by mutableStateOf(emptyList<PendingPage>())

    fun receive(page: SharedPage, identity: SquareIdentity, stage: DockEntry) {
        queue = (queue + PendingPage(page)).mapNotNull { it.forIdentity(identity, stage) }
    }

    fun bind(identity: SquareIdentity, stage: DockEntry) {
        queue = queue.mapNotNull { it.forIdentity(identity, stage) }
    }

    fun next(identity: SquareIdentity, stage: DockEntry): SharedPage? =
        queue.firstNotNullOfOrNull { it.forIdentity(identity, stage)?.page }

    fun consumed(page: SharedPage) {
        if (queue.firstOrNull()?.page === page) queue = queue.drop(1)
    }
}

/**
 * 把应用级控制器接进 Compose。控制器在 Application 里，旋转重建 Activity 不会新开一套会话。
 * 白色内容背景使用深色系统栏图标。
 */
class MainActivity : ComponentActivity() {
    private val shares by viewModels<ShareInbox>()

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
        val container = (application as CardDockApplication).container
        setContent {
            val stage by container.entry.collectAsStateWithLifecycle()
            val identity by container.square.state.collectAsStateWithLifecycle()
            val pending = shares.next(identity, stage)
            LaunchedEffect(identity, stage) { shares.bind(identity, stage) }
            val active = (stage as? DockEntry.Ready)?.workspace
            if (active == null || active.identity != identity) {
                EntryScreen(if (active == null) stage else DockEntry.Loading, container.square,
                    container::choose, container::restartLogin)
                return@setContent
            }
            // 身份改变直接移除旧树，不做可能露出旧卡的交叉淡化。跨旋转只恢复本空间的表单。
            key(active.space.id, identity.accountId, identity.endpoint) {
                val landing = rememberSaveable { active.landing }
                LaunchedEffect(active) { active.landing = DockLanding.Home }
                val widgets = active.widgets
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides active,
                    LocalDockSpace provides active.space,
                    LocalPageSession provides active.webSession,
                    LocalDockLanding provides landing,
                    LocalCoverWidgets provides widgets,
                    LocalCardSignals provides active.signals,
                ) {
                    val model: CardDockViewModel = viewModel(factory = CardDockViewModel.factory(active.controller))
                    val state by model.state.collectAsStateWithLifecycle()
                    if (widgets.ids.isNotEmpty()) {
                        LifecycleStartEffect(widgets) {
                            widgets.startListening()
                            onStopOrDispose { widgets.host.stopListening() }
                        }
                        var previousCards by remember { mutableStateOf(emptySet<String>()) }
                        LaunchedEffect(state.cards, state.loading) {
                            if (!state.loading && !state.collectionLoadFailed) {
                                val cards = state.cards.map { it.id }.toSet()
                                (previousCards - cards).forEach(widgets::remove)
                                previousCards = cards
                            }
                        }
                    }
                    CardDockApp(state = state, actions = model.actions, sharedPage = pending,
                        onShareConsumed = { pending?.let(shares::consumed) }, openAccessibilitySettings = {
                            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        })
                }
            }
        }
    }

    private fun readSharedLink(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: return
        val container = (application as CardDockApplication).container
        val link = pageLink(text.toString()) ?: return
        val title = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.trim()?.take(40).orEmpty()
        shares.receive(SharedPage(link.toASCIIString(), title), container.square.state.value, container.entry.value)
    }
}
