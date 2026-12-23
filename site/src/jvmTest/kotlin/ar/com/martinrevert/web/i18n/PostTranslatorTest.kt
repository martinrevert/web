package ar.com.martinrevert.web.i18n

import ar.com.martinrevert.web.TestSupport
import ar.com.martinrevert.web.model.BlogPostRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PostTranslatorTest {

    @AfterTest
    fun tearDown() {
        PostTranslator.webhookUrlProvider = { System.getenv("N8N_TRANSLATE_WEBHOOK_URL") }
    }

    @Test
    fun normalizeLangCoversAllSupportedLanguagesAndFallbacks() {
        for (lang in PostTranslator.SUPPORTED_LANGS) {
            assertEquals(lang, PostTranslator.normalizeLang(lang))
            assertEquals(lang, PostTranslator.normalizeLang(lang.uppercase()))
        }
        assertEquals("es", PostTranslator.normalizeLang("es-AR"))
        assertEquals("pt", PostTranslator.normalizeLang("pt_BR"))
        assertEquals("zh", PostTranslator.normalizeLang(" zh-CN "))
        assertEquals("en", PostTranslator.normalizeLang(null))
        assertEquals("en", PostTranslator.normalizeLang("   "))
        assertEquals("en", PostTranslator.normalizeLang("ko-KR"))
    }

    @Test
    fun translateReturnsEmptyWhenWebhookUnconfigured() {
        PostTranslator.webhookUrlProvider = { null }
        val result = PostTranslator.translate(BlogPostRequest(title = "Test"))
        assertTrue(result.isEmpty())
    }

    @Test
    fun translateParsesValidWebhookResponseAndFiltersUnsupportedLangs() {
        var capturedPayload = ""
        val (server, url) = TestSupport.startStubServer("/translate") { reqBody ->
            capturedPayload = reqBody
            200 to """
                {
                  "ok": true,
                  "translations": {
                    "ES": { "title": "Hola", "excerpt": "Resumen", "contentHtml": "<p>Hola</p>", "seoDescription": "SEO", "tags": ["Kotlin"] },
                    "en": { "title": "Hello", "excerpt": "Summary", "contentHtml": "<p>Hello</p>", "seoDescription": "SEO", "tags": ["Kotlin"] },
                    "ru": { "title": "Ignored" }
                  }
                }
            """.trimIndent()
        }
        try {
            PostTranslator.webhookUrlProvider = { url }
            val result = PostTranslator.translate(
                BlogPostRequest(
                    title = "Hello",
                    excerpt = "Short excerpt",
                    contentHtml = "<p>Body</p>",
                    tags = listOf("Kotlin")
                )
            )
            assertEquals(setOf("es", "en"), result.keys)
            assertEquals("Hola", result["es"]?.title)
            assertTrue(capturedPayload.contains("Short excerpt"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun translateHandlesNon2xxMalformedJsonAndNetworkErrorsGracefully() {
        val (errServer, errUrl) = TestSupport.startStubServer("/err") { 500 to "Internal Error" }
        val (badJsonServer, badJsonUrl) = TestSupport.startStubServer("/bad") { 200 to "not-json" }
        try {
            PostTranslator.webhookUrlProvider = { errUrl }
            assertTrue(PostTranslator.translate(BlogPostRequest(title = "Test")).isEmpty())

            PostTranslator.webhookUrlProvider = { badJsonUrl }
            assertTrue(PostTranslator.translate(BlogPostRequest(title = "Test")).isEmpty())

            PostTranslator.webhookUrlProvider = { "http://127.0.0.1:1/unreachable" }
            assertTrue(PostTranslator.translate(BlogPostRequest(title = "Test")).isEmpty())
        } finally {
            errServer.stop(0)
            badJsonServer.stop(0)
        }
    }

    @Test
    fun extractAndDetectTranslatableTextChanges() {
        assertEquals("", PostTranslator.extractTranslatableText("   "))
        assertEquals(
            "Hola & mundo <ok> \"test\" 'x'",
            PostTranslator.extractTranslatableText("<p>Hola &amp; mundo &lt;ok&gt;&nbsp;&quot;test&quot; &#39;x&#39;</p>")
        )

        val base = ar.com.martinrevert.web.model.BlogPost(
            id = 1,
            slug = "demo",
            title = "Título",
            excerpt = "Resumen",
            seoDescription = "SEO",
            tags = listOf("Kotlin", "Blog"),
            contentHtml = """<p>Texto principal</p><figure class="media-figure media-align-left w-50"><img src="/api/media?key=a.png" alt="a"></figure>""",
            coverImageUrl = "/old.png",
            published = false,
            translatedLangs = listOf("en", "es")
        )

        // Only media/layout/cover/slug/published changed -> false
        val layoutOnly = BlogPostRequest(
            title = "Título",
            slug = "otro-slug",
            excerpt = "Resumen",
            seoDescription = "SEO",
            tags = listOf("Kotlin", "Blog"),
            contentHtml = """<div class="post-columns cols-2"><div class="post-col"><p>Texto principal</p></div></div><figure class="media-figure media-align-right w-75"><img src="/api/media?key=b.png" alt="b"></figure>""",
            coverImageUrl = "/new.png",
            published = true
        )
        kotlin.test.assertFalse(PostTranslator.hasTranslatableTextChanged(base, layoutOnly))

        // Each translatable field triggers true
        assertTrue(PostTranslator.hasTranslatableTextChanged(base, layoutOnly.copy(title = "Nuevo")))
        assertTrue(PostTranslator.hasTranslatableTextChanged(base, layoutOnly.copy(excerpt = "Otro")))
        assertTrue(PostTranslator.hasTranslatableTextChanged(base, layoutOnly.copy(seoDescription = "Otro SEO")))
        assertTrue(PostTranslator.hasTranslatableTextChanged(base, layoutOnly.copy(tags = listOf("Kotlin"))))
        assertTrue(PostTranslator.hasTranslatableTextChanged(base, layoutOnly.copy(contentHtml = "<p>Texto editado</p>")))
    }
}
