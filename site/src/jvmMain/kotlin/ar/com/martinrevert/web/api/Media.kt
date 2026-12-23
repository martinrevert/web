package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.model.ApiResponse
import ar.com.martinrevert.web.storage.S3MediaStorage
import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.bodyOf
import com.varabyte.kobweb.api.http.bytes
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal object MediaUploadRules {
    const val MAX_IMAGE_BYTES: Long = 10L * 1024 * 1024 // 10 MB
    const val MAX_VIDEO_BYTES: Long = 100L * 1024 * 1024 // 100 MB

    private val allowedMimeToExt = mapOf(
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/jpg" to "jpg",
        "image/webp" to "webp",
        "image/gif" to "gif",
        "video/mp4" to "mp4",
        "video/webm" to "webm"
    )

    private val yearMonthFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM")

    fun normalizeMime(raw: String?): String {
        return raw?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    }

    fun isAllowedMime(mime: String): Boolean = mime in allowedMimeToExt

    fun extensionForMime(mime: String): String = allowedMimeToExt[mime] ?: "bin"

    fun maxBytesForMime(mime: String): Long = if (mime.startsWith("video/")) MAX_VIDEO_BYTES else MAX_IMAGE_BYTES

    fun matchesMagicBytes(mime: String, bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        return when (mime) {
            "image/png" -> bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
            "image/jpeg", "image/jpg" -> bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()
            "image/gif" -> bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte()
            "image/webp" -> bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
            "video/mp4" -> bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
                bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()
            "video/webm" -> bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() &&
                bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte()
            else -> false
        }
    }

    fun generateObjectKey(mime: String, now: Instant = Instant.now()): String {
        val ym = yearMonthFormatter.format(now.atZone(ZoneOffset.UTC))
        val ext = extensionForMime(mime)
        return "blog/$ym/${UUID.randomUUID()}.$ext"
    }

    fun sanitizeOriginalName(raw: String?): String {
        val fallback = "upload"
        if (raw.isNullOrBlank()) return fallback
        val base = raw.replace('\\', '/').substringAfterLast('/').trim()
        val safe = base.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(140)
        return safe.ifBlank { fallback }
    }
}

@Api
suspend fun media(ctx: ApiContext) {
    try {
        when (ctx.req.method) {
            HttpMethod.GET -> {
                val keyParam = ctx.req.params["key"]
                if (!keyParam.isNullOrBlank()) {
                    val safeKey = runCatching { S3MediaStorage.sanitizeKey(keyParam) }.getOrNull()
                    if (safeKey == null) {
                        ctx.res.status = 400
                        ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Invalid media key")), "application/json")
                        return
                    }
                    val rangeHeader = ctx.req.headers["Range"] ?: ctx.req.headers["range"]
                    val obj = S3MediaStorage.current.getObject(safeKey, rangeHeader)
                    if (obj == null) {
                        ctx.res.status = 404
                        ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Media not found")), "application/json")
                        return
                    }
                    ctx.res.status = obj.statusCode
                    ctx.res.headers["Cache-Control"] = "public, max-age=31536000, immutable"
                    ctx.res.headers["Accept-Ranges"] = "bytes"
                    obj.contentRange?.let { ctx.res.headers["Content-Range"] = it }
                    obj.etag?.let { ctx.res.headers["ETag"] = it }
                    ctx.res.body = bodyOf(obj.bytes, obj.contentType)
                    return
                }

                val list = BlogDatabase.listMedia()
                ctx.res.body = bodyOf(json.encodeToString(list), "application/json")
            }

            HttpMethod.POST -> {
                val bytes = ctx.req.body?.bytes()
                if (bytes == null || bytes.isEmpty()) {
                    ctx.res.status = 400
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Empty file payload")), "application/json")
                    return
                }
                val rawMime = ctx.req.params["contentType"]
                    ?: ctx.req.headers["Content-Type"]
                    ?: ctx.req.headers["content-type"]
                    ?: ctx.req.body?.contentType
                val mime = MediaUploadRules.normalizeMime(rawMime)
                if (!MediaUploadRules.isAllowedMime(mime)) {
                    ctx.res.status = 415
                    ctx.res.body = bodyOf(
                        json.encodeToString(ApiResponse(false, "Unsupported media type: $mime")),
                        "application/json"
                    )
                    return
                }
                val maxBytes = MediaUploadRules.maxBytesForMime(mime)
                if (bytes.size.toLong() > maxBytes) {
                    ctx.res.status = 413
                    ctx.res.body = bodyOf(
                        json.encodeToString(ApiResponse(false, "File too large (max ${maxBytes / (1024 * 1024)} MB)")),
                        "application/json"
                    )
                    return
                }
                if (!MediaUploadRules.matchesMagicBytes(mime, bytes)) {
                    ctx.res.status = 400
                    ctx.res.body = bodyOf(
                        json.encodeToString(ApiResponse(false, "File content does not match declared type")),
                        "application/json"
                    )
                    return
                }

                val originalName = MediaUploadRules.sanitizeOriginalName(ctx.req.params["filename"])
                val altText = ctx.req.params["alt"]?.trim().orEmpty().take(300)
                val objectKey = MediaUploadRules.generateObjectKey(mime)
                val url = S3MediaStorage.current.putObject(objectKey, bytes, mime)
                val saved = BlogDatabase.insertMedia(
                    objectKey = objectKey,
                    originalName = originalName,
                    contentType = mime,
                    sizeBytes = bytes.size.toLong(),
                    url = url,
                    altText = altText
                )
                ctx.res.status = 201
                ctx.res.body = bodyOf(json.encodeToString(saved), "application/json")
            }

            HttpMethod.DELETE -> {
                val id = ctx.req.params["id"]?.toLongOrNull()
                if (id == null) {
                    ctx.res.status = 400
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Missing id parameter")), "application/json")
                    return
                }
                val existing = BlogDatabase.getMediaById(id)
                if (existing == null) {
                    ctx.res.status = 404
                    ctx.res.body = bodyOf(json.encodeToString(ApiResponse(false, "Media not found")), "application/json")
                    return
                }
                runCatching { S3MediaStorage.current.deleteObject(existing.objectKey) }
                BlogDatabase.deleteMedia(id)
                ctx.res.body = bodyOf(json.encodeToString(ApiResponse(true, "Media deleted", id)), "application/json")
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
