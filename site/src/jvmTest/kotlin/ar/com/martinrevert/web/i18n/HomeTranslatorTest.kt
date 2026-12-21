package ar.com.martinrevert.web.i18n

import ar.com.martinrevert.web.TestSupport
import ar.com.martinrevert.web.model.HomeBlogHeaderConfig
import ar.com.martinrevert.web.model.HomeCardConfig
import ar.com.martinrevert.web.model.HomeCardType
import ar.com.martinrevert.web.model.HomeConfigDefaults
import ar.com.martinrevert.web.model.HomeCvEducation
import ar.com.martinrevert.web.model.HomeCvExperience
import ar.com.martinrevert.web.model.HomeLinkItem
import ar.com.martinrevert.web.model.HomeSectionType
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeTranslatorTest {

    @AfterTest
    fun tearDown() {
        HomeTranslator.homeWebhookUrlProvider = { System.getenv("N8N_HOME_TRANSLATE_WEBHOOK_URL") }
        HomeTranslator.fallbackBlogWebhookUrlProvider = { System.getenv("N8N_TRANSLATE_WEBHOOK_URL") }
    }

    @Test
    fun extractAndApplyCoversAllSectionsAndPreservesLayout() {
        val base = HomeConfigDefaults.defaultSpanish().let { cfg ->
            cfg.copy(
                sections = cfg.sections.map { sec ->
                    when (sec.type) {
                        HomeSectionType.BENTO_GRID -> sec.copy(
                            cards = sec.cards + HomeCardConfig(
                                id = "c-list",
                                type = HomeCardType.LIST,
                                colSpan = 6,
                                rowSpan = 2,
                                pill = "Lista",
                                title = "Hitos",
                                listItems = listOf("Uno", "Dos")
                            )
                        )
                        HomeSectionType.CV -> sec.copy(
                            cv = sec.cv?.copy(
                                experiences = listOf(HomeCvExperience("e1", "Ingeniero", "Empresa", "2024", "AR", "Resumen")),
                                education = listOf(HomeCvEducation("ed1", "Grado", "UTN", "2018", "Detalles"))
                            )
                        )
                        else -> sec
                    }
                }
            )
        }

        val extracted = HomeTranslator.extractTexts(base)
        assertTrue(extracted.values.contains("Argentina · Ingeniería de Software y Visión de Producto"))
        assertTrue(extracted.values.contains("Ingeniero"))
        assertTrue(extracted.values.contains("UTN"))
        assertTrue(extracted.values.contains("Uno"))
        assertTrue(extracted.values.contains("Conectar en LinkedIn →"))
        assertTrue(extracted.containsKey("navbar.link.nav-home.label"))
        assertTrue(extracted.containsKey("footer.tagline"))
        assertTrue(extracted.containsKey("blogHeader.pill"))
        assertTrue(extracted.containsKey("blogHeader.titlePrefix"))
        assertTrue(extracted.containsKey("blogHeader.titleGradient"))
        assertTrue(extracted.containsKey("blogHeader.subtitle"))

        val translatedMap = extracted.mapValues { (k, v) ->
            when {
                k.contains("titleGradient") && k.startsWith("sec.") -> "with product vision."
                k == "blogHeader.titleGradient" -> "architecture"
                k == "footer.tagline" -> "Built with Kotlin Multiplatform."
                else -> "$v [EN]"
            }
        }
        val applied = HomeTranslator.applyTranslations(base, translatedMap)
        assertEquals("with product vision.", applied.sections.first().hero?.titleGradient)
        assertEquals("Built with Kotlin Multiplatform.", applied.footer?.tagline)
        assertEquals("Blog Técnico [EN]", applied.blogHeader?.pill)
        assertEquals("architecture", applied.blogHeader?.titleGradient)
        assertEquals("Inicio [EN]", applied.navbar?.links?.first()?.label)
        val listCard = applied.sections[1].cards.last()
        assertEquals(6, listCard.colSpan)
        assertEquals(2, listCard.rowSpan)
        assertEquals(listOf("Uno [EN]", "Dos [EN]"), listCard.listItems)
    }

    @Test
    fun translateReturnsWarningWhenNoWebhookConfigured() {
        HomeTranslator.homeWebhookUrlProvider = { null }
        HomeTranslator.fallbackBlogWebhookUrlProvider = { null }
        val (map, warnings) = HomeTranslator.translate(HomeConfigDefaults.defaultSpanish())
        assertTrue(map.isEmpty())
        assertTrue(warnings.isNotEmpty())
    }

    @Test
    fun translateWorksWithDedicatedWebhookAndBlogFallbackBundle() {
        val (dedicatedServer, dedicatedUrl) = TestSupport.startStubServer("/home-tr") {
            200 to """
                {
                  "ok": true,
                  "translations": {
                    "en": { "sec.hero.hero.titleGradient": "with product vision." },
                    "de": { "sec.hero.hero.titleGradient": "mit Produktvision." }
                  }
                }
            """.trimIndent()
        }
        val (blogServer, blogUrl) = TestSupport.startStubServer("/blog-tr") {
            200 to """
                {
                  "ok": true,
                  "translations": {
                    "en": {
                      "title": "Home CMS",
                      "excerpt": "Home",
                      "contentHtml": "<div data-idx=\"0\">[K0] Brand EN</div>\n<div data-idx=\"1\">[K1] Home EN</div>",
                      "seoDescription": "Home",
                      "tags": []
                    }
                  }
                }
            """.trimIndent()
        }
        try {
            HomeTranslator.homeWebhookUrlProvider = { dedicatedUrl }
            val (dedicatedRes, dedicatedWarn) = HomeTranslator.translate(HomeConfigDefaults.defaultSpanish())
            assertTrue(dedicatedWarn.isEmpty())
            assertEquals("with product vision.", dedicatedRes["en"]?.sections?.first()?.hero?.titleGradient)
            assertEquals("mit Produktvision.", dedicatedRes["de"]?.sections?.first()?.hero?.titleGradient)

            HomeTranslator.homeWebhookUrlProvider = { null }
            HomeTranslator.fallbackBlogWebhookUrlProvider = { blogUrl }
            val (bundleRes, bundleWarn) = HomeTranslator.translate(HomeConfigDefaults.defaultSpanish())
            assertTrue(bundleWarn.isEmpty())
            assertEquals("Brand EN", bundleRes["en"]?.navbar?.brandAriaLabel)
            assertEquals("Home EN", bundleRes["en"]?.navbar?.links?.first()?.label)
        } finally {
            dedicatedServer.stop(0)
            blogServer.stop(0)
        }
    }

    @Test
    fun translateHandlesWebhookErrorsGracefully() {
        val (errServer, errUrl) = TestSupport.startStubServer("/err") { 500 to "boom" }
        try {
            HomeTranslator.homeWebhookUrlProvider = { errUrl }
            val (res1, warn1) = HomeTranslator.translate(HomeConfigDefaults.defaultSpanish())
            assertTrue(res1.isEmpty())
            assertTrue(warn1.isNotEmpty())

            HomeTranslator.homeWebhookUrlProvider = { null }
            HomeTranslator.fallbackBlogWebhookUrlProvider = { errUrl }
            val (res2, warn2) = HomeTranslator.translate(HomeConfigDefaults.defaultSpanish())
            assertTrue(res2.isEmpty())
            assertTrue(warn2.isNotEmpty())

            // Unreachable / malformed JSON
            HomeTranslator.homeWebhookUrlProvider = { "http://127.0.0.1:1/unreachable" }
            val (res3, warn3) = HomeTranslator.translate(HomeConfigDefaults.defaultSpanish())
            assertTrue(res3.isEmpty())
            assertTrue(warn3.isNotEmpty())

            HomeTranslator.homeWebhookUrlProvider = { null }
            HomeTranslator.fallbackBlogWebhookUrlProvider = { "http://127.0.0.1:1/unreachable" }
            val (res4, warn4) = HomeTranslator.translate(HomeConfigDefaults.defaultSpanish())
            assertTrue(res4.isEmpty())
            assertTrue(warn4.isNotEmpty())
        } finally {
            errServer.stop(0)
        }

        // parseBundleHtml fallback line regex and empty config
        val parsedLines = HomeTranslator.parseBundleHtml("<p>[K0] Hello</p>\n[K1] World", listOf("k0", "k1"))
        assertEquals("Hello", parsedLines["k0"])
        assertEquals("World", parsedLines["k1"])
        assertTrue(HomeTranslator.parseBundleHtml("no markers here", listOf("k0")).isEmpty())
        assertTrue(HomeTranslator.parseBundleHtml("[K99] out of bounds", listOf("k0")).isEmpty())

        val emptyCfg = ar.com.martinrevert.web.model.HomePageConfig(sections = emptyList())
        val (emptyRes, emptyWarn) = HomeTranslator.translate(emptyCfg)
        assertTrue(emptyRes.isEmpty())
        assertTrue(emptyWarn.isEmpty())

        // applyTranslations with blank translation values falls back to base
        val base = HomeConfigDefaults.defaultSpanish()
        val blankApplied = HomeTranslator.applyTranslations(base, mapOf("sec.hero.title" to "   "))
        assertEquals("Hero", blankApplied.sections.first().title)
    }

    @Test
    fun deltaTranslationSendsOnlyModifiedFieldsAndSyncsLayoutWithoutCalls() {
        val base = HomeConfigDefaults.defaultSpanish()
        val existing7 = HomeTranslator.TARGET_LANGS.associateWith { lang ->
            HomeTranslator.applyTranslations(
                base,
                mapOf(
                    "sec.hero.hero.titleGradient" to "gradient-$lang",
                    "sec.hero.hero.subtitle" to "subtitle-$lang"
                )
            )
        }

        // 1. Reorder cards + change colSpan -> 0 text changes, 0 webhook calls
        val layoutOnly = base.copy(
            sections = base.sections.map { sec ->
                if (sec.type == HomeSectionType.BENTO_GRID) {
                    sec.copy(cards = sec.cards.reversed().mapIndexed { i, c -> c.copy(order = i, colSpan = 6) })
                } else sec
            }
        )
        assertTrue(HomeTranslator.computeDeltaTexts(base, layoutOnly, existing7).isEmpty())
        val noCallRes = HomeTranslator.translateDelta(base, layoutOnly, existing7)
        assertEquals(0, noCallRes.sentFieldCount)
        assertEquals("gradient-en", noCallRes.translations["en"]?.sections?.first()?.hero?.titleGradient)
        assertEquals(6, noCallRes.translations["en"]?.sections?.get(1)?.cards?.first()?.colSpan)

        // 2. Modify only 1 text field -> only that 1 field is sent to webhook
        val modified = layoutOnly.copy(
            sections = layoutOnly.sections.map { sec ->
                if (sec.type == HomeSectionType.HERO) {
                    sec.copy(hero = sec.hero?.copy(subtitle = "Nuevo subtítulo"))
                } else sec
            }
        )
        var capturedBody = ""
        val (server, url) = TestSupport.startStubServer("/delta") { body ->
            capturedBody = body
            200 to """{"ok":true,"translations":{"en":{"sec.hero.hero.subtitle":"New subtitle"}}}"""
        }
        try {
            HomeTranslator.homeWebhookUrlProvider = { url }
            val deltaRes = HomeTranslator.translateDelta(base, modified, existing7)
            assertEquals(1, deltaRes.sentFieldCount)
            assertTrue(capturedBody.contains("Nuevo subtítulo"))
            assertTrue(!capturedBody.contains("Ingeniería pragmática"))
            // New subtitle translated, existing gradient preserved!
            assertEquals("New subtitle", deltaRes.translations["en"]?.sections?.first()?.hero?.subtitle)
            assertEquals("gradient-en", deltaRes.translations["en"]?.sections?.first()?.hero?.titleGradient)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun blogHeaderCtasAndVisibilityAreExtractedAndPreserved() {
        val base = HomeConfigDefaults.defaultSpanish().copy(
            blogHeader = HomeBlogHeaderConfig(
                visible = false,
                pill = "Noticias",
                titlePrefix = "Notas de ",
                titleGradient = "ingeniería",
                subtitle = "Resumen técnico",
                ctas = listOf(HomeLinkItem(id = "bh-rss", label = "Suscribirse", href = "/rss"))
            )
        )
        val extracted = HomeTranslator.extractTexts(base)
        assertEquals("Noticias", extracted["blogHeader.pill"])
        assertEquals("Suscribirse", extracted["blogHeader.link.bh-rss.label"])

        val applied = HomeTranslator.applyTranslations(
            base,
            mapOf(
                "blogHeader.pill" to "News",
                "blogHeader.link.bh-rss.label" to "Subscribe"
            )
        )
        assertEquals(false, applied.blogHeader?.visible)
        assertEquals("News", applied.blogHeader?.pill)
        assertEquals("Subscribe", applied.blogHeader?.ctas?.first()?.label)
        assertEquals("/rss", applied.blogHeader?.ctas?.first()?.href)
    }
}
