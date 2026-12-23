package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.TestSupport
import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.i18n.PostTranslator
import ar.com.martinrevert.web.model.BlogPost
import ar.com.martinrevert.web.model.BlogPostRequest
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.text
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PostsTranslationSkipTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @BeforeTest
    fun setUp() {
        BlogDatabase.dataSourceOverride = TestSupport.createH2DataSource()
        PostTranslator.webhookUrlProvider = { null }
        BlogTranslationManager.runAsync = false
        BlogTranslationManager.resetForTest()
    }

    @AfterTest
    fun tearDown() {
        BlogDatabase.dataSourceOverride = null
        PostTranslator.webhookUrlProvider = { System.getenv("N8N_TRANSLATE_WEBHOOK_URL") }
        BlogTranslationManager.runAsync = true
        BlogTranslationManager.resetForTest()
    }

    @Test
    fun supportsSkipTranslateAndAutoFallbackWhenNoTextChanges() = runTest {
        var calls = 0
        val (server, url) = TestSupport.startStubServer("/translate") {
            calls++
            200 to """
                {
                  "ok": true,
                  "translations": {
                    "en": { "title": "Hello", "excerpt": "Sum", "contentHtml": "<p>Body</p>", "seoDescription": "Sum", "tags": ["Kotlin"] }
                  }
                }
            """.trimIndent()
        }
        try {
            PostTranslator.webhookUrlProvider = { url }

            // 1. POST with translate=false skips webhook completely
            val skipCreateCtx = TestSupport.apiContext(
                method = HttpMethod.POST,
                params = mapOf("translate" to "false"),
                bodyText = json.encodeToString(
                    BlogPostRequest(title = "Hola", excerpt = "Res", contentHtml = "<p>Cuerpo</p>", tags = listOf("Kotlin"))
                )
            )
            posts(skipCreateCtx)
            assertEquals(201, skipCreateCtx.res.status)
            assertEquals("skipped", skipCreateCtx.res.headers["X-Translation-Status"])
            assertEquals(0, calls)
            val created = json.decodeFromString<BlogPost>(skipCreateCtx.res.body!!.text())

            // 2. PUT with translate=true on untranslated post calls webhook once
            val firstTrCtx = TestSupport.apiContext(
                method = HttpMethod.PUT,
                params = mapOf("id" to created.id.toString()),
                bodyText = json.encodeToString(
                    BlogPostRequest(title = "Hola", excerpt = "Res", contentHtml = "<p>Cuerpo</p>", tags = listOf("Kotlin"))
                )
            )
            posts(firstTrCtx)
            assertEquals(200, firstTrCtx.res.status)
            assertEquals("translated", firstTrCtx.res.headers["X-Translation-Status"])
            assertEquals(1, calls)

            // 3. PUT with translate=true changing ONLY media/layout falls back to unchanged (no webhook call!)
            val mediaOnlyCtx = TestSupport.apiContext(
                method = HttpMethod.PUT,
                params = mapOf("id" to created.id.toString()),
                bodyText = json.encodeToString(
                    BlogPostRequest(
                        title = "Hola",
                        excerpt = "Res",
                        contentHtml = """<figure class="media-figure media-align-left w-50"><img src="/api/media?key=img.png"></figure><p>Cuerpo</p>""",
                        coverImageUrl = "/api/media?key=cover.png",
                        tags = listOf("Kotlin")
                    )
                )
            )
            posts(mediaOnlyCtx)
            assertEquals(200, mediaOnlyCtx.res.status)
            assertEquals("unchanged", mediaOnlyCtx.res.headers["X-Translation-Status"])
            assertEquals(1, calls)

            // 4. PUT with translate=false even when text changes skips webhook
            val skipUpdateCtx = TestSupport.apiContext(
                method = HttpMethod.PUT,
                params = mapOf("id" to created.id.toString(), "translate" to "false"),
                bodyText = json.encodeToString(
                    BlogPostRequest(title = "Hola v2", excerpt = "Res", contentHtml = "<p>Cuerpo editado</p>", tags = listOf("Kotlin"))
                )
            )
            posts(skipUpdateCtx)
            assertEquals(200, skipUpdateCtx.res.status)
            assertEquals("skipped", skipUpdateCtx.res.headers["X-Translation-Status"])
            assertEquals(1, calls)

            // 5. PUT with translate=true when text changed calls webhook again
            val changedCtx = TestSupport.apiContext(
                method = HttpMethod.PUT,
                params = mapOf("id" to created.id.toString()),
                bodyText = json.encodeToString(
                    BlogPostRequest(title = "Hola v3", excerpt = "Res", contentHtml = "<p>Cuerpo final</p>", tags = listOf("Kotlin"))
                )
            )
            posts(changedCtx)
            assertEquals(200, changedCtx.res.status)
            assertEquals("translated", changedCtx.res.headers["X-Translation-Status"])
            assertEquals(2, calls)

            // 6. GET translation_status returns DONE job with elapsedSeconds
            val statusCtx = TestSupport.apiContext(
                method = HttpMethod.GET,
                params = mapOf("action" to "translation_status", "id" to created.id.toString())
            )
            posts(statusCtx)
            assertEquals(200, statusCtx.res.status)
            val jobStatus = json.decodeFromString<ar.com.martinrevert.web.model.BlogTranslationJobStatus>(statusCtx.res.body!!.text())
            assertEquals("DONE", jobStatus.status)
            assertEquals(1, jobStatus.translatedCount)

            // Missing id returns 400
            val badStatusCtx = TestSupport.apiContext(
                method = HttpMethod.GET,
                params = mapOf("action" to "translation_status")
            )
            posts(badStatusCtx)
            assertEquals(400, badStatusCtx.res.status)

            // Unknown post returns IDLE status
            assertEquals("IDLE", BlogTranslationManager.getStatus(999999L).status)

            // Empty webhook result marks ERROR status
            PostTranslator.webhookUrlProvider = { null }
            BlogTranslationManager.start(created.id, BlogPostRequest(title = "T"), existingCount = 0)
            assertEquals("ERROR", BlogTranslationManager.getStatus(created.id).status)

            // Async queued branch
            BlogTranslationManager.runAsync = true
            val queuedCtx = TestSupport.apiContext(
                method = HttpMethod.POST,
                bodyText = json.encodeToString(BlogPostRequest(title = "Async Post", contentHtml = "<p>Hi</p>"))
            )
            posts(queuedCtx)
            assertEquals(201, queuedCtx.res.status)
            assertEquals("queued", queuedCtx.res.headers["X-Translation-Status"])
            val asyncId = json.decodeFromString<BlogPost>(queuedCtx.res.body!!.text()).id
            val runningOrErr = BlogTranslationManager.getStatus(asyncId).status
            assertTrue(runningOrErr == "RUNNING" || runningOrErr == "ERROR" || runningOrErr == "DONE")

            // 7. SSE translation_stream endpoint & SseTranslationInputStream
            val badStreamCtx = TestSupport.apiContext(
                method = HttpMethod.GET,
                params = mapOf("action" to "translation_stream")
            )
            posts(badStreamCtx)
            assertEquals(400, badStreamCtx.res.status)

            val streamCtx = TestSupport.apiContext(
                method = HttpMethod.GET,
                params = mapOf("action" to "translation_stream", "id" to created.id.toString())
            )
            posts(streamCtx)
            assertEquals(200, streamCtx.res.status)
            assertEquals("text/event-stream; charset=utf-8", streamCtx.res.headers["Content-Type"])
            val sseText = streamCtx.res.body!!.text()
            assertTrue(sseText.contains("event: translation"))
            assertTrue(sseText.contains("data: "))

            var seq = 0
            val multiStream = SseTranslationInputStream(
                postId = 1L,
                statusProvider = {
                    seq++
                    ar.com.martinrevert.web.model.BlogTranslationJobStatus(
                        postId = 1L,
                        status = if (seq < 2) "RUNNING" else "DONE",
                        translatedCount = if (seq < 2) 0 else 8
                    )
                },
                pollIntervalMs = 1L,
                maxDurationMs = 200L
            )
            val bytes = multiStream.readBytes()
            val multiText = String(bytes)
            assertTrue(multiText.contains("\"RUNNING\""))
            assertTrue(multiText.contains("\"DONE\""))
            // Single-byte read path & zero-length read
            val oneByteStream = SseTranslationInputStream(
                postId = 1L,
                statusProvider = { ar.com.martinrevert.web.model.BlogTranslationJobStatus(postId = 1L, status = "DONE") },
                pollIntervalMs = 1L
            )
            assertEquals(0, oneByteStream.read(ByteArray(4), 0, 0))
            assertTrue(oneByteStream.read() > 0)
        } finally {
            server.stop(0)
        }
    }
}
