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
        chatWebhookUrlProvider = { null }
    }

    @AfterTest
    fun tearDown() {
        BlogDatabase.dataSourceOverride = null
        PostTranslator.webhookUrlProvider = { System.getenv("N8N_TRANSLATE_WEBHOOK_URL") }
        chatWebhookUrlProvider = { System.getenv("N8N_CHAT_WEBHOOK_URL") }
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
            bodyText = json.encodeToString(ChatRequest("s1", "   "))
        )
        chat(blankCtx)
        assertEquals(400, blankCtx.res.status)

        // Missing webhook -> 503
        val noWebhookCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            bodyText = json.encodeToString(ChatRequest("s1", "Hola"))
        )
        chat(noWebhookCtx)
        assertEquals(503, noWebhookCtx.res.status)

        // Upstream 200 OK (and verify metadata.lang is forwarded to n8n)
        var capturedBody = ""
        val (okServer, okUrl) = TestSupport.startStubServer("/chat") { reqBody ->
            capturedBody = reqBody
            200 to """{"output":"Hello! I am Robotito."}"""
        }
        val (errServer, errUrl) = TestSupport.startStubServer("/chat-err") {
            500 to "Upstream failure"
        }
        try {
            chatWebhookUrlProvider = { okUrl }
            val okCtx = TestSupport.apiContext(
                method = HttpMethod.POST,
                bodyText = json.encodeToString(ChatRequest("s1", "Hello", "en-US"))
            )
            chat(okCtx)
            assertEquals(200, okCtx.res.status)
            val okResp = json.decodeFromString<ChatResponse>(okCtx.res.body!!.text())
            assertTrue(okResp.ok)
            assertEquals("Hello! I am Robotito.", okResp.reply)
            assertTrue(capturedBody.contains(""""metadata":{"lang":"en"}"""), "Expected metadata.lang in $capturedBody")

            // Upstream 500 -> 502
            chatWebhookUrlProvider = { errUrl }
            val badGatewayCtx = TestSupport.apiContext(
                method = HttpMethod.POST,
                bodyText = json.encodeToString(ChatRequest("s1", "Hola"))
            )
            chat(badGatewayCtx)
            assertEquals(502, badGatewayCtx.res.status)

            // Malformed request JSON -> 500
            val badReqCtx = TestSupport.apiContext(method = HttpMethod.POST, bodyText = "{bad-json")
            chat(badReqCtx)
            assertEquals(500, badReqCtx.res.status)
        } finally {
            okServer.stop(0)
            errServer.stop(0)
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
