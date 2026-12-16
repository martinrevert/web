package ar.com.martinrevert.web.db

import ar.com.martinrevert.web.i18n.PostTranslator
import ar.com.martinrevert.web.model.HomeAdminStateResponse
import ar.com.martinrevert.web.model.HomeConfigDefaults
import ar.com.martinrevert.web.model.HomeHistorySummary
import ar.com.martinrevert.web.model.HomePageConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.sql.Connection
import java.sql.Statement

object HomeDatabase {
    internal const val INITIAL_SEED_NOTE = "Initial default layout"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    internal fun initSchemaOnConnection(conn: Connection) {
        conn.createStatement().use { st ->
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS home_configs (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    status VARCHAR(16) NOT NULL,
                    config_json LONGTEXT NOT NULL,
                    note VARCHAR(255) NOT NULL DEFAULT '',
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                    INDEX idx_home_status_updated (status, updated_at DESC)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent()
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS home_config_translations (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    config_id BIGINT NOT NULL,
                    lang VARCHAR(5) NOT NULL,
                    config_json LONGTEXT NOT NULL,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                    UNIQUE KEY uq_home_config_lang (config_id, lang),
                    CONSTRAINT fk_home_translations_config
                        FOREIGN KEY (config_id) REFERENCES home_configs(id) ON DELETE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent()
            )
        }

        val hasPublished = conn.prepareStatement("SELECT COUNT(*) FROM home_configs WHERE status = 'PUBLISHED'").use { ps ->
            ps.executeQuery().use { rs -> rs.next() && rs.getLong(1) > 0 }
        }
        if (!hasPublished) {
            val defaultJson = json.encodeToString(HomeConfigDefaults.defaultSpanish())
            conn.prepareStatement(
                "INSERT INTO home_configs (status, config_json, note) VALUES ('PUBLISHED', ?, ?)"
            ).use { ps ->
                ps.setString(1, defaultJson)
                ps.setString(2, INITIAL_SEED_NOTE)
                ps.executeUpdate()
            }
        }
    }

    fun getPublished(lang: String? = null): HomePageConfig {
        val targetLang = PostTranslator.normalizeLang(lang)
        return BlogDatabase.activeDataSource.connection.use { conn ->
            val row = findLatestByStatus(conn, "PUBLISHED")
                ?: return@use HomeConfigDefaults.defaultSpanish().copy(isDefaultSeed = true)

            val translations = loadTranslations(conn, row.id)
            val isSeed = row.note == INITIAL_SEED_NOTE && translations.isEmpty()

            if (targetLang == "es") {
                return@use row.config.copy(updatedAt = row.updatedAt, isDefaultSeed = isSeed)
            }

            val localized = translations[targetLang]
                ?: translations["en"]
                ?: row.config
            localized.copy(updatedAt = row.updatedAt, isDefaultSeed = isSeed)
        }
    }

    fun getAdminState(): HomeAdminStateResponse {
        return BlogDatabase.activeDataSource.connection.use { conn ->
            buildAdminState(conn)
        }
    }

    fun saveDraft(config: HomePageConfig, note: String = ""): HomeAdminStateResponse {
        return BlogDatabase.activeDataSource.connection.use { conn ->
            upsertDraft(conn, config, note)
            buildAdminState(conn)
        }
    }

    fun saveDraftTranslations(translations: Map<String, HomePageConfig>): HomeAdminStateResponse {
        return BlogDatabase.activeDataSource.connection.use { conn ->
            val draft = findLatestByStatus(conn, "DRAFT")
                ?: upsertDraft(conn, findLatestByStatus(conn, "PUBLISHED")?.config ?: HomeConfigDefaults.defaultSpanish(), "")
            upsertTranslations(conn, draft.id, translations)
            buildAdminState(conn)
        }
    }

    fun getLatestConfigId(status: String): Long? {
        return BlogDatabase.activeDataSource.connection.use { conn ->
            findLatestByStatus(conn, status)?.id
        }
    }

    fun getPublishedTranslations(): Map<String, HomePageConfig> {
        return BlogDatabase.activeDataSource.connection.use { conn ->
            val pub = findLatestByStatus(conn, "PUBLISHED") ?: return@use emptyMap()
            loadTranslations(conn, pub.id)
        }
    }

    fun saveTranslationsForConfigId(configId: Long, translations: Map<String, HomePageConfig>) {
        if (translations.isEmpty() || configId <= 0L) return
        BlogDatabase.activeDataSource.connection.use { conn ->
            upsertTranslations(conn, configId, translations)
        }
    }

    fun saveDraftSingleTranslation(lang: String, config: HomePageConfig): HomeAdminStateResponse {
        val norm = PostTranslator.normalizeLang(lang)
        return BlogDatabase.activeDataSource.connection.use { conn ->
            val draft = findLatestByStatus(conn, "DRAFT")
                ?: upsertDraft(conn, findLatestByStatus(conn, "PUBLISHED")?.config ?: HomeConfigDefaults.defaultSpanish(), "")
            if (norm == "es") {
                upsertDraft(conn, config, draft.note)
            } else {
                upsertTranslations(conn, draft.id, mapOf(norm to config))
            }
            buildAdminState(conn)
        }
    }

    fun publish(
        config: HomePageConfig? = null,
        translations: Map<String, HomePageConfig> = emptyMap(),
        note: String = ""
    ): HomeAdminStateResponse {
        return BlogDatabase.activeDataSource.connection.use { conn ->
            val prevAutoCommit = conn.autoCommit
            conn.autoCommit = false
            try {
                val existingDraft = findLatestByStatus(conn, "DRAFT")
                val existingPub = findLatestByStatus(conn, "PUBLISHED")
                val baseConfig = config
                    ?: existingDraft?.config
                    ?: existingPub?.config
                    ?: HomeConfigDefaults.defaultSpanish()
                val encoded = json.encodeToString(baseConfig)

                // Archive current published rows
                conn.prepareStatement("UPDATE home_configs SET status = 'ARCHIVE' WHERE status = 'PUBLISHED'").use { ps ->
                    ps.executeUpdate()
                }

                val publishedId: Long = if (existingDraft != null) {
                    conn.prepareStatement(
                        "UPDATE home_configs SET status = 'PUBLISHED', config_json = ?, note = ? WHERE id = ?"
                    ).use { ps ->
                        ps.setString(1, encoded)
                        ps.setString(2, note.ifBlank { existingDraft.note.ifBlank { "Published" } }.take(255))
                        ps.setLong(3, existingDraft.id)
                        ps.executeUpdate()
                    }
                    existingDraft.id
                } else {
                    conn.prepareStatement(
                        "INSERT INTO home_configs (status, config_json, note) VALUES ('PUBLISHED', ?, ?)",
                        Statement.RETURN_GENERATED_KEYS
                    ).use { ps ->
                        ps.setString(1, encoded)
                        ps.setString(2, note.ifBlank { "Published" }.take(255))
                        ps.executeUpdate()
                        ps.generatedKeys.use { keys ->
                            if (keys.next()) keys.getLong(1) else 0L
                        }
                    }
                }

                if (translations.isNotEmpty() && publishedId > 0L) {
                    upsertTranslations(conn, publishedId, translations)
                }

                pruneOldArchives(conn)
                conn.commit()
            } catch (e: Exception) {
                conn.rollback()
                throw e
            } finally {
                conn.autoCommit = prevAutoCommit
            }
            buildAdminState(conn)
        }
    }

    fun rollbackToHistory(historyId: Long): HomeAdminStateResponse? {
        return BlogDatabase.activeDataSource.connection.use { conn ->
            val target = findById(conn, historyId) ?: return@use null
            val targetTranslations = loadTranslations(conn, target.id)
            val draft = upsertDraft(conn, target.config, "Rollback #${target.id}")
            conn.prepareStatement("DELETE FROM home_config_translations WHERE config_id = ?").use { ps ->
                ps.setLong(1, draft.id)
                ps.executeUpdate()
            }
            if (targetTranslations.isNotEmpty()) {
                upsertTranslations(conn, draft.id, targetTranslations)
            }
            buildAdminState(conn)
        }
    }

    fun resetDraftToDefault(): HomeAdminStateResponse {
        return BlogDatabase.activeDataSource.connection.use { conn ->
            val draft = upsertDraft(conn, HomeConfigDefaults.defaultSpanish(), "Reset to default")
            conn.prepareStatement("DELETE FROM home_config_translations WHERE config_id = ?").use { ps ->
                ps.setLong(1, draft.id)
                ps.executeUpdate()
            }
            buildAdminState(conn)
        }
    }

    private data class StoredHomeRow(
        val id: Long,
        val status: String,
        val config: HomePageConfig,
        val note: String,
        val createdAt: String,
        val updatedAt: String
    )

    private fun buildAdminState(conn: Connection): HomeAdminStateResponse {
        val publishedRow = findLatestByStatus(conn, "PUBLISHED")
        val draftRow = findLatestByStatus(conn, "DRAFT")

        val publishedConfig = publishedRow?.config?.copy(updatedAt = publishedRow.updatedAt)
        val draftConfig = (draftRow?.config ?: publishedConfig ?: HomeConfigDefaults.defaultSpanish())
            .copy(updatedAt = draftRow?.updatedAt ?: publishedRow?.updatedAt ?: "")

        val draftTranslations = when {
            draftRow != null -> loadTranslations(conn, draftRow.id)
            publishedRow != null -> loadTranslations(conn, publishedRow.id)
            else -> emptyMap()
        }
        val publishedLangs = if (publishedRow != null) {
            listOf("es") + loadTranslationLangs(conn, publishedRow.id)
        } else {
            listOf("es")
        }

        val history = conn.prepareStatement(
            "SELECT id, status, note, created_at, updated_at FROM home_configs ORDER BY id DESC LIMIT 20"
        ).use { ps ->
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        val id = rs.getLong("id")
                        add(
                            HomeHistorySummary(
                                id = id,
                                status = rs.getString("status") ?: "",
                                note = rs.getString("note") ?: "",
                                createdAt = rs.getTimestamp("created_at")?.toInstant()?.toString() ?: "",
                                updatedAt = rs.getTimestamp("updated_at")?.toInstant()?.toString() ?: "",
                                translatedLangs = listOf("es") + loadTranslationLangs(conn, id)
                            )
                        )
                    }
                }
            }
        }

        return HomeAdminStateResponse(
            draft = draftConfig,
            published = publishedConfig,
            draftTranslations = draftTranslations,
            publishedLangs = publishedLangs.distinct(),
            history = history
        )
    }

    private fun upsertDraft(conn: Connection, config: HomePageConfig, note: String): StoredHomeRow {
        val existing = findLatestByStatus(conn, "DRAFT")
        val encoded = json.encodeToString(config)
        val id = if (existing != null) {
            conn.prepareStatement("UPDATE home_configs SET config_json = ?, note = ? WHERE id = ?").use { ps ->
                ps.setString(1, encoded)
                ps.setString(2, note.take(255))
                ps.setLong(3, existing.id)
                ps.executeUpdate()
            }
            existing.id
        } else {
            conn.prepareStatement(
                "INSERT INTO home_configs (status, config_json, note) VALUES ('DRAFT', ?, ?)",
                Statement.RETURN_GENERATED_KEYS
            ).use { ps ->
                ps.setString(1, encoded)
                ps.setString(2, note.take(255))
                ps.executeUpdate()
                ps.generatedKeys.use { keys -> if (keys.next()) keys.getLong(1) else 0L }
            }
        }
        return findById(conn, id) ?: StoredHomeRow(id, "DRAFT", config, note, "", "")
    }

    private fun upsertTranslations(conn: Connection, configId: Long, translations: Map<String, HomePageConfig>) {
        if (translations.isEmpty()) return
        val sql = """
            INSERT INTO home_config_translations (config_id, lang, config_json)
            VALUES (?, ?, ?)
            ON DUPLICATE KEY UPDATE
                config_json = VALUES(config_json),
                updated_at = CURRENT_TIMESTAMP
        """.trimIndent()
        conn.prepareStatement(sql).use { ps ->
            translations.forEach { (rawLang, cfg) ->
                val lang = rawLang.trim().lowercase()
                if (lang in PostTranslator.SUPPORTED_LANGS && lang != "es") {
                    ps.setLong(1, configId)
                    ps.setString(2, lang)
                    ps.setString(3, json.encodeToString(cfg))
                    ps.executeUpdate()
                }
            }
        }
    }

    private fun findLatestByStatus(conn: Connection, status: String): StoredHomeRow? {
        return conn.prepareStatement(
            "SELECT * FROM home_configs WHERE status = ? ORDER BY id DESC LIMIT 1"
        ).use { ps ->
            ps.setString(1, status)
            ps.executeQuery().use { rs -> if (rs.next()) rs.toStoredHomeRow() else null }
        }
    }

    private fun findById(conn: Connection, id: Long): StoredHomeRow? {
        return conn.prepareStatement("SELECT * FROM home_configs WHERE id = ? LIMIT 1").use { ps ->
            ps.setLong(1, id)
            ps.executeQuery().use { rs -> if (rs.next()) rs.toStoredHomeRow() else null }
        }
    }

    private fun loadTranslations(conn: Connection, configId: Long): Map<String, HomePageConfig> {
        return conn.prepareStatement(
            "SELECT lang, config_json FROM home_config_translations WHERE config_id = ?"
        ).use { ps ->
            ps.setLong(1, configId)
            ps.executeQuery().use { rs ->
                buildMap {
                    while (rs.next()) {
                        val lang = rs.getString("lang") ?: continue
                        val raw = rs.getString("config_json") ?: continue
                        runCatching { json.decodeFromString<HomePageConfig>(raw) }
                            .onSuccess { put(lang, it) }
                    }
                }
            }
        }
    }

    private fun loadTranslationLangs(conn: Connection, configId: Long): List<String> {
        return conn.prepareStatement(
            "SELECT lang FROM home_config_translations WHERE config_id = ? ORDER BY lang ASC"
        ).use { ps ->
            ps.setLong(1, configId)
            ps.executeQuery().use { rs ->
                buildList { while (rs.next()) add(rs.getString("lang")) }
            }
        }
    }

    private fun pruneOldArchives(conn: Connection) {
        val archiveIds = conn.prepareStatement(
            "SELECT id FROM home_configs WHERE status = 'ARCHIVE' ORDER BY id DESC"
        ).use { ps ->
            ps.executeQuery().use { rs ->
                buildList { while (rs.next()) add(rs.getLong("id")) }
            }
        }
        if (archiveIds.size > 15) {
            val toDelete = archiveIds.drop(15)
            conn.prepareStatement("DELETE FROM home_configs WHERE id = ?").use { ps ->
                toDelete.forEach { id ->
                    ps.setLong(1, id)
                    ps.executeUpdate()
                }
            }
        }
    }

    private fun java.sql.ResultSet.toStoredHomeRow(): StoredHomeRow {
        val raw = getString("config_json") ?: "{}"
        val parsed = runCatching { json.decodeFromString<HomePageConfig>(raw) }
            .getOrElse { HomeConfigDefaults.defaultSpanish() }
        return StoredHomeRow(
            id = getLong("id"),
            status = getString("status") ?: "",
            config = parsed,
            note = getString("note") ?: "",
            createdAt = getTimestamp("created_at")?.toInstant()?.toString() ?: "",
            updatedAt = getTimestamp("updated_at")?.toInstant()?.toString() ?: ""
        )
    }
}
