package ar.com.martinrevert.web.db

import ar.com.martinrevert.web.i18n.PostTranslator
import ar.com.martinrevert.web.model.BlogComment
import ar.com.martinrevert.web.model.BlogPost
import ar.com.martinrevert.web.model.BlogPostRequest
import ar.com.martinrevert.web.model.MediaAsset
import ar.com.martinrevert.web.model.PostTranslation
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement
import java.text.Normalizer
import javax.sql.DataSource
import kotlin.math.max

object BlogDatabase {
    private val host: String by lazy { System.getenv("DB_HOST") ?: "mariadb" }
    private val port: String by lazy { System.getenv("DB_PORT") ?: "3306" }
    private val dbName: String by lazy { System.getenv("DB_NAME") ?: "martinrevert_web" }
    private val dbUser: String by lazy {
        System.getenv("DB_USER") ?: error("DB_USER environment variable is required")
    }
    private val dbPassword: String by lazy {
        System.getenv("DB_PASSWORD") ?: error("DB_PASSWORD environment variable is required")
    }

    internal var dataSourceOverride: DataSource? = null

    private val defaultDataSource: HikariDataSource by lazy {
        Class.forName("org.mariadb.jdbc.Driver")

        val bootstrapUrl = "jdbc:mariadb://$host:$port/?useUnicode=true&characterEncoding=utf8mb4"
        DriverManager.getConnection(bootstrapUrl, dbUser, dbPassword).use { conn ->
            conn.createStatement().use { st ->
                st.executeUpdate(
                    "CREATE DATABASE IF NOT EXISTS `$dbName` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
                )
            }
        }

        val config = HikariConfig().apply {
            jdbcUrl = "jdbc:mariadb://$host:$port/$dbName?useUnicode=true&characterEncoding=utf8mb4"
            username = dbUser
            password = dbPassword
            maximumPoolSize = 8
            minimumIdle = 1
            connectionTimeout = 10_000
            idleTimeout = 300_000
            poolName = "martinrevert-blog-pool"
        }

        HikariDataSource(config).also { ds ->
            initSchema(ds)
        }
    }

    private val dataSource: DataSource
        get() = dataSourceOverride ?: defaultDataSource

    internal val activeDataSource: DataSource
        get() = dataSource

    internal fun initSchemaForTest(ds: DataSource) = initSchema(ds)

    private fun initSchema(ds: DataSource) {
        ds.connection.use { conn ->
            conn.createStatement().use { st ->
                st.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS blog_posts (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY,
                        slug VARCHAR(220) NOT NULL UNIQUE,
                        title VARCHAR(255) NOT NULL,
                        excerpt TEXT NOT NULL,
                        content_html LONGTEXT NOT NULL,
                        cover_image_url VARCHAR(512) NOT NULL DEFAULT '',
                        tags VARCHAR(512) NOT NULL DEFAULT '',
                        seo_description VARCHAR(320) NOT NULL DEFAULT '',
                        published TINYINT(1) NOT NULL DEFAULT 1,
                        reading_time_minutes INT NOT NULL DEFAULT 3,
                        created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                        INDEX idx_published_created (published, created_at DESC)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                    """.trimIndent()
                )
                st.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS blog_post_translations (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY,
                        post_id BIGINT NOT NULL,
                        lang VARCHAR(5) NOT NULL,
                        title VARCHAR(255) NOT NULL,
                        excerpt TEXT NOT NULL,
                        content_html LONGTEXT NOT NULL,
                        seo_description VARCHAR(320) NOT NULL DEFAULT '',
                        tags VARCHAR(512) NOT NULL DEFAULT '',
                        updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                        UNIQUE KEY uq_post_lang (post_id, lang),
                        CONSTRAINT fk_post_translations_post
                            FOREIGN KEY (post_id) REFERENCES blog_posts(id) ON DELETE CASCADE
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                    """.trimIndent()
                )
                st.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS blog_comments (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY,
                        post_id BIGINT NOT NULL,
                        author_name VARCHAR(80) NOT NULL,
                        content TEXT NOT NULL,
                        visible TINYINT(1) NOT NULL DEFAULT 1,
                        ip_hash VARCHAR(64) NOT NULL DEFAULT '',
                        created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        INDEX idx_comments_post_visible_created (post_id, visible, created_at ASC),
                        CONSTRAINT fk_comments_post
                            FOREIGN KEY (post_id) REFERENCES blog_posts(id) ON DELETE CASCADE
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                    """.trimIndent()
                )
                st.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS blog_media (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY,
                        object_key VARCHAR(320) NOT NULL UNIQUE,
                        original_name VARCHAR(180) NOT NULL,
                        content_type VARCHAR(120) NOT NULL,
                        size_bytes BIGINT NOT NULL,
                        url VARCHAR(512) NOT NULL,
                        alt_text VARCHAR(320) NOT NULL DEFAULT '',
                        created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        INDEX idx_media_created (created_at DESC)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                    """.trimIndent()
                )
            }
            HomeDatabase.initSchemaOnConnection(conn)
        }
    }

    fun listPosts(includeDrafts: Boolean, lang: String? = null): List<BlogPost> {
        val sql = if (includeDrafts) {
            "SELECT * FROM blog_posts ORDER BY created_at DESC"
        } else {
            "SELECT * FROM blog_posts WHERE published = 1 ORDER BY created_at DESC"
        }
        return dataSource.connection.use { conn ->
            val basePosts = conn.prepareStatement(sql).use { ps ->
                ps.executeQuery().use { rs ->
                    buildList { while (rs.next()) add(rs.toBlogPost()) }
                }
            }
            if (basePosts.isEmpty()) return emptyList()
            val allTranslations = loadTranslationsForPosts(conn, basePosts.map { it.id })
            basePosts.map { post ->
                applyLocalization(post, allTranslations[post.id].orEmpty(), lang)
            }
        }
    }

    fun getBySlug(slug: String, includeDrafts: Boolean, lang: String? = null): BlogPost? {
        val sql = if (includeDrafts) {
            "SELECT * FROM blog_posts WHERE slug = ? LIMIT 1"
        } else {
            "SELECT * FROM blog_posts WHERE slug = ? AND published = 1 LIMIT 1"
        }
        return dataSource.connection.use { conn ->
            val post = conn.prepareStatement(sql).use { ps ->
                ps.setString(1, slug)
                ps.executeQuery().use { rs ->
                    if (rs.next()) rs.toBlogPost() else null
                }
            } ?: return null
            val translations = loadTranslationsForPosts(conn, listOf(post.id))[post.id].orEmpty()
            applyLocalization(post, translations, lang)
        }
    }

    fun getById(id: Long, lang: String? = null): BlogPost? {
        return dataSource.connection.use { conn ->
            val post = conn.prepareStatement("SELECT * FROM blog_posts WHERE id = ? LIMIT 1").use { ps ->
                ps.setLong(1, id)
                ps.executeQuery().use { rs ->
                    if (rs.next()) rs.toBlogPost() else null
                }
            } ?: return null
            val translations = loadTranslationsForPosts(conn, listOf(post.id))[post.id].orEmpty()
            applyLocalization(post, translations, lang)
        }
    }

    fun createPost(req: BlogPostRequest): BlogPost {
        val id = dataSource.connection.use { conn ->
            insertPostInternal(conn, req)
        }
        return getById(id)!!
    }

    fun updatePost(id: Long, req: BlogPostRequest): BlogPost? {
        val finalSlug = slugify(req.slug.ifBlank { req.title })
        val readingTime = estimateReadingMinutes(req.contentHtml)
        val seoDesc = req.seoDescription.ifBlank { req.excerpt.take(160) }
        val tagsStr = req.tags.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",")

        val sql = """
            UPDATE blog_posts
            SET slug = ?, title = ?, excerpt = ?, content_html = ?, cover_image_url = ?,
                tags = ?, seo_description = ?, published = ?, reading_time_minutes = ?
            WHERE id = ?
        """.trimIndent()

        val updated = dataSource.connection.use { conn ->
            conn.prepareStatement(sql).use { ps ->
                ps.setString(1, finalSlug)
                ps.setString(2, req.title.trim())
                ps.setString(3, req.excerpt.trim())
                ps.setString(4, req.contentHtml)
                ps.setString(5, req.coverImageUrl.trim())
                ps.setString(6, tagsStr)
                ps.setString(7, seoDesc.trim())
                ps.setInt(8, if (req.published) 1 else 0)
                ps.setInt(9, readingTime)
                ps.setLong(10, id)
                ps.executeUpdate()
            }
        }
        return if (updated > 0) getById(id) else null
    }

    fun saveTranslations(postId: Long, translations: Map<String, PostTranslation>) {
        if (translations.isEmpty()) return
        val sql = """
            INSERT INTO blog_post_translations (post_id, lang, title, excerpt, content_html, seo_description, tags)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                title = VALUES(title),
                excerpt = VALUES(excerpt),
                content_html = VALUES(content_html),
                seo_description = VALUES(seo_description),
                tags = VALUES(tags)
        """.trimIndent()

        dataSource.connection.use { conn ->
            conn.prepareStatement(sql).use { ps ->
                for ((langCode, tr) in translations) {
                    val code = langCode.lowercase()
                    if (code !in PostTranslator.SUPPORTED_LANGS) continue
                    ps.setLong(1, postId)
                    ps.setString(2, code)
                    ps.setString(3, tr.title.trim().take(255))
                    ps.setString(4, tr.excerpt.trim())
                    ps.setString(5, tr.contentHtml)
                    ps.setString(6, tr.seoDescription.trim().take(320))
                    ps.setString(7, tr.tags.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(","))
                    ps.addBatch()
                }
                ps.executeBatch()
            }
        }
    }

    fun deletePost(id: Long): Boolean {
        val deleted = dataSource.connection.use { conn ->
            conn.prepareStatement("DELETE FROM blog_posts WHERE id = ?").use { ps ->
                ps.setLong(1, id)
                ps.executeUpdate()
            }
        }
        return deleted > 0
    }

    private fun loadTranslationsForPosts(conn: Connection, ids: List<Long>): Map<Long, Map<String, PostTranslation>> {
        if (ids.isEmpty()) return emptyMap()
        val placeholders = ids.joinToString(",") { "?" }
        val sql = "SELECT post_id, lang, title, excerpt, content_html, seo_description, tags FROM blog_post_translations WHERE post_id IN ($placeholders)"
        val result = mutableMapOf<Long, MutableMap<String, PostTranslation>>()
        conn.prepareStatement(sql).use { ps ->
            ids.forEachIndexed { idx, id -> ps.setLong(idx + 1, id) }
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    val postId = rs.getLong("post_id")
                    val lang = rs.getString("lang")
                    val tagsRaw = rs.getString("tags") ?: ""
                    val tr = PostTranslation(
                        title = rs.getString("title") ?: "",
                        excerpt = rs.getString("excerpt") ?: "",
                        contentHtml = rs.getString("content_html") ?: "",
                        seoDescription = rs.getString("seo_description") ?: "",
                        tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    )
                    result.getOrPut(postId) { mutableMapOf() }[lang] = tr
                }
            }
        }
        return result
    }

    private fun applyLocalization(
        post: BlogPost,
        translations: Map<String, PostTranslation>,
        requestedLang: String?
    ): BlogPost {
        val available = translations.keys.sorted()
        if (requestedLang.isNullOrBlank()) {
            return post.copy(translatedLangs = available)
        }
        val normalized = PostTranslator.normalizeLang(requestedLang)
        val chosen = translations[normalized] ?: translations["en"]
        if (chosen == null) {
            return post.copy(lang = normalized, translatedLangs = available)
        }
        return post.copy(
            title = chosen.title.ifBlank { post.title },
            excerpt = chosen.excerpt.ifBlank { post.excerpt },
            contentHtml = chosen.contentHtml.ifBlank { post.contentHtml },
            seoDescription = chosen.seoDescription.ifBlank { post.seoDescription },
            tags = if (chosen.tags.isNotEmpty()) chosen.tags else post.tags,
            lang = if (translations.containsKey(normalized)) normalized else "en",
            translatedLangs = available
        )
    }

    private fun insertPostInternal(conn: Connection, req: BlogPostRequest): Long {
        val finalSlug = slugify(req.slug.ifBlank { req.title })
        val readingTime = estimateReadingMinutes(req.contentHtml)
        val seoDesc = req.seoDescription.ifBlank { req.excerpt.take(160) }
        val tagsStr = req.tags.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",")

        val sql = """
            INSERT INTO blog_posts (slug, title, excerpt, content_html, cover_image_url, tags, seo_description, published, reading_time_minutes)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        """.trimIndent()

        return conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
            ps.setString(1, finalSlug)
            ps.setString(2, req.title.trim())
            ps.setString(3, req.excerpt.trim())
            ps.setString(4, req.contentHtml)
            ps.setString(5, req.coverImageUrl.trim())
            ps.setString(6, tagsStr)
            ps.setString(7, seoDesc.trim())
            ps.setInt(8, if (req.published) 1 else 0)
            ps.setInt(9, readingTime)
            ps.executeUpdate()
            ps.generatedKeys.use { keys ->
                if (keys.next()) keys.getLong(1) else 0L
            }
        }
    }

    private fun ResultSet.toBlogPost(): BlogPost {
        val tagsRaw = getString("tags") ?: ""
        return BlogPost(
            id = getLong("id"),
            slug = getString("slug"),
            title = getString("title"),
            excerpt = getString("excerpt"),
            contentHtml = getString("content_html"),
            coverImageUrl = getString("cover_image_url") ?: "",
            tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            seoDescription = getString("seo_description") ?: "",
            published = getInt("published") == 1,
            readingTimeMinutes = getInt("reading_time_minutes"),
            createdAt = getTimestamp("created_at")?.toInstant()?.toString() ?: "",
            updatedAt = getTimestamp("updated_at")?.toInstant()?.toString() ?: ""
        )
    }

    internal fun slugify(input: String): String {
        val normalized = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("[^a-z0-9\\s-]"), "")
            .trim()
            .replace(Regex("[\\s-]+"), "-")
        return normalized.ifBlank { "post-${System.currentTimeMillis()}" }.take(200)
    }

    internal fun estimateReadingMinutes(html: String): Int {
        val plain = html.replace(Regex("<[^>]*>"), " ").trim()
        val words = if (plain.isBlank()) 0 else plain.split(Regex("\\s+")).size
        return max(1, (words + 199) / 200)
    }

    fun listCommentsForPost(postId: Long, includeHidden: Boolean = false): List<BlogComment> {
        val sql = if (includeHidden) {
            """
            SELECT c.id, c.post_id, p.title AS post_title, c.author_name, c.content, c.visible, c.created_at
            FROM blog_comments c
            JOIN blog_posts p ON p.id = c.post_id
            WHERE c.post_id = ?
            ORDER BY c.created_at ASC, c.id ASC
            """.trimIndent()
        } else {
            """
            SELECT c.id, c.post_id, p.title AS post_title, c.author_name, c.content, c.visible, c.created_at
            FROM blog_comments c
            JOIN blog_posts p ON p.id = c.post_id
            WHERE c.post_id = ? AND c.visible = 1
            ORDER BY c.created_at ASC, c.id ASC
            """.trimIndent()
        }
        return dataSource.connection.use { conn ->
            conn.prepareStatement(sql).use { ps ->
                ps.setLong(1, postId)
                ps.executeQuery().use { rs ->
                    buildList { while (rs.next()) add(rs.toBlogComment()) }
                }
            }
        }
    }

    fun listAllComments(): List<BlogComment> {
        val sql = """
            SELECT c.id, c.post_id, p.title AS post_title, c.author_name, c.content, c.visible, c.created_at
            FROM blog_comments c
            JOIN blog_posts p ON p.id = c.post_id
            ORDER BY c.created_at DESC, c.id DESC
        """.trimIndent()
        return dataSource.connection.use { conn ->
            conn.prepareStatement(sql).use { ps ->
                ps.executeQuery().use { rs ->
                    buildList { while (rs.next()) add(rs.toBlogComment()) }
                }
            }
        }
    }

    fun createComment(postId: Long, authorName: String, content: String, ipHash: String): BlogComment? {
        return dataSource.connection.use { conn ->
            val postExists = conn.prepareStatement("SELECT 1 FROM blog_posts WHERE id = ? AND published = 1 LIMIT 1").use { ps ->
                ps.setLong(1, postId)
                ps.executeQuery().use { rs -> rs.next() }
            }
            if (!postExists) return null

            val sql = """
                INSERT INTO blog_comments (post_id, author_name, content, visible, ip_hash)
                VALUES (?, ?, ?, 1, ?)
            """.trimIndent()
            val id = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
                ps.setLong(1, postId)
                ps.setString(2, authorName.trim())
                ps.setString(3, content.trim())
                ps.setString(4, ipHash)
                ps.executeUpdate()
                ps.generatedKeys.use { keys ->
                    if (keys.next()) keys.getLong(1) else 0L
                }
            }
            getCommentByIdInternal(conn, id)
        }
    }

    fun updateCommentVisibility(id: Long, visible: Boolean): BlogComment? {
        return dataSource.connection.use { conn ->
            val updated = conn.prepareStatement("UPDATE blog_comments SET visible = ? WHERE id = ?").use { ps ->
                ps.setInt(1, if (visible) 1 else 0)
                ps.setLong(2, id)
                ps.executeUpdate()
            }
            if (updated == 0) return null
            getCommentByIdInternal(conn, id)
        }
    }

    fun deleteComment(id: Long): Boolean {
        return dataSource.connection.use { conn ->
            conn.prepareStatement("DELETE FROM blog_comments WHERE id = ?").use { ps ->
                ps.setLong(1, id)
                ps.executeUpdate() > 0
            }
        }
    }

    private fun getCommentByIdInternal(conn: Connection, id: Long): BlogComment? {
        val sql = """
            SELECT c.id, c.post_id, p.title AS post_title, c.author_name, c.content, c.visible, c.created_at
            FROM blog_comments c
            JOIN blog_posts p ON p.id = c.post_id
            WHERE c.id = ?
            LIMIT 1
        """.trimIndent()
        return conn.prepareStatement(sql).use { ps ->
            ps.setLong(1, id)
            ps.executeQuery().use { rs ->
                if (rs.next()) rs.toBlogComment() else null
            }
        }
    }

    private fun ResultSet.toBlogComment(): BlogComment {
        return BlogComment(
            id = getLong("id"),
            postId = getLong("post_id"),
            postTitle = getString("post_title") ?: "",
            authorName = getString("author_name"),
            content = getString("content"),
            visible = getInt("visible") == 1,
            createdAt = getTimestamp("created_at")?.toInstant()?.toString() ?: ""
        )
    }

    fun listMedia(): List<MediaAsset> {
        val sql = "SELECT id, object_key, original_name, content_type, size_bytes, url, alt_text, created_at FROM blog_media ORDER BY created_at DESC, id DESC"
        return dataSource.connection.use { conn ->
            conn.prepareStatement(sql).use { ps ->
                ps.executeQuery().use { rs ->
                    buildList { while (rs.next()) add(rs.toMediaAsset()) }
                }
            }
        }
    }

    fun getMediaById(id: Long): MediaAsset? {
        val sql = "SELECT id, object_key, original_name, content_type, size_bytes, url, alt_text, created_at FROM blog_media WHERE id = ? LIMIT 1"
        return dataSource.connection.use { conn ->
            conn.prepareStatement(sql).use { ps ->
                ps.setLong(1, id)
                ps.executeQuery().use { rs ->
                    if (rs.next()) rs.toMediaAsset() else null
                }
            }
        }
    }

    fun insertMedia(
        objectKey: String,
        originalName: String,
        contentType: String,
        sizeBytes: Long,
        url: String,
        altText: String = ""
    ): MediaAsset {
        val sql = """
            INSERT INTO blog_media (object_key, original_name, content_type, size_bytes, url, alt_text)
            VALUES (?, ?, ?, ?, ?, ?)
        """.trimIndent()
        val id = dataSource.connection.use { conn ->
            conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
                ps.setString(1, objectKey)
                ps.setString(2, originalName)
                ps.setString(3, contentType)
                ps.setLong(4, sizeBytes)
                ps.setString(5, url)
                ps.setString(6, altText)
                ps.executeUpdate()
                ps.generatedKeys.use { keys ->
                    if (keys.next()) keys.getLong(1) else 0L
                }
            }
        }
        return getMediaById(id)!!
    }

    fun deleteMedia(id: Long): Boolean {
        return dataSource.connection.use { conn ->
            conn.prepareStatement("DELETE FROM blog_media WHERE id = ?").use { ps ->
                ps.setLong(1, id)
                ps.executeUpdate() > 0
            }
        }
    }

    private fun ResultSet.toMediaAsset(): MediaAsset {
        return MediaAsset(
            id = getLong("id"),
            objectKey = getString("object_key"),
            originalName = getString("original_name"),
            contentType = getString("content_type"),
            sizeBytes = getLong("size_bytes"),
            url = getString("url"),
            altText = getString("alt_text") ?: "",
            createdAt = getTimestamp("created_at")?.toInstant()?.toString() ?: ""
        )
    }
}
