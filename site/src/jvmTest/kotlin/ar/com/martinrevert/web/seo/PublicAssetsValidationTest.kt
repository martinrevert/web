package ar.com.martinrevert.web.seo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Fast unit-level regression tests for public SEO, ARD, and performance assets.
 */
class PublicAssetsValidationTest {

    private val publicDir = File("src/jsMain/resources/public")

    @Test
    fun robotsTxtHasSitemapAndAllowsLlmCrawlers() {
        val content = File(publicDir, "robots.txt").readText()
        assertTrue(content.contains("User-agent: *"))
        assertTrue(content.contains("Allow: /"))
        assertTrue(content.contains("Allow: /llms.txt"))
        assertFalse(content.contains("Disallow: /llms.txt"), "LLM bots and /llms.txt must be allowed for AEO/SEO")
        assertTrue(content.contains("Sitemap: https://martinrevert.com.ar/api/sitemap"))
        assertFalse(content.contains("Agentmap:"), "Agentmap is not a valid robots.txt directive")
    }

    @Test
    fun ardAndAiCatalogManifestsAreValidJsonWithRequiredAgentSkillsProfile() {
        val manifestFiles = listOf(
            File(publicDir, ".well-known/ard.json"),
            File(publicDir, ".well-known/ai-catalog.json"),
            File(publicDir, "ai-catalog.json")
        )
        for (file in manifestFiles) {
            assertTrue(file.exists(), "Missing manifest: ${file.path}")
            val root = Json.parseToJsonElement(file.readText()).jsonObject
            assertEquals("1.0", root["specVersion"]?.jsonPrimitive?.content)
            val entries = root["entries"]!!.jsonArray
            assertTrue(entries.size >= 3)
            val llmsEntry = entries.first {
                it.jsonObject["url"]?.jsonPrimitive?.content?.endsWith("/llms.txt") == true
            }.jsonObject
            assertEquals(
                """text/markdown; profile="urn:air:agent-skills"""",
                llmsEntry["type"]?.jsonPrimitive?.content
            )
        }
    }

    @Test
    fun llmsTxtContainsOfficialProfileLinks() {
        val llms = File(publicDir, "llms.txt").readText()
        assertTrue(llms.contains("https://stackoverflow.com/users/876001/martin-revert"))
        assertFalse(llms.contains("1392683"))
        assertFalse(llms.contains("4030615"))
    }

    @Test
    fun gtmJsUsesOptionalFontsDisplayAndSkipsAdminForGa4() {
        val gtm = File(publicDir, "gtm.js").readText()
        assertTrue(gtm.contains("display=optional"), "Google Fonts must use display=optional to prevent mobile CLS")
        assertTrue(gtm.contains("media = 'print'"))
        assertTrue(gtm.contains("indexOf('/admin')"))
        assertTrue(gtm.contains("G-908FHNE0CR"))
    }
}
