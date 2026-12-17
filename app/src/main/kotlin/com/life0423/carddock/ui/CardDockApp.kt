package com.life0423.carddock.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.life0423.carddock.DockLanding
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CloudCardKey
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.core.session.plainAppEntries
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockColors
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
    Groups("卡组"),
    Tasks("流程"),
}

private enum class LibraryPage { Shared, Pack, Album }

private enum class DockTab(val label: String, val tag: String, val icon: () -> ImageVector) {
    Space("卡坞", "space", { DockIcons.Layers }),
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
        PaperIllustrations {
            CardDockAppContent(state, actions, sharedPage, onShareConsumed, openAccessibilitySettings)
        }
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
    val landing = LocalDockLanding.current
    var templateLanding by rememberSaveable { mutableStateOf(landing) }
    val localSpace = LocalDockSpace.current
    var tab by rememberSaveable { mutableStateOf(when (landing) {
        DockLanding.Shared -> DockTab.Profile
        DockLanding.Market, DockLanding.Favorites, DockLanding.Downloads -> DockTab.Templates
        else -> DockTab.Space
    }) }
    var library by rememberSaveable { mutableStateOf(when (landing) {
        DockLanding.Shared -> LibraryPage.Shared
        DockLanding.Pack -> LibraryPage.Pack
        else -> null
    }) }
    var packOrigin by rememberSaveable { mutableStateOf(false) }
    var packFocus by rememberSaveable { mutableStateOf(Starter.Meal) }
    var pendingStarter by rememberSaveable { mutableStateOf<Starter?>(null) }
    var parcelTrial by rememberSaveable { mutableStateOf(false) }
    var creationId by rememberSaveable { mutableStateOf<String?>(null) }
    var compareCreationId by rememberSaveable { mutableStateOf<String?>(null) }
    var comparisonMembers by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var compareOrigin by rememberSaveable { mutableStateOf<String?>(null) }
    var compareReturnTab by rememberSaveable { mutableStateOf(DockTab.Space) }
    var pricesBeforeCompare by rememberSaveable { mutableStateOf<Boolean?>(null) }
    // 空列表从卡组页开始选卡，非空列表来自首页叠放。离开编辑器后置空。
    var groupSelection by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var deskRevision by rememberSaveable { mutableIntStateOf(0) }
    var addedAppId by rememberSaveable { mutableStateOf<String?>(null) }
    var flowPair by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var choosingGroupCards by rememberSaveable { mutableStateOf(false) }
    var selectionReturnChat by rememberSaveable { mutableStateOf<String?>(null) }
    var creationHistory by rememberSaveable { mutableStateOf(false) }
    var returnToSpace by rememberSaveable { mutableStateOf(false) }
    var browsingChats by rememberSaveable { mutableStateOf(false) }
    var chatCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var groupAssistant by rememberSaveable { mutableStateOf(false) }
    var assistantModel by rememberSaveable { mutableStateOf(false) }
    var pageDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var cardId by rememberSaveable { mutableStateOf<String?>(null) }
    var groupId by rememberSaveable { mutableStateOf<String?>(null) }
    var showExample by rememberSaveable { mutableStateOf(false) }
    var focusedMember by rememberSaveable { mutableIntStateOf(0) }
    var choosingApps by rememberSaveable { mutableStateOf(false) }
    var groupStartCard by rememberSaveable { mutableStateOf<String?>(null) }
    var space by rememberSaveable { mutableStateOf(SpacePage.Cards) }
    var cloudPage by rememberSaveable { mutableStateOf<PendingCloudPage?>(null) }
    var pageEntry by rememberSaveable { mutableStateOf(PageEntry.Web) }
    var pageDraftTitle by rememberSaveable { mutableStateOf("") }
    var orderCreator by rememberSaveable { mutableStateOf(false) }
    var beforeSave by rememberSaveable { mutableStateOf<List<String>?>(null) }
    fun selectedCard() = cardId?.let { id -> state.cards.firstOrNull { it.id == id } }
    fun selectedGroup() = groupId?.let { id -> state.groups.firstOrNull { it.id == id } }
    val card = selectedCard()
    val group = selectedGroup()
    val chatCard = state.cards.firstOrNull { it.id == chatCardId }
    val chatKeyboardVisible = tab == DockTab.Assistant && WindowInsets.isImeVisible
    val pageState = rememberSaveableStateHolder()
    val openLocalCards = {
        library = null
        tab = DockTab.Space
        space = SpacePage.Cards
    }
    val openTemplateCatalog = {
        templateLanding = DockLanding.Home
        pageState.removeState(DockTab.Templates.tag)
        tab = DockTab.Templates
    }
    val snackbar = remember { SnackbarHostState() }
    val application = LocalContext.current.applicationContext as Application
    val album = remember(application, localSpace) { CardAlbum(application, localSpace) }
    var receipt by remember(album) { mutableStateOf<CardReceipt?>(null) }
    var previousCards by remember(album) { mutableStateOf<Map<String, CardRecord>?>(null) }
    fun visibleOnDesk(card: CardRecord) = album.entry(card.id).onDesk(
        state.groups.any { card.id in it.memberCardIds }, card.pinOrder != null)

    // 两个入口都可以重用普通应用卡。隐藏的旧卡归位不产生新的收录记录。
    fun revealApp(id: String, existing: CardRecord?) {
        val returning = existing != null && !visibleOnDesk(existing)
        if (returning || existing == null) album.place(id, Placement.Shown)
        if (returning) receipt = CardReceipt(existing, album.entry(id), acquired = true, restored = true)
        openLocalCards()
        deskRevision++
        addedAppId = id
    }

    val priceBook = remember(application, localSpace) { PriceBook(application, localSpace) }
    val origins = remember(album) { CardOrigins() }
    var pendingTile by remember(album) { mutableStateOf<HomeImprint?>(null) }
    fun showPack(item: Starter = Starter.Meal) {
        packOrigin = library == LibraryPage.Album
        packFocus = item
        library = LibraryPage.Pack
    }
    fun closePack() { library = if (packOrigin) LibraryPage.Album else null }
    // 业务登录先完成原来的操作。只有空白首页能接住邀请，不能打断建卡或外部分享。
    LaunchedEffect(tab, library, state.loading, state.draft, pageDraft, sharedPage) {
        if (tab == DockTab.Space && library == null && !state.loading && !state.collectionLoadFailed &&
            state.cards.isEmpty() && state.draft == null && pageDraft == null && sharedPage == null &&
            album.offerOnHome) showPack()
    }
    val conversations = viewModel { AssistantConversations(application, localSpace) }
    fun openGroup(id: String, index: Int = 0, showPrices: Boolean? = null) {
        focusedMember = index
        pricesBeforeCompare = showPrices
        groupId = id
    }
    fun resumeGroup(id: String) {
        val group = state.groups.firstOrNull { it.id == id } ?: return
        val confirmed = priceBook.read(id).confirmedFor(state.cards)
        val next = group.memberCardIds.indexOfFirst { it !in confirmed }.coerceAtLeast(0)
        openGroup(id, next, showPrices = priceBook.hasRound(id))
    }
    fun openSavedGroup(id: String) {
        showExample = false
        // 在卡组页连续建组时，返回后保留原列表。卡包和其他页创建的组仍回到卡片首页。
        if (tab != DockTab.Space || space != SpacePage.Groups || library != null) openLocalCards()
        openGroup(id)
    }
    fun startCompare() {
        compareReturnTab = tab
        compareCreationId = java.util.UUID.randomUUID().toString()
        assistantModel = false
        tab = DockTab.Assistant
    }
    fun planComparison(ids: List<String>) {
        comparisonMembers = ids
        startCompare()
    }
    fun clearSelection() {
        pageState.removeState("group_editor")
        groupSelection = null
        choosingGroupCards = false
        selectionReturnChat = null
    }
    fun startTask() {
        returnToSpace = tab == DockTab.Space
        creationId = java.util.UUID.randomUUID().toString()
        groupAssistant = false; assistantModel = false
        tab = DockTab.Assistant
    }
    val viewportCrops = remember(application, localSpace) { ViewportCropStore(application, localSpace) }
    val webHistory = viewModel { PageNavigationHistory() }.entries

    LaunchedEffect(state.groups, state.loading, state.collectionLoadFailed) {
        if (!state.loading && !state.collectionLoadFailed) priceBook.retain(state.groups)
    }

    LaunchedEffect(state.cards, state.groups, state.loading, state.collectionLoadFailed) {
        if (state.loading || state.collectionLoadFailed) {
            previousCards = null
            pendingTile = null
            receipt = null
            return@LaunchedEffect
        }
        val currentCards = state.cards.associateBy { it.id }
        // 在清理卡册之前记下旧卡纸色，只有实际增删才触发动效。
        cardReceipt(previousCards, currentCards, album)?.let { change ->
            receipt = change.copy(imprint = pendingTile?.takeIf { !change.acquired && it.id == change.card.id })
            pendingTile = null
        }
        previousCards = currentCards
        val validIds = currentCards.keys
        album.reconcile(validIds, state.groups.mapTo(mutableSetOf()) { it.id })
        conversations.updateCards(validIds)
        viewportCrops.retain(validIds)
        if (webHistory.isNotEmpty()) {
            val pages = state.cards.mapNotNull { record -> record.page?.url?.let { record.id to it } }.toSet()
            webHistory.keys.retainAll(pages)
        }
    }

    // 写盘失败时没有增删事件。短暂保留的原卡画面不参与下一次操作。
    LaunchedEffect(pendingTile) {
        if (pendingTile != null) {
            kotlinx.coroutines.delay(2500L)
            pendingTile = null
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
        if (parcelTrial) {
            if (saved.rule != null) album.bind(Starter.Parcels, saved.id)
            parcelTrial = false
        }
        // 从流程补卡后，关掉详情就能继续选下一张，不必重新切换首页。
        if (space == SpacePage.Tasks && tab == DockTab.Templates && saved.rule != null) {
            tab = DockTab.Space
        } else openLocalCards()
        groupId = null
        beforeSave = null
        orderCreator = false
        if (saved.page?.controlActivity != null && saved.page?.route == null) {
            // 添加应用不自动把首次启动算作使用，也不让不支持嵌入的应用一创建就显示错误。
            cardId = null
            deskRevision++
            addedAppId = saved.id
        } else cardId = saved.id
    }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(it)
            actions.dismissNotice()
        }
    }

    BackHandler(
        enabled = library == null && tab != DockTab.Space && card == null && group == null &&
            state.draft == null && pageDraft == null,
    ) { tab = DockTab.Space }

    if (pendingStarter != null || choosingApps) {
        val item = pendingStarter
        val single = item?.group == false
        val ordinary = remember(state.cards, single) { if (single) state.cards.plainAppEntries() else emptyMap() }
        fun closePicker() {
            pendingStarter = null
            choosingApps = false
            groupStartCard = null
        }
        AppGroupPicker(item?.title.orEmpty(), starter = item,
            startingCard = groupStartCard?.let { id -> state.cards.find { it.id == id } },
            onExisting = if (state.cards.size < 2 || (item != null && !showExample)) null else { {
                closePicker()
                showExample = false
                choosingGroupCards = true
                groupSelection = emptyList()
            } },
            savedTitles = ordinary.mapValues { it.value.title },
            save = { name, apps ->
                if (!single) actions.saveAppGroup(name, apps) else {
                    val component = apps.single().activity
                    // 重用普通入口，保留用户原有标题。已配路线和共享卡独立管理。
                    ordinary[component]?.id ?: actions.saveWidgetPage(name,
                        com.life0423.carddock.core.model.PageTarget(null, 0L, controlActivity = component))
                }
            },
            // 自选其他应用可以只建普通卡组，之前碎掉的场景保持隐藏。
            onActivate = item?.takeUnless { album.pick(it).state == PickState.Broken }?.let { starter ->
                { id -> album.bind(starter, id) }
            },
            onSaved = { id ->
                closePicker()
                if (!single) openSavedGroup(id) else revealApp(id, ordinary.values.firstOrNull { it.id == id })
            },
            onClose = ::closePicker,
        )
    }

    // 叠放与卡组页共用编辑器。对比草稿返回时保留名称和勾选，取消或保存后再清理。
    val selection = groupSelection
    if (selection != null && compareCreationId == null) pageState.SaveableStateProvider("group_editor") {
        val stacked = selection.isNotEmpty()
        GroupEditor(
            state, state.cards, actions, appGroup = stacked || choosingGroupCards, initialSelection = selection,
            onPlan = ::planComparison,
            onFlow = if (!stacked) null else { ids ->
                clearSelection()
                flowPair = ids
                space = SpacePage.Tasks
            },
            onSaved = { id ->
                val fromAssistant = selectionReturnChat != null
                clearSelection()
                if (fromAssistant) openLocalCards() else openSavedGroup(id)
            },
            onClose = {
                val parent = selectionReturnChat
                clearSelection()
                if (parent != null) {
                    compareCreationId = parent
                    tab = DockTab.Assistant
                }
            },
        )
    }

    val navItems = remember {
        DockTab.entries.map { DockNavItem(it.label, it.tag, it.icon()) }
    }
    val showTabs = library == null && !showExample && card == null && group == null && creationId == null && compareCreationId == null && !creationHistory && (
        tab != DockTab.Assistant || browsingChats || groupAssistant || assistantModel ||
            (chatCard == null && !chatKeyboardVisible)
        )

    val enableSharedTransitions = LocalView.current.isHardwareAccelerated &&
        !android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    @Composable
    fun MainTabContent() {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 48 }) togetherWith fadeOut(tween(110))
            },
            label = "main_tab_transition",
        ) { currentTab ->
            pageState.SaveableStateProvider(currentTab.tag) {
                when (currentTab) {
                    DockTab.Space -> AnimatedSpacePages(space, onSelectSpace = { space = it }) { currentSpace, selector ->
                        when (currentSpace) {
                            // 只有成功添加应用才重置旧的搜索与分类，取消选择时保留原位置。
                            SpacePage.Cards -> androidx.compose.runtime.key(deskRevision) {
                                SpaceScreen(
                                    state = state,
                                    actions = actions,
                                    webHistory = webHistory,
                                    selector = selector,
                                    onCreateTask = ::startTask,
                                    onCreatePage = { pageEntry = it; pageDraft = "" },
                                    onBrowseTemplates = openTemplateCatalog,
                                    onOpenCard = { groupId = null; cardId = it },
                                    priceBook = priceBook,
                                    onOpenGroup = { id, index, prices -> cardId = null; openGroup(id, index, prices) },
                                    onExample = { index -> focusedMember = index; showExample = true },
                                    onNewGroup = { id -> groupStartCard = id; choosingApps = true },
                                    onPack = { showPack() },
                                    onAlbum = { library = LibraryPage.Album },
                                    onStack = { groupSelection = it },
                                    addedAppId = addedAppId,
                                    onAppLocated = { addedAppId = null },
                                    onShatter = { id, tile ->
                                        pendingTile = tile
                                        actions.deleteCard(id)
                                    },
                                )
                            }
                            SpacePage.Tasks, SpacePage.Groups -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                                pageState.SaveableStateProvider(currentSpace.name) {
                                    TaskSpace(
                                        state = state,
                                        actions = actions,
                                        compare = currentSpace == SpacePage.Groups,
                                        back = { space = SpacePage.Cards },
                                        onCreateTask = ::startTask, onCreateCompare = ::startCompare,
                                        onCreateAppGroup = { choosingApps = true },
                                        onChooseCards = { groupSelection = emptyList() },
                                        initialSteps = flowPair,
                                        onStepsLoaded = { flowPair = emptyList() },
                                        onBrowseTemplates = openTemplateCatalog,
                                        openCard = { cardId = it },
                                        openGroup = ::resumeGroup,
                                        priceBook = priceBook,
                                        selector = selector,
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
                            compareCreationId != null -> androidx.compose.runtime.key(compareCreationId) {
                                // 从已有卡组发起时只预填可编辑的标题，用户点击发送后才提交。
                                val origin = state.groups.firstOrNull { it.id == compareOrigin }
                                val ids = origin?.memberCardIds ?: comparisonMembers
                                val prompt = remember(ids, state.cards) {
                                    if (ids.isEmpty()) "" else {
                                        val cards = state.cards.associateBy { it.id }
                                        val titles = ids.mapNotNull { cards[it]?.spaceTitle }
                                        "对比${titles.joinToString("、")}，重点看"
                                    }
                                }
                                fun leaveComparison() {
                                    groupId = compareOrigin
                                    comparisonMembers = emptyList()
                                    compareOrigin = null
                                    compareCreationId = null
                                    tab = compareReturnTab
                                }
                                CompareCreationChat(requireNotNull(compareCreationId), actions,
                                    initialInput = prompt,
                                    inputOrigin = when {
                                        origin != null -> "group:${origin.id}"
                                        ids.isNotEmpty() -> "selection:" + org.json.JSONArray(ids).toString()
                                        else -> "groups"
                                    },
                                    existingGroups = if (state.loading || state.collectionLoadFailed) null else state.groups.map { it.id }.toSet(),
                                    onPrices = if (origin != null) ({ pricesBeforeCompare = true; leaveComparison() }) else null,
                                    onBack = ::leaveComparison,
                                    onSaved = { saved ->
                                        if (groupSelection != null) clearSelection()
                                        comparisonMembers = emptyList()
                                        compareOrigin = null
                                        compareCreationId = null
                                        openGroup(saved)
                                        tab = DockTab.Space
                                        space = SpacePage.Groups
                                    },
                                    onChooseExisting = if (ids.isEmpty() && state.cards.size >= 2) ({ parent ->
                                        selectionReturnChat = parent
                                        compareCreationId = null
                                        tab = compareReturnTab
                                        groupSelection = emptyList()
                                    }) else null,
                                    onModelSettings = { currentId ->
                                        // 设置页会移除对比页。记住历史中选中的会话，返回入口仍由原卡组或选卡页决定。
                                        compareCreationId = currentId
                                        assistantModel = true
                                    })
                            }
                            creationId != null -> androidx.compose.runtime.key(creationId) {
                                TaskCreationChat(requireNotNull(creationId), conversations, actions,
                                    onBack = { creationId = null; if (returnToSpace && !creationHistory) tab = DockTab.Space },
                                    onHistory = { creationId = null; creationHistory = true },
                                    onBrowseTemplates = {
                                        creationId = null
                                        creationHistory = false
                                        openTemplateCatalog()
                                    },
                                    onFieldThread = { creationId = it },
                                    onSettings = { assistantModel = true },
                                    onCard = { cardId = it }, onFork = { prompt ->
                                        startTask()
                                        conversations.editCreation(requireNotNull(creationId), prompt)
                                    })
                            }
                            creationHistory -> TaskCreationHistory(conversations, open = { creationId = it }, create = ::startTask, back = {
                                creationHistory = false
                                if (returnToSpace) tab = DockTab.Space
                            })
                            groupAssistant -> {
                                BackHandler { groupAssistant = false }
                                AssistantScreen(
                                    state.cards,
                                    state.groups,
                                    actions.createGroup,
                                    actions.dissolveGroup,
                                    onOpenSettings = { assistantModel = true },
                                    onBack = { groupAssistant = false },
                                    onOpenGroup = { openGroup(it) },
                                    onAddCard = { pageEntry = PageEntry.Application; pageDraft = "" },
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
                                    onSelect = { selected ->
                                        val linked = selected?.let { id -> conversations.creations.values.find { it.cardId == id } }
                                        if (linked != null) {
                                            creationId = linked.id; returnToSpace = false
                                        } else { chatCardId = selected; browsingChats = false }
                                    },
                                    onCreationHistory = { returnToSpace = false; creationHistory = true },
                                    onOpenCard = { cardId = it },
                                    groups = state.groups,
                                    priceBook = priceBook,
                                    onOpenGroup = ::resumeGroup,
                                    onWorkspace = { groupAssistant = true },
                                    onSettings = { assistantModel = true },
                                    onBrowseTemplates = openTemplateCatalog,
                                )
                            }
                        }
                    }
                    DockTab.Templates -> TemplatesScreen(
                        landing = templateLanding,
                        cards = state.cards,
                        templates = state.templates,
                        onUseTemplate = actions.openCreator,
                        onUseLocal = openLocalCards,
                        onUseOrder = {
                            orderCreator = true
                            actions.openCreator(null)
                        },
                        onRoute = { title, url ->
                            pageDraftTitle = title
                            pageDraft = url
                        },
                    )
                    DockTab.Profile -> ProfileScreen(state.scenario, actions, openAccessibilitySettings,
                        afterReset = conversations::cardsReset,
                        collection = {
                            CollectionLinks(state.cards, album, { library = LibraryPage.Album }, { showPack() })
                        },
                        openShared = { library = LibraryPage.Shared },
                        replayGuide = { focusedMember = 0; showExample = true }, onUseLocal = openLocalCards)
                }
            }
        }
    }

    @Composable
    fun AppShellScaffold(sharedScope: androidx.compose.animation.SharedTransitionScope?) {
        // 缓存最近打开的卡片/组，以便退出共享元素动画期间保持内容完整不闪白。
        val window = card?.let { rememberCardWindow(it) }
        var lastWindow by remember { mutableStateOf(window) }
        if (window != null) lastWindow = window
        var lastGroup by remember { mutableStateOf(group) }
        if (group != null) lastGroup = group

        // 两次按下可能落在同一帧。此时预览层还未挂载，要在旧页面和底栏按下时读取最新选择。
        val mainInput = Modifier.pointerInput(state.cards, state.groups) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (library != null || showExample || selectedGroup() != null || selectedCard() != null) down.consume()
            }
        }

        // 在变换结束前把新触点留在最上层。下层模板和正在飞过手指的按钮都不应响应。
        // 只影响新一轮命中测试，已按下的拖动与系统返回不受影响。
        @Composable
        fun PreviewLayer(visible: Boolean, content: @Composable () -> Unit) {
            AnimatedVisibility(
                visible = visible,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(tween(220)) + scaleIn(initialScale = .94f, animationSpec = tween(220)),
                exit = fadeOut(tween(180)),
            ) {
                CompositionLocalProvider(
                    LocalSharedTransitionScope provides sharedScope,
                    LocalAnimatedVisibilityScope provides this,
                    content = content,
                )
                if (transition.currentState != transition.targetState || sharedScope?.isTransitionActive == true) {
                    Box(Modifier.fillMaxSize().pointerInput(Unit) {})
                }
            }
        }

        Scaffold(
            containerColor = DockColors.Background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbar) },
            bottomBar = {
                AnimatedVisibility(
                    visible = showTabs,
                    modifier = mainInput,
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
                        modifier = mainInput,
                        visible = library == null && !showExample && group == null && (window == null || window.keepBackground),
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

                    if (library != null) {
                        Box(Modifier.fillMaxSize().spaceBackdrop().pointerInput(Unit) {}
                            .statusBarsPadding().navigationBarsPadding()) {
                            when (library) {
                            LibraryPage.Shared -> CloudSpaceScreen(
                                state, onClose = { library = null }, onUseLocal = openLocalCards,
                                onBrowseTemplates = { library = null; openTemplateCatalog() },
                                onCreateGroup = actions.createGroup,
                                onUseRule = { template, key, id, category ->
                                    openLocalCards()
                                    actions.openCloudRule(template, key, id, category)
                                },
                                onUsePage = { remote, key, id, url ->
                                    openLocalCards()
                                    cloudPage = PendingCloudPage(key.scope, key.id, id, remote.category)
                                    pageDraftTitle = remote.title
                                    pageDraft = url
                                },
                            )
                            LibraryPage.Pack -> {
                                val parcel = state.templates.find { it.id == "cainiao-summary" }
                                StarterPack(album, packFocus, state,
                                    onActivate = { item -> pendingStarter = item },
                                    onOpen = { item, id ->
                                        if (item.group) openSavedGroup(id) else cardId = id
                                    },
                                    onTrial = if (parcel == null) null else { {
                                        parcelTrial = true
                                        actions.openCreator(parcel)
                                    } },
                                    onAlbum = { library = LibraryPage.Album },
                                    onClose = ::closePack,
                                )
                            }
                            LibraryPage.Album -> AlbumScreen(state, album,
                                onOpen = { cardId = it }, onPack = ::showPack, onUnpin = actions.togglePin,
                                onDelete = actions.deleteCard,
                                onClose = { library = null })
                            null -> Unit
                            }
                        }
                    }
                    PreviewLayer(visible = card != null) {
                        val current = window ?: lastWindow
                        if (current != null) {
                            val activeCard = current.card
                            val creation = conversations.creations.values.find { it.cardId == activeCard.id }
                            CardWindow(current, actions, { cardId = null }, "card_${activeCard.id}",
                                onCreationChat = creation?.let { thread -> {
                                    returnToSpace = tab == DockTab.Space
                                    library = null
                                    cardId = null
                                    creationId = thread.id
                                    tab = DockTab.Assistant
                                } })
                        }
                    }

                    // 示例只借用真实卡组的焦点和手势，不把示例写入空间。
                    PreviewLayer(visible = showExample) {
                        val saved = album.pick(Starter.Meal).target?.takeIf { id -> state.groups.any { it.id == id } }
                        LunchExamplePreview(focusedMember, onClose = { showExample = false }, hasGroup = saved != null) {
                            if (saved == null) pendingStarter = Starter.Meal else openSavedGroup(saved)
                        }
                    }

                    PreviewLayer(visible = group != null && card == null) {
                        val activeGroup = group ?: lastGroup
                        if (activeGroup != null && activeGroup.memberCardIds.all { id -> state.cards.any { it.id == id } }) {
                            androidx.compose.runtime.key(activeGroup.id) {
                                GroupPreview(
                                    group = activeGroup,
                                    priceBook = priceBook,
                                    cards = state.cards,
                                    notice = state.notice,
                                    actions = actions,
                                    sharedKey = "group_${activeGroup.id}",
                                    initialPage = focusedMember,
                                    readingState = pageState,
                                    initialPrices = pricesBeforeCompare,
                                    onBuildComparison = { index, expanded ->
                                        focusedMember = index
                                        pricesBeforeCompare = expanded
                                        compareOrigin = activeGroup.id
                                        groupId = null
                                        startCompare()
                                    },
                                    onClose = { groupId = null },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val overlayHost = remember { FullScreenOverlayHost() }
    val hostContext = LocalContext.current
    val appIsDark = DockColors.isDark
    val effectiveDarkBars = overlayHost.darkSystemBars ?: appIsDark
    LaunchedEffect(effectiveDarkBars) {
        val window = hostContext.findActivity()?.window ?: return@LaunchedEffect
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !effectiveDarkBars
            isAppearanceLightNavigationBars = !effectiveDarkBars
        }
    }
    CompositionLocalProvider(
        LocalAlbum provides album,
        LocalCardGroups provides state.groups,
        LocalCardOrigins provides origins,
        LocalViewportCrops provides viewportCrops,
        LocalFullScreenOverlay provides overlayHost,
    ) {
        Box(Modifier.fillMaxSize()) {
            val backgroundSemantics = if (overlayHost.content != null || receipt != null) Modifier.clearAndSetSemantics {} else Modifier
            Box(Modifier.fillMaxSize().then(backgroundSemantics)) {
                if (enableSharedTransitions) {
                    // 真机与模拟器硬件加速环境启用完整 SharedTransitionLayout 共享元素容器转场；
                    // Robolectric 软件离屏截图（Canvas.drawRenderNode 不支持）下跳过 RenderNode 层。
                    SharedTransitionLayout {
                        AppShellScaffold(sharedScope = this)
                    }
                } else {
                    AppShellScaffold(sharedScope = null)
                }
            }
            // 不透明全屏浮层（网页预览 / 框选器）直接无透底挂载，彻底消除首 ~0.1s 透明淡入叠加底层标题的残影。
            overlayHost.content?.let { overlay ->
                Box(Modifier.fillMaxSize().pointerInput(Unit) {}) {
                    overlay()
                }
            }
            val onHome = tab == DockTab.Space && space == SpacePage.Cards && library == null &&
                card == null && group == null && overlayHost.content == null
            LaunchedEffect(onHome) { if (!onHome) pendingTile = null }
            androidx.lifecycle.compose.LifecycleResumeEffect(album) {
                onPauseOrDispose {
                    pendingTile = null
                    receipt = null
                }
            }
            // 列表已经更新，但状态差分尚未送出回执的那一帧，仍显示原位卡面。
            if (onHome && receipt == null) pendingTile?.let { imprint ->
                if (state.cards.none { it.id == imprint.id }) ImprintedTile(imprint)
            }
            receipt?.let { notice -> CardReceiptOverlay(notice, onHome) { receipt = null } }
        }

        state.draft?.let { draft ->
            CreatorSheet(
                draft,
                state.templates,
                actions.copy(
                    saveDraft = {
                        if (draft.template?.id != "cainiao-summary") parcelTrial = false
                        beforeSave = if (draft.editingCardId == null) state.cards.map { it.id } else null
                        actions.saveDraft()
                    },
                    closeCreator = {
                        beforeSave = null
                        orderCreator = false
                        parcelTrial = false
                        actions.closeCreator()
                    },
                ),
                initialMeituan = orderCreator,
                onWidgetAdded = { id ->
                    if (parcelTrial) album.bind(Starter.Parcels, id)
                    parcelTrial = false
                    actions.closeCreator()
                    openLocalCards()
                    groupId = null
                    cardId = id
                },
            )
        }
        pageDraft?.let { initial ->
            val existing = remember(state.cards, pageEntry) {
                if (pageEntry == PageEntry.Application) state.cards.plainAppEntries() else emptyMap()
            }
            PageCreator(
                initial,
                initialTitle = pageDraftTitle,
                entry = pageEntry,
                savedApplication = { component ->
                    existing[component]?.let { card ->
                        SavedApplication(card.title, visibleOnDesk(card)) { revealApp(card.id, card) }
                    }
                },
                save = { title, target ->
                    val source = cloudPage
                    beforeSave = if (source?.localId == null) state.cards.map { it.id } else null
                    val saved = if (source == null) actions.savePage(title, target) else
                        actions.saveCloudPage(title, target, CloudCardKey(source.scope, source.remoteId), source.localId, source.category)
                    if (!saved) beforeSave = null else if (source?.localId != null) cardId = source.localId
                    saved
                },
                onClose = { pageDraft = null; pageEntry = PageEntry.Web; pageDraftTitle = ""; cloudPage = null },
            )
        }
    }
}
