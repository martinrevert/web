package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.TestSupport
import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.i18n.HomeTranslator
import ar.com.martinrevert.web.model.HomeActionRequest
import ar.com.martinrevert.web.model.HomeActionResponse
import ar.com.martinrevert.web.model.HomeAdminStateResponse
import ar.com.martinrevert.web.model.HomeConfigDefaults
import ar.com.martinrevert.web.model.HomePageConfig
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.text
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeApiTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @BeforeTest
    fun setUp() {
        BlogDatabase.dataSourceOverride = TestSupport.createH2DataSource()
        HomeTranslator.homeWebhookUrlProvider = { null }
        HomeTranslator.fallbackBlogWebhookUrlProvider = { null }
        HomeTranslationManager.runAsync = false
        HomeTranslationManager.resetForTest()
    }

    @AfterTest
    fun tearDown() {
        BlogDatabase.dataSourceOverride = null
        HomeTranslator.homeWebhookUrlProvider = { System.getenv("N8N_HOME_TRANSLATE_WEBHOOK_URL") }
        HomeTranslator.fallbackBlogWebhookUrlProvider = { System.getenv("N8N_TRANSLATE_WEBHOOK_URL") }
        HomeTranslationManager.runAsync = true
        HomeTranslationManager.resetForTest()
    }

    @Test
    fun getHomePublicAndAdminMode() = runBlocking {
        val pubCtx = TestSupport.apiContext(HttpMethod.GET, params = mapOf("lang" to "es"))
        home(pubCtx)
        assertEquals(200, pubCtx.res.status)
        val pubCfg = json.decodeFromString<HomePageConfig>(pubCtx.res.body!!.text())
        assertEquals(4, pubCfg.sections.size)

        val adminCtx = TestSupport.apiContext(HttpMethod.GET, params = mapOf("mode" to "admin"))
        home(adminCtx)
        assertEquals(200, adminCtx.res.status)
        val adminState = json.decodeFromString<HomeAdminStateResponse>(adminCtx.res.body!!.text())
        assertTrue(adminState.history.isNotEmpty())
    }

    @Test
    fun putActionsCoverSaveDraftPublishRetranslateUpdateTranslationRollbackAndReset() = runBlocking {
        val base = HomeConfigDefaults.defaultSpanish()

        // save_draft
        val draftCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "save_draft", config = base, note = "Draft 1"))
        )
        home(draftCtx)
        assertEquals(200, draftCtx.res.status)
        assertTrue(json.decodeFromString<HomeActionResponse>(draftCtx.res.body!!.text()).ok)

        // update_translation
        val trCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "update_translation", lang = "en", config = base))
        )
        home(trCtx)
        assertEquals(200, trCtx.res.status)

        // retranslate
        val retrCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "retranslate", config = base))
        )
        home(retrCtx)
        assertEquals(200, retrCtx.res.status)

        // publish (with stub translation server to test DONE status + DB persistence)
        val (trServer, trUrl) = TestSupport.startStubServer("/tr-home") {
            200 to """{"ok":true,"translations":{"en":{"sec.hero.hero.titleGradient":"with product vision."}}}"""
        }
        try {
            HomeTranslator.homeWebhookUrlProvider = { trUrl }
            val pubCtx = TestSupport.apiContext(
                HttpMethod.PUT,
                bodyText = json.encodeToString(HomeActionRequest(action = "publish", config = base, note = "Pub"))
            )
            home(pubCtx)
            assertEquals(200, pubCtx.res.status)
            val pubRes = json.decodeFromString<HomeActionResponse>(pubCtx.res.body!!.text())
            assertTrue(pubRes.ok)
            val pubState = pubRes.state!!
            assertEquals("DONE", pubState.translationJob.status)
            assertEquals(2, pubState.translationJob.translatedCount)

            // publish_only publishes without calling translator and preserves existing translations
            val pubOnlyCtx = TestSupport.apiContext(
                HttpMethod.PUT,
                bodyText = json.encodeToString(HomeActionRequest(action = "publish_only", config = base, note = "NoTr"))
            )
            home(pubOnlyCtx)
            assertEquals(200, pubOnlyCtx.res.status)
            assertTrue(json.decodeFromString<HomeActionResponse>(pubOnlyCtx.res.body!!.text()).ok)

            val archiveId = pubState.history.first { it.status == "ARCHIVE" }.id
            val rbCtx = TestSupport.apiContext(
                HttpMethod.PUT,
                bodyText = json.encodeToString(HomeActionRequest(action = "rollback", historyId = archiveId))
            )
            home(rbCtx)
            assertEquals(200, rbCtx.res.status)
        } finally {
            trServer.stop(0)
            HomeTranslator.homeWebhookUrlProvider = { null }
        }

        val resetCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "reset_default"))
        )
        home(resetCtx)
        assertEquals(200, resetCtx.res.status)
    }

    @Test
    fun putAndUnsupportedMethodsReturnProperStatusCodes() = runBlocking {
        val emptyCtx = TestSupport.apiContext(HttpMethod.PUT, bodyText = "")
        home(emptyCtx)
        assertEquals(400, emptyCtx.res.status)

        val missingCfgCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "save_draft"))
        )
        home(missingCfgCtx)
        assertEquals(400, missingCfgCtx.res.status)

        val missingTrCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "update_translation", lang = ""))
        )
        home(missingTrCtx)
        assertEquals(400, missingTrCtx.res.status)

        val missingTrCfgCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "update_translation", lang = "en", config = null))
        )
        home(missingTrCfgCtx)
        assertEquals(400, missingTrCfgCtx.res.status)

        val missingRbCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "rollback"))
        )
        home(missingRbCtx)
        assertEquals(400, missingRbCtx.res.status)

        // retranslate & publish without explicit config uses current draft
        val retrNoCfg = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "retranslate"))
        )
        home(retrNoCfg)
        assertEquals(200, retrNoCfg.res.status)

        val pubNoCfg = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "publish"))
        )
        home(pubNoCfg)
        assertEquals(200, pubNoCfg.res.status)

        val badActionCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "nope"))
        )
        home(badActionCtx)
        assertEquals(400, badActionCtx.res.status)
        assertFalse(json.decodeFromString<HomeActionResponse>(badActionCtx.res.body!!.text()).ok)

        val notFoundRbCtx = TestSupport.apiContext(
            HttpMethod.PUT,
            bodyText = json.encodeToString(HomeActionRequest(action = "rollback", historyId = 999999L))
        )
        home(notFoundRbCtx)
        assertEquals(404, notFoundRbCtx.res.status)

        val postCtx = TestSupport.apiContext(HttpMethod.POST)
        home(postCtx)
        assertEquals(405, postCtx.res.status)

        BlogDatabase.dataSourceOverride = TestSupport.failingDataSource()
        val dbErrCtx = TestSupport.apiContext(HttpMethod.GET)
        home(dbErrCtx)
        assertEquals(500, dbErrCtx.res.status)
    }
}
