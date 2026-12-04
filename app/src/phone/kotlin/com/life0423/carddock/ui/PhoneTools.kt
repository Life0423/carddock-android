package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.runtime.Composable
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import androidx.compose.ui.unit.dp
import com.life0423.carddock.phone.PhoneSettingsActivity

internal val DockButtonShape = RoundedCornerShape(12.dp)

internal object PhoneTools {
    const val available = true
    fun trial(context: Context) = context.openRoutes()
    fun tasks(context: Context) = context.openFreeTask()
    fun vision(context: Context) = context.startActivity(Intent(context, VisionSettingsActivity::class.java))
    fun settings(context: Context) = context.startActivity(Intent(context, PhoneSettingsActivity::class.java))

    /** 仅允许已保存、可执行的个人模板进入建卡选择器。复用路线参数弹窗和首次运行入口。 */
    @Composable fun PublishedTemplates(onCreated: (String) -> Unit) {
        val rows = rememberedRoutes(reconcileBusy = false).filter { it.canCreateSpaceCard }
        if (rows.isEmpty()) return
        val context = LocalContext.current
        val store = remember(context) { DockRoutes(context) }
        var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SpaceHeading("个人路线")
            rows.forEach { row -> key(row.id) {
                TemplateListCard(row.demand(), row.catalogSummary(), { selectedId = row.id })
            } }
        }
        val selected = rows.find { it.id == selectedId }
        if (selected != null) RouteParameters(selected, false, { selectedId = null }, confirmLabel = "创建并运行") { values, _ ->
            if (selectedId == selected.id) {
                selectedId = null
                onCreated(store.createAndRun(selected.id, values))
            }
        }
    }

    @Composable fun Library(focusId: String? = null) {
        val rows = rememberedRoutes().filter { !it.isCard }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in rows.sortedByDescending { it.id == focusId }) key(row.id) { RouteTicket(row) }
        }
    }
}

/** 只有复验完成并发布的路线才可用来实例化空间卡。 */
internal val DockRoute.canCreateSpaceCard: Boolean
    get() = saved && isTemplate && phase == DockRoute.Phase.Ready && route?.disabled == false
