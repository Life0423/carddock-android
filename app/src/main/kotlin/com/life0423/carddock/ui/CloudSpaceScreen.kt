package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.DockLanding
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CloudSpaceScreen(
    state: PrototypeState, onClose: () -> Unit,
    onBrowseTemplates: () -> Unit,
    onUseRule: (TemplateDefinition, CloudCardKey, String?, String?) -> Unit,
    onUsePage: (CloudCard, CloudCardKey, String?, String) -> Unit,
    onUseLocal: () -> Unit = onClose,
    onCreateGroup: (String, List<String>) -> Unit = { _, _ -> },
) {
    val client = (LocalContext.current.applicationContext as? CardDockApplication)?.container?.square ?: return
    var account by rememberSaveable { mutableStateOf(false) }
    if (account) {
        SquareAccount(client, onUseLocal, onSignedIn = { account = false }, loginLanding = DockLanding.Shared) { account = false }
        return
    }
    val identity by client.state.collectAsState()
    key(identity) {
        var spaces by remember { mutableStateOf(emptyList<CloudSpace>()) }
        var opened by remember { mutableStateOf<CloudSpace?>(null) }
        // 只恢复入口。旋转和进程重建时重新核实成员权限，不把文档和成员名单塞入保存状态。
        var location by rememberSaveable(identity.accountId) { mutableStateOf<String?>(null) }
        fun enter(next: CloudSpace?) {
            opened = next
            location = next?.id
        }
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
                    error = sharedServiceIssue(e, cloud = true)
                    if (e is SquareHttpException && e.status == 404) {
                        spaces = spaces.filterNot { it.id == location }
                        enter(null)
                    }
                } finally { busy = false }
            }
        }
        val space = opened
        LaunchedEffect(client) {
            if (identity.accountId == null) {
                try { client.restore() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = "未能恢复登录，请在「我的」重试" }
            }
        }
        LaunchedEffect(identity.accountId) {
            if (identity.accountId != null) request {
                val saved = location
                if (saved != null) enter(client.readSpace(saved)) else spaces = client.cloudSpaces()
            }
        }
        fun back() {
            if (location == null) onClose() else {
                enter(null)
                request { spaces = client.cloudSpaces() }
            }
        }
        BackHandler { if (!busy) back() }
        val scroll = key(location) { rememberScrollState() }
        // 邀请成员、改名等操作可能在长列表末尾进行，保证失败时看得到页首的原因和重试入口。
        LaunchedEffect(error) { if (error != null) scroll.scrollTo(0) }
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(scroll).padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = { back() },
                    enabled = !busy,
                    modifier = Modifier.size(42.dp),
                    shape = CircleShape,
                    color = DockColors.Surface,
                    border = BorderStroke(0.6.dp, DockColors.Outline),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(17.dp), tint = DockColors.Text)
                    }
                }
                Text(space?.name ?: "共享空间", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
            }
            error?.let { Text(it, color = DockColors.Error, style = MaterialTheme.typography.bodySmall) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = DockColors.Mint, trackColor = DockColors.Raised)
            if (identity.endpoint.isBlank()) {
                SpaceIntroduction("共享空间尚未开放", "本机卡片仍可正常使用。",
                    PaperArt.Flight, "继续在本机使用", onUseLocal)
            } else if (identity.accountId == null) {
                SpaceIntroduction("和他人一起用卡片", "登录后可共享网页卡和可移植的规则，也能邀请他人一起编辑。",
                    PaperArt.Flight, "登录 / 注册", { account = true })
            } else if (space == null && location != null) {
                if (!busy) location?.let { id ->
                    TextButton({ request { enter(client.readSpace(id)) } }) { Text("重新加载") }
                }
            } else if (space == null) {
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = DockColors.SurfaceSubtle,
                    focusedContainerColor = DockColors.Surface,
                    unfocusedBorderColor = DockColors.Outline,
                    focusedBorderColor = DockColors.Text,
                )
                SpaceCategories("cloud-list|${identity.endpoint}|${identity.accountId}", spaces.associate { it.id to it.name },
                    inlineHeader = { manage ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("当前账号 · ${identity.accountName}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                            TextButton({ request { spaces = client.cloudSpaces() } }, enabled = !busy) { Text("刷新列表", color = DockColors.Accent) }
                            if (spaces.isNotEmpty()) manage()
                        }
                    }) { visible ->
                    val shownSpaces = spaces.filter { visible == null || it.id in visible }
                    if (shownSpaces.isNotEmpty()) {
                        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                            Column {
                                shownSpaces.forEachIndexed { idx, entry ->
                                    if (idx > 0) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !busy) { request { enter(client.readSpace(entry.id)) } }
                                            .heightIn(min = 56.dp)
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        PaperPicture(if (entry.role == "owner") PaperArt.Portfolio else PaperArt.Letter, Modifier.size(46.dp))
                                        Text(entry.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                        TextPill(roleName(entry.role), DockColors.Muted)
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                                    }
                                }
                            }
                        }
                    }
                }
                DockCardFrame(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().paperWash(PaperArt.Flight.ink).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(if (spaces.isEmpty()) "一起用卡片" else "新建空间", color = DockColors.Text,
                                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                Text("创建后只有你可见。选好卡片，再邀请成员。", color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                            }
                            PaperPicture(PaperArt.Flight, Modifier.size(if (spaces.isEmpty()) 86.dp else 64.dp))
                        }
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(60) },
                            placeholder = { Text("输入新共享空间名称", color = DockColors.Muted) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { request { enter(client.newSpace(name.trim())); name = "" } },
                            enabled = !busy && name.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text("创建共享空间", fontWeight = FontWeight.SemiBold) }
                    }
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                var sharing by rememberSaveable(space.id) { mutableStateOf(false) }
                var rename by rememberSaveable(space.id) { mutableStateOf<String?>(null) }
                var remove by remember { mutableStateOf<CloudCard?>(null) }
                var member by rememberSaveable(space.id) { mutableStateOf("") }
                var permission by remember(space.id) { mutableStateOf<CloudMember?>(null) }
                val editable = space.role == "owner" || space.role == "editor"
                val cloudScope = "${identity.endpoint}|${identity.accountId}|${space.id}"
                val doc = space.document
                val entries = doc.cards.associate { "card:${it.id}" to it.title } +
                    doc.groups.associate { "group:${it.id}" to it.name }
                SpaceCategories("cloud-content|$cloudScope", entries, inlineHeader = { manage ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${roleName(space.role)} · 版本 ${space.revision}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                        TextButton({ request { opened = client.readSpace(space.id) } }, enabled = !busy) { Text("同步最新", color = DockColors.Accent) }
                        if (entries.isNotEmpty()) manage()
                    }
                }) { visible ->
                    val shownCards = doc.cards.filter { visible == null || "card:${it.id}" in visible }
                    if (doc.cards.isEmpty()) {
                        if (editable) SpaceIntroduction("共享第一张卡", "选择网页卡或任务规则，运行结果留在本机。",
                            PaperArt.Letter, "从本机选卡同步", { sharing = true }, actionEnabled = !busy)
                        else Text("这里还没有共享的卡片", style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                    } else if (editable) {
                        OutlinedButton(onClick = { sharing = true }, enabled = !busy,
                            shape = RoundedCornerShape(12.dp), border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        ) { Text("从本机选卡同步", color = DockColors.Text, fontWeight = FontWeight.Medium) }
                    }
                    if (shownCards.isNotEmpty()) {
                        DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                            Column {
                                shownCards.forEachIndexed { idx, card ->
                                    if (idx > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        val groups = doc.groups.filter { card.id in it.memberCardIds }.map { it.name }
                                        SharedCardLabel(card, groups = groups)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                                TextButton({ rename = card.id }, enabled = !busy) { Text("改名", color = DockColors.Text) }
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
                                                existing != null -> Text("本机已有卡组「${existing.name}」。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                                else -> OutlinedButton(
                                                    onClick = { onCreateGroup(group.name, members) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                                                ) { Text("取回卡组", color = DockColors.Text) }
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaperPicture(PaperArt.Messenger, Modifier.size(36.dp))
                                Text("协作成员", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                            }
                            space.members.forEach { entry ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${entry.name} · ${roleName(entry.role)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
                                    TextButton({ permission = entry.copy(role = "remove") }, enabled = !busy) { Text("移除权限", color = DockColors.Error) }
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
                            val recipient = member.trim()
                            val self = recipient == identity.accountName
                            val tooLong = recipient.codePointCount(0, recipient.length) > 32
                            if (self || tooLong) Text(if (self) "请输入其他成员的账号" else "成员账号最多 32 个字符",
                                style = MaterialTheme.typography.bodySmall, color = DockColors.Error)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("reader" to "授予只读", "editor" to "授予编辑").forEach { (role, label) ->
                                    OutlinedButton(
                                        onClick = { permission = CloudMember(recipient, role) },
                                        enabled = !busy && recipient.isNotBlank() && !self && !tooLong &&
                                            space.members.none { it.name == recipient && it.role == role },
                                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                                    ) { Text(label) }
                                }
                            }
                        }
                    }
                }
                if (space.role == "owner") permission?.let { change ->
                    MemberPermissionDialog(space.name, change, onClose = { permission = null }) {
                        permission = null
                        request {
                            opened = client.updateMember(space, change.name, change.role)
                            if (change.role != "remove") member = ""
                        }
                    }
                }
                if (sharing && editable) {
                    val available = remember(state.cards, state.templates, cloudScope) {
                        state.cards.mapNotNull { CloudCard.from(it, state.templates, cloudScope) }
                    }
                    val empty = available.isEmpty()
                    var ids by rememberSaveable(space.id) { mutableStateOf(emptyList<String>()) }
                    DockDialog(
                        onDismissRequest = { sharing = false },
                        title = if (empty) "还没有可共享的卡片" else "选择要共享的卡片",
                        message = if (empty) "从模板试运行并保存一张任务卡，或在卡坞添加网页。回来选中后才会共享。"
                            else "成员可见卡名、分类、规则或完整网址（含参数）。选齐普通卡组还会共享组名和顺序。价格、读数和截图留在本机。",
                        confirmText = if (empty) "从模板开始" else "同步所选",
                        confirmEnabled = !busy && (empty || available.any { it.id in ids }),
                        onConfirm = {
                            sharing = false
                            if (empty) {
                                onBrowseTemplates()
                                return@DockDialog
                            }
                            val remoteIds = state.cards.associate { it.id to CloudCard.remoteId(it, cloudScope) }
                            val groups = state.groups.map { group -> group.copy(memberCardIds = group.memberCardIds.map(remoteIds::getValue)) }
                            request { opened = client.saveSpace(space, doc.merge(available.filter { it.id in ids }, groups)) }
                        },
                    ) {
                        if (!empty) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            available.forEach { card ->
                                val checked = card.id in ids
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .toggleable(checked, role = Role.Checkbox) { ids = if (it) ids + card.id else ids - card.id }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    DockCheckCircle(checked = checked)
                                    SharedCardLabel(card, Modifier.weight(1f), showFullLink = checked)
                                }
                            }
                        }
                    }
                }
                if (editable) doc.cards.firstOrNull { it.id == rename }?.let { card ->
                    var title by rememberSaveable(card.id) { mutableStateOf(card.title) }
                    DockDialog(
                        onDismissRequest = { rename = null },
                        title = "修改共享卡片名称",
                        confirmText = "保存",
                        confirmEnabled = !busy && title.isNotBlank() && title.trim() != card.title,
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
                        title = "移出共享卡片？",
                        message = "从共享空间移出「${card.title}」？所有成员都会看到变更。",
                        confirmText = "确认移出",
                        confirmDestructive = true,
                        onConfirm = { remove = null; request { opened = client.saveSpace(space, doc.remove(card.id)) } },
                    )
                }
            }
        }
    }
}

/** 选择和取回用同一套来源信息。分享前点选网页即可核对完整参数。 */
@Composable
private fun SharedCardLabel(
    card: CloudCard,
    modifier: Modifier = Modifier,
    groups: List<String> = emptyList(),
    showFullLink: Boolean = true,
) {
    val kind = when {
        card.rule?.sourceId?.startsWith("demo.") == true -> "演示任务"
        card.rule != null -> "任务规则"
        else -> "网页"
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PaperPicture(card.sharedArt, Modifier.size(46.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
            Text((listOfNotNull(kind, card.category) + groups).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
            card.url?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = DockColors.Muted,
                maxLines = if (showFullLink) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** 账号和权限一起确认，避免点错一次就把整个空间交给其他人。 */
@Composable
internal fun MemberPermissionDialog(space: String, change: CloudMember, onClose: () -> Unit, onConfirm: () -> Unit) {
    val removing = change.role == "remove"
    val access = when (change.role) {
        "remove" -> "将无法继续访问共享内容。已保存到对方本机的副本会保留。"
        "editor" -> "将能查看、新增、修改和移出全部共享卡片。"
        else -> "将能查看和取回全部共享卡片，不能修改共享内容。"
    }
    DockDialog(
        onDismissRequest = onClose,
        title = when (change.role) {
            "remove" -> "移除成员权限？"
            "editor" -> "授予编辑权限？"
            else -> "授予只读权限？"
        },
        message = "在「$space」中，账号 ${change.name} $access",
        confirmText = if (removing) "确认移除" else "确认授权",
        confirmDestructive = removing,
        onConfirm = onConfirm,
    )
}

private fun roleName(role: String) = when (role) { "owner" -> "所有者"; "editor" -> "可编辑"; else -> "只读" }
