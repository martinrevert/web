package ar.com.martinrevert.web.db

import ar.com.martinrevert.web.TestSupport
import ar.com.martinrevert.web.model.BlogPostRequest
import ar.com.martinrevert.web.model.PostTranslation
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BlogDatabaseTest {

    @BeforeTest
    fun setUp() {
        BlogDatabase.dataSourceOverride = TestSupport.createH2DataSource()
    }

    @AfterTest
    fun tearDown() {
        BlogDatabase.dataSourceOverride = null
    }

    @Test
    fun listPostsReturnsEmptyWhenNoPostsExist() {
        assertTrue(BlogDatabase.listPosts(includeDrafts = true).isEmpty())
        assertTrue(BlogDatabase.listPosts(includeDrafts = false).isEmpty())
    }

    @Test
    fun createReadUpdateDeletePostLifecycle() {
        val created = BlogDatabase.createPost(
            BlogPostRequest(
                title = "Arquitectura Kotlin & Java 25!",
                excerpt = "Un resumen técnico claro sobre rendimiento y arquitectura.",
                contentHtml = "<p>" + "palabra ".repeat(450) + "</p>",
                coverImageUrl = "https://martinrevert.com.ar/cover.png",
                tags = listOf(" Kotlin ", "Java 25", " "),
                seoDescription = "",
                published = true
            )
        )

        assertTrue(created.id > 0)
        assertEquals("arquitectura-kotlin-java-25", created.slug)
        assertEquals(listOf("Kotlin", "Java 25"), created.tags)
        assertEquals(3, created.readingTimeMinutes)
        assertEquals(created.excerpt, created.seoDescription)
        assertTrue(created.published)

        // Draft post
        val draft = BlogDatabase.createPost(
            BlogPostRequest(
                title = "Borrador Secreto",
                slug = "custom-draft",
                excerpt = "Solo admin",
                contentHtml = "<p>Draft</p>",
                published = false
            )
        )
        assertEquals("custom-draft", draft.slug)
        assertFalse(draft.published)

        // Published vs all listing
        assertEquals(1, BlogDatabase.listPosts(includeDrafts = false).size)
        assertEquals(2, BlogDatabase.listPosts(includeDrafts = true).size)

        // getBySlug respects includeDrafts
        assertNotNull(BlogDatabase.getBySlug("arquitectura-kotlin-java-25", includeDrafts = false))
        assertNull(BlogDatabase.getBySlug("custom-draft", includeDrafts = false))
        assertNotNull(BlogDatabase.getBySlug("custom-draft", includeDrafts = true))
        assertNull(BlogDatabase.getBySlug("non-existent", includeDrafts = true))

        // getById
        assertNotNull(BlogDatabase.getById(draft.id))
        assertNull(BlogDatabase.getById(999999L))

        // updatePost
        val updated = BlogDatabase.updatePost(
            created.id,
            BlogPostRequest(
                title = "Título Actualizado",
                slug = "",
                excerpt = "Nuevo resumen",
                contentHtml = "<p>Corto</p>",
                tags = listOf("KMP"),
                seoDescription = "SEO explícito",
                published = false
            )
        )
        assertNotNull(updated)
        assertEquals("titulo-actualizado", updated.slug)
        assertEquals("SEO explícito", updated.seoDescription)
        assertEquals(1, updated.readingTimeMinutes)
        assertFalse(updated.published)

        assertNull(
            BlogDatabase.updatePost(
                999999L,
                BlogPostRequest(title = "Nope")
            )
        )

        // deletePost
        assertTrue(BlogDatabase.deletePost(created.id))
        assertFalse(BlogDatabase.deletePost(created.id))
        assertNull(BlogDatabase.getById(created.id))
    }

    @Test
    fun saveTranslationsAndLocalizationFallback() {
        val post = BlogDatabase.createPost(
            BlogPostRequest(
                title = "Original Title",
                excerpt = "Original Excerpt",
                contentHtml = "<p>Original Body</p>",
                seoDescription = "Original SEO",
                tags = listOf("Base"),
                published = true
            )
        )

        // Empty map is a no-op
        BlogDatabase.saveTranslations(post.id, emptyMap())
        assertTrue(BlogDatabase.getById(post.id)!!.translatedLangs.isEmpty())

        // No translations yet: requesting lang returns base post with normalized lang
        val noTr = BlogDatabase.getById(post.id, lang = "es-AR")!!
        assertEquals("Original Title", noTr.title)
        assertEquals("es", noTr.lang)

        // Save EN + ES + unsupported language (ignored)
        BlogDatabase.saveTranslations(
            post.id,
            mapOf(
                "en" to PostTranslation(
                    title = "English Title",
                    excerpt = "English Excerpt",
                    contentHtml = "<p>English Body</p>",
                    seoDescription = "English SEO",
                    tags = listOf("Tech")
                ),
                "ES" to PostTranslation(
                    title = "Título Español",
                    excerpt = "",
                    contentHtml = "<p>Cuerpo Español</p>",
                    seoDescription = "",
                    tags = emptyList()
                ),
                "ru" to PostTranslation(title = "Should be ignored")
            )
        )

        // Upsert EN translation (ON DUPLICATE KEY UPDATE)
        BlogDatabase.saveTranslations(
            post.id,
            mapOf(
                "en" to PostTranslation(
                    title = "English Title v2",
                    excerpt = "English Excerpt v2",
                    contentHtml = "<p>English Body v2</p>",
                    seoDescription = "English SEO v2",
                    tags = listOf("Kotlin", "Cloud")
                )
            )
        )

        val localizedEs = BlogDatabase.getBySlug(post.slug, includeDrafts = false, lang = "es-AR")!!
        assertEquals("Título Español", localizedEs.title)
        assertEquals("Original Excerpt", localizedEs.excerpt) // blank falls back to base
        assertEquals("Original SEO", localizedEs.seoDescription)
        assertEquals(listOf("Base"), localizedEs.tags) // empty falls back to base
        assertEquals("es", localizedEs.lang)
        assertEquals(listOf("en", "es"), localizedEs.translatedLangs)

        // Unsupported/missing translation falls back to EN
        val localizedJa = BlogDatabase.getById(post.id, lang = "ja")!!
        assertEquals("English Title v2", localizedJa.title)
        assertEquals("en", localizedJa.lang)
        assertEquals(listOf("Kotlin", "Cloud"), localizedJa.tags)

        // No lang requested returns base post with available translatedLangs
        val base = BlogDatabase.listPosts(includeDrafts = false, lang = null).single()
        assertEquals("Original Title", base.title)
        assertEquals(listOf("en", "es"), base.translatedLangs)
    }

    @Test
    fun slugifyAndEstimateReadingMinutesEdgeCases() {
        assertEquals("hola-nino-ano-2026", BlogDatabase.slugify("  ¡Hola Niño! Año 2026  "))
        assertTrue(BlogDatabase.slugify("!!!   ").startsWith("post-"))
        assertEquals(200, BlogDatabase.slugify("a".repeat(250)).length)

        assertEquals(1, BlogDatabase.estimateReadingMinutes(""))
        assertEquals(1, BlogDatabase.estimateReadingMinutes("<p>Hello world</p>"))
        assertEquals(2, BlogDatabase.estimateReadingMinutes("<p>" + "word ".repeat(201) + "</p>"))
    }

    @Test
    fun blogMediaCrudLifecycle() {
        assertTrue(BlogDatabase.listMedia().isEmpty())
        val saved = BlogDatabase.insertMedia(
            objectKey = "blog/2026/12/sample.webp",
            originalName = "sample.webp",
            contentType = "image/webp",
            sizeBytes = 2048L,
            url = "/api/media?key=blog/2026/12/sample.webp",
            altText = "Sample alt"
        )
        assertTrue(saved.id > 0)
        assertEquals("sample.webp", saved.originalName)
        assertEquals("Sample alt", saved.altText)
        assertEquals(1, BlogDatabase.listMedia().size)
        assertNotNull(BlogDatabase.getMediaById(saved.id))
        assertTrue(BlogDatabase.deleteMedia(saved.id))
        assertFalse(BlogDatabase.deleteMedia(saved.id))
        assertNull(BlogDatabase.getMediaById(saved.id))
    }
}
