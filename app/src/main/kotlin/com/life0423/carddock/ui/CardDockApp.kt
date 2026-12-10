package com.life0423.carddock.ui

import android.app.Application
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockEditorialSubNav
import com.life0423.carddock.ui.theme.DockFloatingBottomBar
import com.life0423.carddock.ui.theme.DockNavItem
import com.life0423.carddock.ui.theme.LocalAnimatedVisibilityScope
import com.life0423.carddock.ui.theme.LocalSharedTransitionScope

private data class PendingCloudPage(
    val scope: String,
    val remoteId: String,
    val localId: String?,
    val category: String?,
) : java.io.Serializable

internal enum class SpacePage(val title: String) {
    Cards("卡片"),
    Tasks("流程"),
    Compare("对比"),
    Cloud("云空间"),
}

private enum class DockTab(val label: String, val tag: String, val icon: () -> ImageVector) {
    Space("空间", "space", { DockIcons.Layers }),
    Assistant("助手", "assistant", { DockIcons.Conversation }),
    Templates("模板", "templates", { DockIcons.Folder }),
    Profile("我的", "profile", { DockIcons.PersonOutline }),
}

/**
 * 应用顶层壳层：
 * - 统一提供浅/深色主题、共享元素转场容器（SharedTransitionLayout）与实时框选存储（LocalViewportCrops）。
 * - 品牌头栏永久置顶，彻底消除旧版 TabRow 压在品牌栏之上的结构倒挂；底部采用轻盈悬浮玻璃导航坞。
 */
@Composable
@OptIn(ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
fun CardDockApp(
    state: PrototypeState,
    actions: PrototypeActions,
    sharedPage: com.life0423.carddock.SharedPage? = null,
    onShareConsumed: () -> Unit = {},
    openAccessibilitySettings: () -> Unit = {},
    darkThemeOverride: Boolean? = null,
) {
    val content: @Composable () -> Unit = {
        CardDockAppContent(state, actions, sharedPage, onShareConsumed, openAccessibilitySettings)
    }
    if (darkThemeOverride != null) {
        CardDockTheme(darkTheme = darkThemeOverride, content = content)
    } else {
        CardDockTheme(content = content)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
private fun CardDockAppContent(
    state: PrototypeState,
    actions: PrototypeActions,
    sharedPage: com.life0423.carddock.SharedPage?,
    onShareConsumed: () -> Unit,
    openAccessibilitySettings: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(DockTab.Space) }
    var browsingChats by rememberSaveable { mutableStateOf(false) }
    var chatCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var groupAssistant by rememberSaveable { mutableStateOf(false) }
    var assistantModel by rememberSaveable { mutableStateOf(false) }
    var pageDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var cardId by rememberSaveable { mutableStateOf<String?>(null) }
    var groupId by rememberSaveable { mutableStateOf<String?>(null) }
    var space by rememberSaveable { mutableStateOf(SpacePage.Cards) }
    var cloudPage by rememberSaveable { mutableStateOf<PendingCloudPage?>(null) }
    var pageDraftTitle by rememberSaveable { mutableStateOf("") }
    var orderCreator by rememberSaveable { mutableStateOf(false) }
    var beforeSave by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val card = state.cards.firstOrNull { it.id == cardId }
    val group = state.groups.firstOrNull { it.id == groupId }
    val chatCard = state.cards.firstOrNull { it.id == chatCardId }
    val chatKeyboardVisible = tab == DockTab.Assistant && WindowInsets.isImeVisible
    val pageState = rememberSaveableStateHolder()
    val openTemplateCatalog = {
        pageState.removeState(DockTab.Templates.tag)
        tab = DockTab.Templates
    }
    val snackbar = remember { SnackbarHostState() }
    val application = LocalContext.current.applicationContext as Application
    val conversations = viewModel { AssistantConversations(application) }
    val viewportCrops = remember(application) { ViewportCropStore(application) }
    val webHistory = remember { mutableMapOf<Pair<String, String>, Bundle>() }

    LaunchedEffect(state.cards, state.loading) {
        if (state.loading) return@LaunchedEffect
        val validIds = state.cards.map { it.id }.toSet()
        conversations.updateCards(validIds)
        viewportCrops.retain(validIds)
        if (webHistory.isNotEmpty()) {
            val pages = state.cards.mapNotNull { record -> record.page?.url?.let { record.id to it } }.toSet()
            webHistory.keys.retainAll(pages)
        }
    }

    LaunchedEffect(sharedPage, state.draft, pageDraft, state.loading) {
        if (sharedPage != null && state.draft == null && pageDraft == null && !state.loading) {
            pageDraftTitle = sharedPage.title
            pageDraft = sharedPage.url
            onShareConsumed()
        }
    }
    LaunchedEffect(beforeSave, state.draft, state.cards) {
        val previous = beforeSave ?: return@LaunchedEffect
        if (state.draft != null) return@LaunchedEffect
        val saved = state.cards.firstOrNull { it.id !in previous } ?: return@LaunchedEffect
        tab = DockTab.Space
        space = SpacePage.Cards
        pageState.removeState(DockTab.Space.tag)
        groupId = null
        cardId = saved.id
        beforeSave = null
        orderCreator = false
    }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(it)
            actions.dismissNotice()
        }
    }

    BackHandler(
        enabled = tab != DockTab.Space && card == null && group == null &&
            state.draft == null && pageDraft == null,
    ) { tab = DockTab.Space }

    val navItems = remember {
        DockTab.entries.map { DockNavItem(it.label, it.tag, it.icon()) }
    }
    val showTabs = card == null && group == null && (
        tab != DockTab.Assistant || browsingChats || groupAssistant || assistantModel ||
            (chatCard == null && !chatKeyboardVisible)
        )

    val enableSharedTransitions = LocalView.current.isHardwareAccelerated &&
        !android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    @Composable
    fun MainTabContent() {
        pageState.SaveableStateProvider(tab.tag) {
            when (tab) {
                DockTab.Space -> when (space) {
                    SpacePage.Cards -> SpaceScreen(
                        state = state,
                        actions = actions,
                        webHistory = webHistory,
                        currentSpace = space,
                        onSelectSpace = { space = it },
                        onCreatePage = { pageDraft = "" },
                        onRoute = { title, url -> pageDraftTitle = title; pageDraft = url },
                        onBrowseTemplates = openTemplateCatalog,
                        onOpenCard = { groupId = null; cardId = it },
                        onOpenGroup = { cardId = null; groupId = it },
                    )
                    SpacePage.Cloud -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                        SpaceBrandHeaderRow(onSearchClick = null, onCreateClick = null)
                        DockEditorialSubNav(
                            items = SpacePage.entries.map { it.title },
                            selectedIndex = space.ordinal,
                            onSelect = { space = SpacePage.entries[it] },
                        )
                        Box(Modifier.weight(1f)) {
                            pageState.SaveableStateProvider("cloud") {
                                CloudSpaceScreen(
                                    state = state,
                                    onClose = { space = SpacePage.Cards },
                                    onCreateGroup = actions.createGroup,
                                    onUseRule = { template, key, id, category ->
                                        space = SpacePage.Cards
                                        actions.openCloudRule(template, key, id, category)
                                    },
                                    onUsePage = { remote, key, id, url ->
                                        space = SpacePage.Cards
                                        cloudPage = PendingCloudPage(key.scope, key.id, id, remote.category)
                                        pageDraftTitle = remote.title
                                        pageDraft = url
                                    },
                                )
                            }
                        }
                    }
                    SpacePage.Tasks, SpacePage.Compare -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                        SpaceBrandHeaderRow(onSearchClick = null, onCreateClick = null)
                        DockEditorialSubNav(
                            items = SpacePage.entries.map { it.title },
                            selectedIndex = space.ordinal,
                            onSelect = { space = SpacePage.entries[it] },
                        )
                        Box(Modifier.weight(1f)) {
                            pageState.SaveableStateProvider(space.name) {
                                TaskSpace(
                                    state = state,
                                    actions = actions,
                                    compare = space == SpacePage.Compare,
                                    back = { space = SpacePage.Cards },
                                    openCard = { cardId = it },
                                    openGroup = { groupId = it },
                                )
                            }
                        }
                    }
                }
                DockTab.Assistant -> {
                    val assistantState = rememberSaveableStateHolder()
                    when {
                        assistantModel -> PreviewWindow("模型设置", { assistantModel = false }) {
                            ModelSettingsScreen(initiallyEditing = true, onClose = { assistantModel = false })
                        }
                        groupAssistant -> {
                            BackHandler { groupAssistant = false }
                            AssistantScreen(
                                state.cards,
                                state.groups,
                                actions.createGroup,
                                actions.dissolveGroup,
                                onOpenSettings = { assistantModel = true },
                                onBack = { groupAssistant = false },
                            )
                        }
                        else -> assistantState.SaveableStateProvider("conversations") {
                            CardAssistant(
                                state.cards,
                                actions,
                                chatCard,
                                browsingChats,
                                conversations,
                                chatKeyboardVisible,
                                onBrowse = { browsingChats = true },
                                onSelect = { chatCardId = it; browsingChats = false },
                                onOpenCard = { cardId = it },
                                onWorkspace = { groupAssistant = true },
                                onSettings = { assistantModel = true },
                                onBrowseTemplates = openTemplateCatalog,
                            )
                        }
                    }
                }
                DockTab.Templates -> TemplatesScreen(state.cards, state.templates, actions.openCreator) {
                    orderCreator = true
                    actions.openCreator(null)
                }
                DockTab.Profile -> ProfileScreen(state.scenario, actions, openAccessibilitySettings)
            }
        }
    }

    @Composable
    fun AppShellScaffold(sharedScope: androidx.compose.animation.SharedTransitionScope?) {
        // 缓存最近打开的卡片/组，以便退出共享元素动画期间保持内容完整不闪白。
        var lastCard by remember { mutableStateOf(card) }
        if (card != null) lastCard = card
        var lastGroup by remember { mutableStateOf(group) }
        if (group != null) lastGroup = group

        Scaffold(
            containerColor = DockColors.Background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbar) },
            bottomBar = {
                AnimatedVisibility(
                    visible = showTabs,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
                ) {
                    DockFloatingBottomBar(
                        items = navItems,
                        selectedIndex = tab.ordinal,
                        onSelect = { tab = DockTab.entries[it] },
                    )
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding),
            ) {
                if (state.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = DockColors.Mint,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    // 主界面层：独立 AnimatedVisibility 保证 SaveableStateProvider 永不重复挂载，同时与详情层共享物理边界。
                    AnimatedVisibility(
                        visible = card == null && group == null,
                        enter = fadeIn(tween(200)),
                        exit = fadeOut(tween(180)),
                    ) {
                        CompositionLocalProvider(
                            LocalSharedTransitionScope provides sharedScope,
                            LocalAnimatedVisibilityScope provides this,
                        ) {
                            MainTabContent()
                        }
                    }

                    // 单卡全屏预览层（共享元素无缝展开 + 顶部下拉收起）
                    AnimatedVisibility(
                        visible = card != null,
                        enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = tween(220)),
                        exit = fadeOut(tween(180)),
                    ) {
                        val activeCard = card ?: lastCard
                        if (activeCard != null) {
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides sharedScope,
                                LocalAnimatedVisibilityScope provides this,
                            ) {
                                val reviewedResult = activeCard.reviewedPhoneResult
                                var showManagement by rememberSaveable(activeCard.id) { mutableStateOf(false) }
                                val footer: (@Composable () -> Unit)? = if (!reviewedResult) null else {
                                    {
                                        Button(
                                            onClick = { actions.refreshCard(activeCard.id) },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                                .testTag("refresh_${activeCard.id}"),
                                            shape = RoundedCornerShape(12.dp),
                                        ) { Text("刷新卡片", fontWeight = FontWeight.SemiBold) }
                                    }
                                }
                                PreviewWindow(
                                    title = if (reviewedResult) "空间" else activeCard.title,
                                    onBack = { cardId = null },
                                    closeLabel = "收起",
                                    sharedKey = "card_${activeCard.id}",
                                    compactHeader = reviewedResult,
                                    trailing = {
                                        if (reviewedResult) IconButton({ showManagement = !showManagement },
                                            Modifier.testTag("menu_${activeCard.id}")) {
                                            Icon(DockIcons.MoreHoriz, if (showManagement) "收起卡片操作" else "更多卡片操作")
                                        }
                                    },
                                    footer = footer,
                                ) {
                                    CardDetail(activeCard, actions, reviewedResult, showManagement)
                                }
                            }
                        }
                    }

                    // 对比组全屏预览层
                    AnimatedVisibility(
                        visible = group != null && card == null,
                        enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = tween(220)),
                        exit = fadeOut(tween(180)),
                    ) {
                        val activeGroup = group ?: lastGroup
                        if (activeGroup != null && activeGroup.memberCardIds.all { id -> state.cards.any { it.id == id } }) {
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides sharedScope,
                                LocalAnimatedVisibilityScope provides this,
                            ) {
                                pageState.SaveableStateProvider("group:${activeGroup.id}") {
                                    GroupPreview(
                                        group = activeGroup,
                                        cards = state.cards,
                                        notice = state.notice,
                                        actions = actions,
                                        sharedKey = "group_${activeGroup.id}",
                                        onClose = { groupId = null },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    CompositionLocalProvider(LocalViewportCrops provides viewportCrops) {
        if (enableSharedTransitions) {
            // 真机与模拟器硬件加速环境启用完整 SharedTransitionLayout 共享元素容器转场；
            // Robolectric 软件离屏截图（Canvas.drawRenderNode 不支持）下跳过 RenderNode 层。
            SharedTransitionLayout {
                AppShellScaffold(sharedScope = this)
            }
        } else {
            AppShellScaffold(sharedScope = null)
        }

        state.draft?.let { draft ->
            CreatorSheet(
                draft,
                state.templates,
                actions.copy(
                    saveDraft = {
                        beforeSave = if (draft.editingCardId == null) state.cards.map { it.id } else null
                        actions.saveDraft()
                    },
                    closeCreator = {
                        beforeSave = null
                        orderCreator = false
                        actions.closeCreator()
                    },
                ),
                initialMeituan = orderCreator,
                onWidgetAdded = { id ->
                    actions.closeCreator()
                    tab = DockTab.Space
                    space = SpacePage.Cards
                    groupId = null
                    cardId = id
                },
            )
        }
        pageDraft?.let { initial ->
            PageCreator(
                initial,
                initialTitle = pageDraftTitle,
                saveWidget = if (cloudPage == null) { title, target ->
                    actions.saveWidgetPage(title, target)?.also {
                        tab = DockTab.Space
                        space = SpacePage.Cards
                        groupId = null
                        cardId = it
                    }
                } else null,
                save = { title, target ->
                    val source = cloudPage
                    beforeSave = if (source?.localId == null) state.cards.map { it.id } else null
                    val saved = if (source == null) actions.savePage(title, target) else
                        actions.saveCloudPage(title, target, CloudCardKey(source.scope, source.remoteId), source.localId, source.category)
                    if (!saved) beforeSave = null else if (source?.localId != null) cardId = source.localId
                    saved
                },
                onClose = { pageDraft = null; pageDraftTitle = ""; cloudPage = null },
            )
        }
    }
}
