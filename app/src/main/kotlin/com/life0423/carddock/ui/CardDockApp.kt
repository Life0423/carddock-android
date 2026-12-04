package com.life0423.carddock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.life0423.carddock.R
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockColors

private data class PendingCloudPage(val scope: String, val remoteId: String, val localId: String?, val category: String?) : java.io.Serializable

private enum class SpacePage(val title: String) { Cards("卡片"), Tasks("任务"), Compare("看板"), Cloud("云空间") }

private enum class DockTab(val label: String, val tag: String, val icon: () -> ImageVector) {
    Space("空间", "space", { DockIcons.Layers }),
    Assistant("助手", "assistant", { DockIcons.Conversation }),
    Templates("模板", "templates", { DockIcons.Folder }),
    Profile("我的", "profile", { DockIcons.PersonOutline }),
}

/** 页面只持有导航和表单状态。关闭预览后恢复空间的筛选和滚动位置。 */
@Composable
fun CardDockApp(
    state: PrototypeState,
    actions: PrototypeActions,
    sharedPage: com.life0423.carddock.SharedPage? = null,
    onShareConsumed: () -> Unit = {},
    phoneDestination: String? = null,
    publishedRouteId: String? = null,
    consumeDestination: () -> Unit = {},
    openAccessibilitySettings: () -> Unit = {},
) {
    CardDockTheme {
        var tab by rememberSaveable { mutableStateOf(DockTab.Space) }
        var browsingChats by rememberSaveable { mutableStateOf(false) }
        var groupAssistant by rememberSaveable { mutableStateOf(false) }
        var assistantModel by rememberSaveable { mutableStateOf(false) }
        var pageDraft by rememberSaveable { mutableStateOf<String?>(null) }
        var cardId by rememberSaveable { mutableStateOf<String?>(null) }
        var buildingBoard by rememberSaveable { mutableStateOf(false) }
        var groupId by rememberSaveable { mutableStateOf<String?>(null) }
        var space by rememberSaveable { mutableStateOf(SpacePage.Cards) }
        var cloudNested by remember { mutableStateOf(false) }
        var cloudPage by rememberSaveable { mutableStateOf<PendingCloudPage?>(null) }
        var pageDraftTitle by rememberSaveable { mutableStateOf("") }
        var orderCreator by rememberSaveable { mutableStateOf(false) }
        var beforeSave by rememberSaveable { mutableStateOf<List<String>?>(null) }
        var focusRoute by rememberSaveable { mutableStateOf<String?>(null) }
        var templateVisit by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(phoneDestination, publishedRouteId) {
            if (phoneDestination != null) {
                focusRoute = publishedRouteId
                if (focusRoute != null) templateVisit++
                cardId = null
                groupId = null
                buildingBoard = false
                tab = if (phoneDestination == com.life0423.carddock.MainActivity.SHOW_ROUTE_DRAFTS) DockTab.Templates else DockTab.Space
                space = SpacePage.Cards
                consumeDestination()
            }
        }
        val card = state.cards.firstOrNull { it.id == cardId }
        val group = state.groups.firstOrNull { it.id == groupId }
        val pageState = rememberSaveableStateHolder()
        val snackbar = remember { SnackbarHostState() }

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

        BackHandler(enabled = tab != DockTab.Space && card == null && group == null &&
            state.draft == null && pageDraft == null) { tab = DockTab.Space }

        Scaffold(
            // 助手页输入时整页避让键盘，输入框和其下方的主导航一起上移。
            modifier = if (tab == DockTab.Assistant && card == null && group == null) Modifier.imePadding() else Modifier,
            containerColor = DockColors.Background,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (card == null && group == null && !buildingBoard) NavigationBar(containerColor = DockColors.Surface, tonalElevation = 0.dp) {
                    DockTab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Icon(item.icon(), null) },
                            label = { Text(item.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = DockColors.Mint,
                                selectedTextColor = DockColors.Mint,
                                indicatorColor = DockColors.Raised,
                                unselectedIconColor = DockColors.Muted,
                                unselectedTextColor = DockColors.Muted,
                            ),
                            modifier = Modifier.testTag("tab_${item.tag}"),
                        )
                    }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (tab == DockTab.Space && card == null && group == null && !buildingBoard && !state.loading &&
                    (space != SpacePage.Cloud || !cloudNested)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.carddock_logo), null, Modifier.size(32.dp))
                        Text("卡坞", fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TabRow(selectedTabIndex = space.ordinal, containerColor = DockColors.Background) {
                        SpacePage.entries.forEach { item ->
                            Tab(selected = space == item, onClick = { space = item },
                                text = { Text(item.title, maxLines = 1) })
                        }
                    }
                }
                Box(Modifier.fillMaxSize()) {
                when {
                    state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    buildingBoard -> GroupEditor(state, actions, { groupId = it }) { buildingBoard = false }
                    card != null -> PreviewWindow(card.title, { cardId = null }, closeLabel = "收起") {
                        CardDetail(card, actions, state.templates)
                    }
                    group != null -> pageState.SaveableStateProvider("group:${group.id}") {
                        GroupPreview(group, state.cards, state.notice, actions, state.templates, onClose = { groupId = null })
                    }
                    tab == DockTab.Space && space == SpacePage.Cloud -> pageState.SaveableStateProvider("cloud") {
                        CloudSpaceScreen(state, { space = SpacePage.Cards },
                        onNestedPageChange = { cloudNested = it },
                        onCreateGroup = actions.importBoard,
                        onUseRule = { template, key, id, category -> space = SpacePage.Cards; actions.openCloudRule(template, key, id, category) },
                        onUsePage = { remote, key, id, url ->
                            space = SpacePage.Cards; cloudPage = PendingCloudPage(key.scope, key.id, id, remote.category); pageDraftTitle = remote.title; pageDraft = url
                        })
                    }
                    tab == DockTab.Space && space == SpacePage.Compare -> pageState.SaveableStateProvider(space.name) {
                        BackHandler { space = SpacePage.Cards }
                        BoardHome(state, { buildingBoard = true }, { groupId = it })
                    }
                    tab == DockTab.Space && space == SpacePage.Tasks -> pageState.SaveableStateProvider(space.name) {
                        TaskSpace(state, actions, back = { space = SpacePage.Cards },
                            openCard = { cardId = it }, selectTaskCards = { tab = DockTab.Templates })
                    }
                    else -> pageState.SaveableStateProvider(tab.tag) {
                        when (tab) {
                            DockTab.Space -> SpaceScreen(state, actions,
                                onCreatePage = { pageDraft = "" },
                                onUseOrder = { orderCreator = true; actions.openSpaceTemplate(null) },
                                onRoute = { title, url -> pageDraftTitle = title; pageDraft = url },
                                onBrowseTemplates = { tab = DockTab.Templates },
                                onOpenCard = { groupId = null; cardId = it },
                                onOpenGroup = { cardId = null; groupId = it }, onCreateBoard = { buildingBoard = true })
                            DockTab.Assistant -> {
                                val assistantState = rememberSaveableStateHolder()
                                when {
                                    assistantModel -> PreviewWindow("模型设置", { assistantModel = false }) {
                                        ModelSettingsScreen(initiallyEditing = true, onClose = { assistantModel = false })
                                    }
                                    groupAssistant -> {
                                        BackHandler { groupAssistant = false }
                                        AssistantScreen(state.cards, state.groups, actions.createBoard, actions.dissolveGroup,
                                            onOpenSettings = { assistantModel = true }, onBack = { groupAssistant = false })
                                    }
                                    else -> assistantState.SaveableStateProvider("conversations") {
                                        CardAssistant(state.cards, actions, browsing = browsingChats, onBrowse = { browsingChats = it }, onOpenCard = { cardId = it },
                                            onWorkspace = { groupAssistant = true }, onSettings = { assistantModel = true })
                                    }
                                }
                            }
                            DockTab.Templates -> key(templateVisit) {
                                TemplatesScreen(state.cards, state.templates, actions.openCreator, focusRoute) {
                                    orderCreator = true
                                    actions.openCreator(null)
                                }
                            }
                            DockTab.Profile -> ProfileScreen(state.scenario, actions, openAccessibilitySettings)
                        }
                    }
                }
                }
            }
        }

        state.draft?.let { draft ->
            CreatorSheet(draft, state.templates, actions.copy(
                saveDraft = {
                    beforeSave = if (draft.editingCardId == null) state.cards.map { it.id } else null
                    actions.saveDraft()
                },
                closeCreator = {
                    beforeSave = null
                    orderCreator = false
                    actions.closeCreator()
                },
            ), initialMeituan = orderCreator, onCardCreated = { id ->
                tab = DockTab.Space; space = SpacePage.Cards
                orderCreator = false; cardId = id
            })
        }
        pageDraft?.let { initial ->
            PageCreator(initial, initialTitle = pageDraftTitle, save = { title, target ->
                val source = cloudPage
                beforeSave = if (source?.localId == null) state.cards.map { it.id } else null
                val saved = if (source == null) actions.savePage(title, target) else
                    actions.saveCloudPage(title, target, CloudCardKey(source.scope, source.remoteId), source.localId, source.category)
                if (!saved) beforeSave = null else if (source?.localId != null) cardId = source.localId
                saved
            }, onClose = { pageDraft = null; pageDraftTitle = ""; cloudPage = null })
        }
    }
}
