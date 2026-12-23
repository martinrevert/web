package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.i18n.PostTranslator
import ar.com.martinrevert.web.model.ApiResponse
import ar.com.martinrevert.web.model.BlogPostRequest
import ar.com.martinrevert.web.security.HtmlSanitizer
import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.bodyOf
import com.varabyte.kobweb.api.http.text
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Api
suspend fun posts(ctx: ApiContext) {
    try {
        when (ctx.req.method) {
            HttpMethod.GET -> {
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
                    val translations = PostTranslator.translate(req)
                    BlogDatabase.saveTranslations(existing.id, translations)
                    val refreshed = BlogDatabase.getById(existing.id)!!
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
                val translationStatus = if (shouldTranslate) {
                    val translations = PostTranslator.translate(req)
                    BlogDatabase.saveTranslations(created.id, translations)
                    if (translations.isNotEmpty()) "translated" else "skipped"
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
                    val translationStatus = when {
                        !shouldTranslate -> "skipped"
                        existing.translatedLangs.isNotEmpty() && !PostTranslator.hasTranslatableTextChanged(existing, req) -> "unchanged"
                        else -> {
                            val translations = PostTranslator.translate(req)
                            BlogDatabase.saveTranslations(id, translations)
                            if (translations.isNotEmpty()) "translated" else "skipped"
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
