package ar.com.martinrevert.web.storage

import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.TreeMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class S3ObjectData(
    val statusCode: Int,
    val bytes: ByteArray,
    val contentType: String,
    val contentLength: Long,
    val contentRange: String? = null,
    val etag: String? = null
)

interface MediaStorage {
    fun putObject(key: String, bytes: ByteArray, contentType: String): String
    fun getObject(key: String, rangeHeader: String? = null): S3ObjectData?
    fun deleteObject(key: String): Boolean
    fun publicUrl(key: String): String
}

data class S3Config(
    val endpoint: String,
    val bucket: String,
    val region: String,
    val accessKey: String,
    val secretKey: String,
    val publicUrlBase: String = "",
    val forcePathStyle: Boolean = true
) {
    companion object {
        fun fromEnv(env: (String) -> String? = { System.getenv(it) }): S3Config {
            val endpoint = env("S3_ENDPOINT")?.trim()?.trimEnd('/').orEmpty()
                .ifBlank { "http://garage:3900" }
            val bucket = env("S3_BUCKET")?.trim().orEmpty()
                .ifBlank { "martinrevert-media" }
            val region = env("S3_REGION")?.trim().orEmpty()
                .ifBlank { "garage" }
            val accessKey = env("S3_ACCESS_KEY")?.trim().orEmpty()
            val secretKey = env("S3_SECRET_KEY")?.trim().orEmpty()
            val publicUrlBase = env("S3_PUBLIC_URL")?.trim()?.trimEnd('/').orEmpty()
            val forcePathStyle = env("S3_FORCE_PATH_STYLE")?.trim()?.lowercase() != "false"
            return S3Config(
                endpoint = endpoint,
                bucket = bucket,
                region = region,
                accessKey = accessKey,
                secretKey = secretKey,
                publicUrlBase = publicUrlBase,
                forcePathStyle = forcePathStyle
            )
        }
    }
}

class S3MediaStorage(
    private val config: S3Config,
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10))
        .build(),
    private val clock: () -> Instant = { Instant.now() }
) : MediaStorage {

    override fun putObject(key: String, bytes: ByteArray, contentType: String): String {
        val cleanKey = sanitizeKey(key)
        val uri = objectUri(cleanKey)
        val payloadHash = sha256Hex(bytes)
        val now = clock()
        val extraHeaders = mapOf(
            "content-type" to contentType,
            "x-amz-content-sha256" to payloadHash
        )
        val builder = HttpRequest.newBuilder()
            .uri(uri)
            .timeout(Duration.ofSeconds(60))
            .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes))
        signAndApplyHeaders(builder, "PUT", uri, payloadHash, extraHeaders, now)

        val response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) {
            throw IllegalStateException("S3 PUT failed with HTTP ${response.statusCode()}: ${response.body().take(240)}")
        }
        return publicUrl(cleanKey)
    }

    override fun getObject(key: String, rangeHeader: String?): S3ObjectData? {
        val cleanKey = sanitizeKey(key)
        val uri = objectUri(cleanKey)
        val payloadHash = sha256Hex(ByteArray(0))
        val now = clock()
        val extraHeaders = buildMap {
            put("x-amz-content-sha256", payloadHash)
            if (!rangeHeader.isNullOrBlank()) {
                put("range", rangeHeader.trim())
            }
        }
        val builder = HttpRequest.newBuilder()
            .uri(uri)
            .timeout(Duration.ofSeconds(60))
            .GET()
        signAndApplyHeaders(builder, "GET", uri, payloadHash, extraHeaders, now)

        val response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray())
        val code = response.statusCode()
        if (code == 404) return null
        if (code !in 200..299) {
            throw IllegalStateException("S3 GET failed with HTTP $code")
        }
        val body = response.body()
        val ct = response.headers().firstValue("content-type").orElse("application/octet-stream")
        val contentLength = response.headers().firstValueAsLong("content-length").orElse(body.size.toLong())
        val contentRange = response.headers().firstValue("content-range").orElse(null)
        val etag = response.headers().firstValue("etag").orElse(null)
        return S3ObjectData(
            statusCode = code,
            bytes = body,
            contentType = ct,
            contentLength = contentLength,
            contentRange = contentRange,
            etag = etag
        )
    }

    override fun deleteObject(key: String): Boolean {
        val cleanKey = sanitizeKey(key)
        val uri = objectUri(cleanKey)
        val payloadHash = sha256Hex(ByteArray(0))
        val now = clock()
        val extraHeaders = mapOf("x-amz-content-sha256" to payloadHash)
        val builder = HttpRequest.newBuilder()
            .uri(uri)
            .timeout(Duration.ofSeconds(20))
            .DELETE()
        signAndApplyHeaders(builder, "DELETE", uri, payloadHash, extraHeaders, now)

        val response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        val code = response.statusCode()
        if (code == 404) return false
        if (code !in 200..299) {
            throw IllegalStateException("S3 DELETE failed with HTTP $code: ${response.body().take(240)}")
        }
        return true
    }

    override fun publicUrl(key: String): String {
        val cleanKey = sanitizeKey(key)
        return if (config.publicUrlBase.isNotBlank()) {
            "${config.publicUrlBase}/$cleanKey"
        } else {
            val encoded = URLEncoder.encode(cleanKey, StandardCharsets.UTF_8)
            "/api/media?key=$encoded"
        }
    }

    private fun objectUri(cleanKey: String): URI {
        val encodedPath = cleanKey.split("/").joinToString("/") { awsEncode(it) }
        val base = URI.create(config.endpoint)
        return if (config.forcePathStyle) {
            URI.create("${config.endpoint}/${awsEncode(config.bucket)}/$encodedPath")
        } else {
            val portPart = if (base.port > 0) ":${base.port}" else ""
            URI.create("${base.scheme}://${config.bucket}.${base.host}$portPart/$encodedPath")
        }
    }

    private fun signAndApplyHeaders(
        builder: HttpRequest.Builder,
        method: String,
        uri: URI,
        payloadHash: String,
        extraHeaders: Map<String, String>,
        now: Instant
    ) {
        val amzDate = AMZ_DATE_FORMAT.format(now.atZone(ZoneOffset.UTC))
        val dateStamp = DATE_STAMP_FORMAT.format(now.atZone(ZoneOffset.UTC))
        val hostHeader = if (uri.port > 0 && uri.port != 80 && uri.port != 443) {
            "${uri.host}:${uri.port}"
        } else {
            uri.host
        }

        val canonicalHeadersMap = TreeMap<String, String>()
        canonicalHeadersMap["host"] = hostHeader
        canonicalHeadersMap["x-amz-date"] = amzDate
        for ((k, v) in extraHeaders) {
            canonicalHeadersMap[k.lowercase()] = v.trim()
        }

        val canonicalHeaders = canonicalHeadersMap.entries.joinToString("\n") { "${it.key}:${it.value}" } + "\n"
        val signedHeaders = canonicalHeadersMap.keys.joinToString(";")
        val canonicalUri = uri.rawPath.ifBlank { "/" }
        val canonicalQuery = uri.rawQuery.orEmpty()

        val canonicalRequest = listOf(
            method,
            canonicalUri,
            canonicalQuery,
            canonicalHeaders,
            signedHeaders,
            payloadHash
        ).joinToString("\n")

        val credentialScope = "$dateStamp/${config.region}/s3/aws4_request"
        val stringToSign = listOf(
            "AWS4-HMAC-SHA256",
            amzDate,
            credentialScope,
            sha256Hex(canonicalRequest.toByteArray(StandardCharsets.UTF_8))
        ).joinToString("\n")

        val signingKey = deriveSigningKey(config.secretKey, dateStamp, config.region, "s3")
        val signature = hmacSha256Hex(signingKey, stringToSign)
        val authorization = "AWS4-HMAC-SHA256 Credential=${config.accessKey}/$credentialScope, " +
            "SignedHeaders=$signedHeaders, Signature=$signature"

        builder.header("x-amz-date", amzDate)
        builder.header("Authorization", authorization)
        for ((k, v) in extraHeaders) {
            builder.header(k, v)
        }
    }

    companion object {
        private val AMZ_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
        private val DATE_STAMP_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")

        @Volatile
        internal var storageOverride: MediaStorage? = null

        private val defaultStorage: MediaStorage by lazy {
            S3MediaStorage(S3Config.fromEnv())
        }

        val current: MediaStorage
            get() = storageOverride ?: defaultStorage

        fun sanitizeKey(raw: String): String {
            val cleaned = raw.trim().replace('\\', '/').trimStart('/')
            require(cleaned.isNotBlank()) { "Object key must not be blank" }
            require(!cleaned.contains("..")) { "Invalid object key" }
            require(!cleaned.contains('\u0000')) { "Invalid object key" }
            return cleaned
        }

        internal fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.toHex()
        }

        internal fun hmacSha256(key: ByteArray, data: String): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            return mac.doFinal(data.toByteArray(StandardCharsets.UTF_8))
        }

        internal fun hmacSha256Hex(key: ByteArray, data: String): String = hmacSha256(key, data).toHex()

        internal fun deriveSigningKey(secretKey: String, dateStamp: String, region: String, service: String): ByteArray {
            val kDate = hmacSha256("AWS4$secretKey".toByteArray(StandardCharsets.UTF_8), dateStamp)
            val kRegion = hmacSha256(kDate, region)
            val kService = hmacSha256(kRegion, service)
            return hmacSha256(kService, "aws4_request")
        }

        internal fun awsEncode(value: String): String {
            return URLEncoder.encode(value, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~")
        }

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}
