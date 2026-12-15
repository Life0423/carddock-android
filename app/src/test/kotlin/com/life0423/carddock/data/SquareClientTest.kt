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
        listOf("http://example.org", "https://token@host.test", "https://host.test?q=x", "http://127.0.0.1.evil.test",
            "https://host.test:0", "https://host.test:188311", "https://host.test:")
            .forEach { url -> assertThrows(IllegalArgumentException::class.java) { SquareClient.checkedEndpoint(url, true) } }
        assertThrows(IllegalArgumentException::class.java) { SquareClient.checkedEndpoint("http://127.0.0.1", false) }
    }

    @Test fun oldChoicesCannotProvisionAReleaseOrReceiveNewRegistrations() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("square-main-v1", 0)
        context.applicationInfo.flags = context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE.inv()
        prefs.edit().putString("endpoint", "http://127.0.0.1:8831").commit()
        val offline = SquareClient(context, serviceUrl = "")
        assertNull(offline.previousEndpoint)
        assertTrue(offline.state.value.endpoint.isEmpty())
        assertTrue(runCatching { offline.signIn("测试", "local-only", true) }.exceptionOrNull() is IllegalStateException)
        prefs.edit().putString("endpoint", "https://old.invalid").commit()
        val local = SquareClient(context, serviceUrl = "")
        assertFalse(local.loginAvailable)
        assertTrue(runCatching { local.signIn("旧账号", "test-only", false, usePrevious = true) }
            .exceptionOrNull() is IllegalStateException)
        assertTrue(runCatching { local.signOut("test-only") }.exceptionOrNull() is IllegalStateException)
        val current = SquareClient(context, serviceUrl = "https://new.invalid")
        assertTrue(runCatching { current.search("原服务的内容", "https://old.invalid") }
            .exceptionOrNull() is IllegalStateException)
        assertEquals("https://new.invalid", current.state.value.endpoint)
        assertEquals("https://old.invalid", current.previousEndpoint)
        assertTrue(runCatching { current.signIn("测试", "local-only", true, usePrevious = true) }
            .exceptionOrNull() is IllegalArgumentException)
        assertNull(SquareClient(context, serviceUrl = "https://old.invalid/").previousEndpoint)
    }

    @Test fun failedRestoreCanReturnToLoginWithoutChangingStoredData() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val vault = PrivateCipherFile(context.filesDir.resolve("bad-session.enc"), "test") { SecretKeySpec(ByteArray(16){21}, "AES") }
        val saved = """{"id":"","name":"旧账号","endpoint":"https://old.invalid","token":"old-only"}"""
        vault.write(saved)
        val client = SquareClient(context, vault, "https://old.invalid")
        assertTrue(runCatching { client.restore() }.isFailure)
        assertNull(client.state.value.accountId)
        client.restore(startFresh = true)
        client.restore()
        assertNull(client.state.value.accountId)
        assertEquals(saved, vault.read())
    }

    @Test fun upgradeOnlyRestoresKnownSessionsWhenTheBuildSupportsReLogin() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val vault = PrivateCipherFile(context.filesDir.resolve("account-upgrade.enc"), "test") { SecretKeySpec(ByteArray(16){21}, "AES") }
        val prefs = context.getSharedPreferences("square-main-v1", 0)
        val saved = """{"id":"alice","name":"旧账号","endpoint":"https://old.invalid","token":"old-only"}"""
        vault.write(saved)
        val unmatched = SquareClient(context, vault, "https://new.invalid")
        unmatched.restore()
        assertNull(unmatched.state.value.accountId)
        assertEquals(saved, vault.read())
        prefs.edit().putString("endpoint", "https://old.invalid").commit()
        val local = SquareClient(context, vault, "")
        local.restore(checkSession = true)
        // 公开包没有重登入口，不能让旧会话把本机卡片带入退出后无法打开的账号。
        assertEquals(SquareIdentity(""), local.state.value)
        local.restore()
        assertNull(local.state.value.accountId)
        assertTrue(runCatching { local.signOut("test-only") }.exceptionOrNull() is IllegalStateException)
        assertEquals(saved, vault.read())
        val upgraded = SquareClient(context, vault, "https://new.invalid")
        upgraded.restore()
        assertEquals(SquareIdentity("https://old.invalid", "alice", "旧账号"), upgraded.state.value)
        assertTrue(runCatching { upgraded.signIn("测试", "test-only", false) }.exceptionOrNull() is IllegalStateException)
        assertTrue(runCatching { upgraded.changePassword("test-only", "other-test") }.exceptionOrNull() is IllegalStateException)
        assertEquals(saved, vault.read())
    }

    @Test fun localBuildLeavesUnreadableLegacySessionsUntouched() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("square-main-v1", 0).edit().putString("endpoint", "https://old.invalid").commit()
        val file = context.filesDir.resolve("old-session.enc")
        file.writeText("truncated")
        val vault = PrivateCipherFile(file, "test")
        val local = SquareClient(context, vault, "")
        local.restore(checkSession = true)
        assertEquals(SquareIdentity(""), local.state.value)
        assertEquals("truncated", file.readText())
    }

    @Test fun launchChecksOnlyTheBundledOriginBeforeShowingLocalCards() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        // 仅在 Robolectric 的本地 HTTP 夹具中允许环回地址，手机包仍只接受 HTTPS。
        context.applicationInfo.flags = context.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
        val vault = PrivateCipherFile(context.filesDir.resolve("startup.enc"), "test") { SecretKeySpec(ByteArray(16){22}, "AES") }
        val server = ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1"))
        val origin = "http://127.0.0.1:${server.localPort}"
        val saved = """{"id":"1","name":"Alice","endpoint":"$origin","token":"test-session"}"""
        val calls = mutableListOf<String>()
        val responder = thread(isDaemon = true) {
            for (status in listOf("200 OK", "503 Unavailable", "401 Unauthorized", "200 OK")) {
                val socket = try { server.accept() } catch (_: SocketException) { return@thread }
                socket.use {
                    val input = it.getInputStream().bufferedReader()
                    val line = input.readLine()
                    val headers = generateSequence { input.readLine() }.takeWhile(String::isNotBlank).toList()
                    if ("Authorization: Bearer test-session" in headers) calls += line
                    val name = if (calls.size == 4) "Bob" else "Alice"
                    val body = """{"name":"$name"}"""
                    it.getOutputStream().write(("HTTP/1.1 $status\r\nContent-Length: ${body.length}\r\n" +
                        "Connection: close\r\n\r\n$body").encodeToByteArray())
                }
            }
        }
        suspend fun coldStart() = SquareClient(context, vault, origin).also { it.restore(checkSession = true) }
        try {
            vault.write(saved)
            assertEquals("1", coldStart().state.value.accountId)
            assertEquals("1", coldStart().state.value.accountId)
            assertEquals(saved, vault.read())
            val expired = coldStart()
            assertNull(expired.state.value.accountId)
            assertEquals(SessionNotice.Expired, expired.sessionNotice)
            assertNull(vault.read())
            vault.write(saved)
            assertNull(coldStart().state.value.accountId)
        } finally {
            server.close()
            responder.join(2000)
        }
        assertEquals(List(4) { "GET /account HTTP/1.1" }, calls)
        vault.write(saved)
        assertEquals("1", coldStart().state.value.accountId)
        vault.write(saved.dropLast(1) + ""","expiresAt":1}""")
        assertNull(coldStart().state.value.accountId)
        assertNull(vault.read())
    }

    @Test fun accountsKeepSeparateFavoritesAndDownloadsAndOnlySendPublicFields() = runBlocking {
        val server = ServerSocket().apply { bind(InetSocketAddress("127.0.0.1", 0)) }
        val id = "12345678-1234-1234-1234-123456789012"
        val entry = """{"id":"$id","title":"公开卡","author":"Alice","version":1,"description":"说明","capability":"express-pickup","downloads":1}"""
        val recorded = mutableListOf<Triple<String,String?,String>>()
        val recipeHeaders = mutableListOf<String?>()
        // 依次模拟当前密码不正确、会话失效，以及重新登录后请求成功。
        val deletions = ArrayDeque(listOf("403 Forbidden", "401 Unauthorized", "200 OK"))
        val rotations = ArrayDeque(listOf("403 Forbidden", "200 OK", "200 OK"))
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
                        path == "/account/password" && rotations.size == 2 ->
                            """{"id":"unexpected","name":"Other","token":"unexpected"}"""
                        path == "/account/password" -> """{"id":"idAlice","name":"Alice","token":"newAlice"}"""
                        else -> "{}"
                    }
                    val status = when (path) {
                        "/account/delete" -> deletions.removeFirst()
                        "/account/password" -> rotations.removeFirst()
                        else -> "200 OK"
                    }
                    val output = text.encodeToByteArray()
                    it.getOutputStream().apply {
                        write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${output.size}\r\nConnection: close\r\n\r\n".encodeToByteArray())
                        write(output); flush()
                    }
                }
            }
        }
        try {
            val context = RuntimeEnvironment.getApplication()
            val vault = PrivateCipherFile(context.filesDir.resolve("market-test.enc"), "test") { SecretKeySpec(ByteArray(16){21}, "AES") }
            context.applicationInfo.flags = context.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
            val service = "http://127.0.0.1:${server.localPort}"
            val c = SquareClient(context, vault, service)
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
            val current = c.state.value
            val badPassword = runCatching { c.changePassword("wrong-password", "changed-test") }.exceptionOrNull()
            assertEquals(403, (badPassword as SquareHttpException).status)
            assertTrue(runCatching { c.changePassword("local-test-only", "changed-test") }.isFailure)
            assertEquals(current, c.state.value)
            c.changePassword("local-test-only", "changed-test")
            assertEquals(current, c.state.value)
            assertFalse(requireNotNull(vault.read()).contains("changed-test"))
            assertEquals("Bearer sessionAlice", recorded.last().second)
            assertEquals(setOf("current", "password"), Json.parseToJsonElement(recorded.last().third).jsonObject.keys)
            val restored = SquareClient(context, vault, service)
            restored.restore()
            assertEquals("idAlice",restored.state.value.accountId)
            assertEquals(listOf(id),restored.downloads().map { it.id })
            restored.unpublish(known)
            assertEquals("Bearer newAlice", recorded.last().second)
            restored.signOut()
            restored.signIn("Bob","local-test-only",false)
            assertTrue(restored.downloads().isEmpty())
            assertTrue(restored.favorites().isEmpty())
            restored.authenticatedRequest("/workspace", buildJsonObject { put("k",1) })
            val wrong = runCatching { restored.signOut("incorrect-test-password") }.exceptionOrNull()
            assertEquals(403, (wrong as SquareHttpException).status)
            assertEquals("idBob", restored.state.value.accountId)
            val expired = runCatching { restored.signOut("local-test-only") }.exceptionOrNull()
            assertEquals(401, (expired as SquareHttpException).status)
            assertEquals(SessionNotice.Expired, restored.sessionNotice)
            assertNull(restored.state.value.accountId)
            assertNull(vault.read())
            restored.signIn("Bob","local-test-only",false)
            assertNull(restored.sessionNotice)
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
