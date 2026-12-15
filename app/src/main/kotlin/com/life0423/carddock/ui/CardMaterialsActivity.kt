package com.life0423.carddock.ui

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.life0423.carddock.bindWorkspace
import com.life0423.carddock.platform.embedding.CardActivityHost
import com.life0423.carddock.ui.theme.CardDockTheme

/** 编辑器盖在嵌入对上方，来源 Activity 与当前页面一直保留在下面。 */
class CardMaterialsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getStringExtra(CardActivityHost.CARD_ID)
        val active = bindWorkspace() ?: return
        val controller = active.controller
        setContent {
            val state by controller.state.collectAsStateWithLifecycle()
            val card = state.cards.find { it.id == id }
            if (card != null) CardDockTheme {
                CompositionLocalProvider(LocalDockSpace provides active.space, LocalCoverWidgets provides active.widgets,
                    LocalPageSession provides active.webSession,
                    LocalCardGroups provides state.groups) {
                    // 独立编辑窗口不继承主界面的插画资源，分类和资料操作要使用相同的卡面。
                    PaperIllustrations { CardMaterialsSheet(card, controller.actions, onClose = ::finish) }
                }
            } else if (!state.loading) LaunchedEffect(Unit) {
                setResult(Activity.RESULT_OK)
                finish()
            }
        }
    }
}
