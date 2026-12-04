package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.VisualTransformation
import com.life0423.carddock.R
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.data.SquareClient
import com.life0423.carddock.data.SquareEntry
import com.life0423.carddock.data.SquarePublication
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 共用账号与广场的请求状态。用户可以看到失败原因并重试。 */
@Composable
internal fun squareAction(): Triple<Boolean, String?, (suspend () -> Unit) -> Unit> {
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    return Triple(busy, message) { action ->
        if (!busy) {
            busy = true
            message = null
            scope.launch {
                try { action() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { message = e.localizedMessage ?: "服务连接失败，请重试" }
                finally { busy = false }
            }
        }
    }
}

/** 三个入口共用账号表单。认证成功后回到来源页，由来源页接续原操作。 */
@Composable
internal fun SquareAccount(client: SquareClient, onSignedIn: (() -> Unit)? = null, back: () -> Unit) {
    val identity by client.state.collectAsState()
    var name by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    val (busy, error, act) = squareAction()
    LaunchedEffect(client) { act { client.restore() } }
    BackHandler(onBack = back)
    val ready = !busy && name.isNotBlank() && password.isNotEmpty()
    val submit: (Boolean) -> Unit = { register ->
        act { client.signIn(name, password, register); password = ""; (onSignedIn ?: back)() }
    }
    val fieldShape = RoundedCornerShape(14.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = DockColors.Surface,
        focusedContainerColor = DockColors.Surface)
    LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            OutlinedIconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text(if (identity.accountId == null) "登录卡坞" else "卡坞账号",
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
        }
        if (identity.accountId == null) {
            item { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("账号") },
                shape = fieldShape, colors = fieldColors, enabled = !busy,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().testTag("square_name")) }
            item { OutlinedTextField(password, { password = it }, singleLine = true, label = { Text("密码") },
                shape = fieldShape, colors = fieldColors, enabled = !busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (ready) submit(false) }),
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { IconToggleButton(visible, { visible = it }) {
                    Icon(painterResource(R.drawable.ic_show_password), if (visible) "隐藏密码" else "显示密码")
                } }, modifier = Modifier.fillMaxWidth().testTag("square_password")) }
            item { WorkflowButton("登录", { submit(false) }, Modifier.fillMaxWidth().padding(top = 10.dp), primary = true, enabled = ready) }
            item { WorkflowButton("注册账号", { submit(true) }, Modifier.fillMaxWidth(), enabled = ready) }
        } else {
            item { Text("当前账号 · ${identity.accountName}") }
            item { WorkflowButton("退出登录", { act { client.signOut(); back() } }, Modifier.fillMaxWidth(), enabled = !busy) }
            item { WorkflowButton("注销账号", { delete = true }, Modifier.fillMaxWidth(), enabled = !busy, destructive = true) }
        }
        if (busy) item { LinearProgressIndicator() }
        if (error != null) item { Text(error, color = MaterialTheme.colorScheme.error) }
    }
    if (delete) AlertDialog(onDismissRequest = { delete = false; password = "" },
        title = { Text("永久注销账号？") }, text = { Column {
            Text("将删除此账号、已发布模板和关联的云端数据。输入当前密码确认。")
            OutlinedTextField(password, { password = it }, singleLine = true, label = { Text("当前密码") },
                visualTransformation = PasswordVisualTransformation())
        } }, confirmButton = { WorkflowButton("确认注销", { val confirmed = password; password = ""; delete = false
            act { client.signOut(confirmed); back() } }, enabled = password.isNotBlank(), destructive = true) },
        dismissButton = { WorkflowButton("保留账号", { delete = false; password = "" }) })
}

@Composable
internal fun SquareMarket(client: SquareClient, catalog: List<TemplateDefinition>, cards: List<CardRecord>,
    use: (TemplateDefinition) -> Unit, back: () -> Unit) {
    val identity by client.state.collectAsState()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var popular by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var entries by remember(submitted, popular) { mutableStateOf(emptyList<SquareEntry>()) }
    var sessionRestored by remember(client) { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var libraryRevision by remember { mutableIntStateOf(0) }
    val favorites = remember(identity, libraryRevision) { client.favorites() }
    val downloads = remember(identity, libraryRevision) { client.downloads() }

    LaunchedEffect(client, page == 0, submitted, popular, refresh) {
        loading = true
        loadError = null
        try {
            client.restore()
            sessionRestored = true
            if (page == 0) entries = client.search(submitted, popular)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { loadError = e.localizedMessage ?: "广场加载失败" }
        finally { loading = false }
    }

    // 只保存登录来源和模板 ID；返回时按当前版本继续，取消时清空这次意图。
    var destination by rememberSaveable { mutableStateOf<MarketDestination?>(null) }
    var targetId by rememberSaveable { mutableStateOf<String?>(null) }
    var previousOwner by rememberSaveable { mutableStateOf<String?>(null) }
    var draftOwner by rememberSaveable { mutableStateOf<String?>(null) }
    val draft = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var removing by remember { mutableStateOf<SquareEntry?>(null) }
    var problem by remember { mutableStateOf<MarketProblem?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun closeDraft() {
        draftOwner = null
        draft.removeState("publish")
    }
    fun clearLogin() {
        destination = null
        targetId = null
        previousOwner = null
    }
    fun login(next: MarketDestination, id: String? = null, owner: String? = null) {
        destination = next
        targetId = id
        previousOwner = owner
    }

    // 请求失败时重试原操作。401 需要重新登录；发布与下架仍由用户重新确认。
    fun request(next: MarketDestination, id: String? = null, operation: suspend () -> Unit) {
        if (busy) return
        val owner = client.state.value.accountId
        busy = true
        scope.launch {
            try { operation() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val status = (e as? com.life0423.carddock.data.SquareHttpException)?.status
                problem = when (status) {
                    401 -> MarketProblem("登录已失效，请重新登录。", "重新登录") { login(next, id, owner) }
                    404 -> MarketProblem(e.localizedMessage ?: "找不到此模板", "刷新广场") { page = 0; refresh++ }
                    else -> MarketProblem(e.localizedMessage ?: "服务连接失败，请重试", "重试") {
                        request(next, id, operation)
                    }
                }
            } finally { busy = false }
        }
    }

    fun open(next: MarketDestination, id: String? = null, entry: SquareEntry? = null) {
        if (client.state.value.accountId == null) {
            login(next, id)
            return
        }
        when (next) {
            MarketDestination.Browse -> page = 0
            MarketDestination.Favorites -> page = 1
            MarketDestination.Downloads -> page = 2
            MarketDestination.Publish -> draftOwner = client.state.value.accountId
            MarketDestination.Favorite, MarketDestination.Download -> request(next, id) {
                val current = entry ?: client.listing(requireNotNull(id))
                when (next) {
                    MarketDestination.Favorite -> {
                        // 访客点星后，登录账号可能已收藏过该模板。
                        if (entry != null || client.favorites().none { it.id == current.id }) {
                            client.toggleFavorite(current)
                        }
                        libraryRevision++
                        entries = entries.map { if (it.id == current.id) current else it }
                    }
                    else -> {
                        val latest = client.download(current)
                        libraryRevision++
                        entries = entries.map { if (it.id == latest.id) latest else it }
                        use(latest.template(catalog) ?: error("当前版本不支持此能力"))
                    }
                }
            }
        }
    }

    fun resumeLogin() {
        val next = destination ?: return
        val owner = client.state.value.accountId ?: return
        val id = targetId
        val sameOwner = previousOwner == null || previousOwner == owner
        clearLogin()
        if (sameOwner) open(next, id) else closeDraft()
    }
    // 底栏的「我的」也能改变会话：恢复页面后先核对草稿归属，再接续访客或同账号的登录意图。
    val signedIn = identity.accountId
    LaunchedEffect(sessionRestored, signedIn, destination, draftOwner, busy, problem) {
        if (!sessionRestored || busy) return@LaunchedEffect
        val owner = client.state.value.accountId
        if (draftOwner != null && draftOwner != owner &&
            (owner != null || (destination == null && problem == null))) {
            closeDraft()
        }
        if (owner != null) resumeLogin()
    }
    if (destination != null) {
        if (signedIn == null) SquareAccount(client, onSignedIn = ::resumeLogin) {
            clearLogin()
            closeDraft()
        }
        return
    }
    BackHandler(onBack = back)
    val shown = when (page) {
        1, 2 -> (if (page == 1) favorites else downloads).filter {
            it.title.contains(submitted, ignoreCase = true) || it.description.contains(submitted, ignoreCase = true)
        }
        else -> entries
    }

    LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回卡片模板") } }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("模板广场", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                WorkflowButton("发布模板", { open(MarketDestination.Publish) }, enabled = !busy)
            }
        }
        item {
            val focus = LocalFocusManager.current
            val search = { submitted = query.trim(); refresh++; focus.clearFocus() }
            OutlinedTextField(query, { query = it.take(80) }, singleLine = true, placeholder = { Text("搜索模板") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = DockColors.Raised,
                    unfocusedContainerColor = DockColors.Raised),
                leadingIcon = { IconButton(search) { Icon(Icons.Rounded.Search, "搜索") } })
        }
        item {
            TabRow(selectedTabIndex = page, containerColor = Color.Transparent, contentColor = DockColors.Mint) {
                listOf("广场", "收藏", "已下载").forEachIndexed { index, label ->
                    Tab(selected = page == index, enabled = !busy, onClick = {
                        when (index) {
                            0 -> page = 0
                            1 -> open(MarketDestination.Favorites)
                            2 -> open(MarketDestination.Downloads)
                        }
                    }, text = { Text(label) })
                }
            }
        }
        if (page == 0) item {
            var menu by remember { mutableStateOf(false) }
            Box {
                OutlinedButton({ menu = true }, shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DockColors.Outline),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = DockColors.Raised)) {
                    Text(if (popular) "下载排行" else "最新")
                    Icon(Icons.Rounded.KeyboardArrowDown, "排序", Modifier.size(18.dp))
                }
                DropdownMenu(menu, { menu = false }) {
                    listOf("最新", "下载排行").forEachIndexed { index, label ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; popular = index == 1 })
                    }
                }
            }
        }
        if (busy || (page == 0 && loading)) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (page == 0 && loadError != null) {
            item { MarketEmpty(DockIcons.Layers, loadError.orEmpty(), "重试") { refresh++ } }
        } else if (shown.isEmpty() && (page != 0 || !loading)) {
            item {
                when {
                    page != 0 && identity.accountId == null -> MarketEmpty(DockIcons.PersonOutline,
                        if (page == 1) "登录后查看收藏" else "登录后查看已下载模板", "登录卡坞") {
                        open(if (page == 1) MarketDestination.Favorites else MarketDestination.Downloads)
                    }
                    submitted.isNotEmpty() -> MarketEmpty(Icons.Rounded.Search, "没有匹配的模板", "清除搜索") {
                        query = ""; submitted = ""
                    }
                    page == 1 -> MarketEmpty(DockIcons.Layers, "尚未收藏模板", "浏览广场") { page = 0 }
                    page == 2 -> MarketEmpty(DockIcons.Folder, "尚未下载模板", "浏览广场") { page = 0 }
                    else -> MarketEmpty(DockIcons.Layers, "还没有公开模板", "发布模板") { open(MarketDestination.Publish) }
                }
            }
        }
        items(shown, key = { it.id }) { entry ->
            val candidate = entry.template(catalog)
            MarketCard(entry, catalog.firstOrNull { it.id == entry.capability }, candidate,
                saved = favorites.any { it.id == entry.id }, downloaded = page == 2, busy = busy,
                favorite = { open(MarketDestination.Favorite, entry.id, entry) },
                tryTemplate = {
                    if (page == 2 && candidate != null) use(candidate)
                    else open(MarketDestination.Download, entry.id, entry)
                },
                unpublish = if (page == 0 && identity.accountName == entry.author) ({ removing = entry }) else null)
        }
    }
    if (draftOwner != null && draftOwner == signedIn) draft.SaveableStateProvider("publish") {
        SquarePublish(cards, catalog, busy, onClose = ::closeDraft) { card, publication, title, description, version ->
            request(MarketDestination.Publish) {
                client.publish(card.id, title, description, publication, version)
                closeDraft()
                query = ""; submitted = ""; page = 0; refresh++
            }
        }
    }
    removing?.let { item ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("下架「${item.title}」？") },
            text = { Text("下架后，其他人无法再下载，已下载的副本继续保留。") },
            confirmButton = { WorkflowButton("确认下架", {
                removing = null
                request(MarketDestination.Browse) { client.unpublish(item); refresh++ }
            }, destructive = true) },
            dismissButton = { WorkflowButton("取消", { removing = null }) })
    }
    problem?.let { issue ->
        AlertDialog(onDismissRequest = { problem = null }, title = { Text("操作未完成") }, text = { Text(issue.message) },
            confirmButton = { WorkflowButton(issue.label, { problem = null; issue.retry() }, primary = true) },
            dismissButton = { WorkflowButton("取消", { problem = null }) })
    }
}

/** 登录成功后返回的广场位置，模板动作另存公共条目 ID。 */
private enum class MarketDestination { Browse, Favorites, Downloads, Favorite, Download, Publish }
private data class MarketProblem(val message: String, val label: String, val retry: () -> Unit)

/** 展示一份公共模板的来源与字段。已下载页将主操作替换为本机试运行。 */
@Composable
private fun MarketCard(entry: SquareEntry, base: TemplateDefinition?, candidate: TemplateDefinition?,
    saved: Boolean, downloaded: Boolean, busy: Boolean, favorite: () -> Unit, tryTemplate: () -> Unit,
    unpublish: (() -> Unit)?) {
    val source = when (val id = base?.rule?.sourceId) {
        CAINIAO_PACKAGE -> "菜鸟"
        FANQIE_PACKAGE -> "番茄小说"
        LUNCH_SOURCE, MEITUAN_PACKAGE -> "美团外卖"
        else -> if (id?.startsWith("demo.") == true) "模拟设备 · 演示" else base?.title ?: entry.capability
    }
    val fields = candidate?.rule?.steps?.filterIsInstance<RuleStep.ReadField>().orEmpty()
    Surface(color = DockColors.Surface, shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, DockColors.Outline), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KindIcon(base?.kind)
                Column(Modifier.weight(1f)) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(source, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                }
                if (unpublish != null) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton({ menu = true }, enabled = !busy) { Icon(DockIcons.MoreHoriz, "${entry.title}的更多操作") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("下架", color = DockColors.Error) }, onClick = {
                                menu = false; unpublish()
                            })
                        }
                    }
                }
                IconToggleButton(checked = saved, onCheckedChange = { favorite() }, enabled = !busy) {
                    val label = if (saved) "取消收藏" else "收藏"
                    Text(if (saved) "★" else "☆", modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "${label}「${entry.title}」"
                    }, style = MaterialTheme.typography.headlineSmall, color = if (saved) DockColors.Mint else DockColors.Muted)
                }
            }
            if (fields.isNotEmpty()) Text(fields.take(3).joinToString(" · ") { it.label } +
                if (fields.size > 3) " 等 ${fields.size} 项" else "", style = MaterialTheme.typography.bodySmall)
            if (entry.description.isNotBlank() && entry.description != base?.description) {
                Text(entry.description, style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("作者 ${entry.author} · 第 ${entry.version} 版", style = MaterialTheme.typography.labelMedium)
                    Text("${entry.downloads} 次下载", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                }
                if (candidate == null) Text("当前版本不支持此能力", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                else WorkflowButton(if (downloaded) "试运行" else "下载试用", tryTemplate, primary = true, enabled = !busy)
            }
        }
    }
}

@Composable
private fun MarketEmpty(icon: ImageVector, title: String, actionLabel: String, action: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = DockColors.Surface,
        border = BorderStroke(1.dp, DockColors.Outline)) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = DockColors.Raised) {
                Icon(icon, null, Modifier.padding(12.dp).size(24.dp), tint = DockColors.Mint)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            WorkflowButton(actionLabel, action, primary = true)
        }
    }
}

@Composable
private fun SquarePublish(cards: List<CardRecord>, catalog: List<TemplateDefinition>, busy: Boolean, onClose: () -> Unit,
    publish: (CardRecord, SquarePublication, String, String, Int) -> Unit) {
    val candidates = cards.mapNotNull { card ->
        val rule = card.rule ?: return@mapNotNull null
        if (card.snapshot == null) return@mapNotNull null
        SquarePublication.from(rule, catalog)?.let { card to it }
    }
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var version by rememberSaveable { mutableStateOf("1") }
    val chosen = candidates.firstOrNull { it.first.id == id }
    var showMappings by rememberSaveable(id) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { if (!busy) onClose() },
        title = { Text(if (chosen == null) "选择要发布的卡片" else "发布预览", fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (chosen == null) {
                    if (candidates.isEmpty()) item { Text("先试运行并保存一张支持公开分享的任务卡。", color = DockColors.Muted) }
                    items(candidates, key = { it.first.id }) { (card, publication) ->
                        Surface(onClick = {
                            id = card.id; title = card.title; description = publication.base.description; version = "1"
                        }, shape = RoundedCornerShape(12.dp), color = DockColors.Surface, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KindIcon(publication.base.kind)
                                Column {
                                    Text(card.title, fontWeight = FontWeight.SemiBold)
                                    Text(publication.fields.take(3).joinToString(" · ") { it.label }, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KindIcon(chosen.second.base.kind)
                            Column(Modifier.weight(1f)) {
                                Text(chosen.first.title, fontWeight = FontWeight.Bold)
                            }
                            WorkflowButton("更换", { id = null }, enabled = !busy)
                        }
                    }
                    item { OutlinedTextField(title, { title = it.take(40) }, enabled = !busy, label = { Text("公开名称") },
                        singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(description, { description = it.take(160) }, enabled = !busy, label = { Text("公开说明") },
                        maxLines = 4, modifier = Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(version, { version = it }, enabled = !busy, singleLine = true, label = { Text("发布版本") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()) }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("公开字段", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            WorkflowButton(if (showMappings) "收起映射" else "字段映射", { showMappings = !showMappings })
                        }
                    }
                    items(chosen.second.fields) { field ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(field.label, style = MaterialTheme.typography.bodyMedium)
                                if (showMappings) Text("${field.key} → ${field.output}", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                            }
                            Text(if (field.required) "必填" else "选填", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    item { Text("运行结果和账号凭据保存在本机。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted) }
                }
            }
        },
        confirmButton = { if (chosen != null) WorkflowButton(if (busy) "发布中…" else "确认发布", {
            publish(chosen.first, chosen.second, title.trim(), description.trim(), version.toInt())
        }, primary = true, enabled = !busy && title.isNotBlank() && (version.toIntOrNull() ?: 0) > 0) },
        dismissButton = { WorkflowButton("关闭", onClose, enabled = !busy) })
}
