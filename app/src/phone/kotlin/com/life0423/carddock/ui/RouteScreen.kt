package com.life0423.carddock.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockCheckCircle
import com.life0423.carddock.ui.theme.DockDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.wangzan101.mika.core.agent.LearnGate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.life0423.carddock.ui.theme.DockColors
import com.wangzan101.mika.core.agent.TaskState
import com.wangzan101.mika.core.remote.RemoteTask
import com.wangzan101.mika.core.remote.RemoteTaskService
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoute.Phase
import com.wangzan101.mika.task.DockRoutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

internal fun Context.openRoutes(id: String? = null, askParameters: Boolean = false) = startActivity(
    Intent(this, MikaTasksActivity::class.java).putExtra("routeId", id).putExtra("askParameters", askParameters).apply {
        if (this@openRoutes !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    })

/** 订阅同一条后台记录；用户回到空间、模板或结果页时看到相同状态。 */
@Composable internal fun rememberedRoutes(reconcileBusy: Boolean = true): List<DockRoute> {
    val context = LocalContext.current
    val store = remember { DockRoutes(context) }
    var rows by remember { mutableStateOf(store.all()) }
    DisposableEffect(store) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> rows = store.all() }
        store.prefs.registerOnSharedPreferenceChangeListener(listener)
        rows = store.all()
        onDispose { store.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val pending = rows.filter { it.busy }.map { it.taskId }.sorted()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(store, pending, reconcileBusy, lifecycle) {
        if (reconcileBusy && pending.isNotEmpty()) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                val active = withContext(Dispatchers.IO) { store.reconcileBusy(pending) }
                if (active) delay(1000)
            } while (active)
        }
    }
    return rows.sortedByDescending { maxOf(it.resultAt, it.sampleAt) }
}

private fun DockRoute.status() = if (stopping) "正在停止" else when (phase) {
    Phase.Draft -> "待试查"
    Phase.Stopped -> "已停止"
    Phase.Trial -> "正在后台试查"
    Phase.Scope -> "待确认查询范围"
    Phase.Checking -> "正在独立验证路线"
    Phase.Ready -> when {
        isTemplate -> "已验证"
        saved && resultAt > 0 -> "本次查询完成"
        saved -> "待运行"
        else -> "路线验证通过"
    }
    Phase.Running -> if (openPageOnRun) "正在定位，随后打开目标页" else "Mika 正在重新查询"
    Phase.Failed -> "本次未完成"
}

/** 成功和未完成同时用文字与底色区分；状态由服务回执驱动。 */
@Composable private fun RouteStatus(row: DockRoute, compact: Boolean = false) {
    val color = when (row.phase) {
        Phase.Ready -> DockColors.Success
        Phase.Failed -> DockColors.Error
        else -> DockColors.Amber
    }
    Surface(color = color.copy(alpha = .10f), shape = RoundedCornerShape(8.dp)) {
        val label = if (!compact) row.status() else if (row.stopping) "停止中" else when (row.phase) {
            Phase.Draft -> "待试查"
            Phase.Trial -> "试查中"
            Phase.Scope -> "待确认"
            Phase.Checking -> "验证中"
            Phase.Ready -> if (row.isTemplate) "已保存" else "复验通过"
            Phase.Running -> "查询中"
            Phase.Stopped -> "已停止"
            Phase.Failed -> "未完成"
        }
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = color,
            style = MaterialTheme.typography.labelLarge)
    }
}

/** 详情页中的返回操作指向对应实体。 */
internal val DockRoute.detailBackLabel: String
    get() = when {
        isTemplate -> "返回模板"
        isCard -> "返回卡片"
        else -> "返回草稿"
    }

private val quotedPageTitle = Regex("""当前页(?:面)?标题\s*[为是：:]?\s*[「“"]([^」”"\n]+)[」”"]""")
private val legacyDivergedPattern = Regex("""^(第\s*\d+\s*步)未匹配。\s*预期：.*?当前页面：\s*([^。（:\s]+)""", RegexOption.DOT_MATCHES_ALL)
private val currentPagePkgPattern = Regex("""（?当前页面：\s*([a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+)）?""")

/**
 * 将底层回放断点中的工具函数名、英文断言和包名收敛为用户可读文案；
 * 对已落盘的旧回执（含 phone_tap 与包名）同样在展示入口转换。
 */
internal fun readableRouteIssue(context: Context?, raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    fun appLabel(pkg: String): String? {
        if (pkg == "无法读取" || pkg == "未知应用" || pkg == "unknown") return null
        val pm = context?.packageManager ?: return pkg.takeIf { '.' !in it }
        return try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            null
        }
    }
    legacyDivergedPattern.find(trimmed)?.let { match ->
        val step = match.groupValues[1]
        val app = appLabel(match.groupValues[2])
        val where = if (!app.isNullOrBlank()) "（当前停留在「$app」）" else ""
        return "${step}页面与上次记录不一致$where，未能自动完成核验。"
    }
    currentPagePkgPattern.find(trimmed)?.let { match ->
        val pkg = match.groupValues[1]
        val app = appLabel(pkg)
        val hasParens = match.value.startsWith("（") && match.value.endsWith("）")
        val replacement = when {
            !app.isNullOrBlank() && hasParens -> "（当前停留在「$app」）"
            !app.isNullOrBlank() -> "当前停留在「$app」"
            else -> ""
        }
        return trimmed.replaceFirst(match.value, replacement)
    }
    return trimmed.replace("（个人页面内容已隐藏）", "")
}

/** 返回路线最近结果的一行摘要；避免与右侧状态胶囊重复表达同一状态。 */
internal fun DockRoute.catalogSummary(context: Context? = null): String {
    if (phase == Phase.Failed) {
        if (issue.contains("没有能用的主模型")) return "缺少可用模型"
        val clean = readableRouteIssue(context, issue)
        return clean.lineSequence().firstOrNull { it.isNotBlank() }?.substringBefore('。')?.ifBlank { null } ?: "查看未完成原因"
    }
    if (phase != Phase.Ready) return when (phase) {
        Phase.Draft -> "打开后继续试查"
        Phase.Scope -> {
            val pkg = sourcePackage ?: route?.packages?.lastOrNull()
            val appName = pkg?.let { p ->
                context?.packageManager?.let { pm ->
                    runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrNull()
                }
            }
            when {
                !appName.isNullOrBlank() && sampleAt > 0 -> "$appName · ${formatTimestamp(sampleAt)}"
                !appName.isNullOrBlank() -> appName
                sampleAt > 0 -> formatTimestamp(sampleAt)
                else -> "已读取首次结果"
            }
        }
        Phase.Stopped -> "可在详情中继续"
        else -> "查看执行进度"
    }
    price?.let { return it.display }
    val text = result.ifBlank { sample.takeIf { sampleVerified }.orEmpty() }
    if (demand().contains("标签") || demand().contains("页签")) {
        quotedPageTitle.find(text)?.let { return "当前标签 · ${it.groupValues[1]}" }
    }
    return text.lineSequence().map { it.replace("**", "").trim().trimStart('#', '-', '•', ' ') }
        .firstOrNull { it.isNotBlank() && !it.contains("包名") && !it.startsWith("本次结果") }
        ?: if (text.isBlank()) "打开查看路线" else "查看已核验结果"
}

/** 模板页整行只打开详情，三点菜单处理对应路线的管理操作。 */
@Composable internal fun RouteTicket(row: DockRoute) {
    val context = LocalContext.current
    val store = remember { DockRoutes(context) }
    var editing by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    if (editing) RouteParameters(row, true, { editing = false }) { values, ask ->
        store.configure(row.id, values, ask)
        editing = false
    }
    if (removing) RouteRemoval(row, { removing = false }) {
        removing = false
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { store.stop(row.id, delete = true, expectedTaskId = row.taskId) } }
                .onFailure { problem = it.localizedMessage.orEmpty() }
        }
    }
    val title = row.demand()
    val open = { context.openRoutes(id = row.id) }
    val isDraft = row.phase == Phase.Draft && !row.saved
    val more: @Composable () -> Unit = {
        Box {
            IconButton({ menu = true }, modifier = Modifier.size(if (isDraft) 40.dp else 48.dp)) {
                Icon(androidx.compose.material.icons.Icons.Rounded.MoreVert, "${title}的更多操作")
            }
            DropdownMenu(menu, { menu = false }) {
                if (row.taskId.isNotEmpty()) DropdownMenuItem(text = { Text("查看执行过程") }, onClick = {
                    menu = false
                    context.openTaskDetail(row.taskId, if (row.isTemplate) "返回模板库" else "返回模板草稿", row.id)
                })
                if (row.saved && !row.busy && row.slots.isNotEmpty()) DropdownMenuItem(text = { Text("编辑参数") },
                    onClick = { menu = false; editing = true })
                if (row.busy && !row.stopping) DropdownMenuItem(text = { Text("取消任务") }, onClick = {
                    menu = false
                    scope.launch { runCatching { withContext(Dispatchers.IO) { store.stop(row.id, expectedTaskId = row.taskId) } }
                        .onFailure { problem = it.localizedMessage.orEmpty() } }
                })
                DropdownMenuItem(text = { Text(if (row.busy) "停止并删除" else if (row.isTemplate) "删除模板" else "删除草稿") },
                    onClick = { menu = false; removing = true })
            }
        }
    }
    TemplateListCard(title, "", open, status = { RouteStatus(row, compact = true) }, trailing = more)
    if (problem.isNotBlank()) Text(problem, color = DockColors.Error)
}

/** 单次确认同时说明停止和删除后果；实例、模板和草稿各自独立。 */
@Composable private fun RouteRemoval(row: DockRoute, dismiss: () -> Unit, confirm: () -> Unit) {
    val type = if (row.isTemplate) "模板" else if (row.isCard) "卡片" else "草稿"
    val consequence = when {
        row.isTemplate -> "删除后，已创建的卡片仍可使用。"
        row.busy -> "本次查询将停止。卡片及其已存结果将被删除。"
        else -> "${type}及其已存结果将被删除。"
    }
    DockDialog(
        onDismissRequest = dismiss,
        title = if (row.busy) "停止查询并删除${type}？" else "删除${type}？",
        message = "「${row.demand()}」\n\n$consequence",
        confirmText = if (row.busy) "停止并删除" else "删除",
        confirmDestructive = true,
        dismissText = "取消",
        onDismiss = dismiss,
        onConfirm = confirm,
    )
}

@Composable internal fun RouteScreen(tasks: RemoteTaskService, initialId: String?, askParameters: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val store = remember { DockRoutes(context) }
    val routeActions = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var id by rememberSaveable { mutableStateOf(initialId) }
    var goal by rememberSaveable { mutableStateOf("") }
    val rows = rememberedRoutes(reconcileBusy = false)
    val row = rows.find { it.id == id }
    val chooseIdentityScope = row?.phase == Phase.Scope && row.cardIntent != com.wangzan101.mika.core.agent.DockCardIntent.IdentityPage && row.identityPageOnlySample && !LearnGate.identityArrivalOnly(row.goal)
    var scopeText by rememberSaveable(id, row?.sampleAt) { mutableStateOf(
        row?.scope?.takeIf { it.isNotBlank() }
            ?: row?.price?.let { "核对${it.key.product}，已选规格${it.key.variant}的${it.key.label}，每次读取当时的价格。" }
            ?: row?.sample?.lineSequence()?.lastOrNull { it.trimStart('*', ' ').startsWith("复查规则：") }
                ?.substringAfter("复查规则：")?.trim(' ', '*')?.take(800)?.takeIf { it.isNotBlank() }
            ?: if (row?.route?.packages?.contains("com.cainiao.wireless") == true && row.goal.contains("淘宝"))
                "在菜鸟待取件页查询当前待取包裹及取件码，页面显示暂无待取时报告为空。"
            else row?.goal.orEmpty()) }
    var continuing by rememberSaveable(id) { mutableStateOf(false) }
    var direction by rememberSaveable(id) { mutableStateOf("") }
    var task by remember(row?.taskId) { mutableStateOf<RemoteTask?>(null) }
    var askId by remember(row?.taskId) { mutableStateOf<String?>(null) }
    var reply by rememberSaveable(row?.taskId, askId) { mutableStateOf("") }
    var issue by remember(row?.taskId) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var confirmingStop by rememberSaveable(id) { mutableStateOf(false) }
    var adopting by rememberSaveable(id) { mutableStateOf(false) }
    var editingGoal by rememberSaveable(id) { mutableStateOf(false) }
    var updatedGoal by rememberSaveable(id) { mutableStateOf("") }
    var asking by rememberSaveable { mutableStateOf(askParameters) }
    LaunchedEffect(row?.taskId, row?.busy, lifecycle) {
        val current = row?.takeIf { it.taskId.isNotBlank() } ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                val receipt = withContext(Dispatchers.IO) { runCatching {
                    if (current.busy) store.reconcile(current.taskId) else tasks.get(current.taskId)
                } }
                task = receipt.getOrNull()
                val prompt = (task?.state as? TaskState.WaitingInput)?.prompt
                askId = if (prompt == null) null else (context.applicationContext as com.wangzan101.mika.MikaApp)
                    .taskState.runs.value.firstOrNull { it.mcpExternalId == current.taskId }
                    ?.activeAsk?.takeIf { it.text == prompt }?.askId
                if (receipt.isFailure) issue = "暂时无法读取 Mika 回执"
                if (!current.busy || store.get(current.id)?.busy != true) break
                delay(900)
            } while (true)
        }
    }
    // 已有详情链接丢失时，允许从原始自由任务回执重新导入，避免误开一张空白卡片。
    val missingId = id
    if (row == null && missingId != null) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(close) { Text("返回卡坞") }
            Text("未找到这条路线", style = MaterialTheme.typography.headlineMedium)
            if (missingId.startsWith("free:")) {
                var restoring by remember(missingId) { mutableStateOf(false) }
                Button(enabled = !restoring, onClick = {
                    restoring = true
                    routeActions.launch {
                        try {
                            withContext(Dispatchers.IO) { store.fromFree(tasks.get(missingId.removePrefix("free:"))) }
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: Exception) { issue = e.localizedMessage ?: "无法读取原任务回执。" }
                        finally { restoring = false }
                    }
                }) { Text("从原任务恢复候选模板") }
            }
            if (issue.isNotBlank()) Text(issue, color = DockColors.Error)
        }
        return
    }
    if (row != null && (editing || asking)) RouteParameters(
        row = row,
        edit = editing,
        close = { editing = false; asking = false },
        confirmLabel = when {
            editing -> "保存"
            row.isTemplate -> "创建并运行"
            else -> "开始查询"
        },
    ) { values, ask ->
        if (editing) store.configure(row.id, values, ask)
        else if (row.isTemplate) id = store.createAndRun(row.id, values)
        else store.execute(row.id, values)
        editing = false; asking = false
    }
    if (confirmingStop && row != null && row.busy && !row.stopping) DockDialog(
        onDismissRequest = { confirmingStop = false },
        title = "停止本次查询？",
        message = "保留卡片和已存结果。",
        confirmText = "停止查询",
        dismissText = "取消",
        onDismiss = { confirmingStop = false },
        onConfirm = {
            confirmingStop = false
            routeActions.launch {
                runCatching { withContext(Dispatchers.IO) { store.stop(row.id, expectedTaskId = row.taskId) } }
                    .onFailure { issue = it.localizedMessage.orEmpty() }
            }
        },
    )
    if (removing && row != null) RouteRemoval(row, { removing = false }) {
        removing = false
        routeActions.launch {
            runCatching { withContext(Dispatchers.IO) { store.stop(row.id, delete = true, expectedTaskId = row.taskId) } }
                .onSuccess { close() }.onFailure { issue = it.localizedMessage.orEmpty() }
        }
    }
    if (editingGoal && row != null) DockDialog(
        onDismissRequest = { editingGoal = false },
        title = "修改查询需求",
        confirmText = "保存草稿",
        confirmEnabled = updatedGoal.trim().length in 1..RemoteTaskService.MAX_GOAL,
        dismissText = "取消",
        onDismiss = { editingGoal = false },
        onConfirm = {
            id = store.saveGoal(updatedGoal, row)
            editingGoal = false
        },
    ) {
        OutlinedTextField(
            value = updatedGoal,
            onValueChange = { updatedGoal = it },
            label = { Text("查询需求") },
            minLines = 3,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (adopting && row != null) {
        val template = rows.find { it.id == row.templateId }
        if (template != null) DockDialog(
            onDismissRequest = { adopting = false },
            title = "采用 v${template.version}？",
            message = "新查询目标：${template.demand()}。采用后将使用模板默认参数，并清除这张卡原目标的核验结果。",
            confirmText = "采用新版",
            dismissText = "取消",
            onDismiss = { adopting = false },
            onConfirm = { store.adopt(row.id); adopting = false },
        )
    }

    val liveContent: @Composable (DockRoute) -> Unit = { row ->
        val state = task?.state
        if (row.busy && !row.stopping && (state == null || state == TaskState.Idle ||
            state is TaskState.Running && state.step == 0)) {
            val shell by com.wangzan101.mika.cap.phone.PhoneServices.of(context).shellControl.status.collectAsStateWithLifecycle()
            if (shell == com.wangzan101.mika.core.shell.BuiltinShellStatus.Connecting) Text("正在连接手机助手")
        }
        if (row.busy && !row.stopping) when (state) {
            is TaskState.Running -> {
                val liveNote = (state.narration ?: state.note)
                    .replace("按以往的做法操作", "")
                    .removePrefix("Mika ")
                    .removePrefix("Mika")
                    .trim(' ', '，', '。', '·')
                if (liveNote.isNotBlank()) {
                    Text(liveNote, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                }
            }
            is TaskState.WaitingInput -> {
                val question = askId
                fun respond(value: String) {
                    if (question == null) return
                    routeActions.launch {
                        runCatching { withContext(Dispatchers.IO) { store.answer(row.id, value, row.taskId, question) } }
                            .onSuccess { reply = "" }.onFailure { issue = it.localizedMessage.orEmpty() }
                    }
                }
                Text(state.prompt)
                state.options.orEmpty().forEach { option ->
                    OutlinedButton({ respond(option) }, enabled = question != null) { Text(option) }
                }
                OutlinedTextField(reply, { reply = it }, label = { Text("补充给 Mika") })
                TextButton({ respond(reply) }, enabled = question != null && reply.trim().length in 1..RemoteTaskService.MAX_ANSWER) {
                    Text("发送回复")
                }
            }
            is TaskState.Held -> Text(state.reason.why)
            else -> Unit
        }
    }
    if (row == null) {
        ReviewedNewTrial(goal, { goal = it }, close,
            { id = store.saveGoal(goal) }, { id = store.trial(goal.trim()) })
        return
    }
    val editDemand = { updatedGoal = row.demand(); editingGoal = true }
    val showLog: () -> Unit = { context.openTaskDetail(row.taskId, row.detailBackLabel, row.id) }
    val cancel = {
        routeActions.launch {
            runCatching { withContext(Dispatchers.IO) { store.stop(row.id, expectedTaskId = row.taskId) } }
                .onFailure { issue = it.localizedMessage.orEmpty() }
        }
        Unit
    }
    val save = {
        saving = true
        routeActions.launch {
            try {
                withContext(Dispatchers.IO) { store.save(row.id) }
                close()
            } catch (e: IllegalStateException) {
                issue = e.localizedMessage.orEmpty()
            } finally {
                saving = false
            }
        }
        Unit
    }
    val validate = {
        runCatching { store.confirmScope(row.id, scopeText) }.onFailure { issue = it.localizedMessage.orEmpty() }
        Unit
    }
    val query: () -> Unit = {
        if (row.askEachTime && row.slots.isNotEmpty()) asking = true else store.execute(row.id)
    }

    // 未保存的草稿、试查、范围确认、失败与停止走专用阶段页面；已保存模板与卡片统一进入下方新版通用详情页。
    if (row.sourceChoices.isEmpty() && !row.saved && row.phase == Phase.Draft) {
        ReviewedDraft(row, close, { store.restartTrial(row.id, row.goal) }, editDemand, { removing = true })
        return
    }
    if (row.sourceChoices.isEmpty() && !row.saved && row.phase in setOf(Phase.Trial, Phase.Checking)) {
        ReviewedProgress(row, close, showLog, cancel, { removing = true }) {
            liveContent(row)
            (issue.ifBlank { row.issue }).takeIf(String::isNotBlank)?.let { Text(it, color = DockColors.Error) }
        }
        return
    }
    val reviewingScope = row.phase == Phase.Scope && !chooseIdentityScope && !(row.cardIntent?.price == true && row.price != null)
    if (row.sourceChoices.isEmpty() && !row.saved && (reviewingScope || row.phase == Phase.Ready && row.result.isNotBlank())) {
        ReviewedDecision(row, close, scopeText, { scopeText = it }, validate, saving, save) {
            if (row.taskId.isNotBlank()) ReviewedLink("执行过程", showLog)
            ReviewedActionGroup(row.id) {
                ReviewedActionItem("编辑需求", editDemand)
                if (reviewingScope && scopeText.trim() != row.scope && scopeText.isNotBlank() && scopeText.length <= 800) {
                    ReviewedActionItem("暂存范围", {
                        runCatching { store.saveScopeDraft(row.id, scopeText) }.onFailure { issue = it.localizedMessage.orEmpty() }
                    })
                }
                ReviewedActionItem("补充需求", { continuing = !continuing })
                if (continuing) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(direction, { direction = it }, Modifier.fillMaxWidth(), label = { Text("补充说明") })
                        ReviewedPrimary("补充并重新试查", {
                            runCatching { store.continueExploration(row.id, direction.trim()); continuing = false }
                                .onFailure { issue = it.localizedMessage.orEmpty() }
                        }, Modifier.fillMaxWidth(), enabled = direction.isNotBlank())
                    }
                }
                if (reviewingScope && (row.route != null || task?.state is TaskState.Succeeded)) {
                    ReviewedActionItem("从原记录重新提取", {
                        routeActions.launch {
                            runCatching { withContext(Dispatchers.IO) { store.recoverCandidate(row.id) } }
                                .onFailure { issue = it.localizedMessage.orEmpty() }
                        }
                    })
                }
                ReviewedActionItem("删除草稿", { removing = true }, destructive = true)
            }
            readableRouteIssue(context, issue.ifBlank { row.issue }).takeIf(String::isNotBlank)?.let {
                Text(it, color = DockColors.Error)
            }
        }
        return
    }
    if (row.sourceChoices.isEmpty() && !row.saved && row.phase in setOf(Phase.Failed, Phase.Stopped)) {
        ReviewedFailed(
            row = row,
            errorText = readableRouteIssue(context, issue.ifBlank { row.issue }),
            close = close,
            editDemand = editDemand,
            showLog = showLog.takeIf { row.taskId.isNotBlank() },
            retry = { store.restartTrial(row.id, row.originalGoal ?: row.goal) },
        ) {
            ReviewedActionGroup(row.id) {
                if (row.phase == Phase.Failed && row.route != null) {
                    ReviewedActionItem("重新验证已存路线", {
                        routeActions.launch {
                            runCatching { withContext(Dispatchers.IO) { store.recheck(row.id) } }
                                .onFailure { issue = it.localizedMessage.orEmpty() }
                        }
                    })
                    if (store.alternativeFor(row, rows) != null) {
                        ReviewedActionItem("改用同需求的已存路线", {
                            routeActions.launch {
                                try { withContext(Dispatchers.IO) { store.recheckWithAlternative(row.id) } }
                                catch (e: IllegalStateException) { issue = e.localizedMessage.orEmpty() }
                            }
                        })
                    }
                }
                if (row.phase == Phase.Failed && (row.route != null || task?.state is TaskState.Succeeded)) {
                    ReviewedActionItem("从原记录重新提取", {
                        routeActions.launch {
                            runCatching { withContext(Dispatchers.IO) { store.recoverCandidate(row.id) } }
                                .onFailure { issue = it.localizedMessage.orEmpty() }
                        }
                    })
                }
                ReviewedActionItem("补充需求", { continuing = !continuing })
                if (continuing) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(direction, { direction = it }, Modifier.fillMaxWidth(), label = { Text("补充说明") })
                        ReviewedPrimary("补充并重新试查", {
                            runCatching { store.continueExploration(row.id, direction.trim()); continuing = false }
                                .onFailure { issue = it.localizedMessage.orEmpty() }
                        }, Modifier.fillMaxWidth(), enabled = direction.isNotBlank())
                    }
                }
                ReviewedActionItem("删除草稿", { removing = true }, destructive = true)
            }
        }
        return
    }
    // 所有已保存的个人路线模板与运行卡片统一使用新版通用详情页布局。
    if (row.saved && row.sourceChoices.isEmpty()) {
        val source = row.sourcePackage ?: row.route?.packages?.lastOrNull()
        val shownIssue = readableRouteIssue(context, issue.ifBlank { row.issue })
        val newer = rows.find { it.id == row.templateId && it.isTemplate }
        val hasNewer = row.isCard && !row.busy && newer != null && (newer.version != row.version || newer.route?.id != row.route?.id)
        var moreMenu by remember(row.id) { mutableStateOf(false) }
        val actionRows = buildList {
            if (!row.busy && row.slots.isNotEmpty()) {
                add(RouteMenuRow(Icons.Rounded.Settings, if (row.isTemplate) "编辑默认参数" else "编辑卡片参数") { editing = true })
            }
            if (hasNewer) {
                add(RouteMenuRow(Icons.Rounded.Refresh, "采用新版路线及默认参数") { adopting = true })
            }
            if (!row.busy) {
                add(RouteMenuRow(Icons.Rounded.Edit, "编辑需求草稿", editDemand))
            }
            if (row.taskId.isNotBlank()) {
                add(RouteMenuRow(DockIcons.FileCode, "查看执行过程", showLog))
            }
        }
        ReviewedRoutePage(
            backLabel = if (row.isTemplate) "个人路线" else "空间",
            close = close,
            title = if (row.isTemplate) "模板详情" else "卡片详情",
            trailing = {
                Box {
                    Surface(
                        onClick = { moreMenu = true },
                        shape = CircleShape,
                        color = DockColors.Surface,
                        border = BorderStroke(0.6.dp, DockColors.Outline),
                        modifier = Modifier.size(40.dp).semantics { contentDescription = "更多操作" },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(DockIcons.MoreHoriz, null, Modifier.size(19.dp), tint = DockColors.Text)
                        }
                    }
                    DropdownMenu(
                        expanded = moreMenu,
                        onDismissRequest = { moreMenu = false },
                        shape = RoundedCornerShape(14.dp),
                        containerColor = DockColors.Surface,
                    ) {
                        if (row.isTemplate) {
                            row.previousVersion?.let { previous ->
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp), tint = DockColors.Text) },
                                    text = { Text("恢复上一版定义（v${previous.version}）", color = DockColors.Text) },
                                    onClick = { moreMenu = false; store.restorePrevious(row.id) },
                                )
                                HorizontalDivider(Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = DockColors.Outline)
                            }
                        }
                        val deleteLabel = when {
                            row.busy -> "停止并删除"
                            row.isTemplate -> "删除模板"
                            else -> "删除卡片"
                        }
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = DockColors.Error) },
                            text = { Text(deleteLabel, color = DockColors.Error) },
                            onClick = { moreMenu = false; removing = true },
                        )
                    }
                }
            },
            footer = {
                when {
                    row.busy -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RouteSecondaryButton(
                            label = if (row.stopping) "正在停止" else "停止查询",
                            onClick = { confirmingStop = true },
                            enabled = !row.stopping,
                            modifier = Modifier.widthIn(min = 112.dp),
                        )
                        RoutePrimaryButton(
                            label = "返回空间",
                            onClick = close,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    row.isTemplate -> RoutePrimaryButton(
                        label = "创建并运行",
                        onClick = { asking = true },
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.Add,
                    )
                    else -> RoutePrimaryButton(
                        label = if (row.openPageOnRun) "运行并打开目标页" else "重新查询",
                        onClick = query,
                        modifier = Modifier.fillMaxWidth(),
                        icon = if (row.openPageOnRun) null else Icons.Rounded.Refresh,
                    )
                }
            },
        ) {
            RouteHeroCard(
                row = row,
                issueText = shownIssue,
                liveContent = if (row.busy) ({ liveContent(row) }) else null,
            )
            if (row.result.isNotBlank()) {
                RouteResultCard(
                    key = "${row.id}:${row.resultAt}",
                    title = when {
                        row.isTemplate -> "复验结果"
                        row.phase == Phase.Ready && row.resultGoal == row.demand() -> "本次结果"
                        else -> "上次成功结果"
                    },
                    sourcePackage = source,
                    timestamp = row.resultAt,
                    rawText = row.result,
                    resultGoal = row.resultGoal,
                    currentGoal = row.demand(),
                    scopeNote = row.scope,
                )
            }
            if (row.lastAnswer.isNotBlank()) {
                RouteResultCard(
                    key = "${row.id}:lastAnswer",
                    title = "本次答复 · 未通过复验",
                    sourcePackage = source,
                    timestamp = 0L,
                    rawText = row.lastAnswer,
                )
            }
            RouteActionCard(actionRows)
            if (row.busy && !row.stopping) {
                Text(
                    text = "返回空间后，查询会继续。",
                    modifier = Modifier.padding(horizontal = 4.dp),
                    fontSize = 13.sp,
                    color = DockColors.Muted,
                )
            }
        }
        return
    }

    // 未保存的特殊路线分支（来源选择、身份核验范围、价格口径等），统一沿用单层顶栏。
    val specialTitle = when {
        row.phase == Phase.Draft -> "需求草稿"
        row.busy -> "后台试查"
        else -> "试查结果"
    }
    val footerLabel = when {
        row.busy -> "返回模板草稿"
        row.phase == Phase.Draft -> "开始试查"
        row.phase == Phase.Scope -> "确认并复验"
        row.phase == Phase.Ready -> "保存路线模板"
        row.phase in setOf(Phase.Failed, Phase.Stopped) -> "重新试查"
        else -> "开始查询"
    }
    ReviewedRoutePage(
        backLabel = "个人路线",
        close = close,
        title = specialTitle,
        footer = if (!chooseIdentityScope && row.sourceChoices.isEmpty()) ({
            RoutePrimaryButton(
                label = footerLabel,
                onClick = {
                    when {
                        row.busy -> close()
                        row.phase == Phase.Draft -> store.restartTrial(row.id, row.goal)
                        row.phase == Phase.Scope -> validate()
                        row.phase == Phase.Ready -> save()
                        row.phase in setOf(Phase.Failed, Phase.Stopped) -> store.restartTrial(row.id, row.originalGoal ?: row.goal)
                        else -> query()
                    }
                },
                enabled = !saving && (if (row.phase == Phase.Scope) scopeText.isNotBlank() && scopeText.length <= 800 else true),
                modifier = Modifier.fillMaxWidth(),
            )
        }) else null,
    ) {
        RouteHeroCard(
            row = row,
            issueText = readableRouteIssue(context, issue.ifBlank { row.issue }),
            liveContent = if (row.busy) ({ liveContent(row) }) else null,
        )
        if (row.sourceChoices.isNotEmpty()) {
            DockCardFrame(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("从哪个应用打开官方取件页？", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    row.sourceChoices.forEach { pkg ->
                        val name = reviewedSourceName(pkg)
                        OutlinedButton({ store.chooseSource(row.id, pkg) }, modifier = Modifier.fillMaxWidth()) { Text(name) }
                    }
                }
            }
        }
        if (row.phase == Phase.Scope) row.cardIntent?.let { kind ->
            DockCardFrame(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(kind.summary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    row.price?.let { Text("${it.key.product} · ${it.key.variant} · ${it.key.label} ${it.display}") }
                }
            }
        }
        if (row.sample.isNotBlank()) {
            RouteResultCard(
                key = "${row.id}:sample:${row.sampleAt}",
                title = if (row.sampleVerified) "试查结果 · 已核实" else "试查答复",
                sourcePackage = row.sourcePackage ?: row.route?.packages?.lastOrNull(),
                timestamp = row.sampleAt,
                rawText = row.sample,
            )
        }
        if (row.phase == Phase.Scope) {
            DockCardFrame(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (chooseIdentityScope) {
                        Text("请选择下次运行需要核实的结果。", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        OutlinedButton(
                            onClick = { runCatching { store.confirmScope(row.id, LearnGate.IDENTITY_ARRIVAL_SCOPE) }.onFailure { issue = it.localizedMessage.orEmpty() } },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("只验证打开身份码页") }
                        OutlinedButton(
                            onClick = { runCatching { store.continueExploration(row.id, "请继续核实身份码是否确实展示。") }.onFailure { issue = it.localizedMessage.orEmpty() } },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("继续查明展示") }
                    } else if (row.cardIntent?.price == true && row.price != null) {
                        Text(scopeText, style = MaterialTheme.typography.bodyMedium)
                        TextButton({ continuing = true }) { Text("更换商品、规格或价格口径") }
                    } else {
                        OutlinedTextField(
                            value = scopeText,
                            onValueChange = { scopeText = it },
                            label = { Text("每次运行使用的查询口径") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                        )
                        if (scopeText.trim() != row.scope) {
                            TextButton(
                                onClick = { runCatching { store.saveScopeDraft(row.id, scopeText) }.onFailure { issue = it.localizedMessage.orEmpty() } },
                                enabled = scopeText.isNotBlank() && scopeText.length <= 800,
                            ) { Text("保存口径草稿") }
                        }
                    }
                }
            }
        }
        if (continuing && !row.busy) {
            DockCardFrame(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("补充需求", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(direction, { direction = it }, Modifier.fillMaxWidth(), label = { Text("补充说明") })
                    ReviewedPrimary("补充并重新试查", {
                        runCatching { store.continueExploration(row.id, direction.trim()); continuing = false }
                            .onFailure { issue = it.localizedMessage.orEmpty() }
                    }, Modifier.fillMaxWidth(), enabled = direction.isNotBlank())
                }
            }
        }
        if (!row.busy) {
            ReviewedActionGroup(row.id) {
                ReviewedActionItem("编辑需求草稿", editDemand)
                if (row.phase != Phase.Draft) {
                    ReviewedActionItem("补充需求", { continuing = !continuing })
                }
                if (row.phase in setOf(Phase.Failed, Phase.Scope) && (row.route != null || task?.state is TaskState.Succeeded)) {
                    ReviewedActionItem("从原试查重新提取路线", {
                        routeActions.launch {
                            runCatching { withContext(Dispatchers.IO) { store.recoverCandidate(row.id) } }
                                .onFailure { issue = it.localizedMessage.orEmpty() }
                        }
                    })
                }
                if (row.taskId.isNotEmpty()) ReviewedActionItem("查看执行过程", showLog)
                ReviewedActionItem("删除草稿", { removing = true }, destructive = true)
            }
        }
    }
}

/** 使用路线记录时绑定的槽位；默认沿用卡片参数，可为有槽位的卡片打开每次询问。 */
@Composable internal fun RouteParameters(row: DockRoute, edit: Boolean, close: () -> Unit,
    confirmLabel: String = if (edit) "保存" else "开始查询", submit: (List<String>, Boolean) -> Unit) {
    var values by rememberSaveable(row.id) { mutableStateOf(ArrayList(row.slots)) }
    var ask by remember(row) { mutableStateOf(row.askEachTime) }
    var submitting by remember(row.id, edit) { mutableStateOf(false) }
    DockDialog(
        onDismissRequest = { if (!submitting) close() },
        title = when {
            edit -> if (row.isTemplate) "编辑默认参数" else "编辑卡片参数"
            confirmLabel == "创建并运行" -> "从模板创建卡片"
            else -> "本次查询参数"
        },
        confirmText = confirmLabel,
        confirmEnabled = !submitting && values.none(String::isBlank) && row.demand(values).length <= RemoteTaskService.MAX_GOAL,
        dismissText = "取消",
        onDismiss = { if (!submitting) close() },
        onConfirm = {
            if (!submitting) {
                submitting = true
                try {
                    submit(values.map(String::trim), ask)
                } catch (e: Exception) {
                    submitting = false
                    throw e
                }
            }
        },
    ) {
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(row.demand(values), style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
            if (values.isEmpty()) Text("这条路线使用固定查询参数。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
            values.forEachIndexed { i, v ->
                OutlinedTextField(
                    value = v,
                    onValueChange = { next -> values = ArrayList(values).also { it[i] = next } },
                    label = { Text("参数 " + (i + 1)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (edit && values.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { ask = !ask }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DockCheckCircle(checked = ask)
                    Text("每次执行前询问", style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
                }
            }
        }
    }
}
