package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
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
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.ui.theme.DockSelectablePill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 共用账号与广场的请求状态。用户可以看到失败原因并重试。 */
@Composable
private fun squareAction(): Triple<Boolean, String?, (suspend () -> Unit) -> Unit> {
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

@Composable
internal fun SquareAccount(client: SquareClient, back: () -> Unit) {
    val identity by client.state.collectAsState()
    var endpoint by rememberSaveable { mutableStateOf(identity.endpoint) }
    var name by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var delete by remember { mutableStateOf(false) }
    val (busy, error, act) = squareAction()
    LaunchedEffect(client) { act { client.restore() } }
    BackHandler(onBack = back)
    var editingServer by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = editingServer && !busy) { endpoint = identity.endpoint; editingServer = false }
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                onClick = back,
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = DockColors.Surface,
                border = BorderStroke(0.6.dp, DockColors.Outline),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(18.dp), tint = DockColors.Text)
                }
            }
            Text(when { identity.endpoint.isBlank() -> "连接服务器"; editingServer -> "更换服务器"; identity.accountId == null -> "登录"; else -> "账号" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
        }
        LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (!editingServer && identity.endpoint.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(identity.endpoint, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                TextButton({ endpoint = identity.endpoint; editingServer = true }, enabled = !busy) { Text("更换") }
                            }
                        } else {
                            SettingsField("服务器地址", endpoint, { endpoint = it }, "square_endpoint",
                                KeyboardType.Uri, !busy, hint = "https://")
                            if (identity.endpoint.isBlank()) Text("连接后可登录账号，浏览模板广场。", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                            if (editingServer && identity.accountId != null) Text("更换服务器后需要重新登录",
                                style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                            Button({
                                focus.clearFocus()
                                act {
                                    client.configure(endpoint)
                                    editingServer = false
                                    endpoint = client.state.value.endpoint
                                    password = ""
                                }
                            }, enabled = !busy && endpoint.isNotBlank(), shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (identity.endpoint.isBlank()) "保存并继续" else "保存地址", fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
            }
            if (identity.endpoint.isNotBlank() && !editingServer) item {
                DockCardFrame(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (identity.accountId == null) {
                            SettingsField("用户名", name, { name = it }, "square_name", KeyboardType.Text, !busy)
                            SettingsField("密码", password, { password = it }, "square_password", KeyboardType.Password, !busy)
                            val ready = !busy && name.isNotBlank() && password.isNotEmpty()
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button({ focus.clearFocus(); act { client.signIn(name, password, false); password = "" } },
                                    enabled = ready, shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("登录", fontWeight = FontWeight.SemiBold) }
                                OutlinedButton({ focus.clearFocus(); act { client.signIn(name, password, true); password = "" } },
                                    enabled = ready, shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("注册", color = DockColors.Text) }
                            }
                        } else {
                            Text(identity.accountName.orEmpty(), style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold)
                            OutlinedButton({ act { client.signOut() } }, enabled = !busy, shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.8.dp, DockColors.OutlineStrong)) { Text("退出登录", color = DockColors.Text) }
                            TextButton({ delete = true }, enabled = !busy) { Text("注销账号", color = DockColors.Error) }
                        }
                    }
                }
            }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (error != null) item { Text(error, color = DockColors.Error) }
        }
    }
    if (delete) DockDialog(
        onDismissRequest = { delete = false; password = "" },
        title = "永久注销账号？",
        message = "将删除此账号、已发布模板和关联的云端数据。输入当前密码确认。",
        confirmText = "确认注销",
        confirmEnabled = password.isNotBlank(),
        confirmDestructive = true,
        dismissText = "保留账号",
        onDismiss = { delete = false; password = "" },
        onConfirm = {
            val confirmed = password
            password = ""
            delete = false
            act { client.signOut(confirmed) }
        },
    ) {
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            singleLine = true,
            label = { Text("当前密码") },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = DockColors.SurfaceSubtle,
                focusedContainerColor = DockColors.Surface,
                unfocusedBorderColor = DockColors.Outline,
                focusedBorderColor = DockColors.Text,
            ),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun SquareMarket(client: SquareClient, catalog: List<TemplateDefinition>, cards: List<CardRecord>,
    use: (TemplateDefinition) -> Unit, back: () -> Unit) {
    val identity by client.state.collectAsState()
    var account by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    if (account) { SquareAccount(client) { account = false }; return }
    BackHandler(onBack = back)
    var entries by remember(identity.endpoint) { mutableStateOf(emptyList<SquareEntry>()) }
    var favorites by remember(identity, account) { mutableStateOf(client.favorites()) }
    var downloads by remember(identity, account) { mutableStateOf(client.downloads()) }
    var publishing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<SquareEntry?>(null) }
    val (busy, error, act) = squareAction()
    LaunchedEffect(client, identity.endpoint) {
        act { client.restore(); if (identity.endpoint.isNotBlank()) entries = client.search(query) }
    }
    val shown = when (page) { 1 -> favorites; 2 -> downloads; else -> entries }
    val browse = { page = 0 }
    val needsServer = identity.endpoint.isBlank()
    val openCatalog = { if (needsServer && page == 0) account = true else browse() }
    val search = { act { entries = client.search(query) } }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(DockColors.Background).statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = back,
                    modifier = Modifier.size(36.dp),
                    shape = CircleShape,
                    color = DockColors.Surface,
                    border = BorderStroke(0.6.dp, DockColors.Outline),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回卡片模板", Modifier.size(18.dp), tint = DockColors.Text)
                    }
                }
                Text("模板广场", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                if (identity.endpoint.isNotBlank()) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        Surface(
                            onClick = { menu = true },
                            modifier = Modifier.size(36.dp),
                            shape = CircleShape,
                            color = DockColors.Surface,
                            border = BorderStroke(0.6.dp, DockColors.Outline),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(DockIcons.MoreHoriz, "广场操作", Modifier.size(18.dp), tint = DockColors.Text)
                            }
                        }
                        DropdownMenu(menu, { menu = false }, containerColor = DockColors.Surface) {
                            if (identity.accountId != null) DropdownMenuItem(text = { Text("发布模板") }, enabled = !busy,
                                onClick = { menu = false; publishing = true })
                            DropdownMenuItem(text = { Text(identity.accountName ?: "账号与服务器") },
                                onClick = { menu = false; account = true })
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("广场", "收藏", "已下载").forEachIndexed { index, label ->
                    DockSelectablePill(label = label, selected = page == index, onClick = { page = index })
                }
            }
        }
        if (page == 0 && identity.endpoint.isNotBlank()) item {
            val focus = LocalFocusManager.current
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(80) },
                singleLine = true,
                placeholder = { Text("搜索模板", color = DockColors.Muted) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); search() }),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = DockColors.Surface,
                    focusedContainerColor = DockColors.Surface,
                    unfocusedBorderColor = DockColors.Outline,
                    focusedBorderColor = DockColors.Text,
                ),
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    IconButton({ focus.clearFocus(); search() }, enabled = !busy) {
                        Icon(Icons.Rounded.Search, "搜索", tint = DockColors.Muted)
                    }
                },
            )
        }
        if (error != null) item { Text(error, color = MaterialTheme.colorScheme.error) }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (page == 0 && needsServer) {
            item { MarketEmpty(DockIcons.Layers, "未连接服务器", "连接服务器", openCatalog) }
        } else if (!busy && shown.isEmpty() && error == null) {
            item {
                when (page) {
                    1 -> MarketEmpty(DockIcons.Layers, "暂无收藏", "浏览广场", browse)
                    2 -> MarketEmpty(DockIcons.Folder, "暂无下载", "浏览广场", browse)
                    else -> if (query.isNotBlank()) MarketEmpty(Icons.Rounded.Search, "没有匹配的模板",
                        "清除搜索") { query = ""; act { entries = client.search("") } }
                    else MarketEmpty(DockIcons.Layers, "还没有公开模板",
                        if (identity.accountId == null) "登录后发布" else "发布模板") {
                        if (identity.accountId == null) account = true else publishing = true
                    }
                }
            }
        }
        items(shown, key = { it.id }) { entry ->
            val base = catalog.firstOrNull { it.id == entry.capability }
            val candidate = entry.template(catalog)
            val source = when (val id = base?.rule?.sourceId) {
                CAINIAO_PACKAGE -> "菜鸟"
                FANQIE_PACKAGE -> "番茄小说"
                LUNCH_SOURCE, MEITUAN_PACKAGE -> "美团外卖"
                else -> if (id?.startsWith("demo.") == true) "演示数据" else base?.title ?: entry.capability
            }
            val fields = candidate?.rule?.steps?.filterIsInstance<RuleStep.ReadField>().orEmpty()
            val saved = favorites.any { it.id == entry.id }
            var menu by remember { mutableStateOf(false) }
            DockCardFrame(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KindIcon(base?.kind)
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                            Text(source, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                        }
                        if (identity.accountId != null) Box {
                            IconButton({ menu = true }, enabled = !busy) { Icon(DockIcons.MoreHoriz, "${entry.title}的更多操作", tint = DockColors.Muted) }
                            DropdownMenu(menu, { menu = false }, containerColor = DockColors.Surface) {
                                DropdownMenuItem(text = { Text(if (saved) "取消收藏" else "收藏模板") }, onClick = {
                                    menu = false; client.toggleFavorite(entry); favorites = client.favorites()
                                })
                                if (identity.accountName == entry.author && page == 0) {
                                    DropdownMenuItem(text = { Text("下架", color = DockColors.Error) },
                                        onClick = { menu = false; removing = entry })
                                }
                            }
                        }
                    }
                    if (fields.isNotEmpty()) Text(fields.take(3).joinToString(" · ") { it.label } +
                        if (fields.size > 3) " 等 ${fields.size} 项" else "", style = MaterialTheme.typography.bodySmall, color = DockColors.Text.copy(alpha = 0.85f))
                    if (entry.description.isNotBlank() && entry.description != base?.description) {
                        Text(entry.description, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("作者 ${entry.author}", style = MaterialTheme.typography.labelMedium, color = DockColors.Text)
                            Text("第 ${entry.version} 版 · ${entry.downloads} 次下载", style = MaterialTheme.typography.labelSmall, color = DockColors.Muted)
                        }
                        if (candidate == null) Text("当前版本不支持此能力", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                        else if (page == 2) Button({ use(candidate) }, shape = RoundedCornerShape(10.dp)) { Text("试运行") }
                        else Button({
                            if (identity.accountId == null) account = true
                            else act {
                                val latest = client.download(entry)
                                downloads = client.downloads()
                                use(latest.template(catalog) ?: error("当前版本不支持此能力"))
                            }
                        }, enabled = !busy, shape = RoundedCornerShape(10.dp)) { Text("下载试用") }
                    }
                }
            }
        }
    }
    if (publishing) SquarePublish(cards, catalog, onClose = { publishing = false }) { card, publication, title, description, version ->
        publishing = false
        act {
            client.publish(card.id, title, description, publication, version)
            entries = client.search("")
            query = ""; page = 0
        }
    }
    removing?.let { item ->
        DockDialog(
            onDismissRequest = { removing = null },
            title = "下架「${item.title}」？",
            message = "下架后，其他人无法再下载，已下载的副本继续保留。",
            confirmText = "确认下架",
            confirmDestructive = true,
            onConfirm = { removing = null; act { client.unpublish(item); entries = client.search(query) } },
        )
    }
}

@Composable
private fun MarketEmpty(icon: ImageVector, title: String, actionLabel: String, action: () -> Unit) {
    DockCardFrame(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(11.dp)).background(DockColors.AccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(30.dp), tint = DockColors.Mint)
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
            Button(
                onClick = action,
                modifier = Modifier.widthIn(min = 168.dp).heightIn(min = 52.dp),
                shape = RoundedCornerShape(12.dp),
            ) { Text(actionLabel, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun SquarePublish(cards: List<CardRecord>, catalog: List<TemplateDefinition>, onClose: () -> Unit,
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
    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = DockColors.SurfaceSubtle,
        focusedContainerColor = DockColors.Surface,
        unfocusedBorderColor = DockColors.Outline,
        focusedBorderColor = DockColors.Text,
    )
    DockDialog(
        onDismissRequest = onClose,
        title = if (chosen == null) "选择要发布的卡片" else "发布预览",
        confirmText = if (chosen != null) "确认发布" else "关闭",
        confirmEnabled = chosen == null || (title.isNotBlank() && (version.toIntOrNull() ?: 0) > 0),
        dismissText = if (chosen != null) "关闭" else null,
        onConfirm = {
            if (chosen != null) publish(chosen.first, chosen.second, title.trim(), description.trim(), version.toInt())
            else onClose()
        },
    ) {
        LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (chosen == null) {
                if (candidates.isEmpty()) item { Text("先试运行并保存一张支持公开分享的任务卡。", color = DockColors.Muted, style = MaterialTheme.typography.bodySmall) }
                items(candidates, key = { it.first.id }) { (card, publication) ->
                    Surface(
                        onClick = { id = card.id; title = card.title; description = publication.base.description; version = "1" },
                        shape = RoundedCornerShape(12.dp),
                        color = DockColors.SurfaceSubtle,
                        border = BorderStroke(0.6.dp, DockColors.Outline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KindIcon(publication.base.kind)
                            Column {
                                Text(card.title, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                Text(publication.fields.take(3).joinToString(" · ") { it.label }, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                            }
                        }
                    }
                }
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KindIcon(chosen.second.base.kind)
                        Text(chosen.first.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                        TextButton({ id = null }) { Text("更换", color = DockColors.Mint) }
                    }
                }
                item { OutlinedTextField(title, { title = it.take(40) }, label = { Text("公开名称") },
                    singleLine = true, shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(description, { description = it.take(160) }, label = { Text("公开说明") },
                    maxLines = 4, shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(version, { version = it }, singleLine = true, label = { Text("发布版本") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth()) }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("公开字段", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        TextButton({ showMappings = !showMappings }) { Text(if (showMappings) "收起映射" else "字段映射", color = DockColors.Mint) }
                    }
                }
                items(chosen.second.fields) { field ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(field.label, style = MaterialTheme.typography.bodyMedium)
                            if (showMappings) Text("${field.key} → ${field.output}", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                        }
                        Text(if (field.required) "必填" else "选填", style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                    }
                }
                item { Text("运行结果和账号凭据保存在本机。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted) }
            }
        }
    }
}
