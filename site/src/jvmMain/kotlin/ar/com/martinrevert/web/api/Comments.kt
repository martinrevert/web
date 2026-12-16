package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.model.ApiResponse
import ar.com.martinrevert.web.model.BlogCommentRequest
import ar.com.martinrevert.web.model.CommentVisibilityRequest
import ar.com.martinrevert.web.model.CommentsResponse
import ar.com.martinrevert.web.security.AntiSpamResult
import ar.com.martinrevert.web.security.CommentAntiSpam
import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.bodyOf
import com.varabyte.kobweb.api.http.text
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val commentsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Api
suspend fun comments(ctx: ApiContext) {
    try {
        when (ctx.req.method) {
            HttpMethod.GET -> handleGetComments(ctx)
            HttpMethod.POST -> handlePostComment(ctx)
            HttpMethod.PUT -> handleUpdateCommentVisibility(ctx)
            HttpMethod.DELETE -> handleDeleteComment(ctx)
            else -> respondJson(ctx, 405, ApiResponse(false, "Method not allowed"))
        }
    } catch (e: Exception) {
        respondJson(ctx, 500, ApiResponse(false, "Server error: ${e.message ?: "unknown"}"))
    }
}

private fun handleGetComments(ctx: ApiContext) {
    val all = ctx.req.params["all"] == "true"
    val postId = ctx.req.params["postId"]?.toLongOrNull()

    if (all) {
        val list = if (postId != null) {
            BlogDatabase.listCommentsForPost(postId, includeHidden = true)
        } else {
            BlogDatabase.listAllComments()
        }
        ctx.res.body = bodyOf(commentsJson.encodeToString(list), "application/json")
        return
    }

    if (postId == null || postId <= 0) {
        respondJson(ctx, 400, ApiResponse(false, "Missing or invalid postId parameter"))
        return
    }

    val visibleComments = BlogDatabase.listCommentsForPost(postId, includeHidden = false)
    val challenge = CommentAntiSpam.createChallenge()
    val response = CommentsResponse(
        comments = visibleComments,
        challengePrompt = challenge.prompt,
        challengeToken = challenge.token
    )
    ctx.res.body = bodyOf(commentsJson.encodeToString(response), "application/json")
}

private suspend fun handlePostComment(ctx: ApiContext) {
    val rawBody = ctx.req.body?.text() ?: ""
    if (rawBody.isBlank()) {
        respondJson(ctx, 400, ApiResponse(false, "Empty body"))
        return
    }

    val req = runCatching { commentsJson.decodeFromString<BlogCommentRequest>(rawBody) }.getOrNull()
    if (req == null) {
        respondJson(ctx, 400, ApiResponse(false, "Invalid JSON payload"))
        return
    }

    if (req.postId <= 0) {
        respondJson(ctx, 400, ApiResponse(false, "Invalid postId"))
        return
    }

    val clientIp = extractClientIp(ctx)
    val ipHash = CommentAntiSpam.hashIp(clientIp)
    when (val check = CommentAntiSpam.validate(req, ipHash)) {
        is AntiSpamResult.Rejected -> {
            respondJson(ctx, check.statusCode, ApiResponse(false, check.reason))
            return
        }
        AntiSpamResult.Ok -> Unit
    }

    val created = BlogDatabase.createComment(
        postId = req.postId,
        authorName = req.authorName,
        content = req.content,
        ipHash = ipHash
    )
    if (created == null) {
        respondJson(ctx, 404, ApiResponse(false, "Post not found"))
        return
    }

    ctx.res.status = 201
    ctx.res.body = bodyOf(commentsJson.encodeToString(created), "application/json")
}

private suspend fun handleUpdateCommentVisibility(ctx: ApiContext) {
    val id = ctx.req.params["id"]?.toLongOrNull()
    if (id == null || id <= 0) {
        respondJson(ctx, 400, ApiResponse(false, "Missing or invalid id parameter"))
        return
    }

    val rawBody = ctx.req.body?.text() ?: ""
    val req = runCatching { commentsJson.decodeFromString<CommentVisibilityRequest>(rawBody) }.getOrNull()
    if (req == null) {
        respondJson(ctx, 400, ApiResponse(false, "Invalid visibility payload"))
        return
    }

    val updated = BlogDatabase.updateCommentVisibility(id, req.visible)
    if (updated == null) {
        respondJson(ctx, 404, ApiResponse(false, "Comment not found"))
        return
    }

    ctx.res.body = bodyOf(commentsJson.encodeToString(updated), "application/json")
}

private fun handleDeleteComment(ctx: ApiContext) {
    val id = ctx.req.params["id"]?.toLongOrNull()
    if (id == null || id <= 0) {
        respondJson(ctx, 400, ApiResponse(false, "Missing or invalid id parameter"))
        return
    }

    val deleted = BlogDatabase.deleteComment(id)
    if (deleted) {
        respondJson(ctx, 200, ApiResponse(true, "Comment deleted", id))
    } else {
        respondJson(ctx, 404, ApiResponse(false, "Comment not found"))
    }
}

private fun extractClientIp(ctx: ApiContext): String {
    val cfIp = headerValue(ctx, "CF-Connecting-IP")
    if (!cfIp.isNullOrBlank()) return cfIp
    val forwarded = headerValue(ctx, "X-Forwarded-For")
        ?.split(",")
        ?.firstOrNull()
        ?.trim()
    if (!forwarded.isNullOrBlank()) return forwarded
    return "direct"
}

private fun headerValue(ctx: ApiContext, name: String): String? {
    return ctx.req.headers[name]?.trim()
}

private fun respondJson(ctx: ApiContext, status: Int, payload: ApiResponse) {
    ctx.res.status = status
    ctx.res.body = bodyOf(commentsJson.encodeToString(payload), "application/json")
}
