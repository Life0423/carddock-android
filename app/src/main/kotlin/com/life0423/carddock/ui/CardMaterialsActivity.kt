package com.life0423.carddock.ui

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.life0423.carddock.core.session.PrototypeController
import com.life0423.carddock.core.model.CardRecord
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.life0423.carddock.bindWorkspace
import com.life0423.carddock.platform.embedding.CardActivityHost
import com.life0423.carddock.ui.theme.CardDockTheme
import kotlinx.coroutines.launch

/** 窗口旋转时保留同一次删除的进度，避免写盘过程中再次出现保留按钮。 */
internal class MaterialRemoval : ViewModel() {
    var pending by mutableStateOf(false)
        private set
    var failure by mutableStateOf<String?>(null)
        private set

    fun confirm(controller: PrototypeController, card: CardRecord) {
        pending = true
        failure = null
        viewModelScope.launch {
            if (!controller.deleteLocalCard(card.id)) {
                failure = "未能确认删除「${card.spaceTitle}」。请检查本机存储后重试。"
                pending = false
            }
        }
    }
}

/** 编辑器盖在嵌入对上方，来源 Activity 与当前页面一直保留在下面。 */
class CardMaterialsActivity : ComponentActivity() {
    private val removal by viewModels<MaterialRemoval>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getStringExtra(CardActivityHost.CARD_ID)
        val confirmDelete = intent.getBooleanExtra(CONFIRM_DELETE, false)
        val active = bindWorkspace() ?: return
        val controller = active.controller
        setContent {
            val state by controller.state.collectAsStateWithLifecycle()
            val card = state.cards.find { it.id == id }
            if (card != null) CardDockTheme {
                CompositionLocalProvider(LocalDockSpace provides active.space, LocalCoverWidgets provides active.widgets,
                    LocalPageSession provides active.webSession,
                    LocalCardGroups provides state.groups) {
                    if (confirmDelete) {
                        // 提交期间不再提供“保留”。控制器发布新列表后才向小窗报告成功。
                        ConfirmCardDeletion(card, ::finish, removal.pending, removal.failure) {
                            removal.confirm(controller, card)
                        }
                    } else {
                        // 独立编辑窗口不继承主界面的插画资源，分类和资料操作要使用相同的卡面。
                        PaperIllustrations { CardMaterialsSheet(card, controller.actions, onClose = ::finish) }
                    }
                }
            } else if (!state.loading) LaunchedEffect(Unit) {
                setResult(Activity.RESULT_OK)
                finish()
            }
        }
    }

    companion object {
        internal const val CONFIRM_DELETE = "confirmDelete"
    }
}
