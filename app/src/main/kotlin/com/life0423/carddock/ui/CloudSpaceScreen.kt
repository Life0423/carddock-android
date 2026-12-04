package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.data.*
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 云空间复用广场会话，取回规则、页面或看板时交给对应的本机入口。 */
@Composable
internal fun CloudSpaceScreen(
    state: PrototypeState, onClose: () -> Unit,
    onUseRule: (TemplateDefinition, CloudCardKey, String?, String?) -> Unit,
    onUsePage: (CloudCard, CloudCardKey, String?, String) -> Unit,
    onCreateGroup: (String, List<String>, CloudCardKey) -> Unit = { _, _, _ -> },
    onNestedPageChange: (Boolean) -> Unit = {},
) {
    val client = (LocalContext.current.applicationContext as? CardDockApplication)?.container?.square ?: return
    val identity by client.state.collectAsState()
    var restored by remember { mutableStateOf(false) }
    var restoreFailed by remember { mutableStateOf(false) }
    var restoreAttempt by remember { mutableIntStateOf(0) }
    var account by rememberSaveable { mutableStateOf(false) }
    var signedInBefore by remember { mutableStateOf(false) }
    var opened by remember(identity.endpoint, identity.accountId) { mutableStateOf<CloudSpace?>(null) }
    LaunchedEffect(client, restoreAttempt) {
        restoreFailed = false
        try { client.restore(); restored = true }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { restoreFailed = true }
    }
    if (identity.accountId != null) SideEffect {
        signedInBefore = true
        account = false // 从「我的」完成登录后，也应返回云空间列表。
    }
    val needsLogin = account && identity.accountId == null
    if (needsLogin || opened != null) DisposableEffect(Unit) {
        onNestedPageChange(true)
        onDispose { onNestedPageChange(false) }
    }
    if (needsLogin) {
        SquareAccount(client) { account = false }
        return
    }

    key(identity.endpoint, identity.accountId) {
        var spaces by remember { mutableStateOf<List<CloudSpace>?>(null) }
        var creating by rememberSaveable { mutableStateOf(false) }
        var name by rememberSaveable { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        var retrySpaceId by remember { mutableStateOf<String?>(null) }
        var writeRequest by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val space = opened
        var showMembers by remember(space?.id) { mutableStateOf(false) }
        val members = showMembers && space?.role == "owner"

        // 列表接口缺失与单个空间失去权限需要不同提示。重试只读最新状态，避免重复创建或提交。
        fun request(resource: String?, write: Boolean = false, action: suspend () -> Unit) {
            if (busy) return
            busy = true
            error = null
            retrySpaceId = resource
            writeRequest = write
            scope.launch {
                try {
                    action()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val status = (e as? SquareHttpException)?.status
                    error = when {
                        status in listOf(404, 405, 501) && resource == null -> "云空间服务暂不可用"
                        status == 503 -> "云空间服务暂不可用"
                        status == 404 -> "此空间已不存在或你已失去访问权限"
                        status == null && e is java.io.IOException -> if (write) "未收到提交结果，请刷新后核对" else "无法连接云空间，请检查网络后重试"
                        else -> e.localizedMessage ?: "云空间请求失败"
                    }
                    if (resource != null && status in listOf(403, 404)) {
                        opened = null
                        spaces = null
                        retrySpaceId = null
                    }
                } finally {
                    busy = false
                }
            }
        }
        fun load(id: String? = null) = request(id) {
            if (id == null) spaces = client.cloudSpaces() else opened = client.readSpace(id)
        }
        LaunchedEffect(restored) { if (restored && identity.accountId != null) load() }
        fun back() {
            when {
                members -> { showMembers = false; error = null }
                space != null -> { opened = null; load() }
                else -> onClose()
            }
        }
        BackHandler { if (!busy) back() }
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(key(space?.id, members) { rememberScrollState() })
            .padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (space != null) IconButton({ back() }, enabled = !busy) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, if (members) "返回空间详情" else "返回云空间")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (members) "成员" else space?.name ?: "云空间", Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (space?.role == "owner" && !members) WorkflowButton("成员", { showMembers = true }, enabled = !busy)
                if (space == null && identity.accountId != null && !spaces.isNullOrEmpty())
                    WorkflowButton("新建空间", { error = null; creating = true }, primary = true, enabled = !busy, showAdd = true)
                if (space == null && spaces?.isEmpty() == true && error == null)
                    IconButton({ load() }, enabled = !busy) { Icon(Icons.Rounded.Refresh, "刷新列表") }
            }
            if (busy || (!restored && !restoreFailed)) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let {
                CloudPanel {
                    Text(it, style = MaterialTheme.typography.titleMedium, color = DockColors.Error)
                    val label = if (!writeRequest) "重试" else if (retrySpaceId == null) "刷新空间列表" else "读取最新空间"
                    WorkflowButton(label, { load(retrySpaceId) }, enabled = !busy)
                }
            }
            when {
                restoreFailed -> CloudPanel {
                    Text("无法读取卡坞账号", color = DockColors.Error)
                    WorkflowButton("重试", { restoreAttempt++ })
                }
                !restored -> Unit
                identity.accountId == null -> CloudPanel {
                    KindIcon(null)
                    Text(if (signedInBefore) "登录已失效，请重新登录" else "登录后同步卡片、邀请协作者",
                        style = MaterialTheme.typography.titleMedium)
                    WorkflowButton("登录卡坞", { account = true }, primary = true)
                }
                space == null -> spaces?.let { list ->
                    if (list.isEmpty() && error == null && !busy) CloudPanel {
                        Text("还没有云空间", style = MaterialTheme.typography.titleMedium)
                        WorkflowButton("新建空间", { creating = true }, primary = true, showAdd = true)
                    }
                    if (list.isNotEmpty()) SpaceCategories("cloud-list|${identity.endpoint}|${identity.accountId}",
                        list.associate { it.id to it.name }, categoryToolbar = { menu ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                menu()
                                Spacer(Modifier.weight(1f))
                                IconButton({ load() }, enabled = !busy) { Icon(Icons.Rounded.Refresh, "刷新列表") }
                            }
                        }) { visible ->
                        val filtered = list.filter { visible == null || it.id in visible }
                        if (filtered.isEmpty()) Text("这个分类还没有空间", color = DockColors.Muted)
                        filtered.forEach { entry ->
                            Surface(onClick = { load(entry.id) }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp), color = DockColors.Surface, border = BorderStroke(1.dp, DockColors.Outline)) {
                                Row(Modifier.heightIn(min = 70.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    KindIcon(null)
                                    Text(entry.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    TextPill(roleName(entry.role), if (entry.role == "reader") DockColors.Muted else DockColors.Mint)
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DockColors.Muted)
                                }
                            }
                        }
                    }
                }
                members -> CloudMembers(space, busy) { member, role ->
                    request(space.id, write = true) { opened = client.updateMember(space, member, role) }
                }
                else -> {
                    val cloudScope = "${identity.endpoint}|${identity.accountId}|${space.id}"
                    CloudContent(space, cloudScope, state, busy, error, clearError = { error = null }, refresh = { load(space.id) },
                        save = { document, saved -> request(space.id, write = true) {
                            opened = client.saveSpace(space, document)
                            saved()
                        } },
                        verify = { card -> request(space.id) {
                            val key = CloudCardKey(cloudScope, card.id)
                            val existing = state.cards.firstOrNull { CloudCard.remoteId(it, cloudScope) == card.id }
                            if (card.rule != null) onUseRule(card.asTemplate(state.templates), key, existing?.id, card.category)
                            else {
                                val link = requireNotNull(card.url?.let { pageLink(it) }?.toASCIIString()) { "云卡缺少有效的 HTTPS 页面链接" }
                                onUsePage(card, key, existing?.id, link)
                            }
                        } }, onCreateGroup = onCreateGroup)
                }
            }
        }
        if (creating) AlertDialog(onDismissRequest = { if (!busy) creating = false }, title = { Text("新建空间") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                    enabled = !busy, label = { Text("空间名称") })
                CloudWriteStatus(error, busy, "刷新空间列表") { creating = false; load() }
            } },
            confirmButton = { WorkflowButton("创建", {
                request(null, write = true) { opened = client.newSpace(name.trim()); name = ""; creating = false }
            }, primary = true, enabled = name.isNotBlank() && !busy) },
            dismissButton = { WorkflowButton("取消", { creating = false }, enabled = !busy) })
    }
}

/** 详情按卡片和看板分别展示，保留两者共用的分类与空间版本。 */
@Composable
private fun CloudContent(space: CloudSpace, cloudScope: String, state: PrototypeState, busy: Boolean,
    error: String?, clearError: () -> Unit, refresh: () -> Unit, save: (CloudDocument, () -> Unit) -> Unit, verify: (CloudCard) -> Unit,
    onCreateGroup: (String, List<String>, CloudCardKey) -> Unit) {
    var boards by rememberSaveable { mutableStateOf(false) }
    var sharing by rememberSaveable { mutableStateOf(false) }
    var rename by remember { mutableStateOf<CloudCard?>(null) }
    var remove by remember { mutableStateOf<CloudCard?>(null) }
    val editable = space.role == "owner" || space.role == "editor"
    val doc = space.document
    val projected = remember(state.cards, state.groups, doc.groups, cloudScope) {
        val ids = state.cards.associate { it.id to CloudCard.remoteId(it, cloudScope) }
        state.groups.associate { it.id to it.forCloud(cloudScope, ids, doc.groups) }
    }
    Surface(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, DockColors.Outline), color = DockColors.Surface) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(5.dp)) {
            listOf(false to "卡片", true to "看板").forEach { (tab, label) ->
                Surface(selected = boards == tab, onClick = { boards = tab },
                    modifier = Modifier.weight(1f).semantics { role = Role.Tab }, shape = RoundedCornerShape(11.dp),
                    color = if (boards == tab) DockColors.Mint else DockColors.Surface,
                    contentColor = if (boards == tab) DockColors.Surface else DockColors.Muted) {
                    Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
    if (editable) WorkflowButton("从本机选卡", { clearError(); sharing = true }, Modifier.fillMaxWidth(), primary = true, enabled = !busy)
    val entries = doc.cards.associate { "card:${it.id}" to it.title } + doc.groups.associate { "group:${it.id}" to it.name }
    SpaceCategories("cloud-content|$cloudScope", entries, categoryToolbar = { menu ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            menu()
            Spacer(Modifier.weight(1f))
            Text("${roleName(space.role)} · 版本 ${space.revision}", style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
            IconButton(refresh, enabled = !busy) { Icon(Icons.Rounded.Refresh, "同步最新") }
        }
    }) { visible ->
        if (!boards) {
            val cards = doc.cards.filter { visible == null || "card:${it.id}" in visible }
            if (cards.isEmpty()) Text(if (visible == null) "还没有共享卡片" else "这个分类还没有卡片", color = DockColors.Muted)
            cards.forEach { card -> key(card.id) {
                var menu by remember { mutableStateOf(false) }
                CloudPanel {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val kind = if (card.rule == null) TemplateKind.PAGE
                            else state.templates.firstOrNull { it.rule.sourceId == card.rule.sourceId && it.rule.targetKey == card.rule.targetKey }?.kind
                        KindIcon(kind)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(card.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            val labels = listOfNotNull(if (card.rule != null) "规则卡" else "页面卡", card.category)
                            Text(labels.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                        }
                        WorkflowButton(if (card.rule == null) "查看页面" else "在本机核验", { verify(card) }, enabled = !busy)
                        if (editable) Box {
                            IconButton({ menu = true }, Modifier.width(36.dp), enabled = !busy) {
                                Icon(DockIcons.MoreHoriz, "${card.title}的更多操作")
                            }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text("改名") }, onClick = { menu = false; clearError(); rename = card })
                                DropdownMenuItem(text = { Text("移出", color = DockColors.Error) }, onClick = { menu = false; clearError(); remove = card })
                            }
                        }
                    }
                    val groups = doc.groups.filter { card.id in it.memberCardIds }.map { it.name }
                    if (groups.isNotEmpty()) Text(groups.joinToString(" · "), color = DockColors.Muted, style = MaterialTheme.typography.bodySmall)
                    card.url?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, color = DockColors.Muted, style = MaterialTheme.typography.bodySmall) }
                }
            } }
        } else {
            val groups = doc.groups.filter { visible == null || "group:${it.id}" in visible }
            if (groups.isEmpty()) Text(if (visible == null) "还没有共享看板" else "这个分类还没有看板", color = DockColors.Muted)
            val verified = state.cards.filter { it.snapshot != null || it.page != null }.associateBy { CloudCard.remoteId(it, cloudScope) }
            val remoteCards = doc.cards.associateBy { it.id }
            groups.forEach { group ->
                val missing = group.memberCardIds.filterNot(verified::containsKey)
                val existing = state.groups.firstOrNull { projected[it.id]?.id == group.id }
                CloudPanel {
                    Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    when {
                        missing.isNotEmpty() -> {
                            Text("待核验 · ${missing.joinToString("、") { remoteCards.getValue(it).title }}", color = DockColors.Muted)
                            WorkflowButton("核验下一张", { verify(remoteCards.getValue(missing.first())) }, enabled = !busy)
                        }
                        existing != null -> Text("本机已有看板「${existing.name}」", color = DockColors.Muted)
                        else -> WorkflowButton("取回看板", {
                            onCreateGroup(group.name, group.memberCardIds.map { verified.getValue(it).id }, CloudCardKey(cloudScope, group.id))
                        }, enabled = !busy)
                    }
                }
            }
        }
    }
    if (!editable) return
    if (sharing) {
        val available = remember(state.cards, state.templates, cloudScope) {
            state.cards.mapNotNull { CloudCard.from(it, state.templates, cloudScope) }
        }
        var ids by remember { mutableStateOf(emptySet<String>()) }
        AlertDialog(onDismissRequest = { if (!busy) sharing = false }, title = { Text("选择要共享的卡片") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CloudWriteStatus(error, busy, "读取最新空间", refresh)
                Text("成员可见卡名、分类、规则或页面链接。选齐成员卡会同时共享看板。运行结果、附件和账号绑定留在本机。")
                if (available.isEmpty()) Text("本机还没有可共享的规则卡或页面卡。", color = DockColors.Muted)
                available.forEach { card ->
                    Surface(checked = card.id in ids, enabled = !busy, onCheckedChange = { ids = if (it) ids + card.id else ids - card.id },
                        color = DockColors.Surface, shape = RoundedCornerShape(12.dp)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(card.id in ids, null)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(card.title)
                                card.url?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DockColors.Muted) }
                            }
                        }
                    }
                }
            }
        }, confirmButton = { WorkflowButton("同步所选", {
            save(doc.merge(available.filter { it.id in ids }, projected.values.toList())) { sharing = false }
        }, primary = true, enabled = !busy && ids.isNotEmpty()) }, dismissButton = { WorkflowButton("取消", { sharing = false }, enabled = !busy) })
    }
    rename?.takeIf { target -> doc.cards.any { it.id == target.id } }?.let { card ->
        var title by remember(card) { mutableStateOf(card.title) }
        AlertDialog(onDismissRequest = { if (!busy) rename = null }, title = { Text("修改云卡名称") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(40) }, singleLine = true, enabled = !busy, label = { Text("卡片名称") })
                CloudWriteStatus(error, busy, "读取最新空间", refresh)
            } },
            confirmButton = { WorkflowButton("保存", {
                save(doc.copy(cards = doc.cards.map { if (it.id == card.id) it.copy(title = title.trim()) else it })) { rename = null }
            }, primary = true, enabled = !busy && title.isNotBlank()) }, dismissButton = { WorkflowButton("取消", { rename = null }, enabled = !busy) })
    }
    remove?.let { target -> doc.cards.find { it.id == target.id } }?.let { card ->
        AlertDialog(onDismissRequest = { if (!busy) remove = null }, title = { Text("移出云卡？") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("「${card.title}」将从所有成员的云空间及关联看板移出。少于两张卡的云看板会一并移除。")
                CloudWriteStatus(error, busy, "读取最新空间", refresh)
            } },
            confirmButton = { WorkflowButton("确认移出", { save(doc.remove(card.id)) { remove = null } }, destructive = true, enabled = !busy) },
            dismissButton = { WorkflowButton("取消", { remove = null }, enabled = !busy) })
    }
}

/** 保留当前表单。读取最新数据与再次提交是两次独立的用户操作。 */
@Composable
private fun CloudWriteStatus(error: String?, busy: Boolean, refreshLabel: String, refresh: () -> Unit) {
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (error != null) {
        Text(error, color = DockColors.Error)
        WorkflowButton(refreshLabel, refresh, enabled = !busy)
    }
}

/** 所有者可授予或移除成员权限，移除前标明受影响的空间。 */
@Composable
private fun CloudMembers(space: CloudSpace, busy: Boolean, update: (String, String) -> Unit) {
    var member by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<CloudMember?>(null) }
    Text(space.name, style = MaterialTheme.typography.titleMedium, color = DockColors.Muted)
    if (space.members.isEmpty()) Text("还没有协作成员", color = DockColors.Muted)
    space.members.forEach { entry ->
        CloudPanel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(entry.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextPill(roleName(entry.role))
                WorkflowButton("移除权限", { removing = entry }, destructive = true, enabled = !busy)
            }
        }
    }
    OutlinedTextField(member, { member = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("成员账号") })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("reader" to "授予只读", "editor" to "授予编辑").forEach { (role, label) ->
            WorkflowButton(label, { update(member.trim(), role) }, Modifier.weight(1f), enabled = !busy && member.isNotBlank())
        }
    }
    removing?.let { entry ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("移除成员权限？") },
            text = { Text("「${entry.name}」将无法再访问「${space.name}」。") },
            confirmButton = { WorkflowButton("确认移除", { removing = null; update(entry.name, "remove") }, destructive = true) },
            dismissButton = { WorkflowButton("取消", { removing = null }) })
    }
}

/** 云空间条目与状态卡共用应用的圆角表面和描边。 */
@Composable
private fun CloudPanel(content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = DockColors.Surface,
        border = BorderStroke(1.dp, DockColors.Outline)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

private fun roleName(role: String) = when (role) { "owner" -> "所有者"; "editor" -> "可编辑"; else -> "只读" }
