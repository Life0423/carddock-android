package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.life0423.carddock.DockEntry
import com.life0423.carddock.data.SessionNotice
import com.life0423.carddock.data.SpaceChoice
import com.life0423.carddock.data.SquareClient
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 入口与主界面互斥。登录页和归属选择都不挂载任何一方的卡片与助手。 */
@Composable
internal fun EntryScreen(stage: DockEntry, client: SquareClient, choose: (SpaceChoice) -> Unit,
    restartLogin: () -> Unit = {}) {
    CardDockTheme {
        PaperIllustrations {
            when (stage) {
                DockEntry.Loading -> Box(Modifier.fillMaxSize().spaceBackdrop(), contentAlignment = Alignment.Center) {
                    Image(rememberDockFanPainter(false), "正在打开卡坞", Modifier.size(72.dp))
                }
                DockEntry.Welcome -> {
                    var login by rememberSaveable { mutableStateOf(false) }
                    val guest = { choose(SpaceChoice.Guest) }
                    if (login) SquareAccount(client, onUseLocal = guest) { login = false }
                    else WelcomeScreen({ login = true }, guest, client.sessionNotice)
                }
                is DockEntry.Choose -> SpaceDecision(stage, client, choose)
                is DockEntry.Failed -> EntryFailure(stage, client, restartLogin) { choose(SpaceChoice.Auto) }
                is DockEntry.Ready -> Unit
            }
        }
    }
}

/** 直接试拨真实组件。第一次进来时两张纸卡从饭碗后方展开，手势不依赖动画完成。 */
@Composable
internal fun WelcomeScreen(login: () -> Unit, guest: () -> Unit, notice: SessionNotice? = null) {
    var arrived by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { arrived = true }
    BackHandler(expanded) { expanded = false }
    val spread by animateFloatAsState(if (arrived) 1f else 0f,
        spring(dampingRatio = .73f, stiffness = 190f), label = "welcome_fan")

    BoxWithConstraints(Modifier.fillMaxSize().spaceBackdrop().safeDrawingPadding().testTag("welcome"),
        contentAlignment = Alignment.Center) {
        val compact = maxHeight < 670.dp
        val wide = maxWidth >= 600.dp && maxHeight < 540.dp
        val brand: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(rememberDockFanPainter(arrived && !expanded), null, Modifier.size(if (compact) 60.dp else 78.dp))
                Text("卡坞", style = MaterialTheme.typography.headlineLarge, fontSize = 34.sp,
                    fontWeight = FontWeight.Bold, color = DockColors.Text)
            }
        }
        val actions: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (notice != null) {
                    Text(when (notice) {
                        SessionNotice.Expired -> "登录已过期，请重新登录。本机卡片已保留。"
                        SessionNotice.LocalSignOut -> "本机已退出，暂时无法确认服务器是否已退出。"
                    }, Modifier.padding(bottom = 12.dp), color = DockColors.Muted, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium)
                }
                Button(onClick = login, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("welcome_login"),
                    shape = RoundedCornerShape(18.dp)) {
                    Text("登录 / 注册", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = guest, modifier = Modifier.heightIn(min = 48.dp).testTag("welcome_guest")) {
                    Text("先体验一下", color = DockColors.Muted, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        val sample: @Composable () -> Unit = {
            AnimatedContent(expanded, transitionSpec = {
                (fadeIn(tween(200)) + scaleIn(tween(260), initialScale = .93f)) togetherWith
                    (fadeOut(tween(120)) + scaleOut(tween(140), targetScale = .95f))
            }, contentAlignment = Alignment.Center, label = "welcome_deck") { opened ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (opened) {
                        DeckStage(lunchExample, selected, onFocused = { selected = it })
                        TextButton({ expanded = false }, Modifier.testTag("welcome_collapse")) {
                            Text("收起示例", color = DockColors.Accent)
                        }
                    } else {
                        Box(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            val lift = if (compact) 52.dp else 68.dp
                            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(PaperArt.Parcel, PaperArt.Books).forEachIndexed { i, art ->
                                    val shape = RoundedCornerShape(20.dp)
                                    Box(Modifier.weight(1f).height(lift + 56.dp).graphicsLayer {
                                        val side = if (i == 0) -1f else 1f
                                        rotationZ = side * spread * 10f
                                        translationY = (1f - spread) * lift.toPx()
                                        translationX = -side * (1f - spread) * 22.dp.toPx()
                                    }.shadow(4.dp, shape).background(DockColors.Surface, shape),
                                        contentAlignment = Alignment.TopCenter) {
                                        PaperPicture(art, Modifier.padding(top = 2.dp).size(lift + 10.dp))
                                    }
                                }
                            }
                            Box(Modifier.padding(top = lift)) {
                                PaperDeckCover("今天吃什么", lunchExample, "welcome_meal", "welcome_deck",
                                    initialIndex = selected, example = true) { selected = it; expanded = true }
                            }
                        }
                        Text("按住图标左右滑动，或轻点展开", Modifier.padding(top = 16.dp),
                            style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted, textAlign = TextAlign.Center)
                    }
                }
            }
        }

        if (wide) {
            Row(Modifier.widthIn(max = 900.dp).verticalScroll(rememberScrollState()).padding(22.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(.85f), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp)) { brand(); actions() }
                Box(Modifier.weight(1.15f)) { sample() }
            }
        } else {
            Column(Modifier.widthIn(max = 448.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight.coerceAtMost(824.dp)).padding(horizontal = 18.dp, vertical = if (compact) 12.dp else 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceAround) {
                brand()
                Box(Modifier.padding(vertical = 18.dp)) { sample() }
                actions()
            }
        }
    }
}

/** 首次选择只说明数量和去向。未作答或退出时，游客的原文件保持原样。 */
@Composable
private fun SpaceDecision(stage: DockEntry.Choose, client: SquareClient, choose: (SpaceChoice) -> Unit) {
    val (cards, groups) = stage.content
    var leaving by remember { mutableStateOf(false) }
    val count = if (cards == 0) "游客空间里还有本机记录"
        else "$cards 张卡片" + if (groups > 0) " · $groups 个卡组" else ""
    EntryColumn {
        PaperPicture(PaperArt.Portfolio, Modifier.size(124.dp))
        Text(if (cards == 0) "带入游客记录？" else "把游客卡片带到账号？",
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
            color = DockColors.Text, textAlign = TextAlign.Center)
        DockCardFrame(shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().paperWash(PaperArt.Letter.ink).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(count, color = DockColors.Text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("当前账号 · ${stage.identity.accountName}", color = DockColors.Accent,
                    style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text("带入后，卡片、卡册、流程、个人路线和对话仅此账号可见。留在游客空间，这台设备上的其他人也能查看。",
                    color = DockColors.Text, style = MaterialTheme.typography.bodyMedium)
                Text("数据留在本机，不会上传。网页登录状态、模型密钥和待执行指令不会带入。",
                    color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        EntryAction("带入我的账号", "space_take", enabled = !leaving) { choose(SpaceChoice.Take) }
        OutlinedButton({ choose(SpaceChoice.Keep) }, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("space_keep"),
            enabled = !leaving, shape = RoundedCornerShape(16.dp)) { Text("留在游客空间", color = DockColors.Text) }
        LeaveEntry(client, leaving) { leaving = it }
    }
}

@Composable
private fun EntryFailure(stage: DockEntry.Failed, client: SquareClient, restartLogin: () -> Unit, retry: () -> Unit) {
    var leaving by remember { mutableStateOf(false) }
    val identity by client.state.collectAsState()
    EntryColumn {
        PaperPicture(PaperArt.Letter, Modifier.size(108.dp))
        Text(if (stage.restoringLogin) "无法恢复登录" else "无法打开本机空间",
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = DockColors.Text)
        Text("已暂停打开卡片，请重试。原有卡片文件仍保留在这台设备上。",
            style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted, textAlign = TextAlign.Center)
        EntryAction("重试", "entry_retry", enabled = !leaving, action = retry)
        if (stage.restoringLogin) TextButton(restartLogin) {
            Text(if (client.loginAvailable) "返回登录页" else "进入游客空间")
        }
        if (identity.accountId != null) LeaveEntry(client, leaving) { leaving = it }
    }
}

@Composable
private fun LeaveEntry(client: SquareClient, busy: Boolean, onBusy: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    TextButton(onClick = {
        onBusy(true)
        scope.launch {
            try { client.signOut() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = client.state.value.accountId != null }
            finally { onBusy(false) }
        }
    }, enabled = !busy) { Text("退出登录", color = DockColors.Muted) }
    if (failed) Text("退出失败，请重试", color = DockColors.Error)
}

@Composable
private fun EntryColumn(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().spaceBackdrop().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 456.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content)
    }
}

@Composable
private fun EntryAction(title: String, tag: String, enabled: Boolean, action: () -> Unit) {
    Button(action, Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag(tag), enabled = enabled, shape = RoundedCornerShape(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}
