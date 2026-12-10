package com.life0423.carddock.data

import android.app.Application
import android.content.Context
import androidx.core.util.AtomicFile
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.CompareGroupField
import com.life0423.carddock.core.model.ComparisonFieldReading
import com.life0423.carddock.core.model.SpaceRecords
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.core.model.WidgetPage
import com.life0423.carddock.demo.TemplateCatalog
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 不启动 CardDockApplication。它会再建一个写同一 cards-v1.json 的 store，
 * 两把锁互不相让，读回校验会偶发失败。入口冒烟仍用真实 Application。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AtomicFileCardStoreTest {
    private lateinit var context: Context
    private lateinit var baseFile: File
    private val json = Json { encodeDefaults = true }

    @Before
    fun clearPrivateStore() {
        context = RuntimeEnvironment.getApplication()
        baseFile = File(context.filesDir, "cards-v1.json")
        AtomicFile(baseFile).delete()
    }

    @After
    fun removeTestFiles() {
        baseFile.deleteRecursively()
        AtomicFile(baseFile).delete()
    }

    @Test
    fun nativeRuleAndSourceSurviveAtomicFileReload() = runBlocking {
        val template = com.life0423.carddock.cainiaoEmptyTemplate
        val card = CardRecord("native", template.title, template.kind, template.rule,
            CardSnapshot(listOf(FieldValue("status", "待取状态", "暂无待取包裹")), 123L, "菜鸟 · 当前页面"))
        newStore().save(listOf(card))
        assertEquals(listOf(card), newStore().load())
    }

    @Test
    fun firstLaunchDiffersFromAUserSavedEmptyCollection() = runBlocking {
        val store = newStore()
        assertNull(store.load())

        store.save(emptyList())

        assertEquals(emptyList<CardRecord>(), newStore().load())
        assertEquals("4", json.parseToJsonElement(baseFile.readText()).jsonObject.getValue("version").jsonPrimitive.content)
    }

    @Test
    fun cardRuleAndVerifiedSnapshotSurviveStoreRecreation() = runBlocking {
        val cards = listOf(exampleCard())

        newStore().save(cards)

        assertEquals(cards, newStore().load())
    }

    @Test
    fun aPartialUncommittedWriteKeepsThePreviousCollectionReadable() = runBlocking {
        val cards = listOf(exampleCard())
        newStore().save(cards)
        File(baseFile.path + ".new").writeText("{ incomplete write")

        assertEquals(cards, newStore().load())
    }

    @Test
    fun corruptOrFutureStorageIsNotTreatedAsFirstLaunch() {
        baseFile.writeText("{ broken")
        assertThrows(SerializationException::class.java) { runBlocking { newStore().load() } }
        assertEquals("{ broken", baseFile.readText())

        baseFile.writeText("""{"version":99,"cards":[]}""")
        assertThrows(IOException::class.java) { runBlocking { newStore().load() } }
        assertTrue(baseFile.readText().contains("99"))
    }

    @Test
    fun invalidReplacementDoesNotOverwriteTheSavedCollection() = runBlocking {
        val cards = listOf(exampleCard())
        val store = newStore()
        store.save(cards)

        assertThrows(IOException::class.java) {
            runBlocking { store.save(cards + cards) }
        }

        assertEquals(cards, store.load())
    }

    @Test
    fun aFailedAtomicRenameIsReportedInsteadOfClaimingASuccessfulSave() {
        assertTrue(baseFile.mkdir())
        File(baseFile, "blocking-entry").writeText("keep")

        assertThrows(IOException::class.java) {
            runBlocking { newStore().save(listOf(exampleCard())) }
        }

        assertTrue(baseFile.isDirectory)
        assertEquals("keep", File(baseFile, "blocking-entry").readText())
    }

    @Test
    fun versionOneMigratesWithoutChangingRulesOrSnapshots() = runBlocking {
        val card = exampleCard()
        baseFile.writeText("""{"version":1,"cards":${Json.encodeToString(listOf(card))}}""")
        val loaded = newStore().loadSpace()!!
        assertEquals(SpaceRecords(listOf(card)), loaded)
        val second = card.copy(id = "second")
        val space = SpaceRecords(listOf(card, second), listOf(CompareGroup("group", "对比", listOf(card.id, second.id))))
        newStore().saveSpace(space)
        File(baseFile.path + ".new").writeText("{ incomplete group replacement")
        assertEquals(space, newStore().loadSpace())
        assertEquals("4", json.parseToJsonElement(baseFile.readText()).jsonObject.getValue("version").jsonPrimitive.content)
    }

    @Test
    fun invalidGroupReferencesDoNotOverwriteCardsOrRelations() = runBlocking {
        val card = exampleCard()
        val second = card.copy(id = "second")
        val group = CompareGroup("group", "对比", listOf(card.id, second.id))
        val space = SpaceRecords(listOf(card, second), listOf(group))
        newStore().saveSpace(space)
        val invalid = listOf(
            listOf(group.copy(memberCardIds = listOf(card.id, "missing"))),
            listOf(group.copy(memberCardIds = listOf(card.id, card.id))),
            listOf(group, group.copy(name = "同标识")),
            listOf(group.copy(name = " ")),
        )
        invalid.forEach { groups ->
            assertThrows(IOException::class.java) { runBlocking { newStore().saveSpace(space.copy(groups = groups)) } }
            assertEquals(space, newStore().loadSpace())
        }
    }

    @Test
    fun comparisonReadingsFieldsAndSharedMembersSurviveDiskRoundTrip() = runBlocking {
        val base = exampleCard()
        val read = ComparisonFieldReading("价格", "17元", "app.b", "B", "牛肉饭", 321L)
        val sampled = CardRecord("sample-b", "B 牛肉饭", comparisonReadings = listOf(read), comparisonExpectedObject = "小份牛肉饭",
            snapshot = CardSnapshot(listOf(FieldValue("价格", "价格", "17元")), 321L, "B"))
        val a = CompareGroup("a", "价格", listOf(base.id, sampled.id), "同店同规格",
            listOf(CompareGroupField("门店", true), CompareGroupField("价格")))
        val space = SpaceRecords(listOf(base, sampled), listOf(a, a.copy(id = "b", name = "另一个标准")))
        newStore().saveSpace(space)
        assertEquals(space, newStore().loadSpace())
        assertEquals("app.b", newStore().loadSpace()!!.cards.last().comparisonSourcePackage)
    }

    @Test
    fun versionTwoKeepsSavedGroupsDuringUpgrade() = runBlocking {
        val cards = listOf(exampleCard(), exampleCard().copy(id = "second"))
        val groups = listOf(CompareGroup("group", "旧组", cards.map { it.id }))
        baseFile.writeText("""{"version":2,"cards":${Json.encodeToString(cards)},"groups":${Json.encodeToString(groups)}}""")
        val store = newStore()
        val loaded = store.loadSpace()!!
        assertEquals(SpaceRecords(cards, groups), loaded)
        val pinned = loaded.copy(cards = listOf(cards[0].copy(pinOrder = 1), cards[1]))
        store.saveSpace(pinned)
        assertEquals(pinned, newStore().loadSpace())
    }

    @Test
    fun pageCoverAndPinnedGroupReferenceSurviveRecreation() = runBlocking {
        val task = exampleCard()
        val page = CardRecord("page", "我的书架", page = PageTarget("https://example.com/books", 123L),
            pinOrder = 1, coverUri = "content://pictures/cover")
        val space = SpaceRecords(listOf(task, page), listOf(CompareGroup("group", "阅读", listOf(task.id, page.id))))
        newStore().saveSpace(space)
        assertEquals(space, newStore().loadSpace())
    }

    @Test
    fun demonstratedRouteKeepsSourceStepsAndTargetAcrossStoreRecreation() = runBlocking {
        val route = PageRoute("com.android.settings", "设置",
            listOf(PageNavigationStep("显示"), PageNavigationStep("字体", scrollForward = true)), "显示大小")
        val card = CardRecord("native", "我的显示设置", page = PageTarget(null, 123, route))
        newStore().saveSpace(SpaceRecords(listOf(card)))
        assertEquals(card, newStore().loadSpace()?.cards?.single())
    }

    private fun newStore() = AtomicFileCardStore(context, json)

    @Test
    fun embeddedApplicationEntrySurvivesRestartWithoutAcceptingMixedOrMalformedTargets() = runBlocking {
        val target = PageTarget(null, 123, embeddedActivity = "maps.app/maps.app.MapActivity")
        val card = CardRecord("map", "地图", page = target)
        newStore().save(listOf(card))
        for (invalid in listOf(target.copy(url = "https://example.org"), target.copy(embeddedActivity = "invalid"))) {
            assertThrows(IOException::class.java) {
                runBlocking { newStore().save(listOf(card.copy(page = invalid))) }
            }
        }
        assertEquals(listOf(card), newStore().load())
    }

    @Test
    fun controlCardRemembersLauncherWithoutInventingVerification() = runBlocking {
        val target = PageTarget(null, 0L, controlActivity = "clock.app/clock.app.Main")
        val card = CardRecord("control", "时钟", page = target)
        newStore().save(listOf(card))
        for (invalid in listOf(target.copy(embeddedActivity = target.controlActivity), target.copy(controlActivity = "invalid"))) {
            assertThrows(IOException::class.java) {
                runBlocking { newStore().save(listOf(card.copy(page = invalid))) }
            }
        }
        assertEquals(listOf(card), newStore().load())
    }

    @Test
    fun sameAppShortcutSurvivesReloadWhileMixedTargetsDoNotReplaceSavedCards() = runBlocking {
        val route = PageRoute("books.app", "阅读器", emptyList(), "书架")
        val app = PageTarget(null, 123, route, controlActivity = "books.app/.Main")
        val oldWindow = app.copy(controlActivity = null, embeddedActivity = "books.app/.Window")
        val cards = listOf(CardRecord("books", "阅读", page = app), CardRecord("window", "阅读窗口", page = oldWindow))
        newStore().save(cards)
        val invalid = listOf(
            app.copy(route = route.copy(packageName = "maps.app")),
            app.copy(embeddedActivity = oldWindow.embeddedActivity),
            app.copy(url = "https://example.org"),
            app.copy(controlActivity = null, widget = WidgetPage("books.app", ".Widget", "书架")),
        )
        for (target in invalid) {
            assertThrows(IOException::class.java) { runBlocking { newStore().save(listOf(cards.first().copy(page = target))) } }
        }
        assertEquals(cards, newStore().load())
    }

    @Test
    fun widgetOnlyPageSurvivesReloadAndAmbiguousReplacementKeepsOriginal() = runBlocking {
        val target = PageTarget(null, 123, widget = WidgetPage("reader.app", "reader.app.Bookshelf", "阅读"))
        val card = CardRecord("widget", "书架", page = target)
        newStore().save(listOf(card))
        assertEquals(listOf(card), newStore().load())
        assertThrows(IOException::class.java) {
            runBlocking { newStore().save(listOf(card.copy(page = target.copy(url = "https://example.org")))) }
        }
        assertEquals(listOf(card), newStore().load())
    }

    private fun exampleCard(): CardRecord {
        val template = TemplateCatalog.templates.first()
        return CardRecord(
            id = "saved-card-1",
            title = template.title,
            kind = template.kind,
            rule = template.rule,
            snapshot = CardSnapshot(listOf(FieldValue("pickupCode", "取件码", "A3-6281")), fetchedAt = 1234L),
        )
    }
}
