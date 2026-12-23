package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.model.ApiResponse
import ar.com.martinrevert.web.model.BlogComment
import ar.com.martinrevert.web.model.BlogCommentRequest
import ar.com.martinrevert.web.model.BlogPost
import ar.com.martinrevert.web.model.BlogPostRequest
import ar.com.martinrevert.web.model.BlogTranslationJobStatus
import ar.com.martinrevert.web.model.CommentVisibilityRequest
import ar.com.martinrevert.web.model.CommentsResponse
import ar.com.martinrevert.web.model.MediaAsset
import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.w3c.fetch.Headers
import org.w3c.fetch.RequestInit
import org.w3c.files.File

data class SavePostResult(
    val post: BlogPost,
    val translationStatus: String
)

object BlogClient {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun fetchPosts(includeDrafts: Boolean = false, lang: String? = null): List<BlogPost> {
        val params = buildList {
            if (includeDrafts) add("all=true")
            if (!lang.isNullOrBlank()) add("lang=$lang")
        }
        val url = if (params.isEmpty()) "/api/posts" else "/api/posts?${params.joinToString("&")}"
        val res = window.fetch(url).await()
        if (!res.ok) throw IllegalStateException("HTTP ${res.status}")
        val text = res.text().await()
        return json.decodeFromString(text)
    }

    suspend fun fetchPostBySlug(slug: String, lang: String? = null): BlogPost? {
        val encoded = js("encodeURIComponent")(slug) as String
        val langParam = if (!lang.isNullOrBlank()) "&lang=$lang" else ""
        val res = window.fetch("/api/post?slug=$encoded$langParam").await()
        if (res.status.toInt() == 404) return null
        if (!res.ok) throw IllegalStateException("HTTP ${res.status}")
        val text = res.text().await()
        return json.decodeFromString(text)
    }

    suspend fun createPost(req: BlogPostRequest, translate: Boolean = true): SavePostResult {
        val headers = Headers().apply { append("Content-Type", "application/json") }
        val init = RequestInit(method = "POST", headers = headers, body = json.encodeToString(req))
        val query = if (translate) "?sync=true" else "?translate=false"
        val res = window.fetch("/api/posts$query", init).await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        val status = res.headers.get("X-Translation-Status") ?: ""
        return SavePostResult(json.decodeFromString(text), status)
    }

    suspend fun updatePost(id: Long, req: BlogPostRequest, translate: Boolean = true): SavePostResult {
        val headers = Headers().apply { append("Content-Type", "application/json") }
        val init = RequestInit(method = "PUT", headers = headers, body = json.encodeToString(req))
        val query = if (translate) "?id=$id&sync=true" else "?id=$id&translate=false"
        val res = window.fetch("/api/posts$query", init).await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        val status = res.headers.get("X-Translation-Status") ?: ""
        return SavePostResult(json.decodeFromString(text), status)
    }

    suspend fun retranslatePost(id: Long): SavePostResult {
        val init = RequestInit(method = "POST")
        val res = window.fetch("/api/posts?action=retranslate&id=$id&sync=true", init).await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        val status = res.headers.get("X-Translation-Status") ?: ""
        return SavePostResult(json.decodeFromString(text), status)
    }

    suspend fun fetchTranslationStatus(postId: Long): BlogTranslationJobStatus {
        val res = window.fetch("/api/posts?action=translation_status&id=$postId").await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        return decodeTranslationStatus(text)
    }

    fun decodeTranslationStatus(rawJson: String): BlogTranslationJobStatus {
        return json.decodeFromString(rawJson)
    }

    suspend fun deletePost(id: Long): Boolean {
        val init = RequestInit(method = "DELETE")
        val res = window.fetch("/api/posts?id=$id", init).await()
        if (!res.ok) {
            val text = res.text().await()
            throw IllegalStateException(parseError(text, res.status.toInt()))
        }
        return true
    }

    suspend fun fetchComments(postId: Long): CommentsResponse {
        val res = window.fetch("/api/comments?postId=$postId").await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        return json.decodeFromString(text)
    }

    suspend fun fetchAllComments(): List<BlogComment> {
        val res = window.fetch("/api/comments?all=true").await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        return json.decodeFromString(text)
    }

    suspend fun submitComment(req: BlogCommentRequest): BlogComment {
        val headers = Headers().apply { append("Content-Type", "application/json") }
        val init = RequestInit(method = "POST", headers = headers, body = json.encodeToString(req))
        val res = window.fetch("/api/comments", init).await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        return json.decodeFromString(text)
    }

    suspend fun updateCommentVisibility(id: Long, visible: Boolean): BlogComment {
        val headers = Headers().apply { append("Content-Type", "application/json") }
        val init = RequestInit(
            method = "PUT",
            headers = headers,
            body = json.encodeToString(CommentVisibilityRequest(visible))
        )
        val res = window.fetch("/api/comments?id=$id", init).await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        return json.decodeFromString(text)
    }

    suspend fun deleteComment(id: Long): Boolean {
        val init = RequestInit(method = "DELETE")
        val res = window.fetch("/api/comments?id=$id", init).await()
        if (!res.ok) {
            val text = res.text().await()
            throw IllegalStateException(parseError(text, res.status.toInt()))
        }
        return true
    }

    suspend fun fetchMedia(): List<MediaAsset> {
        val res = window.fetch("/api/media").await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        return json.decodeFromString(text)
    }

    suspend fun uploadMedia(file: File, altText: String = ""): MediaAsset {
        val encodedName = js("encodeURIComponent")(file.name) as String
        val encodedAlt = js("encodeURIComponent")(altText) as String
        val contentType = file.type.ifBlank { "application/octet-stream" }
        val encodedMime = js("encodeURIComponent")(contentType) as String
        val headers = Headers().apply { append("Content-Type", contentType) }
        val init = RequestInit(method = "POST", headers = headers, body = file)
        val res = window.fetch("/api/media?filename=$encodedName&contentType=$encodedMime&alt=$encodedAlt", init).await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        return json.decodeFromString(text)
    }

    suspend fun deleteMedia(id: Long): Boolean {
        val init = RequestInit(method = "DELETE")
        val res = window.fetch("/api/media?id=$id", init).await()
        if (!res.ok) {
            val text = res.text().await()
            throw IllegalStateException(parseError(text, res.status.toInt()))
        }
        return true
    }

    private fun parseError(text: String, status: Int): String {
        return runCatching { json.decodeFromString<ApiResponse>(text).message }
            .getOrDefault("Error HTTP $status")
    }
}
