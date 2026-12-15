package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.DockLanding
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE
import com.life0423.carddock.data.SquareClient
import com.life0423.carddock.data.SquareEntry
import com.life0423.carddock.data.SquareHttpException
import com.life0423.carddock.data.SquarePublication
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import com.life0423.carddock.ui.theme.DockSelectablePill
import com.life0423.carddock.ui.theme.DockSegmentedToggle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 广场搜索、发布和下载共用请求状态。 */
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
                catch (e: Exception) { message = sharedServiceIssue(e, cloud = false) }
                finally { busy = false }
            }
        }
    }
}

/** 只显示本机文案，连接错误中的域名、请求路径和原始响应不应出现在用户界面。 */
internal fun sharedServiceIssue(error: Exception, cloud: Boolean): String = when (error) {
    is SquareHttpException -> when (error.status) {
        400 -> if (cloud) "请检查空间名称、成员或卡片内容" else "请检查模板内容，移除订单号等个人信息"
        401 -> "登录已过期，请重新登录"
        403 -> "当前账号没有操作权限"
        404 -> if (cloud) "共享空间不存在或无法访问" else "模板不存在或已下架"
        409 -> if (cloud) "空间已更新，请刷新后再试" else "已有相同或更新版本，请提高版本号"
        429 -> "操作过于频繁，请稍后再试"
        else -> "服务暂时不可用，请稍后再试"
    }
    is javax.net.ssl.SSLException -> "无法建立安全连接，请稍后重试"
    is java.net.SocketTimeoutException -> "连接超时，请检查网络后重试"
    is java.io.IOException -> "连接失败，请检查网络后重试"
    else -> "操作未完成，请稍后重试"
}

private fun accountIssue(error: Exception): String = when (error) {
    is SquareHttpException -> when (error.status) {
        400 -> "请检查用户名和密码的格式"
        401 -> "用户名或密码不正确，请重新输入"
        403 -> "当前密码不正确，请重新输入"
        409 -> "用户名已被使用，可以直接登录或换个名字"
        429 -> "尝试次数过多，请稍后再试"
        else -> "账号服务暂时不可用，请稍后重试"
    }
    is java.net.SocketTimeoutException -> "连接超时，请检查网络后重试"
    is javax.net.ssl.SSLException -> "无法建立安全连接，请稍后重试"
    is java.net.UnknownHostException, is java.net.ConnectException -> "连接失败，请检查网络后重试"
    else -> "账号服务暂时不可用，请稍后重试"
}

/** 直接登录或注册，未开放账号服务的本机版本不采集凭据。业务页登录后回到原来的页面。 */
@Composable
internal fun SquareAccount(
    client: SquareClient,
    onUseLocal: () -> Unit = {},
    onSignedIn: () -> Unit = {},
    loginLanding: DockLanding = DockLanding.Home,
    back: () -> Unit,
) {
    val container = (LocalContext.current.applicationContext as? CardDockApplication)?.container
    val identity by client.state.collectAsState()
    val signedIn = identity.accountId != null
    var previous by key(client.previousEndpoint) { rememberSaveable { mutableStateOf(false) } }
    val localOnly = !signedIn && !client.loginAvailable
    var register by rememberSaveable { mutableStateOf(false) }
    var name by key(previous, client.previousEndpoint) { rememberSaveable { mutableStateOf("") } }
    var changing by remember { mutableStateOf(false) }
    var changed by remember { mutableStateOf(false) }
    var currentPassword by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var delete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    fun resetForm() {
        focus.clearFocus()
        currentPassword = ""
        password = ""
        repeat = ""
        error = null
    }
    fun request(action: suspend () -> Unit) {
        if (busy) return
        focus.clearFocus()
        busy = true
        error = null
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                error = when {
                    signedIn && e is SquareHttpException && e.status == 401 -> "登录已过期，请重新登录"
                    signedIn && client.state.value.accountId == null -> "本机已退出，网络中断，未能确认远端退出。"
                    else -> accountIssue(e)
                }
            } finally { busy = false }
        }
    }
    fun useLocal() {
        resetForm()
        back()
        onUseLocal()
    }
    fun switchAccountType() {
        resetForm()
        name = ""
        register = false
        previous = !previous
    }
    fun leave() {
        when {
            changing -> { resetForm(); changing = false }
            previous -> switchAccountType()
            else -> back()
        }
    }
    fun submit() {
        val user = name.trim()
        error = when {
            !changing && !user.matches(Regex("[\\p{L}\\p{N}_-]{1,32}")) -> "用户名限 1 至 32 个字，可用汉字、字母、数字、横线和下划线"
            changing && currentPassword.isBlank() -> "请输入当前密码"
            password.isBlank() || password.codePointCount(0, password.length) !in 8..128 -> "密码需要 8 至 128 个字符"
            changing && password == currentPassword -> "新密码不能和当前密码相同"
            (register || changing) && password != repeat -> "两次密码不一致，请核对"
            else -> null
        }
        focus.clearFocus()
        if (error == null) request {
            if (changing) {
                client.changePassword(currentPassword, password)
                resetForm()
                changing = false
                changed = true
                return@request
            }
            // 身份一旦更新，旧界面就会被释放，先记住需要返回的业务页。
            if (container?.square === client) container.afterLogin = loginLanding
            client.signIn(user, password, register, usePrevious = previous)
            resetForm()
            name = ""
            previous = false
            register = false
            onSignedIn()
        }
    }
    LaunchedEffect(client) {
        if (!localOnly || client.previousEndpoint != null) request { client.restore() }
    }
    LaunchedEffect(previous, signedIn, changing) { scroll.scrollTo(0) }
    BackHandler { if (!busy) leave() }
    Column(Modifier.fillMaxSize().spaceBackdrop().safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 500.dp).fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalIconButton(onClick = ::leave, enabled = !busy, colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = DockColors.Surface, contentColor = DockColors.Text)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(20.dp))
            }
            Text(if (changing) "修改密码" else if (signedIn) "账号管理" else "卡坞账号", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = DockColors.Text)
        }
        Column(Modifier.widthIn(max = 500.dp).fillMaxWidth().verticalScroll(scroll)
            .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (localOnly) {
                SpaceIntroduction(
                    "本机空间", "账号服务尚未开放。你可以照常建卡和分组，卡片保存在这台设备上。",
                    PaperArt.Books, "继续在本机使用", ::useLocal,
                )
                error?.let { Text(it, Modifier.testTag("square_error"), color = DockColors.Error) }
            } else {
                val originalAccount = previous || (signedIn && identity.endpoint == client.previousEndpoint)
                DockCardFrame(shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.fillMaxWidth().paperWash(PaperArt.Letter.ink).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(when {
                                    signedIn -> identity.accountName.orEmpty()
                                    previous -> "登录原账号"
                                    register -> "创建账号"
                                    else -> "欢迎回来"
                                }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                                    color = DockColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(when {
                                    changing -> "修改后，其他设备需用新密码登录"
                                    changed && signedIn -> "密码已更新，其他设备需要重新登录"
                                    // 仅旧版曾手动连接过的账号显示来源，便于在输入密码前区分账号归属。
                                    originalAccount -> "原账号 · ${java.net.URI(client.previousEndpoint).rawAuthority}"
                                    signedIn -> "退出后，本机卡片保留在这个账号下"
                                    register -> "暂不支持找回密码，请妥善保存"
                                    else -> "共享卡片，收藏模板"
                                }, style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                            }
                            PaperPicture(PaperArt.Letter, Modifier.size(72.dp))
                        }
                        if (changing) {
                            SettingsField("当前密码", currentPassword, { currentPassword = it; error = null }, "square_current",
                                KeyboardType.Password, !busy, imeAction = ImeAction.Next)
                            SettingsField("新密码", password, { password = it; error = null }, "square_new",
                                KeyboardType.Password, !busy, hint = "8 至 128 个字符", imeAction = ImeAction.Next)
                            SettingsField("确认新密码", repeat, { repeat = it; error = null }, "square_new_repeat",
                                KeyboardType.Password, !busy, imeAction = ImeAction.Done, onDone = ::submit)
                        } else if (!signedIn) {
                            if (!previous) DockSegmentedToggle(
                                options = listOf("登录", "注册"), selectedIndex = if (register) 1 else 0, enabled = !busy,
                                onSelect = { index ->
                                    if (register != (index == 1)) {
                                        resetForm()
                                        register = index == 1
                                    }
                                },
                            )
                            SettingsField("用户名", name, { name = it; error = null }, "square_name",
                                KeyboardType.Text, !busy, hint = if (register) "1 至 32 个字" else null,
                                imeAction = ImeAction.Next)
                            key(register, previous) {
                                SettingsField("密码", password, { password = it; error = null }, "square_password",
                                    KeyboardType.Password, !busy, hint = if (register) "8 至 128 个字符" else null,
                                    imeAction = if (register) ImeAction.Next else ImeAction.Done,
                                    onDone = if (register) null else ::submit)
                            }
                            if (register) SettingsField("确认密码", repeat, { repeat = it; error = null }, "square_repeat",
                                KeyboardType.Password, !busy, imeAction = ImeAction.Done, onDone = ::submit)
                        }
                        error?.let { Text(it, Modifier.testTag("square_error"), color = DockColors.Error,
                            style = MaterialTheme.typography.bodyMedium) }
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        val action = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        if (changing) {
                            Button(onClick = ::submit, enabled = !busy && currentPassword.isNotEmpty() &&
                                password.isNotEmpty() && repeat.isNotEmpty(), modifier = action.testTag("square_change"),
                                shape = RoundedCornerShape(14.dp)) { Text("确认修改") }
                        } else if (signedIn) {
                            if (client.loginAvailable && !originalAccount) Button(
                                onClick = { resetForm(); changed = false; changing = true }, enabled = !busy,
                                shape = RoundedCornerShape(14.dp), modifier = action,
                            ) { Text("修改密码") }
                            OutlinedButton(
                                onClick = { request { client.signOut() } }, enabled = !busy, shape = RoundedCornerShape(14.dp),
                                modifier = action.testTag("square_logout"), border = BorderStroke(.8.dp, DockColors.OutlineStrong),
                            ) { Text("退出登录", color = DockColors.Text) }
                        } else Button(
                            onClick = ::submit,
                            enabled = !busy && name.isNotBlank() && password.isNotEmpty() && (!register || repeat.isNotEmpty()),
                            shape = RoundedCornerShape(14.dp), modifier = action.testTag("square_submit"),
                        ) {
                            Text(when {
                                register -> "注册并登录"
                                previous -> "登录原账号"
                                else -> "登录卡坞"
                            }, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (changing) TextButton(onClick = ::leave, enabled = !busy,
                    modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("取消") }
                else if (!signedIn) TextButton(onClick = ::useLocal, enabled = !busy,
                    modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("继续在本机使用") }
                else if (client.loginAvailable) TextButton({ delete = true }, Modifier.align(Alignment.CenterHorizontally),
                    enabled = !busy) { Text("注销账号", color = DockColors.Error) }
                else Text("退出后，此本机版本无法重新登录。", color = DockColors.Muted)
            }
            if (!signedIn && client.loginAvailable && client.previousEndpoint != null) {
                TextButton(::switchAccountType, Modifier.align(Alignment.CenterHorizontally), enabled = !busy) {
                    Text(if (previous) "返回卡坞账号" else "使用原账号登录", color = DockColors.Muted)
                }
            }
        }
    }

    if (delete) DockDialog(
        onDismissRequest = { delete = false; password = "" },
        title = "永久注销账号？",
        message = "将永久删除账号、已发布模板和关联的云端数据。你也将无法再打开该账号的本机空间，同名注册无法找回。请输入当前密码确认。",
        confirmText = "确认注销",
        confirmEnabled = password.isNotBlank(),
        confirmDestructive = true,
        dismissText = "保留账号",
        onDismiss = { delete = false; password = "" },
        onConfirm = {
            val confirmed = password
            password = ""
            delete = false
            request { client.signOut(confirmed) }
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
            // 键盘完成键只收起输入法，注销必须单独确认。
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false,
                imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun SquareMarket(client: SquareClient, catalog: List<TemplateDefinition>, cards: List<CardRecord>,
    use: (TemplateDefinition) -> Unit, onUseLocal: () -> Unit, back: () -> Unit,
    landing: DockLanding = DockLanding.Market) {
    val identity by client.state.collectAsState()
    var account by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableIntStateOf(when (landing) {
        DockLanding.Favorites -> 1
        DockLanding.Downloads -> 2
        else -> 0
    }) }
    // 搜索词只属于当前广场，切换账号服务或重建页面后不自动重发。
    val origin = identity.endpoint
    var query by remember(origin) { mutableStateOf("") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    if (account) {
        val resume = when (page) {
            1 -> DockLanding.Favorites
            2 -> DockLanding.Downloads
            else -> DockLanding.Market
        }
        SquareAccount(client, onUseLocal, onSignedIn = { account = false }, loginLanding = resume) { account = false }
        return
    }
    BackHandler(onBack = back)
    var entries by remember(identity.endpoint) { mutableStateOf(emptyList<SquareEntry>()) }
    var favorites by remember(identity, account) { mutableStateOf(client.favorites()) }
    var downloads by remember(identity, account) { mutableStateOf(client.downloads()) }
    var publishing by rememberSaveable(identity.accountId) { mutableStateOf(false) }
    var removing by remember { mutableStateOf<SquareEntry?>(null) }
    val (busy, error, act) = squareAction()
    // 先确定旧会话归属，再搜索对应的广场，避免把搜索词发到另一个服务。
    var restored by remember(client) { mutableStateOf(false) }
    LaunchedEffect(client) { act { client.restore(); restored = true } }
    LaunchedEffect(restored, identity.endpoint) {
        if (restored && origin.isNotBlank()) act { entries = client.search(query, origin) }
    }
    val shown = when (page) { 1 -> favorites; 2 -> downloads; else -> entries }
    val browse = { page = 0 }
    val search = { act { entries = client.search(query, origin) } }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().spaceBackdrop().statusBarsPadding(),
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
                            DropdownMenuItem(text = { Text(identity.accountName ?: "登录 / 注册") },
                                onClick = { menu = false; account = true })
                        }
                    }
                }
            }
        }
        if (identity.endpoint.isNotBlank()) item {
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
        if (identity.endpoint.isBlank()) {
            item { MarketEmpty(PaperArt.Deck, "模板广场尚未开放", "浏览本机模板", back) }
        } else if (page != 0 && identity.accountId == null) {
            item { MarketEmpty(PaperArt.Letter, if (page == 1) "登录后查看收藏" else "登录后查看下载记录",
                "登录 / 注册") { account = true } }
        } else if (!busy && shown.isEmpty() && error == null) {
            item {
                when (page) {
                    1 -> MarketEmpty(PaperArt.Deck, "尚未收藏模板",
                        "浏览广场", browse)
                    2 -> MarketEmpty(PaperArt.Files, "尚未下载模板",
                        "浏览广场", browse)
                    else -> if (query.isNotBlank()) MarketEmpty(PaperArt.Files, "没有匹配的模板",
                        "清除搜索") { query = ""; act { entries = client.search("") } }
                    else MarketEmpty(PaperArt.Deck, "还没有公开模板",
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
                else -> if (id?.startsWith("demo.") == true) "模拟设备 · 演示" else base?.title ?: entry.capability
            }
            val fields = candidate?.rule?.steps?.filterIsInstance<RuleStep.ReadField>().orEmpty()
            val saved = favorites.any { it.id == entry.id }
            var menu by remember { mutableStateOf(false) }
            DockCardFrame(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PaperPicture(base?.catalogArt ?: PaperArt.Checklist, Modifier.size(46.dp))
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
    if (publishing) SquarePublish(cards, catalog, onClose = { publishing = false }, onBrowseTemplates = back) { card, publication, title, description, version ->
        // 提交成功才收起草稿。列表刷新失败时也不会让用户误以为还要发布一次。
        client.publish(card.id, title, description, publication, version)
        publishing = false
        query = ""; page = 0
        act {
            entries = client.search("")
        }
    }
    removing?.let { item ->
        DockDialog(
            onDismissRequest = { removing = null },
            title = "下架「${item.title}」？",
            message = "下架后，其他人无法再下载，已下载的副本继续保留。",
            confirmText = "确认下架",
            confirmDestructive = true,
            onConfirm = { removing = null; act { client.unpublish(item); entries = client.search(query, origin) } },
        )
    }
}

@Composable
private fun MarketEmpty(art: PaperArt, title: String, actionLabel: String, action: () -> Unit) {
    DockCardFrame(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().paperWash(art.ink).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                PaperPicture(art, Modifier.size(82.dp))
            }
            Button(
                onClick = action,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(15.dp),
            ) { Text(actionLabel, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
internal fun SquarePublish(cards: List<CardRecord>, catalog: List<TemplateDefinition>, onClose: () -> Unit,
    onBrowseTemplates: () -> Unit,
    publish: suspend (CardRecord, SquarePublication, String, String, Int) -> Unit) {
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
    val (busy, error, submit) = key(id) { squareAction() }
    if (candidates.isEmpty()) {
        DockDialog(onDismissRequest = onClose, title = "先准备一张任务卡",
            message = "从模板试运行并保存，回来就能预览公开字段。运行结果保留在本机。",
            confirmText = "从模板开始", onConfirm = onBrowseTemplates)
        return
    }
    var showMappings by rememberSaveable(id) { mutableStateOf(false) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = DockColors.SurfaceSubtle,
        focusedContainerColor = DockColors.Surface,
        unfocusedBorderColor = DockColors.Outline,
        focusedBorderColor = DockColors.Text,
    )
    DockDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = if (chosen == null) "选择要发布的卡片" else "发布预览",
        confirmText = when { busy -> "发布中"; chosen != null -> "确认发布"; else -> "关闭" },
        confirmEnabled = !busy && (chosen == null || (title.isNotBlank() && (version.toIntOrNull() ?: 0) > 0)),
        dismissText = if (chosen != null && !busy) "关闭" else null,
        onConfirm = {
            if (chosen != null) submit { publish(chosen.first, chosen.second, title.trim(), description.trim(), version.toInt()) }
            else onClose()
        },
    ) {
        if (error != null && chosen != null) Text(error, color = DockColors.Error, style = MaterialTheme.typography.bodyMedium)
        LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (chosen == null) {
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
                            PaperPicture(publication.base.catalogArt, Modifier.size(46.dp))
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
                        PaperPicture(chosen.second.base.catalogArt, Modifier.size(46.dp))
                        Text(chosen.first.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                        TextButton({ id = null }, enabled = !busy) { Text("更换", color = DockColors.Mint) }
                    }
                }
                item { OutlinedTextField(title, { title = it.take(40) }, enabled = !busy, label = { Text("公开名称") },
                    singleLine = true, shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(description, { description = it.take(160) }, enabled = !busy, label = { Text("公开说明") },
                    maxLines = 4, shape = RoundedCornerShape(12.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(version, { version = it }, enabled = !busy, singleLine = true, label = { Text("发布版本") },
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
