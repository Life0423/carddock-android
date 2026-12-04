package com.life0423.carddock.data

import android.app.Application
import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.rule.RuleStep
import com.life0423.carddock.demo.TemplateCatalog
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread
import java.net.InetSocketAddress
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SquareClientTest {
    @Test fun customFieldsRoundTripBySourceAndKeepOrderAliasesAndRequiredFields() {
        val base = cainiaoSummaryTemplate
        val catalog = listOf(base)
        val edited = base.rule.copy(id = "edited-card", steps = listOf(RuleStep.AssertTarget(base.rule.targetKey),
            RuleStep.ReadField("details", "where", "取件位置"), RuleStep.ReadField("count", "howMany", "件数"),
            RuleStep.RequireField("howMany")))
        val publication = requireNotNull(SquarePublication.from(edited, catalog))
        assertTrue(publication.custom)
        assertEquals(listOf("where", "howMany"), publication.fields.map { it.output })
        val listing = SquareEntry("id", "作者", 1, "名称", "说明", base.id, 0,
            display = listOf(SquareField("count", "旧标签")), recipe = publication.fields)
        assertEquals(edited.copy(id = base.rule.id), listing.template(catalog)?.rule)
        assertNull(SquarePublication.from(edited.copy(targetKey = "other"), catalog))
        assertFalse(requireNotNull(SquarePublication.from(base.rule, catalog)).custom)

        val count = publication.fields.last()
        val invalid = listOf(emptyList(), listOf(count.copy(key = "private-field")),
            listOf(count.copy(required = false)), listOf(count, count), listOf(count.copy(output = " bad")))
        for (recipe in invalid) assertNull(listing.copy(recipe = recipe).template(catalog))
    }

    @Test fun endpointValidationLimitsHttpToDebugLoopback() {
        assertEquals("https://example.org/base", SquareClient.checkedEndpoint("https://example.org/base/", false))
        assertEquals("http://localhost:8100", SquareClient.checkedEndpoint("http://localhost:8100", true))
        listOf("http://example.org", "https://token@host.test", "https://host.test?q=x", "http://127.0.0.1.evil.test")
            .forEach { url -> assertThrows(IllegalArgumentException::class.java) { SquareClient.checkedEndpoint(url, true) } }
        assertThrows(IllegalArgumentException::class.java) { SquareClient.checkedEndpoint("http://127.0.0.1", false) }
    }

    @Test fun accountsKeepSeparateFavoritesAndDownloadsAndOnlySendPublicFields() = runBlocking {
        val server = ServerSocket().apply { bind(InetSocketAddress("127.0.0.1", 0)) }
        val id = "12345678-1234-1234-1234-123456789012"
        val entry = """{"id":"$id","title":"公开卡","author":"Alice","version":1,"description":"说明","capability":"express-pickup","downloads":1}"""
        val recorded = mutableListOf<Triple<String,String?,String>>()
        val recipeHeaders = mutableListOf<String?>()
        val responder = thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: SocketException) { break }
                socket.use {
                    val input = it.getInputStream().bufferedReader()
                    val first = input.readLine().split(" ")
                    val path = first[1].substringBefore("?")
                    val headers = generateSequence { input.readLine() }.takeWhile { line -> line.isNotEmpty() }
                        .associate { line -> line.substringBefore(":").lowercase() to line.substringAfter(":").trim() }
                    val length = headers["content-length"]?.toIntOrNull() ?: 0
                    // 测试请求正文按字节计长；BufferedReader 的字符长度不能用 Content-Length 替代。
                    val body = if (length == 0) "" else buildString {
                        var count = 0
                        while (count < length) {
                            val char = input.read().toChar()
                            append(char)
                            count += char.toString().encodeToByteArray().size
                        }
                    }
                    synchronized(recorded) {
                        recorded += Triple(path, headers["authorization"], body)
                        if (path.startsWith("/templates")) recipeHeaders += headers["x-carddock-recipe"]
                    }
                    val text = when {
                        path in listOf("/account/login","/account/register") -> {
                            val name = Json.parseToJsonElement(body).jsonObject.getValue("name").jsonPrimitive.content
                            """{"id":"id$name","name":"$name","token":"session$name"}"""
                        }
                        path == "/templates" && first[0] == "GET" -> "[$entry]"
                        path == "/templates/$id/download" -> entry
                        else -> "{}"
                    }
                    val output = text.encodeToByteArray()
                    it.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${output.size}\r\nConnection: close\r\n\r\n".encodeToByteArray())
                        write(output); flush()
                    }
                }
            }
        }
        try {
            val context = RuntimeEnvironment.getApplication()
            val vault = PrivateCipherFile(context.filesDir.resolve("market-test.enc"), "test") { SecretKeySpec(ByteArray(16){21}, "AES") }
            context.applicationInfo.flags = context.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
            val endpoint = "http://127.0.0.1:${server.localPort}"
            val c = SquareClient(context, vault, endpoint)
            c.signIn("Alice","local-test-only",true)
            val known = c.search("公开").single()
            val base = TemplateCatalog.templates.first { it.id == "express-pickup" }
            val publication = requireNotNull(SquarePublication.from(base.rule, listOf(base)))
            c.publish("my-card","公开卡","说明",publication,1)
            val reordered = publication.fields.reversed()
            val customRule = SquareEntry(id, "Alice", 2, "编排", "", base.id, 0, recipe = reordered)
                .template(listOf(base))!!.rule
            c.publish("my-card", "编排", "说明", requireNotNull(SquarePublication.from(customRule, listOf(base))), 2)
            c.toggleFavorite(known)
            c.download(known)
            assertEquals(listOf(id), c.favorites().map { it.id })
            // 旧版本保存的手填地址不能覆盖随包配置，也不能把会话带到另一端点。
            context.getSharedPreferences("square-main-v1", 0).edit().putString("endpoint", endpoint).commit()
            val other = SquareClient(context, vault, "https://other.example")
            other.restore()
            assertEquals("https://other.example", other.state.value.endpoint)
            assertNull(other.state.value.accountId)
            val restored = SquareClient(context, vault, endpoint)
            restored.restore()
            assertEquals("idAlice",restored.state.value.accountId)
            assertEquals(listOf(id),restored.downloads().map { it.id })
            restored.unpublish(known)
            restored.signOut()
            restored.signIn("Bob","local-test-only",false)
            assertTrue(restored.downloads().isEmpty())
            assertTrue(restored.favorites().isEmpty())
            restored.authenticatedRequest("/workspace", buildJsonObject { put("k",1) })
            restored.signOut("local-test-only")
            assertNull(restored.state.value.accountId)
            val posts = recorded.filter { it.first == "/templates" && it.third.isNotEmpty() }
            assertEquals("Bearer sessionAlice",posts.first().second)
            assertEquals(setOf("localId","title","description","version","capability","display"),Json.parseToJsonElement(posts.first().third).jsonObject.keys)
            val custom = Json.parseToJsonElement(posts.last().third).jsonObject
            assertEquals(setOf("localId","title","description","version","capability","recipe"),custom.keys)
            assertEquals(reordered, Json.decodeFromJsonElement<List<SquareRecipeField>>(custom.getValue("recipe")))
            assertTrue(recipeHeaders.all { it == "1" })
            assertEquals("Bearer sessionBob",recorded.single { it.first == "/workspace" }.second)
        } finally { server.close(); responder.join(2000) }
    }
}
