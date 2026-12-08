package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun CloudSpaceScreen(
    state: PrototypeState, onClose: () -> Unit,
    onUseRule: (TemplateDefinition, CloudCardKey, String?, String?) -> Unit,
    onUsePage: (CloudCard, CloudCardKey, String?, String) -> Unit,
    onCreateGroup: (String, List<String>) -> Unit = { _, _ -> },
) {
    val client = (LocalContext.current.applicationContext as? CardDockApplication)?.container?.square ?: return
    var account by rememberSaveable { mutableStateOf(false) }
    if (account) {
        SquareAccount(client) { account = false }
        return
    }
    val identity by client.state.collectAsState()
    LaunchedEffect(client) { client.restore() }
    key(identity) {
        var spaces by remember { mutableStateOf(emptyList<CloudSpace>()) }
        var opened by remember { mutableStateOf<CloudSpace?>(null) }
        var name by rememberSaveable { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        fun request(action: suspend () -> Unit) {
            if (busy) return
            busy = true
            error = null
            scope.launch {
                try { action() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    error = e.localizedMessage ?: "云空间请求失败"
                    if (e is SquareHttpException && e.status == 404) opened = null
                } finally { busy = false }
            }
        }
        val space = opened
        LaunchedEffect(space?.id, identity.accountId) {
            if (space == null && identity.accountId != null) request { spaces = client.cloudSpaces() }
        }
        fun back() {
            if (space == null) onClose() else { opened = null; error = null }
        }
        BackHandler { if (!busy) back() }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (space != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(space.name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton({ back() }, enabled = !busy) { Text("返回") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (identity.accountId == null) {
                DockCardFrame(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(DockIcons.Layers, null, tint = DockColors.Accent, modifier = Modifier.size(28.dp))
                        Text("登录后同步卡片、邀请协作者", style = MaterialTheme.typography.titleMedium)
                        Button(
                            onClick = { account = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("前往账号设置") }
                    }
                }
            } else if (space == null) {
                Text("当前账号 · ${identity.accountName}")
                SpaceCategories("cloud-list|${identity.endpoint}|${identity.accountId}", spaces.associate { it.id to it.name }) { visible ->
                    spaces.filter { visible == null || it.id in visible }.forEach { entry ->
                        OutlinedButton({ request { opened = client.readSpace(entry.id) } }, Modifier.fillMaxWidth(), enabled = !busy) {
                            Text("${entry.name} · ${roleName(entry.role)}")
                        }
                    }
                }
                OutlinedTextField(name, { name = it.take(60) }, label = { Text("新空间名称") }, singleLine = true)
                Row {
                    Button({ request { opened = client.newSpace(name.trim()); name = "" } }, enabled = !busy && name.isNotBlank()) { Text("创建云空间") }
                    TextButton({ request { spaces = client.cloudSpaces() } }, enabled = !busy) { Text("刷新列表") }
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var sharing by remember { mutableStateOf(false) }
                var rename by remember { mutableStateOf<CloudCard?>(null) }
                var remove by remember { mutableStateOf<CloudCard?>(null) }
                var member by rememberSaveable { mutableStateOf("") }
                val editable = space.role == "owner" || space.role == "editor"
                val cloudScope = "${identity.endpoint}|${identity.accountId}|${space.id}"
                val doc = space.document
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${roleName(space.role)} · 版本 ${space.revision}", Modifier.weight(1f))
                    TextButton({ request { opened = client.readSpace(space.id) } }, enabled = !busy) { Text("同步最新") }
                }
                if (editable) OutlinedButton({ sharing = true }, enabled = !busy) { Text("从本机选卡同步") }
                val entries = doc.cards.associate { "card:${it.id}" to it.title } +
                    doc.groups.associate { "group:${it.id}" to it.name }
                SpaceCategories("cloud-content|$cloudScope", entries) { visible ->
                    if (doc.cards.isEmpty()) Text("这个云空间还没有卡片。")
                    doc.cards.filter { visible == null || "card:${it.id}" in visible }.forEach { card ->
                        HorizontalDivider()
                        Text(card.title, style = MaterialTheme.typography.titleMedium)
                        val groups = doc.groups.filter { card.id in it.memberCardIds }.map { it.name }
                        val info = listOfNotNull(card.category, card.url) + groups
                        if (info.isNotEmpty()) Text(info.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton({
                                request {
                                    val key = CloudCardKey(cloudScope, card.id)
                                    val existing = state.cards.firstOrNull { CloudCard.remoteId(it, cloudScope) == card.id }
                                    if (card.rule != null) onUseRule(card.asTemplate(state.templates), key, existing?.id, card.category)
                                    else {
                                        val link = requireNotNull(card.url?.let { pageLink(it) }?.toASCIIString()) { "云卡缺少有效的 HTTPS 页面链接" }
                                        onUsePage(card, key, existing?.id, link)
                                    }
                                }
                            }, enabled = !busy) { Text("在本机核验") }
                            if (editable) {
                                TextButton({ rename = card }, enabled = !busy) { Text("改名") }
                                TextButton({ remove = card }, enabled = !busy) { Text("移出") }
                            }
                        }
                    }
                    if (doc.groups.isNotEmpty()) {
                        val verified = state.cards.filter { it.snapshot != null || it.page != null }
                            .associateBy { CloudCard.remoteId(it, cloudScope) }
                        doc.groups.filter { visible == null || "group:${it.id}" in visible }.forEach { group ->
                            val members = group.memberCardIds.mapNotNull { verified[it]?.id }
                            val missing = group.memberCardIds.size - members.size
                            val existing = state.groups.firstOrNull { it.memberCardIds.toSet() == members.toSet() }
                            val conflict = state.groups.any { local -> local.memberCardIds.any { it in members } }
                            HorizontalDivider()
                            Text(group.name, style = MaterialTheme.typography.titleMedium)
                            when {
                                missing > 0 -> Text("请先在本机核验剩余 ${missing} 张成员卡。")
                                existing != null -> Text("本机已有对比组「${existing.name}」。")
                                conflict -> Text("成员已在其他本机对比组中。")
                                else -> OutlinedButton({ onCreateGroup(group.name, members) }) { Text("取回对比组") }
                            }
                        }
                    }
                }
                if (space.role == "owner") {
                    HorizontalDivider()
                    Text("协作成员", style = MaterialTheme.typography.titleMedium)
                    space.members.forEach { entry ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${entry.name} · ${roleName(entry.role)}", Modifier.weight(1f))
                            TextButton({ request { opened = client.updateMember(space, entry.name, "remove") } }, enabled = !busy) { Text("移除权限") }
                        }
                    }
                    OutlinedTextField(member, { member = it }, singleLine = true, label = { Text("成员账号") })
                    Row {
                        listOf("reader" to "授予只读", "editor" to "授予编辑").forEach { (role, label) ->
                            TextButton({ request { opened = client.updateMember(space, member, role); member = "" } },
                                enabled = !busy && member.isNotBlank()) { Text(label) }
                        }
                    }
                }
                if (sharing) {
                    val available = remember(state.cards, state.templates) { state.cards.mapNotNull { CloudCard.from(it, state.templates, cloudScope) } }
                    var ids by remember { mutableStateOf(emptySet<String>()) }
                    AlertDialog(onDismissRequest = { sharing = false }, containerColor = DockColors.Surface, title = { Text("选择要共享的卡片") }, text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text("成员可见卡名、分类、规则或页面链接，以及完整选中的对比组。本机资料、账号绑定和运行结果保存在此设备。")
                            if (available.isEmpty()) Text("本机还没有可共享的任务规则或链接卡。")
                            available.forEach { card ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(card.id in ids, { ids = if (it) ids + card.id else ids - card.id })
                                    Text(card.title)
                                }
                                card.url?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }, confirmButton = { TextButton({
                        sharing = false
                        val remoteIds = state.cards.associate { it.id to CloudCard.remoteId(it, cloudScope) }
                        val groups = state.groups.map { group -> group.copy(memberCardIds = group.memberCardIds.map(remoteIds::getValue)) }
                        request { opened = client.saveSpace(space, doc.merge(available.filter { it.id in ids }, groups)) }
                    }, enabled = ids.isNotEmpty()) { Text("同步所选") } },
                        dismissButton = { TextButton({ sharing = false }) { Text("取消") } })
                }
                rename?.let { card ->
                    var title by remember(card) { mutableStateOf(card.title) }
                    AlertDialog(onDismissRequest = { rename = null }, containerColor = DockColors.Surface, title = { Text("修改云卡名称") },
                        text = { OutlinedTextField(title, { title = it.take(40) }, singleLine = true) },
                        confirmButton = { TextButton({ rename = null; request {
                            opened = client.saveSpace(space, doc.copy(cards = doc.cards.map { if (it.id == card.id) it.copy(title = title.trim()) else it }))
                        } }, enabled = title.isNotBlank()) { Text("保存") } },
                        dismissButton = { TextButton({ rename = null }) { Text("取消") } })
                }
                remove?.let { card ->
                    AlertDialog(onDismissRequest = { remove = null }, containerColor = DockColors.Surface, text = { Text("从云空间移出「${card.title}」？所有成员都会看到变更。") },
                        confirmButton = { TextButton({ remove = null; request { opened = client.saveSpace(space, doc.remove(card.id)) } }) { Text("确认移出") } },
                        dismissButton = { TextButton({ remove = null }) { Text("取消") } })
                }
            }
        }
    }
}

private fun roleName(role: String) = when (role) { "owner" -> "所有者"; "editor" -> "可编辑"; else -> "只读" }
