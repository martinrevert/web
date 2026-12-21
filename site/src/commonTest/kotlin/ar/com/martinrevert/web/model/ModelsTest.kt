package ar.com.martinrevert.web.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun blogPostDefaultsAndSerializationRoundTrip() {
        val defaultPost = BlogPost()
        assertEquals(0L, defaultPost.id)
        assertEquals("", defaultPost.slug)
        assertTrue(defaultPost.published)
        assertEquals(3, defaultPost.readingTimeMinutes)
        assertEquals("en", defaultPost.lang)
        assertTrue(defaultPost.tags.isEmpty())
        assertTrue(defaultPost.translatedLangs.isEmpty())

        val post = BlogPost(
            id = 42L,
            slug = "kotlin-multiplatform",
            title = "Kotlin Multiplatform",
            excerpt = "Summary",
            contentHtml = "<p>Body</p>",
            coverImageUrl = "https://example.com/cover.png",
            tags = listOf("Kotlin", "KMP"),
            seoDescription = "SEO summary",
            published = false,
            readingTimeMinutes = 5,
            createdAt = "2026-11-28T00:00:00Z",
            updatedAt = "2026-11-29T00:00:00Z",
            lang = "es",
            translatedLangs = listOf("en", "es")
        )
        val encoded = json.encodeToString(post)
        val decoded = json.decodeFromString<BlogPost>(encoded)
        assertEquals(post, decoded)
    }

    @Test
    fun blogPostRequestDefaultsAndUnknownKeys() {
        val req = json.decodeFromString<BlogPostRequest>(
            """{"title":"Hello","extraIgnoredField":123}"""
        )
        assertEquals("Hello", req.title)
        assertEquals("", req.slug)
        assertEquals("", req.excerpt)
        assertEquals("", req.contentHtml)
        assertTrue(req.published)
        assertTrue(req.tags.isEmpty())
    }

    @Test
    fun postTranslationAndTranslateWebhookResponseRoundTrip() {
        val resp = TranslateWebhookResponse(
            ok = true,
            translations = mapOf(
                "es" to PostTranslation(
                    title = "Hola",
                    excerpt = "Resumen",
                    contentHtml = "<p>Contenido</p>",
                    seoDescription = "Desc",
                    tags = listOf("Kotlin")
                )
            )
        )
        val decoded = json.decodeFromString<TranslateWebhookResponse>(json.encodeToString(resp))
        assertEquals(resp, decoded)
        assertFalse(TranslateWebhookResponse().ok)
        assertEquals("", PostTranslation().title)
    }

    @Test
    fun apiResponseAndChatModelsRoundTrip() {
        val okRes = ApiResponse(true, "Created", 7L)
        val errRes = ApiResponse(false, "Failed")
        assertNull(errRes.id)
        assertEquals(okRes, json.decodeFromString<ApiResponse>(json.encodeToString(okRes)))
        assertEquals(errRes, json.decodeFromString<ApiResponse>(json.encodeToString(errRes)))

        val chatReq = ChatRequest(sessionId = "sess-1", chatInput = "Hola Robotito", lang = "es")
        val chatReqDefault = ChatRequest(sessionId = "sess-2", chatInput = "Hello Robotito")
        val chatRes = ChatResponse(ok = true, reply = "Hola!")
        assertEquals("en", chatReqDefault.lang)
        assertEquals(chatReq, json.decodeFromString<ChatRequest>(json.encodeToString(chatReq)))
        assertEquals(chatRes, json.decodeFromString<ChatResponse>(json.encodeToString(chatRes)))
    }

    @Test
    fun homeBlogHeaderConfigSerializationAndLegacyFallback() {
        val defaultCfg = HomeConfigDefaults.defaultSpanish()
        val bh = defaultCfg.blogHeader!!
        assertTrue(bh.visible)
        assertEquals("Blog Técnico", bh.pill)
        assertEquals("arquitectura", bh.titleGradient)

        val roundTrip = json.decodeFromString<HomePageConfig>(json.encodeToString(defaultCfg))
        assertEquals(bh, roundTrip.blogHeader)

        // Legacy HomePageConfig JSON without blogHeader deserializes with blogHeader = null
        val legacy = json.decodeFromString<HomePageConfig>("""{"version":1,"sections":[]}""")
        assertNull(legacy.blogHeader)
    }
}
