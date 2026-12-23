package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.i18n.PostTranslator
import ar.com.martinrevert.web.model.ApiResponse
import ar.com.martinrevert.web.model.BlogPostRequest
import ar.com.martinrevert.web.model.BlogTranslationJobStatus
import ar.com.martinrevert.web.security.HtmlSanitizer
import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.bodyOf
import com.varabyte.kobweb.api.http.text
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal object BlogTranslationManager {
    private val jobs = ConcurrentHashMap<Long, BlogTranslationJobStatus>()
    private val startTimes = ConcurrentHashMap<Long, Long>()

    internal var runAsync: Boolean = true

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "blog-post-translator").apply { isDaemon = true }
    }

    internal fun resetForTest() {
        jobs.clear()
        startTimes.clear()
    }

    fun getStatus(postId: Long): BlogTranslationJobStatus {
        val current = jobs[postId] ?: return BlogTranslationJobStatus(postId = postId)
        val elapsed = if (current.status == "RUNNING") {
            val started = startTimes[postId] ?: System.currentTimeMillis()
            ((System.currentTimeMillis() - started) / 1000L).coerceAtLeast(0L)
        } else {
            current.elapsedSeconds
        }
        return current.copy(elapsedSeconds = elapsed)
    }

    fun start(postId: Long, req: BlogPostRequest, existingCount: Int, forceSync: Boolean = false) {
        val startedMs = System.currentTimeMillis()
        startTimes[postId] = startedMs
        jobs[postId] = BlogTranslationJobStatus(
            postId = postId,
            status = "RUNNING",
            message = "Sending post to n8n translator (8 languages)...",
            translatedCount = existingCount,
            totalCount = 8,
            elapsedSeconds = 0,
            updatedAt = Instant.now().toString()
        )

        val task = Runnable {
            try {
                val translations = PostTranslator.translate(req)
                val elapsed = ((System.currentTimeMillis() - startedMs) / 1000L).coerceAtLeast(0L)
                if (translations.isNotEmpty()) {
                    BlogDatabase.saveTranslations(postId, translations)
                    val refreshedCount = BlogDatabase.getById(postId)?.translatedLangs?.size ?: translations.size
                    jobs[postId] = BlogTranslationJobStatus(
                        postId = postId,
                        status = "DONE",
                        message = "Translated $refreshedCount/8 languages in ${elapsed}s",
                        translatedCount = refreshedCount,
                        totalCount = 8,
                        elapsedSeconds = elapsed,
                        updatedAt = Instant.now().toString()
                    )
                } else {
                    jobs[postId] = BlogTranslationJobStatus(
                        postId = postId,
                        status = "ERROR",
                        message = "No translations returned by n8n after ${elapsed}s",
                        translatedCount = existingCount,
                        totalCount = 8,
                        elapsedSeconds = elapsed,
                        updatedAt = Instant.now().toString()
                    )
                }
            } catch (e: Exception) {
                val elapsed = ((System.currentTimeMillis() - startedMs) / 1000L).coerceAtLeast(0L)
                jobs[postId] = BlogTranslationJobStatus(
                    postId = postId,
                    status = "ERROR",
                    message = "Translation failed after ${elapsed}s: ${e.message ?: "unknown"}",
                    translatedCount = existingCount,
                    totalCount = 8,
                    elapsedSeconds = elapsed,
                    updatedAt = Instant.now().toString()
                )
            }
        }

        if (runAsync && !forceSync) {
            executor.submit(task)
        } else {
            task.run()
        }
    }
}

internal class SseTranslationInputStream(
    private val postId: Long,
    private val statusProvider: (Long) -> BlogTranslationJobStatus = { BlogTranslationManager.getStatus(it) },
    private val pollIntervalMs: Long = 1000L,
    private val maxDurationMs: Long = 90_000L
) : InputStream() {
    private val startedAt = System.currentTimeMillis()
    private var buffer: ByteArray = ByteArray(0)
    private var pos: Int = 0
    private var done: Boolean = false
    private var sentFirst: Boolean = false

    private fun nextChunk(): Boolean {
        if (done) return false
        if (sentFirst) {
            if (System.currentTimeMillis() - startedAt >= maxDurationMs) {
                done = true
                return false
            }
            try {
                Thread.sleep(pollIntervalMs)
            } catch (_: InterruptedException) {
                done = true
                return false
            }
        }
        val status = statusProvider(postId)
        val payload = "event: translation\ndata: ${json.encodeToString(status)}\n\n"
        buffer = payload.toByteArray(StandardCharsets.UTF_8)
        pos = 0
        sentFirst = true
        if (status.status != "RUNNING") {
            done = true
        }
        return true
    }

    override fun read(): Int {
        while (pos >= buffer.size) {
            if (!nextChunk()) return -1
        }
        return buffer[pos++].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (pos >= buffer.size) {
            if (!nextChunk()) return -1
        }
        val count = minOf(len, buffer.size - pos)
        System.arraycopy(buffer, pos, b, off, count)
        pos += count
        return count
    }
}

@Api
suspend fun posts(ctx: ApiContext) {
    try {
        when (ctx.req.method) {
            HttpMethod.GET -> {
                val action = ctx.req.params["action"]
                if (action == "translation_stream") {
                    val id = ctx.req.params["id"]?.toLongOrNull()
                    if (id == null) {
                        ctx.res.status = 400
                        ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Missing id parameter")), "application/json")
                        return
                    }
                    ctx.res.headers["Content-Type"] = "text/event-stream; charset=utf-8"
                    ctx.res.headers["Cache-Control"] = "no-cache, no-transform"
                    ctx.res.headers["X-Accel-Buffering"] = "no"
                    ctx.res.body = bodyOf(SseTranslationInputStream(id), "text/event-stream; charset=utf-8")
                    return
                }
                if (action == "translation_status") {
                    val id = ctx.req.params["id"]?.toLongOrNull()
                    if (id == null) {
                        ctx.res.status = 400
                        ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Missing id parameter")), "application/json")
                        return
                    }
                    ctx.res.body = bodyOf(json.encodeToString(BlogTranslationManager.getStatus(id)), "application/json")
                    return
                }
                val includeDrafts = ctx.req.params["all"] == "true"
                val lang = ctx.req.params["lang"]
                val list = BlogDatabase.listPosts(includeDrafts, lang)
                ctx.res.body = bodyOf(json.encodeToString(list), "application/json")
            }

            HttpMethod.POST -> {
                val action = ctx.req.params["action"]
                if (action == "retranslate") {
                    val id = ctx.req.params["id"]?.toLongOrNull()
                    val existing = if (id != null) BlogDatabase.getById(id) else null
                    if (existing == null) {
                        ctx.res.status = 404
                        ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Post not found")), "application/json")
                        return
                    }
                    val req = BlogPostRequest(
                        title = existing.title,
                        slug = existing.slug,
                        excerpt = existing.excerpt,
                        contentHtml = existing.contentHtml,
                        coverImageUrl = existing.coverImageUrl,
                        tags = existing.tags,
                        seoDescription = existing.seoDescription,
                        published = existing.published
                    )
                    val isSync = ctx.req.params["sync"] == "true" || !BlogTranslationManager.runAsync
                    BlogTranslationManager.start(existing.id, req, existing.translatedLangs.size, forceSync = isSync)
                    val refreshed = BlogDatabase.getById(existing.id)!!
                    ctx.res.headers["X-Translation-Status"] = if (isSync) {
                        if (BlogTranslationManager.getStatus(existing.id).status == "DONE") "translated" else "error"
                    } else {
                        "queued"
                    }
                    ctx.res.body = bodyOf(json.encodeToString(refreshed), "application/json")
                    return
                }

                val rawBody = ctx.req.body?.text() ?: ""
                if (rawBody.isBlank()) {
                    ctx.res.status = 400
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Empty body")), "application/json")
                    return
                }
                val rawReq = json.decodeFromString<BlogPostRequest>(rawBody)
                if (rawReq.title.isBlank()) {
                    ctx.res.status = 400
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Title is required")), "application/json")
                    return
                }
                val shouldTranslate = ctx.req.params["translate"] != "false"
                val req = rawReq.copy(contentHtml = HtmlSanitizer.sanitize(rawReq.contentHtml))
                val created = BlogDatabase.createPost(req)
                val isSync = ctx.req.params["sync"] == "true" || !BlogTranslationManager.runAsync
                val translationStatus = if (shouldTranslate) {
                    BlogTranslationManager.start(created.id, req, existingCount = 0, forceSync = isSync)
                    if (isSync) {
                        if (BlogTranslationManager.getStatus(created.id).status == "DONE") "translated" else "skipped"
                    } else {
                        "queued"
                    }
                } else {
                    "skipped"
                }
                val refreshed = BlogDatabase.getById(created.id) ?: created
                ctx.res.headers["X-Translation-Status"] = translationStatus
                ctx.res.status = 201
                ctx.res.body = bodyOf(json.encodeToString(refreshed), "application/json")
            }

            HttpMethod.PUT -> {
                val id = ctx.req.params["id"]?.toLongOrNull()
                if (id == null) {
                    ctx.res.status = 400
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Missing id parameter")), "application/json")
                    return
                }
                val rawBody = ctx.req.body?.text() ?: ""
                val rawReq = json.decodeFromString<BlogPostRequest>(rawBody)
                val req = rawReq.copy(contentHtml = HtmlSanitizer.sanitize(rawReq.contentHtml))
                val shouldTranslate = ctx.req.params["translate"] != "false"
                val existing = BlogDatabase.getById(id)
                if (existing == null) {
                    ctx.res.status = 404
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Post not found")), "application/json")
                    return
                }
                val updated = BlogDatabase.updatePost(id, req)
                if (updated == null) {
                    ctx.res.status = 404
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Post not found")), "application/json")
                } else {
                    val isSync = ctx.req.params["sync"] == "true" || !BlogTranslationManager.runAsync
                    val translationStatus = when {
                        !shouldTranslate -> "skipped"
                        existing.translatedLangs.isNotEmpty() && !PostTranslator.hasTranslatableTextChanged(existing, req) -> "unchanged"
                        else -> {
                            BlogTranslationManager.start(id, req, existing.translatedLangs.size, forceSync = isSync)
                            if (isSync) {
                                if (BlogTranslationManager.getStatus(id).status == "DONE") "translated" else "skipped"
                            } else {
                                "queued"
                            }
                        }
                    }
                    val refreshed = BlogDatabase.getById(id) ?: updated
                    ctx.res.headers["X-Translation-Status"] = translationStatus
                    ctx.res.body = bodyOf(json.encodeToString(refreshed), "application/json")
                }
            }

            HttpMethod.DELETE -> {
                val id = ctx.req.params["id"]?.toLongOrNull()
                if (id == null) {
                    ctx.res.status = 400
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Missing id parameter")), "application/json")
                    return
                }
                val deleted = BlogDatabase.deletePost(id)
                if (deleted) {
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(true, "Post deleted", id)), "application/json")
                } else {
                    ctx.res.status = 404
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Post not found")), "application/json")
                }
            }

            else -> {
                ctx.res.status = 405
                ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Method not allowed")), "application/json")
            }
        }
    } catch (e: Exception) {
        ctx.res.status = 500
        ctx.res.body = bodyOf(
            json.encodeToString(ApiResponse(false, "Server error: ${e.message ?: "unknown"}")),
            "application/json"
        )
    }
}
