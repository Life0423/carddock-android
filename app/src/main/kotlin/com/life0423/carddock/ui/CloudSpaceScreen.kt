package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockCheckCircle
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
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
            if (space != null) Row(
                Modifier.fillMaxWidth().padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = { back() },
                    enabled = !busy,
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                    color = DockColors.Surface,
                    border = BorderStroke(0.6.dp, DockColors.Outline),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(17.dp), tint = DockColors.Text)
                    }
                }
                Text(space.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
            }
            error?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = DockColors.Mint, trackColor = DockColors.Raised)
            if (identity.accountId == null) {
                DockCardFrame(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(15.dp)).background(DockColors.AccentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(DockIcons.CloudSync, null, tint = DockColors.Accent, modifier = Modifier.size(26.dp))
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("云空间同步", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                            Text("同步卡片，与他人协作", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                        }
                        Button(
                            onClick = { account = true },
                            modifier = Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("登录卡坞", fontWeight = FontWeight.SemiBold) }
                    }
                }
            } else if (space == null) {
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = DockColors.SurfaceSubtle,
                    focusedContainerColor = DockColors.Surface,
                    unfocusedBorderColor = DockColors.Outline,
                    focusedBorderColor = DockColors.Text,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("当前账号 · ${identity.accountName}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                    TextButton({ request { spaces = client.cloudSpaces() } }, enabled = !busy) { Text("刷新列表", color = DockColors.Mint) }
                }
                SpaceCategories("cloud-list|${identity.endpoint}|${identity.accountId}", spaces.associate { it.id to it.name }) { visible ->
                    val shownSpaces = spaces.filter { visible == null || it.id in visible }
                    if (shownSpaces.isNotEmpty()) {
                        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                            Column {
                                shownSpaces.forEachIndexed { idx, entry ->
                                    if (idx > 0) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !busy) { request { opened = client.readSpace(entry.id) } }
                                            .heightIn(min = 56.dp)
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(entry.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                        TextPill(roleName(entry.role), DockColors.Muted)
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                                    }
                                }
                            }
                        }
                    }
                }
                DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(60) },
                            placeholder = { Text("输入新云空间名称", color = DockColors.Muted) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { request { opened = client.newSpace(name.trim()); name = "" } },
                            enabled = !busy && name.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        ) { Text("创建云空间", fontWeight = FontWeight.SemiBold) }
                    }
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                var sharing by remember { mutableStateOf(false) }
                var rename by remember { mutableStateOf<CloudCard?>(null) }
                var remove by remember { mutableStateOf<CloudCard?>(null) }
                var member by rememberSaveable { mutableStateOf("") }
                val editable = space.role == "owner" || space.role == "editor"
                val cloudScope = "${identity.endpoint}|${identity.accountId}|${space.id}"
                val doc = space.document
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${roleName(space.role)} · 版本 ${space.revision}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = DockColors.Muted)
                    TextButton({ request { opened = client.readSpace(space.id) } }, enabled = !busy) { Text("同步最新", color = DockColors.Mint) }
                }
                if (editable) OutlinedButton(
                    onClick = { sharing = true },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                ) { Text("从本机选卡同步", color = DockColors.Text, fontWeight = FontWeight.Medium) }
                val entries = doc.cards.associate { "card:${it.id}" to it.title } +
                    doc.groups.associate { "group:${it.id}" to it.name }
                SpaceCategories("cloud-content|$cloudScope", entries) { visible ->
                    val shownCards = doc.cards.filter { visible == null || "card:${it.id}" in visible }
                    if (doc.cards.isEmpty()) {
                        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                            Text("这个云空间还没有卡片。", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                        }
                    } else if (shownCards.isNotEmpty()) {
                        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                            Column {
                                shownCards.forEachIndexed { idx, card ->
                                    if (idx > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                        val groups = doc.groups.filter { card.id in it.memberCardIds }.map { it.name }
                                        val info = listOfNotNull(card.category, card.url) + groups
                                        if (info.isNotEmpty()) Text(info.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                            }, enabled = !busy) { Text("在本机核验", color = DockColors.Mint) }
                                            if (editable) {
                                                TextButton({ rename = card }, enabled = !busy) { Text("改名", color = DockColors.Text) }
                                                TextButton({ remove = card }, enabled = !busy) { Text("移出", color = DockColors.Error) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (doc.groups.isNotEmpty()) {
                        val verified = state.cards.filter { it.snapshot != null || it.page != null }
                            .associateBy { CloudCard.remoteId(it, cloudScope) }
                        val shownGroups = doc.groups.filter { visible == null || "group:${it.id}" in visible }
                        if (shownGroups.isNotEmpty()) {
                            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                                Column {
                                    shownGroups.forEachIndexed { idx, group ->
                                        if (idx > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                        val members = group.memberCardIds.mapNotNull { verified[it]?.id }
                                        val missing = group.memberCardIds.size - members.size
                                        val existing = state.groups.firstOrNull { it.fields.isEmpty() && it.criterion.isEmpty() && it.memberCardIds.toSet() == members.toSet() }
                                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(group.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                            when {
                                                missing > 0 -> Text("请先在本机核验剩余 ${missing} 张成员卡。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                                existing != null -> Text("本机已有对比组「${existing.name}」。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                                else -> OutlinedButton(
                                                    onClick = { onCreateGroup(group.name, members) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                                                ) { Text("取回对比组", color = DockColors.Text) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (space.role == "owner") {
                    DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("协作成员", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                            space.members.forEach { entry ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${entry.name} · ${roleName(entry.role)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
                                    TextButton({ request { opened = client.updateMember(space, entry.name, "remove") } }, enabled = !busy) { Text("移除权限", color = DockColors.Error) }
                                }
                            }
                            OutlinedTextField(
                                value = member,
                                onValueChange = { member = it },
                                singleLine = true,
                                placeholder = { Text("输入成员账号", color = DockColors.Muted) },
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedContainerColor = DockColors.SurfaceSubtle,
                                    focusedContainerColor = DockColors.Surface,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedBorderColor = DockColors.Text,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("reader" to "授予只读", "editor" to "授予编辑").forEach { (role, label) ->
                                    OutlinedButton(
                                        onClick = { request { opened = client.updateMember(space, member, role); member = "" } },
                                        enabled = !busy && member.isNotBlank(),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                                    ) { Text(label, color = DockColors.Text) }
                                }
                            }
                        }
                    }
                }
                if (sharing) {
                    val available = remember(state.cards, state.templates) { state.cards.mapNotNull { CloudCard.from(it, state.templates, cloudScope) } }
                    var ids by remember { mutableStateOf(emptySet<String>()) }
                    DockDialog(
                        onDismissRequest = { sharing = false },
                        title = "选择要共享的卡片",
                        message = "成员可见卡名、分类、规则或页面链接，以及完整选中的普通对比组。助手对比的口径、来源读数和截图仅保存在本机。",
                        confirmText = "同步所选",
                        confirmEnabled = ids.isNotEmpty(),
                        onConfirm = {
                            sharing = false
                            val remoteIds = state.cards.associate { it.id to CloudCard.remoteId(it, cloudScope) }
                            val groups = state.groups.map { group -> group.copy(memberCardIds = group.memberCardIds.map(remoteIds::getValue)) }
                            request { opened = client.saveSpace(space, doc.merge(available.filter { it.id in ids }, groups)) }
                        },
                    ) {
                        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (available.isEmpty()) Text("本机还没有可共享的任务规则或链接卡。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                            available.forEach { card ->
                                val checked = card.id in ids
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { ids = if (checked) ids - card.id else ids + card.id }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    DockCheckCircle(checked = checked)
                                    Column(Modifier.weight(1f)) {
                                        Text(card.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        card.url?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = DockColors.Muted, maxLines = 1) }
                                    }
                                }
                            }
                        }
                    }
                }
                rename?.let { card ->
                    var title by remember(card) { mutableStateOf(card.title) }
                    DockDialog(
                        onDismissRequest = { rename = null },
                        title = "修改云卡名称",
                        confirmText = "保存",
                        confirmEnabled = title.isNotBlank(),
                        onConfirm = {
                            rename = null
                            request {
                                opened = client.saveSpace(space, doc.copy(cards = doc.cards.map { if (it.id == card.id) it.copy(title = title.trim()) else it }))
                            }
                        },
                    ) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it.take(40) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = DockColors.SurfaceSubtle,
                                focusedContainerColor = DockColors.Surface,
                                unfocusedBorderColor = DockColors.Outline,
                                focusedBorderColor = DockColors.Text,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                remove?.let { card ->
                    DockDialog(
                        onDismissRequest = { remove = null },
                        title = "移出云卡？",
                        message = "从云空间移出「${card.title}」？所有成员都会看到变更。",
                        confirmText = "确认移出",
                        confirmDestructive = true,
                        onConfirm = { remove = null; request { opened = client.saveSpace(space, doc.remove(card.id)) } },
                    )
                }
            }
        }
    }
}

private fun roleName(role: String) = when (role) { "owner" -> "所有者"; "editor" -> "可编辑"; else -> "只读" }
