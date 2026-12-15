package com.life0423.carddock

import com.life0423.carddock.data.LocalSpace
import com.life0423.carddock.data.SquareIdentity
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.browser.UserBrowser
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.cap.sandbox.SandboxUsageReader
import com.wangzan101.mika.cap.sandbox.RootfsInstaller
import com.wangzan101.mika.cap.sandbox.RuntimeBundle
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.cap.web.WebSites
import com.wangzan101.mika.chat.ConversationStore
import com.wangzan101.mika.chat.CurrentChat
import com.wangzan101.mika.core.agent.FailKind
import com.wangzan101.mika.core.agent.TaskState
import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.settings.ProviderConfig
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.StopReason
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.remote.RemoteTaskService
import com.wangzan101.mika.core.replay.Route
import com.wangzan101.mika.core.run.RunId
import com.wangzan101.mika.core.run.RunPhase
import com.wangzan101.mika.core.run.StoredRun
import com.wangzan101.mika.core.trigger.TriggerDefinition
import com.wangzan101.mika.core.workspace.NioFdSys
import com.wangzan101.mika.core.workspace.WorkspaceFileGate
import com.wangzan101.mika.i18n.ResourceTexts
import com.wangzan101.mika.i18n.UiText
import com.wangzan101.mika.task.DockRoute
import com.wangzan101.mika.task.DockRoutes
import com.wangzan101.mika.task.QueuedFollowUp
import com.wangzan101.mika.task.TaskNotice
import com.wangzan101.mika.task.TaskRun
import com.wangzan101.mika.task.TaskService
import com.wangzan101.mika.task.TriggerRuntime
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 只启动本机回执库；不连接模型、不申请设备操作权限。 */
class ReceiptApplication : MikaApp(), DockRoutes.Host {
    override var routePrefix = ""
    var identity: String? = null
    override val serviceProfile get() = identity ?: routePrefix.takeUnless { it == DockRoutes.Host.DETACHED }?.let { "test_$it" }
    override fun onCreate() {
        UiText.source = ResourceTexts { baseContext.resources }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ReceiptApplication::class)
class SpaceReceiptTest {
    private val app get() = RuntimeEnvironment.getApplication() as ReceiptApplication
    private val tasks get() = RemoteTaskService(app.remoteTasks.localTasks)

    @Test fun historyAccessIsOptInForEachAccountEvenWithOneConnection() {
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        val view = app.phoneHistory
        app.conversations.append("same", Turn("甲的历史", "甲", "succeeded"))
        assertFalse(view.enabled)
        app.historySettings.setHistoryEnabled(true)
        assertTrue(view.enabled)
        assertTrue(view.turns("same", 0, 10).toString().contains("甲的历史"))
        app.routePrefix = LocalSpace.fresh().prefix
        assertFalse(view.enabled)
        assertNull(view.turns("same", 0, 10))
        app.historySettings.setHistoryEnabled(true)
        assertNull(view.turns("same", 0, 10))
        app.conversations.append("same", Turn("乙的历史", "乙", "succeeded"))
        assertFalse(view.conversations(0, 10).toString().contains("甲的历史"))
        app.routePrefix = DockRoutes.Host.DETACHED
        assertFalse(view.enabled)
        app.routePrefix = owner
        val restored = view.turns("same", 0, 10).toString()
        assertTrue(restored.contains("甲的历史"))
        assertFalse(restored.contains("乙的历史"))
    }

    @Test fun fullAssistantDoesNotHoldChatOrDeleteActionsAfterChangingSpace() {
        // Robolectric 没有安装原生库目录，对话模型只读取其路径，不启动沙箱。
        app.applicationInfo.nativeLibraryDir = app.cacheDir.absolutePath
        app.routePrefix = LocalSpace.fresh().prefix
        val original = app.chat
        val remove = app.conversationDeleter
        val share = app.sharedDrafts
        assertSame(original, app.chat)
        app.routePrefix = LocalSpace.fresh().prefix
        assertNotSame(original, app.chat)
        assertNotSame(remove, app.conversationDeleter)
        assertNotSame(share, app.sharedDrafts)
    }

    @Test fun privateAssistantNotesAndRoutesAreBoundToTheirOwnSettingsScreen() {
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        val a = app.memory
        val routes = app.routes
        a.settings().update { it.copy(useMemory = false) }
        a.requestOpen(com.wangzan101.mika.memory.MemoryOpen("甲的草稿"))
        app.routePrefix = LocalSpace.fresh().prefix
        assertNull(app.memory.openRequest.value)
        assertTrue(app.memory.settings().switches.value.useMemory)
        assertNotSame(routes, app.routes)
        app.routePrefix = owner
        assertFalse(app.memory.settings().switches.value.useMemory)
        assertNull(app.memory.openRequest.value)
    }

    @Test fun browserKeepsVisitsAndFavoritesOnlyInTheSignedInProfile() {
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        val original = UserBrowser.of(app)
        original.recent.add("https://one.example.org/books", "正在看的书")
        original.favorites.add("one.example.org")
        app.routePrefix = LocalSpace.fresh().prefix
        val next = UserBrowser.of(app)
        assertTrue(original.open("https://one.example.org/books")?.contains("已切换账号") == true)
        assertTrue(next.recent.entries.value.isEmpty())
        assertTrue(next.favorites.edits.value.pinned.isEmpty())
        assertNotSame(original.sites, next.sites)
        app.routePrefix = owner
        val reopened = UserBrowser.of(app)
        assertEquals("正在看的书", reopened.recent.entries.value.single().title)
        assertEquals(listOf("one.example.org"), reopened.favorites.edits.value.pinned)
        assertSame(original.sites, reopened.sites)
    }

    @Test fun backgroundRemindersStayInTheProfileThatScheduledThem() {
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        val plan = TriggerDefinition("test", "one", "提醒甲", System.currentTimeMillis() + 120_000,
            reminderText = "甲的消息")
        TriggerRuntime.schedule(app, plan)
        app.routePrefix = LocalSpace.fresh().prefix
        assertTrue(TriggerRuntime.list(app).isEmpty())
        assertTrue(app.conversations.turns("one").isEmpty())
        app.routePrefix = owner
        assertEquals(plan, TriggerRuntime.list(app).single())
        TriggerRuntime.runNow(app, plan.id)
        assertEquals("甲的消息", app.conversations.turns("one").single().outcome)
        app.routePrefix = DockRoutes.Host.DETACHED
        assertTrue(TriggerRuntime.list(app).isEmpty())
        assertTrue(app.conversations.turns("one").isEmpty())
    }

    @Test fun channelCursorAndListenerStayWithTheBindingOwner() {
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        val a = app.wechat
        a.store.saveCursor("甲的收件位置")
        app.routePrefix = LocalSpace.fresh().prefix
        assertNotSame(a, app.wechat)
        assertNull(a.channelFor(com.wangzan101.mika.wechat.WechatChannel.ID))
        assertNotEquals("甲的收件位置", app.wechat.store.cursor())
        app.routePrefix = owner
        assertEquals("甲的收件位置", app.wechat.store.cursor())
    }

    @Test fun lateTriggerCannotStartOrDeliverInAnotherAccount() {
        app.routePrefix = LocalSpace.fresh().prefix
        TaskService.startTrigger(app, "仅甲可见", "same", "first")
        val pending = requireNotNull(shadowOf(app).nextStartedService)
        app.routePrefix = LocalSpace.fresh().prefix
        val service = Robolectric.buildService(TaskService::class.java).get()
        val status = service.onStartCommand(pending, 0, 1)
        assertEquals(android.app.Service.START_NOT_STICKY, status)
        assertTrue(app.taskState.runs.value.isEmpty())
        assertTrue(app.conversations.list().isEmpty())

        TriggerRuntime.schedule(app, TriggerDefinition("second", "same", "乙的提醒",
            System.currentTimeMillis() - 1000, reminderText = "仅乙可见"))
        TriggerRuntime.fire(app, pending)
        assertTrue(app.conversations.list().isEmpty())
        TriggerRuntime.fire(app)
        assertEquals("仅乙可见", app.conversations.turns("same").single().outcome)
        app.routePrefix = DockRoutes.Host.DETACHED
        assertTrue(runCatching { TriggerRuntime.schedule(app, TriggerDefinition(
            "pending", "same", "未登录", System.currentTimeMillis() + 1000)) }.isFailure)
    }

    @Test fun floatingChatNeverInheritsUnownedHistoryOrLateTurnsFromAnotherSpace() {
        val old = ConversationStore(app)
        old.append("unclaimed", Turn("旧版来源不明", "旧记录", "success"))
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        val first = ConversationStore.shared(app)
        assertTrue(first.list().isEmpty())
        first.append("thread", Turn("只属于甲", "甲的记录", "success"))
        first.setCurrent(CurrentChat.Open("thread"))
        assertSame(first, app.conversations)
        for (other in listOf(DockRoutes.Host.DETACHED, LocalSpace.fresh().prefix, "")) {
            app.routePrefix = other
            val next = ConversationStore.shared(app)
            assertNotSame(first, next)
            assertNull(next.currentChat())
            assertTrue(next.turns("thread").isEmpty())
            assertTrue(next.list().isEmpty())
        }
        first.append("thread", Turn("任务已中断", "停止", "cancelled"))
        assertTrue(app.conversations.list().isEmpty())
        app.routePrefix = owner
        val restored = ConversationStore.shared(app)
        assertNotSame(first, restored)
        assertEquals(CurrentChat.Open("thread"), restored.currentChat())
        assertEquals(listOf("只属于甲", "任务已中断"), restored.turns("thread").map { it.userText })
        assertEquals("旧记录", old.turns("unclaimed").single().outcome)
    }

    @Test fun workspaceUsageAndScreenFilesAreLimitedToTheMountedSpace() {
        app.applicationInfo.nativeLibraryDir = app.cacheDir.absolutePath
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        fun usage() = SandboxUsageReader(SandboxDirs(app), { app.conversations.list() }, { emptyList() }).read()
        val original = app.userScreens
        val attachment = SandboxDirs(app).workspace("same").apply { mkdirs() }.resolve("note.txt")
        attachment.writeText("甲")
        assertEquals(1, usage().workspaces.size)
        app.routePrefix = LocalSpace.fresh().prefix
        assertTrue(usage().workspaces.isEmpty())
        assertNotSame(original, app.userScreens)
        val other = SandboxDirs(app).workspace("same").apply { mkdirs() }.resolve("note.txt")
        assertFalse(other.exists())
        other.writeText("乙")
        app.routePrefix = owner
        assertEquals("甲", SandboxDirs(app).workspace("same").resolve("note.txt").readText())
    }

    @Test fun clearingFilesOrResettingKeepsOtherSpacesAndUnownedLegacyFiles() = runBlocking {
        app.applicationInfo.nativeLibraryDir = app.cacheDir.absolutePath
        fun dirs() = SandboxDirs(app, WorkspaceFileGate(NioFdSys))
        fun note(folder: java.io.File, text: String) =
            folder.apply { mkdirs() }.resolve("test.txt").apply { writeText(text) }
        app.routePrefix = ""
        val guest = note(dirs().workspace("same"), "游客")
        val legacy = note(dirs().root.resolve("work/c-same"), "旧版")
        app.routePrefix = LocalSpace.fresh().prefix
        val current = dirs()
        val owned = note(current.workspace("same"), "账号")
        assertEquals(0, SandboxUsageReader(current, { emptyList() }, { emptyList() }).clearAll())
        assertFalse(owned.exists())
        assertEquals("游客", guest.readText())
        note(current.workspace("same"), "新附件")
        RootfsInstaller(current, SandboxState(app), RuntimeBundle.bundled(app)).reset()
        assertFalse(owned.exists())
        assertEquals("游客", guest.readText())
        assertEquals("旧版", legacy.readText())
    }

    @Test fun takingGuestHistoryDoesNotAuthorizeItsQueuedCommands() {
        app.applicationInfo.nativeLibraryDir = app.cacheDir.absolutePath
        app.routePrefix = ""
        app.identity = "guest"
        app.conversations.append("same", Turn("已完成", "甲", "succeeded"))
        SandboxDirs(app).workspace("same").apply { mkdirs() }.resolve("receipt.txt").writeText("游客的附件")
        val message = QueuedFollowUp("one", "same", "等上一条结束再执行")
        val drafts = app.sharedDrafts
        assertTrue(app.followUpQueue.add(message))
        app.identity = "member"
        assertEquals(1, app.conversations.turns("same").size)
        assertEquals("游客的附件", SandboxDirs(app).workspace("same").resolve("receipt.txt").readText())
        assertNotSame(drafts, app.sharedDrafts)
        assertTrue(app.followUpQueue.pendingFor("same").isEmpty())
        app.identity = "guest"
        assertEquals(listOf(message), app.followUpQueue.pendingFor("same"))
    }

    @Test fun followUpsWaitForTheirOwnSpaceEvenWhenTheConversationIdMatches() {
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        val original = app.followUpQueue
        val message = QueuedFollowUp("one", "main", "只交给甲")
        assertTrue(original.add(message))
        for (other in listOf(DockRoutes.Host.DETACHED, LocalSpace.fresh().prefix, "")) {
            app.routePrefix = other
            assertTrue(app.followUpQueue.pendingFor("main").isEmpty())
            assertNull(app.followUpQueue.cancel("one"))
        }
        app.routePrefix = owner
        assertNotSame(original, app.followUpQueue)
        assertEquals(listOf(message), app.followUpQueue.pendingFor("main"))
    }

    @Test fun providerAndVoiceNeverFollowThePreviousIdentity() {
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        val first = ProviderStore.get(app)
        val voice = app.voice
        first.connect("测试服务", ProviderConfig.Kind.OpenAiCompat, "https://model.example.invalid/v1", null, emptyList())
        assertEquals(1, first.providers.value.size)
        app.routePrefix = DockRoutes.Host.DETACHED
        assertTrue(app.providers.providers.value.isEmpty())
        app.routePrefix = ""
        assertTrue(ProviderStore.get(app).providers.value.isEmpty())
        assertNotSame(voice, app.voice)
        app.routePrefix = owner
        assertEquals("测试服务", app.providers.providers.value.single().name)
        assertNotSame(first, app.providers)
    }

    @Test fun userCanSummarizeButSwitchingSpaceNeverSendsAnotherDraft() = runBlocking {
        var calls = 0
        val counter = object : ChatModel {
            override val capabilities = Capabilities(true, false, 64000, false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                calls++
                return ModelReply(listOf(Part.Text("用户主动停止")), StopReason.EndTurn, null)
            }
        }
        app.tasks.modelFactory = { _, _ -> counter }
        app.tasks.lightModelFactory = { _, _ -> null }
        val service = Robolectric.buildService(TaskService::class.java).get()
        val run = TaskRun("本机测试", "查看日历", service, this)
        assertEquals("用户主动停止", run.stopSummary("读到了一个日期"))
        assertEquals(1, calls)
        app.routePrefix = DockRoutes.Host.DETACHED
        assertNull(run.stopSummary("不能发出"))
        app.routePrefix = LocalSpace.fresh().prefix
        assertNull(run.stopSummary("切号后也不能发出"))
        app.routePrefix = ""
        assertNull(run.stopSummary("重新进入同一空间仍是旧会话"))
        assertEquals(1, calls)
    }

    @Test fun assistantSitesStayWithWebIdentityEvenWhenTheGuestFilePrefixIsReused() {
        val space = LocalSpace.fresh()
        fun profile(user: String?) = "assistant_" + webProfileName(space, SquareIdentity("https://example.invalid", user))
        val guest = WebSites.registry(app, profile(null))
        guest.markLoggedIn("guest.example")
        guest.challenged("guest.example", "login")
        val moved = WebSites.registry(app, profile("member"))
        assertTrue(moved.list().isEmpty())
        assertTrue(moved.challengedSites().isEmpty())
        moved.markLoggedIn("member.example")
        assertSame(guest, WebSites.registry(app, profile(null)))
        assertEquals("guest.example", guest.list().single().host)
        assertEquals(setOf("guest.example"), guest.challengedSites())
        assertEquals("member.example", moved.list().single().host)
        assertTrue(WebSites.registry(app).list().isEmpty())
    }

    @Test fun scheduledCardsRespectManualBoundariesAndEnqueueOnlyOnce() {
        val routes = DockRoutes(app)
        val route = Route("clock", "检查时钟", 0, listOf("example.clock"), emptyMap(), emptyList(), lastUsedMs = 1)
        val card = DockRoute("clock-card", "检查时钟", "old", DockRoute.Phase.Ready,
            route = route, saved = true, templateId = "t", openPageOnRun = false)
        fun save(row: DockRoute) {
            assertTrue(routes.prefs.edit().putString(row.id, Json.encodeToString(DockRoute.serializer(), row)).commit())
        }
        for (restricted in listOf(
            card.copy(openPageOnRun = true),
            card.copy(askEachTime = true, slots = listOf("现在")),
            card.copy(route = route.copy(disabled = true)),
            card.copy(isTemplate = true),
        )) {
            save(restricted)
            assertNull(routes.execute(card.id, cardSchedule = true))
        }
        assertTrue(tasks.list().isEmpty())
        save(card)
        val id = requireNotNull(routes.execute(card.id, cardSchedule = true))
        assertTrue(requireNotNull(routes.get(card.id)).scheduledRun)
        assertEquals("检查时钟", tasks.get(id).goal)
        assertNull(routes.execute(card.id, cardSchedule = true))
        assertEquals(1, tasks.list().size)
    }

    @Test fun trialIsLinkedBeforeSubmissionAndStorageFailureDoesNotLaunch() {
        val routes = DockRoutes(app)
        assertThrows(IllegalStateException::class.java) {
            routes.trial("检查日历", linkTrial = { error("会话保存失败") })
        }
        assertTrue(routes.all().isEmpty())
        assertTrue(tasks.list().isEmpty())
        var linked: String? = null
        val id = routes.trial("检查日历", linkTrial = {
            assertTrue(tasks.list().isEmpty())
            linked = it
        })
        assertEquals(id, linked)
        assertEquals(id, DockRoutes(app).get(id)?.taskId)
        assertEquals("检查日历", tasks.get(id).goal)
        app.routePrefix = LocalSpace.fresh().prefix
        assertThrows(IllegalStateException::class.java) {
            routes.trial("切号后", linkTrial = { fail("不能再关联旧空间") })
        }
        assertNull(DockRoutes(app).get(id))
    }

    @Test fun receiptSubmittedBeforeLogoutIsCancelledInsteadOfRunningInNextSpace() {
        val old = DockRoutes(app)
        val request = old.trial("读取测试日历")
        val original = tasks.get(request)
        assertEquals("读取测试日历", original.goal)
        val other = LocalSpace.fresh().prefix
        app.routePrefix = other
        assertFalse(old.attached)
        assertThrows(IllegalStateException::class.java) { old.trial("旧窗口再次提交") }
        assertFalse(app.remoteTasks.claimStart(request, local = true))
        assertNull(app.remoteTasks.localTasks.get(request))
        assertTrue(tasks.list().isEmpty())
        assertNull(app.remoteTasks.localNoticeTask(other, TaskNotice(taskId = request)))
        val second = tasks.start("查看闹钟")
        assertTrue(app.remoteTasks.claimStart(second.id, local = true))
        app.routePrefix = ""
        assertNull(app.remoteTasks.localTasks.get(second.id))
        assertEquals(TaskState.Cancelled, tasks.get(request).state)
        old.reconcile(request)
        assertFalse(requireNotNull(old.get(request)).busy)
        assertTrue(old.attached)
    }

    @Test fun interruptedNotificationNeedsTheExactStoredRunAndAnOwnedUnambiguousReceipt() {
        val owner = LocalSpace.fresh().prefix
        app.routePrefix = owner
        val task = tasks.start("查看闹钟")
        val key = UUID.randomUUID().toString()
        app.runStore.save(StoredRun(RunId(key), task.conversation, task.goal, RunPhase.Interrupted))
        app.remoteTasks.ended(task.id, TaskState.Failed("中断", FailKind.Interrupted), emptyList())
        val notice = TaskNotice(task.conversation, key, "interrupted:$key")
        assertNull(app.remoteTasks.localNoticeTask("", notice))
        assertNull(app.remoteTasks.localNoticeTask(owner, notice.copy(threadId = "other")))
        assertNull(app.remoteTasks.localNoticeTask(owner, notice.copy(runKey = UUID.randomUUID().toString())))
        assertEquals(task.id, app.remoteTasks.localNoticeTask(owner, notice)?.id)
        tasks.start("另一次查询", conversation = task.conversation)
        assertNull(app.remoteTasks.localNoticeTask(owner, notice))
        assertEquals(task.id, app.remoteTasks.localNoticeTask(owner, notice.copy(taskId = task.id))?.id)
    }
}
