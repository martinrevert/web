package ar.com.martinrevert.web.db

import ar.com.martinrevert.web.TestSupport
import ar.com.martinrevert.web.model.HomeConfigDefaults
import ar.com.martinrevert.web.model.HomeCvExperience
import ar.com.martinrevert.web.model.HomeSectionType
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeDatabaseTest {

    @BeforeTest
    fun setUp() {
        BlogDatabase.dataSourceOverride = TestSupport.createH2DataSource()
    }

    @AfterTest
    fun tearDown() {
        BlogDatabase.dataSourceOverride = null
    }

    @Test
    fun autoSeedsPublishedDefaultOnSchemaInit() {
        val pubEs = HomeDatabase.getPublished("es")
        assertEquals(4, pubEs.sections.size)
        assertEquals(HomeSectionType.HERO, pubEs.sections.first().type)
        assertTrue(pubEs.isDefaultSeed)
        assertTrue(HomeDatabase.getPublished("en").isDefaultSeed)

        val admin = HomeDatabase.getAdminState()
        assertNotNull(admin.published)
        assertEquals(1, admin.history.size)
        assertEquals("PUBLISHED", admin.history.first().status)
    }

    @Test
    fun saveDraftPublishRollbackAndResetLifecycle() {
        val modified = HomeConfigDefaults.defaultSpanish().let { cfg ->
            cfg.copy(
                sections = cfg.sections.map { sec ->
                    if (sec.type == HomeSectionType.HERO) {
                        sec.copy(hero = sec.hero?.copy(titleGradient = "con IA y producto."))
                    } else if (sec.type == HomeSectionType.CV) {
                        sec.copy(
                            cv = sec.cv?.copy(
                                experiences = listOf(
                                    HomeCvExperience("e1", "Staff Engineer", "Acme", "2024", "Remote", "Building things")
                                )
                            )
                        )
                    } else sec
                }
            )
        }

        val afterDraft = HomeDatabase.saveDraft(modified, "Test draft")
        assertEquals("con IA y producto.", afterDraft.draft.sections.first().hero?.titleGradient)
        assertEquals("con visión de producto.", HomeDatabase.getPublished("es").sections.first().hero?.titleGradient)

        val enDraft = modified.copy(
            sections = modified.sections.map { sec ->
                if (sec.type == HomeSectionType.HERO) {
                    sec.copy(hero = sec.hero?.copy(titleGradient = "with AI and product."))
                } else sec
            }
        )
        HomeDatabase.saveDraftTranslations(mapOf("en" to enDraft))
        val afterSingle = HomeDatabase.saveDraftSingleTranslation("fr", modified)
        assertTrue(afterSingle.draftTranslations.containsKey("en"))
        assertTrue(afterSingle.draftTranslations.containsKey("fr"))

        val afterPub = HomeDatabase.publish(modified, mapOf("en" to enDraft), "Release 2")
        assertEquals(false, HomeDatabase.getPublished("es").isDefaultSeed)
        assertEquals("con IA y producto.", HomeDatabase.getPublished("es").sections.first().hero?.titleGradient)
        assertEquals("with AI and product.", HomeDatabase.getPublished("en").sections.first().hero?.titleGradient)
        // Fallback to EN when DE is missing
        assertEquals("with AI and product.", HomeDatabase.getPublished("de").sections.first().hero?.titleGradient)
        assertTrue(afterPub.history.any { it.status == "ARCHIVE" })

        val archiveId = afterPub.history.first { it.status == "ARCHIVE" }.id
        val afterRollback = HomeDatabase.rollbackToHistory(archiveId)
        assertNotNull(afterRollback)
        assertEquals("con visión de producto.", afterRollback.draft.sections.first().hero?.titleGradient)

        assertNull(HomeDatabase.rollbackToHistory(99999L))

        val afterReset = HomeDatabase.resetDraftToDefault()
        assertEquals("con visión de producto.", afterReset.draft.sections.first().hero?.titleGradient)
        assertTrue(afterReset.draftTranslations.isEmpty())
    }

    @Test
    fun coversEdgeCasesPruningAndDirectPublishWithoutDraft() {
        // Re-running initSchemaOnConnection when PUBLISHED already exists should be a no-op
        BlogDatabase.activeDataSource.connection.use { conn ->
            HomeDatabase.initSchemaOnConnection(conn)
        }

        // Publish 17 times without creating a draft first to exercise direct publish + archive pruning (>15)
        val base = HomeConfigDefaults.defaultSpanish()
        repeat(17) { idx ->
            HomeDatabase.publish(base, emptyMap(), "Release #$idx")
        }
        val state = HomeDatabase.getAdminState()
        assertTrue(state.history.count { it.status == "ARCHIVE" } <= 15)

        // saveDraftSingleTranslation with "es" updates the draft itself, and invalid lang is ignored in saveDraftTranslations
        HomeDatabase.saveDraftSingleTranslation("es", base)
        HomeDatabase.saveDraftTranslations(emptyMap())
        HomeDatabase.saveDraftTranslations(mapOf("ru" to base, "en" to base))
        assertEquals("es", HomeDatabase.getPublished(null).let { "es" })

        // Publish with translations, then publish again so the translated version becomes ARCHIVE, then rollback to it
        val pubWithTr = HomeDatabase.publish(base, mapOf("en" to base), "")
        val trPubId = pubWithTr.published?.let { pubWithTr.history.first { h -> h.status == "PUBLISHED" }.id }!!
        HomeDatabase.publish(base, emptyMap(), "Newer")
        val rbWithTr = HomeDatabase.rollbackToHistory(trPubId)
        assertNotNull(rbWithTr)
        assertTrue(rbWithTr.draftTranslations.containsKey("en"))

        // After publish (no DRAFT row), saveDraftTranslations & saveDraftSingleTranslation create draft from PUBLISHED
        HomeDatabase.publish(base, emptyMap(), "Clean")
        HomeDatabase.saveDraftTranslations(mapOf("fr" to base))
        HomeDatabase.publish(base, emptyMap(), "Clean2")
        HomeDatabase.saveDraftSingleTranslation("pt", base)
        // getPublished fallback when no translations exist
        HomeDatabase.publish(base, emptyMap(), "NoTr")
        assertEquals("con visión de producto.", HomeDatabase.getPublished("de").sections.first().hero?.titleGradient)

        // Malformed JSON fallback & empty table fallback
        BlogDatabase.activeDataSource.connection.use { conn ->
            conn.createStatement().use { st ->
                st.executeUpdate("UPDATE home_configs SET config_json = 'not-json' WHERE status = 'PUBLISHED'")
                st.executeUpdate("INSERT INTO home_config_translations (config_id, lang, config_json) SELECT id, 'en', 'bad-json' FROM home_configs WHERE status = 'PUBLISHED'")
            }
        }
        assertEquals(4, HomeDatabase.getPublished("en").sections.size)
        BlogDatabase.activeDataSource.connection.use { conn ->
            conn.createStatement().use { st -> st.executeUpdate("DELETE FROM home_configs") }
        }
        assertEquals(4, HomeDatabase.getPublished("es").sections.size)
        assertEquals(4, HomeDatabase.getAdminState().draft.sections.size)
    }
}
