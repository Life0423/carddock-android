package com.life0423.carddock.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.phone.PhoneSettingsActivity
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockEmptyCard
import com.life0423.carddock.ui.theme.DockSheetHeader
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val DockButtonShape = RoundedCornerShape(12.dp)

internal object PhoneTools {
    const val available = true
    fun trial(context: Context) = context.openRoutes()
    /** 首页仅读取当前连接状态，不启动配对。 */
    @Composable fun readyLabel(): String? {
        val status by com.wangzan101.mika.cap.phone.PhoneServices.of(LocalContext.current).shellControl.status.collectAsState()
        return if (status == com.wangzan101.mika.core.shell.BuiltinShellStatus.Running) "已就绪" else null
    }
    fun settings(context: Context) = context.startActivity(Intent(context, PhoneSettingsActivity::class.java))
    fun receipt(context: Context, id: String) = context.openRoutes(id = id)

    /** 模板库可继续草稿；建卡选择器只展示已保存且复验通过的模板。 */
    @Composable fun Library(query: String) {
        val rows = rememberedRoutes().filter { !it.isCard && it.demand().contains(query, ignoreCase = true) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (rows.isEmpty()) item {
                DockEmptyCard(
                    icon = DockIcons.Route,
                    title = if (query.isBlank()) "暂无个人路线" else "没有匹配的路线",
                )
            }
            items(rows, key = { it.id }) { RouteTicket(it) }
        }
    }

    /** 只在参数确认后创建并运行。取消选择或返回原页时没有卡片写入。 */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable fun Picker(dismiss: () -> Unit, onCreated: (String) -> Unit) {
        val templates = rememberedRoutes(reconcileBusy = false).filter { it.canCreateSpaceCard }
        val context = LocalContext.current
        val routes = remember(context) { DockRoutes(context) }
        val scope = rememberCoroutineScope()
        var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }

        ModalBottomSheet(
            onDismissRequest = { if (!saving) dismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = DockColors.Surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(.72f).padding(horizontal = 18.dp)) {
                DockSheetHeader(title = "个人路线", onClose = { if (!saving) dismiss() })
                error?.let { Text(it, color = DockColors.Error, modifier = Modifier.padding(vertical = 8.dp)) }
                LazyColumn(contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (templates.isEmpty()) item {
                        DockEmptyCard(icon = DockIcons.Route, title = "还没有已验证的个人路线")
                    }
                    items(templates, key = { it.id }) { route ->
                        TemplateListCard(reviewedRouteTitle(route.demand()), route.catalogSummary(context), {
                            if (!saving) {
                                error = null
                                selectedId = route.id
                            }
                        }, Modifier.testTag("published_route_${route.id}"))
                    }
                }
            }
        }
        templates.find { it.id == selectedId }?.let { route ->
            RouteParameters(route, edit = false, close = { selectedId = null }, confirmLabel = "创建并运行") { values, _ ->
                if (selectedId != route.id) return@RouteParameters
                selectedId = null
                saving = true
                scope.launch {
                    try {
                        // 确认后由运行库重新检查发布状态，并分配本次卡片与回执 ID。
                        val id = withContext(Dispatchers.IO) { routes.createAndRun(route.id, values) }
                        onCreated(id)
                    } catch (failure: IllegalArgumentException) {
                        error = failure.localizedMessage ?: "路线已更改，请重新选择"
                    } catch (failure: IllegalStateException) {
                        error = failure.localizedMessage ?: "无法创建路线卡"
                    } finally {
                        saving = false
                    }
                }
            }
        }
    }
}

/** 草稿即使有试查样本，也必须独立复验并保存后才进入选择器。 */
internal val DockRoute.canCreateSpaceCard: Boolean
    get() = saved && isTemplate && phase == DockRoute.Phase.Ready && route?.disabled == false

/** 个人路线列表沿用主线卡片的圆角、描边和文字层级。 */
@Composable
internal fun TemplateListCard(title: String, summary: String, onOpen: () -> Unit, modifier: Modifier = Modifier,
    status: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit = {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DockColors.Muted)
    },
) {
    Surface(onClick = onOpen, modifier = modifier.fillMaxWidth(), color = DockColors.Surface,
        contentColor = DockColors.Text, shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(.7.dp, DockColors.Outline)) {
        Row(Modifier.heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = RoundedCornerShape(11.dp),
                color = DockColors.AccentSoft,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(DockIcons.Route, null, tint = DockColors.Accent, modifier = Modifier.size(19.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                status?.invoke()
                if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            trailing()
        }
    }
}
