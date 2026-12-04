package com.life0423.carddock.data

import android.app.Application
import android.content.Context
import androidx.core.util.AtomicFile
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.core.model.SpaceRecords
import com.life0423.carddock.core.model.CardSnapshot
import com.life0423.carddock.core.model.FieldValue
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.core.model.PageTarget
import com.life0423.carddock.demo.TemplateCatalog
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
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
        assertEquals("6", json.parseToJsonElement(baseFile.readText()).jsonObject.getValue("version").jsonPrimitive.content)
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
        assertEquals("6", json.parseToJsonElement(baseFile.readText()).jsonObject.getValue("version").jsonPrimitive.content)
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
            listOf(group, group.copy(name = "重复 ID")),
            listOf(group.copy(name = " ")),
        )
        invalid.forEach { groups ->
            assertThrows(IOException::class.java) { runBlocking { newStore().saveSpace(space.copy(groups = groups)) } }
            assertEquals(space, newStore().loadSpace())
        }
        val shared = space.copy(groups = listOf(group, group.copy(id = "another", name = "周末")))
        newStore().saveSpace(shared)
        assertEquals(shared, newStore().loadSpace())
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

    @Test
    fun devVersionOneKeepsPrivateFieldsAndOnlyRunsSupportedRules() = runBlocking {
        val rule = Json.encodeToString(exampleCard().rule)
        val file = """{"version":1,"cards":[
            {"id":"old-demo","title":"原快递","kind":"EXPRESS","rule":$rule,"favorite":true,
             "display":[{"key":"status","label":"我的字段"}],"theme":"PARCEL"},
            {"id":"old-query","title":"旧查询","kind":"QUERY",
             "rule":{"id":"count","sourceId":"com.example.source","targetKey":"learned",
                     "steps":[{"type":"assertTarget","expectedKey":"learned"},
                              {"type":"readField","sourceField":"quantity","outputKey":"count","label":"件数"}],
                     "countRoute":{"page":null,"subject":"Unread",
                         "label":{"role":"TextView","parentRole":"ViewGroup"},
                         "quantity":{"role":"TextView","parentRole":"ViewGroup"}}},
             "localTarget":{"orderNumber":"unit-test-order"},
             "snapshot":{"fields":[{"key":"count","label":"件数","value":"3"}],"fetchedAt":123,
                         "sourceLabel":"本机核验","evidenceDigest":"fixture-only"}}
        ]}"""
        baseFile.writeText(file)
        val original = Json.parseToJsonElement(file).jsonObject.getValue("cards").jsonArray
        val store = newStore()
        val loaded = store.loadSpace()!!
        val (demo, archived) = loaded.cards
        assertEquals(file, baseFile.readText())
        assertEquals(exampleCard().rule, demo.rule)
        assertEquals("old-query", archived.id)
        assertNull(archived.rule)
        assertEquals("3", archived.snapshot!!.fields.single().value)
        assertEquals(123L, archived.snapshot!!.fetchedAt)
        val edited = loaded.copy(cards = listOf(demo.copy(title = "新名称"), archived))
        store.saveSpace(edited)
        assertEquals(edited, newStore().loadSpace())
        val saved = Json.parseToJsonElement(baseFile.readText()).jsonObject.getValue("cards").jsonArray
        assertEquals(original, saved.map { it.jsonObject.getValue("legacyDev") })
    }

    @Test
    fun mainVersionThreeKeepsPageTargetsAndPinsOnNextWrite() = runBlocking {
        val page = CardRecord("page", "旧页面", page = PageTarget("https://example.com", 42), pinOrder = 1)
        baseFile.writeText("""{"version":3,"cards":${Json.encodeToString(listOf(page))}}""")
        val loaded = newStore().loadSpace()!!
        assertEquals(SpaceRecords(listOf(page)), loaded)
        newStore().saveSpace(loaded)
        assertEquals(loaded, newStore().loadSpace())
    }

    @Test
    fun mainVersionFourRetainsPrivateAndCloudReferences() = runBlocking {
        val raw = """{"version":4,"cards":[{"id":"cloud-ref","title":"资料","category":"文件",
            "page":{"url":"https://example.com/books","verifiedAt":321},"originalPrompt":"打开书架",
            "cloud":{"scope":"s","id":"remote-ref"},"coverUri":"content://photos/item",
            "attachments":[{"uri":"content://docs/item","name":"附件","mime":"text/plain","addedAt":234}]
        }]}"""
        baseFile.writeText(raw)
        val store = newStore()
        val space = store.loadSpace()!!
        val saved = space.cards.single()
        assertEquals("cloud-ref", saved.id)
        assertEquals("remote-ref", saved.cloud!!.id)
        assertEquals("content://docs/item", saved.attachments.single().uri)
        assertEquals("content://photos/item", saved.coverUri)
        assertEquals("文件", saved.category)
        assertEquals("打开书架", saved.originalPrompt)
        store.saveSpace(space)
        assertEquals(space, newStore().loadSpace())
    }

    @Test
    fun personalTemplateArchiveShowsBothRevisionsAndOnlyOffersSupportedTrials() {
        val template = TemplateCatalog.templates.first()
        val rule = Json.encodeToString(template.rule)
        val file = File(context.filesDir, "personal-templates-v1.json")
        val raw = """[{"id":"mine","published":{"id":"mine","title":"我的模板","description":"已验证",
            "rule":$rule,"revision":3}, "edit":{"title":"取件草稿","description":"旧用途","prompt":"本机原始需求",
            "candidate":{"title":"去取件","description":"需要绑定","rule":$rule,"opensPickupList":true}}}]"""
        file.writeText(raw)
        val (published, draft) = readLegacyTemplates(context.filesDir, TemplateCatalog.templates)
        assertEquals("已发布 · 第 3 版", published.version)
        assertEquals(template.rule, published.runnable!!.rule)
        assertEquals("我的模板", published.runnable!!.title)
        assertEquals("本机原始需求", draft.prompt)
        assertNull(draft.runnable)
        assertEquals(raw, file.readText())
    }

    @Test
    fun enhancedCatalogRestoresArchivedRuleAfterBasicVersionSavedIt() = runBlocking {
        val template = TemplateCatalog.templates.first()
        val extended = template.copy(rule = template.rule.copy(sourceId = "phone-only"))
        val rule = Json.encodeToString(extended.rule)
        baseFile.writeText("""{"version":1,"cards":[{"id":"keep-id","title":"旧记录","kind":"QUERY",
            "favorite":true,"rule":$rule}]}""")
        val basic = newStore().loadSpace()!!
        val archived = basic.cards.single()
        assertNull(archived.rule)
        newStore().saveSpace(basic.copy(cards = listOf(archived.copy(title = "保留改名", pinOrder = 1))))
        val enhanced = AtomicFileCardStore(context, json, listOf(extended)).loadSpace()!!.cards.single()
        assertEquals("keep-id", enhanced.id)
        assertEquals("保留改名", enhanced.title)
        assertEquals(1, enhanced.pinOrder)
        assertEquals(extended.rule, enhanced.rule)
        assertEquals(archived.legacyDev, enhanced.legacyDev)
    }

    private fun newStore() = AtomicFileCardStore(context, json)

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
