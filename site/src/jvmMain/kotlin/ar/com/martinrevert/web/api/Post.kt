package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.model.ApiResponse
import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.bodyOf
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val postJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Api
fun post(ctx: ApiContext) {
    try {
        val slug = ctx.req.params["slug"]
        val id = ctx.req.params["id"]?.toLongOrNull()
        val includeDrafts = ctx.req.params["all"] == "true"
        val lang = ctx.req.params["lang"]

        val found = when {
            id != null -> BlogDatabase.getById(id, lang)
            !slug.isNullOrBlank() -> BlogDatabase.getBySlug(slug, includeDrafts, lang)
            else -> null
        }

        if (found == null) {
            ctx.res.status = 404
            ctx.res.body = bodyOf(postJson.encodeToString(ApiResponse(false, "Post not found")), "application/json")
        } else {
            ctx.res.body = bodyOf(postJson.encodeToString(found), "application/json")
        }
    } catch (e: Exception) {
        ctx.res.status = 500
        ctx.res.body = bodyOf(
            postJson.encodeToString(ApiResponse(false, "Error: ${e.message ?: "unknown"}")),
            "application/json"
        )
    }
}
