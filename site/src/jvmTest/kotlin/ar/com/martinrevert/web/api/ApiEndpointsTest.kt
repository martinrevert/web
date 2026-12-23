package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.TestSupport
import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.i18n.PostTranslator
import ar.com.martinrevert.web.model.BlogPost
import ar.com.martinrevert.web.model.BlogPostRequest
import ar.com.martinrevert.web.model.ChatRequest
import ar.com.martinrevert.web.model.ChatResponse
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.text
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApiEndpointsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @BeforeTest
    fun setUp() {
        BlogDatabase.dataSourceOverride = TestSupport.createH2DataSource()
        PostTranslator.webhookUrlProvider = { null }
        BlogTranslationManager.runAsync = false
        BlogTranslationManager.resetForTest()
        chatWebhookUrlProvider = { null }
        chatWebhookAuthProvider = { null }
        chatClock = { System.currentTimeMillis() }
        resetChatGuardsForTest()
    }

    @AfterTest
    fun tearDown() {
        BlogDatabase.dataSourceOverride = null
        PostTranslator.webhookUrlProvider = { System.getenv("N8N_TRANSLATE_WEBHOOK_URL") }
        BlogTranslationManager.runAsync = true
        BlogTranslationManager.resetForTest()
        chatWebhookUrlProvider = { System.getenv("N8N_CHAT_WEBHOOK_URL") }
        chatWebhookAuthProvider = {
            val user = System.getenv("N8N_CHAT_BASIC_AUTH_USER")?.trim().orEmpty()
            val pass = System.getenv("N8N_CHAT_BASIC_AUTH_PASS")?.trim().orEmpty()
            if (user.isNotEmpty() && pass.isNotEmpty()) user to pass else null
        }
        chatClock = { System.currentTimeMillis() }
        resetChatGuardsForTest()
    }

    @Test
    fun helloEndpointReturnsGreetingJson() = runTest {
        val ctx = TestSupport.apiContext()
        hello(ctx)
        assertEquals(200, ctx.res.status)
        assertTrue(ctx.res.body!!.text().contains("Hola Mundo desde Kobweb JVM!"))
    }

    @Test
    fun sitemapEndpointListsStaticAndPublishedPostsAndSurvivesDbFailure() = runTest {
        BlogDatabase.createPost(BlogPostRequest(title = "Public Post", slug = "public-post", published = true))
        BlogDatabase.createPost(BlogPostRequest(title = "Draft Post", slug = "draft-post", published = false))

        val ctx = TestSupport.apiContext()
        sitemap(ctx)
        val xml = ctx.res.body!!.text()
        assertEquals(200, ctx.res.status)
        assertTrue(xml.contains("https://martinrevert.com.ar/"))
        assertTrue(xml.contains("https://martinrevert.com.ar/blog"))
        assertTrue(xml.contains("slug=public-post"))
        assertFalse(xml.contains("slug=draft-post"))

        // DB failure still returns valid static sitemap
        BlogDatabase.dataSourceOverride = TestSupport.failingDataSource()
        val fallbackCtx = TestSupport.apiContext()
        sitemap(fallbackCtx)
        assertEquals(200, fallbackCtx.res.status)
        assertTrue(fallbackCtx.res.body!!.text().contains("<urlset"))
    }

    @Test
    fun postEndpointHandlesIdSlugDraftNotFoundAndError() = runTest {
        val pub = BlogDatabase.createPost(BlogPostRequest(title = "Pub", slug = "pub-slug", published = true))
        val draft = BlogDatabase.createPost(BlogPostRequest(title = "Draft", slug = "draft-slug", published = false))

        // By ID
        val byId = TestSupport.apiContext(params = mapOf("id" to pub.id.toString()))
        post(byId)
        assertEquals(200, byId.res.status)
        assertEquals("Pub", json.decodeFromString<BlogPost>(byId.res.body!!.text()).title)

        // By slug (published)
        val bySlug = TestSupport.apiContext(params = mapOf("slug" to "pub-slug"))
        post(bySlug)
        assertEquals(200, bySlug.res.status)

        // Draft hidden without all=true, visible with all=true
        val hiddenDraft = TestSupport.apiContext(params = mapOf("slug" to "draft-slug"))
        post(hiddenDraft)
        assertEquals(404, hiddenDraft.res.status)

        val visibleDraft = TestSupport.apiContext(params = mapOf("slug" to draft.slug, "all" to "true"))
        post(visibleDraft)
        assertEquals(200, visibleDraft.res.status)

        // Missing params -> 404
        val emptyParams = TestSupport.apiContext()
        post(emptyParams)
        assertEquals(404, emptyParams.res.status)

        // DB outage -> 500
        BlogDatabase.dataSourceOverride = TestSupport.failingDataSource()
        val errCtx = TestSupport.apiContext(params = mapOf("slug" to "pub-slug"))
        post(errCtx)
        assertEquals(500, errCtx.res.status)
    }

    @Test
    fun postsEndpointCoversCrudRetranslateValidationAndErrors() = runTest {
        // POST empty body -> 400
        val emptyPost = TestSupport.apiContext(method = HttpMethod.POST, bodyText = "")
        posts(emptyPost)
        assertEquals(400, emptyPost.res.status)

        // POST blank title -> 400
        val blankTitle = TestSupport.apiContext(
            method = HttpMethod.POST,
            bodyText = json.encodeToString(BlogPostRequest(title = "   "))
        )
        posts(blankTitle)
        assertEquals(400, blankTitle.res.status)

        // POST valid create -> 201
        val createCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            bodyText = json.encodeToString(BlogPostRequest(title = "New Article", excerpt = "Ex", published = true))
        )
        posts(createCtx)
        assertEquals(201, createCtx.res.status)
        val created = json.decodeFromString<BlogPost>(createCtx.res.body!!.text())

        // GET list
        val getCtx = TestSupport.apiContext(method = HttpMethod.GET, params = mapOf("all" to "true", "lang" to "en"))
        posts(getCtx)
        assertEquals(200, getCtx.res.status)
        assertEquals(1, json.decodeFromString<List<BlogPost>>(getCtx.res.body!!.text()).size)

        // POST retranslate (success + 404)
        val retranslateOk = TestSupport.apiContext(
            method = HttpMethod.POST,
            params = mapOf("action" to "retranslate", "id" to created.id.toString())
        )
        posts(retranslateOk)
        assertEquals(200, retranslateOk.res.status)

        val retranslate404 = TestSupport.apiContext(
            method = HttpMethod.POST,
            params = mapOf("action" to "retranslate", "id" to "99999")
        )
        posts(retranslate404)
        assertEquals(404, retranslate404.res.status)

        // PUT missing id -> 400, unknown id -> 404, valid -> 200
        val putNoId = TestSupport.apiContext(method = HttpMethod.PUT, bodyText = "{}")
        posts(putNoId)
        assertEquals(400, putNoId.res.status)

        val put404 = TestSupport.apiContext(
            method = HttpMethod.PUT,
            params = mapOf("id" to "99999"),
            bodyText = json.encodeToString(BlogPostRequest(title = "Updated"))
        )
        posts(put404)
        assertEquals(404, put404.res.status)

        val putOk = TestSupport.apiContext(
            method = HttpMethod.PUT,
            params = mapOf("id" to created.id.toString()),
            bodyText = json.encodeToString(BlogPostRequest(title = "Updated Article"))
        )
        posts(putOk)
        assertEquals(200, putOk.res.status)
        assertEquals("Updated Article", json.decodeFromString<BlogPost>(putOk.res.body!!.text()).title)

        // Unsupported method -> 405
        val patchCtx = TestSupport.apiContext(method = HttpMethod.PATCH)
        posts(patchCtx)
        assertEquals(405, patchCtx.res.status)

        // DELETE missing id -> 400, valid -> 200, again -> 404
        val delNoId = TestSupport.apiContext(method = HttpMethod.DELETE)
        posts(delNoId)
        assertEquals(400, delNoId.res.status)

        val delOk = TestSupport.apiContext(method = HttpMethod.DELETE, params = mapOf("id" to created.id.toString()))
        posts(delOk)
        assertEquals(200, delOk.res.status)

        val del404 = TestSupport.apiContext(method = HttpMethod.DELETE, params = mapOf("id" to created.id.toString()))
        posts(del404)
        assertEquals(404, del404.res.status)

        // DB failure -> 500
        BlogDatabase.dataSourceOverride = TestSupport.failingDataSource()
        val dbErr = TestSupport.apiContext(method = HttpMethod.GET)
        posts(dbErr)
        assertEquals(500, dbErr.res.status)
    }

    @Test
    fun chatEndpointCoversAllStatusCodesAndReplyFormats() = runTest {
        // Non-POST -> 405
        val getCtx = TestSupport.apiContext(method = HttpMethod.GET)
        chat(getCtx)
        assertEquals(405, getCtx.res.status)

        // Blank message -> 400
        val blankCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            bodyText = json.encodeToString(ChatRequest("sess-1", "   "))
        )
        chat(blankCtx)
        assertEquals(400, blankCtx.res.status)

        // Invalid session ID -> 400
        val badSessionCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            bodyText = json.encodeToString(ChatRequest("bad session!", "Hola"))
        )
        chat(badSessionCtx)
        assertEquals(400, badSessionCtx.res.status)

        // Too long message (>800 chars) -> 400
        val longMsgCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            bodyText = json.encodeToString(ChatRequest("sess-1", "a".repeat(MAX_CHAT_INPUT_LENGTH + 1), "es"))
        )
        chat(longMsgCtx)
        assertEquals(400, longMsgCtx.res.status)
        assertTrue(longMsgCtx.res.body!!.text().contains("800"))

        // Missing webhook -> 503
        val noWebhookCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            bodyText = json.encodeToString(ChatRequest("sess-1", "Hola"))
        )
        chat(noWebhookCtx)
        assertEquals(503, noWebhookCtx.res.status)

        // Upstream 200 OK (and verify metadata.lang + Basic Auth header forwarded to n8n)
        var capturedBody = ""
        var capturedAuth = ""
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/chat") { exchange ->
            capturedBody = exchange.requestBody.bufferedReader().readText()
            capturedAuth = exchange.requestHeaders.getFirst("Authorization") ?: ""
            val bytes = """{"output":"Hello! I am Robotito."}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val okUrl = "http://127.0.0.1:${server.address.port}/chat"
        val (errServer, errUrl) = TestSupport.startStubServer("/chat-err") {
            500 to "Upstream failure"
        }
        try {
            chatWebhookUrlProvider = { okUrl }
            chatWebhookAuthProvider = { "robotito" to "s3cr3t" }
            val okCtx = TestSupport.apiContext(
                method = HttpMethod.POST,
                headers = mapOf("CF-Connecting-IP" to listOf("203.0.113.10")),
                bodyText = json.encodeToString(ChatRequest("sess-2", "Hello", "en-US"))
            )
            chat(okCtx)
            assertEquals(200, okCtx.res.status)
            val okResp = json.decodeFromString<ChatResponse>(okCtx.res.body!!.text())
            assertTrue(okResp.ok)
            assertEquals("Hello! I am Robotito.", okResp.reply)
            assertTrue(capturedBody.contains(""""metadata":{"lang":"en"}"""), "Expected metadata.lang in $capturedBody")
            assertTrue(capturedAuth.startsWith("Basic "), "Expected Basic Auth header, got '$capturedAuth'")

            // Upstream 500 -> 502
            chatWebhookUrlProvider = { errUrl }
            val badGatewayCtx = TestSupport.apiContext(
                method = HttpMethod.POST,
                headers = mapOf("X-Forwarded-For" to listOf("203.0.113.20, 10.0.0.1")),
                bodyText = json.encodeToString(ChatRequest("sess-3", "Hola"))
            )
            chat(badGatewayCtx)
            assertEquals(502, badGatewayCtx.res.status)

            // Malformed request JSON -> 500
            val badReqCtx = TestSupport.apiContext(method = HttpMethod.POST, bodyText = "{bad-json")
            chat(badReqCtx)
            assertEquals(500, badReqCtx.res.status)
        } finally {
            server.stop(0)
            errServer.stop(0)
        }
    }

    @Test
    fun chatEndpointEnforcesRateLimitAndFifteenTurnLimit() = runTest {
        var now = 1_000_000L
        chatClock = { now }
        val (okServer, okUrl) = TestSupport.startStubServer("/chat-turns") {
            200 to """{"output":"ok"}"""
        }
        try {
            chatWebhookUrlProvider = { okUrl }
            // Rate limit: 10 requests in same minute succeed, 11th returns 429
            repeat(RATE_LIMIT_MAX_REQUESTS) { idx ->
                val ctx = TestSupport.apiContext(
                    method = HttpMethod.POST,
                    headers = mapOf("CF-Connecting-IP" to listOf("198.51.100.1")),
                    bodyText = json.encodeToString(ChatRequest("rate-sess-$idx", "Hi", "en"))
                )
                chat(ctx)
                assertEquals(200, ctx.res.status)
            }
            val limitedCtx = TestSupport.apiContext(
                method = HttpMethod.POST,
                headers = mapOf("CF-Connecting-IP" to listOf("198.51.100.1")),
                bodyText = json.encodeToString(ChatRequest("rate-sess-over", "Hi", "es"))
            )
            chat(limitedCtx)
            assertEquals(429, limitedCtx.res.status)

            // Session turn limit: 15 turns allowed, 16th returns polite 200 without calling n8n
            repeat(MAX_SESSION_TURNS) { idx ->
                now += RATE_LIMIT_WINDOW_MS + 1_000L
                val ctx = TestSupport.apiContext(
                    method = HttpMethod.POST,
                    headers = mapOf("CF-Connecting-IP" to listOf("198.51.100.2")),
                    bodyText = json.encodeToString(ChatRequest("turn-sess-1", "Msg $idx", "es"))
                )
                chat(ctx)
                assertEquals(200, ctx.res.status)
                assertEquals("ok", json.decodeFromString<ChatResponse>(ctx.res.body!!.text()).reply)
            }
            now += RATE_LIMIT_WINDOW_MS + 1_000L
            val overTurnCtx = TestSupport.apiContext(
                method = HttpMethod.POST,
                headers = mapOf("CF-Connecting-IP" to listOf("198.51.100.2")),
                bodyText = json.encodeToString(ChatRequest("turn-sess-1", "Msg 16", "es"))
            )
            chat(overTurnCtx)
            assertEquals(200, overTurnCtx.res.status)
            val overResp = json.decodeFromString<ChatResponse>(overTurnCtx.res.body!!.text())
            assertTrue(overResp.ok)
            assertTrue(overResp.reply.contains("15"))

            // After 24h TTL expires, the session resets cleanly
            now += 25 * 60 * 60 * 1000L
            val afterTtlCtx = TestSupport.apiContext(
                method = HttpMethod.POST,
                headers = mapOf("CF-Connecting-IP" to listOf("198.51.100.2")),
                bodyText = json.encodeToString(ChatRequest("turn-sess-1", "Fresh session", "es"))
            )
            chat(afterTtlCtx)
            assertEquals(200, afterTtlCtx.res.status)
            assertEquals("ok", json.decodeFromString<ChatResponse>(afterTtlCtx.res.body!!.text()).reply)
        } finally {
            okServer.stop(0)
        }
    }

    @Test
    fun chatLocalizedMessagesCoverAllEightLanguages() {
        val langs = listOf("en", "es", "de", "fr", "pt", "it", "zh", "ja", "unknown")
        for (lang in langs) {
            assertTrue(chatMessageTooLong(lang).isNotBlank())
            assertTrue(chatRateLimited(lang).isNotBlank())
            assertTrue(chatTurnLimitReached(lang).contains("15"))
        }
    }

    @Test
    fun normalizeChatLangHandlesLocalesAndFallbacks() {
        assertEquals("es", normalizeChatLang("es-AR"))
        assertEquals("en", normalizeChatLang("en_US"))
        assertEquals("ja", normalizeChatLang("JA-jp"))
        assertEquals("zh", normalizeChatLang("zh-Hans"))
        assertEquals("en", normalizeChatLang("ko"))
        assertEquals("en", normalizeChatLang("   "))
        assertEquals("en", normalizeChatLang(null))
    }

    @Test
    fun extractReplyHandlesAllJsonAndPlainTextShapes() {
        assertEquals("No recibí respuesta de Robotito.", extractReply("   "))
        assertEquals("via-output", extractReply("""{"output":"via-output"}"""))
        assertEquals("via-text", extractReply("""{"text":"via-text"}"""))
        assertEquals("via-response", extractReply("""{"response":"via-response"}"""))
        assertEquals("via-message", extractReply("""{"message":"via-message"}"""))
        assertEquals("from-array", extractReply("""[{"output":"from-array"}]"""))
        assertEquals("""{"other":1}""", extractReply("""{"other":1}"""))
        assertEquals("plain text reply", extractReply("plain text reply"))
    }
}
