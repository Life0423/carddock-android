package com.life0423.carddock

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import com.life0423.carddock.core.session.PrototypeController
import com.life0423.carddock.data.LocalSpace
import com.life0423.carddock.data.SpaceSelection
import com.life0423.carddock.data.SquareIdentity
import com.life0423.carddock.platform.CardSignals
import com.life0423.carddock.ui.CoverWidgets
import com.life0423.carddock.ui.pageSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 账号切换只延续用户要访问的页面，绝不沿用上一空间的选卡、草稿或搜索词。 */
internal enum class DockLanding { Home, Pack, Shared, Market, Favorites, Downloads }

internal sealed interface DockEntry {
    data object Loading : DockEntry
    data object Welcome : DockEntry
    data class Choose(val identity: SquareIdentity, val content: SpaceSelection.Choose) : DockEntry
    data class Failed(val restoringLogin: Boolean) : DockEntry
    data class Ready(val workspace: DockWorkspace) : DockEntry
}

/** 一次进入只持有一个控制器。旋转复用它，换身份时连同助手对话、后台订阅一起释放。 */
internal class DockWorkspace(
    context: Context,
    val identity: SquareIdentity,
    val space: LocalSpace,
    val controller: PrototypeController,
    val scope: CoroutineScope,
    var landing: DockLanding,
) : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    val widgets by lazy { CoverWidgets(context, space) }
    // 带入只接管卡片，网站凭据留在原身份，不让新账号沿用游客的登录态。
    val serviceProfile = webProfileName(space, identity)
    val signals = CardSignals(context, serviceProfile)
    val webSession = lazy { pageSession(serviceProfile) }

    fun close() {
        scope.cancel()
        viewModelStore.clear()
    }
}

internal fun webProfileName(space: LocalSpace, identity: SquareIdentity): String {
    val role = if (identity.accountId == null) "guest" else "account"
    return "carddock_${role}_${space.id.ifEmpty { "original" }}"
}

/** 独立窗口只服务打开它的空间。退出、换号和系统重建时均不能退回旧版默认文件。 */
internal fun ComponentActivity.bindWorkspace(): DockWorkspace? {
    val container = (application as CardDockApplication).container
    val owner = container.workspace
    if (owner == null || owner.identity != container.square.state.value) {
        finish()
        return null
    }
    lifecycleScope.launch {
        container.entry.first { (it as? DockEntry.Ready)?.workspace !== owner }
        finish()
    }
    return owner
}
