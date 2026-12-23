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

class PostsTranslationSkipTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @BeforeTest
    fun setUp() {
        BlogDatabase.dataSourceOverride = TestSupport.createH2DataSource()
        PostTranslator.webhookUrlProvider = { null }
    }

    @AfterTest
    fun tearDown() {
        BlogDatabase.dataSourceOverride = null
        PostTranslator.webhookUrlProvider = { System.getenv("N8N_TRANSLATE_WEBHOOK_URL") }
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
        } finally {
            server.stop(0)
        }
    }
}
