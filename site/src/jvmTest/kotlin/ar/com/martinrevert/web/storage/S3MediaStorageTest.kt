package ar.com.martinrevert.web.storage

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class S3MediaStorageTest {

    private lateinit var server: HttpServer
    private val store = mutableMapOf<String, Pair<String, ByteArray>>()
    private var lastAuthHeader: String? = null
    private var lastRangeHeader: String? = null

    @BeforeTest
    fun setUp() {
        store.clear()
        lastAuthHeader = null
        lastRangeHeader = null
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            lastAuthHeader = ex.requestHeaders.getFirst("Authorization")
            lastRangeHeader = ex.requestHeaders.getFirst("Range")
            val path = ex.requestURI.path
            when (ex.requestMethod) {
                "PUT" -> {
                    val bytes = ex.requestBody.readBytes()
                    val ct = ex.requestHeaders.getFirst("Content-Type") ?: "application/octet-stream"
                    store[path] = ct to bytes
                    ex.sendResponseHeaders(200, -1)
                }
                "GET" -> {
                    val item = store[path]
                    if (item == null) {
                        ex.sendResponseHeaders(404, -1)
                    } else {
                        ex.responseHeaders.add("Content-Type", item.first)
                        ex.responseHeaders.add("ETag", "\"test-etag\"")
                        if (lastRangeHeader != null) {
                            ex.responseHeaders.add("Content-Range", "bytes 0-3/${item.second.size}")
                            val slice = item.second.copyOfRange(0, minOf(4, item.second.size))
                            ex.sendResponseHeaders(206, slice.size.toLong())
                            ex.responseBody.use { it.write(slice) }
                        } else {
                            ex.sendResponseHeaders(200, item.second.size.toLong())
                            ex.responseBody.use { it.write(item.second) }
                        }
                    }
                }
                "DELETE" -> {
                    val removed = store.remove(path)
                    ex.sendResponseHeaders(if (removed != null) 204 else 404, -1)
                }
                else -> ex.sendResponseHeaders(405, -1)
            }
            ex.close()
        }
        server.start()
    }

    @AfterTest
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun putGetRangeAndDeleteLifecycle() {
        val port = server.address.port
        val config = S3Config(
            endpoint = "http://127.0.0.1:$port",
            bucket = "media",
            region = "garage",
            accessKey = "GK_TEST",
            secretKey = "SECRET_TEST",
            publicUrlBase = "",
            forcePathStyle = true
        )
        val storage = S3MediaStorage(config, clock = { Instant.parse("2026-12-23T12:00:00Z") })

        val payload = "hello s3 media".toByteArray()
        val url = storage.putObject("blog/2026/12/test.png", payload, "image/png")
        assertTrue(url.startsWith("/api/media?key="))
        assertTrue(lastAuthHeader!!.startsWith("AWS4-HMAC-SHA256 Credential=GK_TEST/20261223/garage/s3/aws4_request"))

        val full = storage.getObject("blog/2026/12/test.png")
        assertNotNull(full)
        assertEquals(200, full.statusCode)
        assertEquals("image/png", full.contentType)
        assertEquals("\"test-etag\"", full.etag)
        assertContentEquals(payload, full.bytes)

        val partial = storage.getObject("blog/2026/12/test.png", rangeHeader = "bytes=0-3")
        assertNotNull(partial)
        assertEquals(206, partial.statusCode)
        assertEquals("bytes 0-3/${payload.size}", partial.contentRange)
        assertContentEquals("hell".toByteArray(), partial.bytes)

        assertNull(storage.getObject("blog/missing.png"))
        assertTrue(storage.deleteObject("blog/2026/12/test.png"))
        assertFalse(storage.deleteObject("blog/2026/12/test.png"))
    }

    @Test
    fun configFromEnvPublicUrlAndKeySanitization() {
        val cfg = S3Config.fromEnv { key ->
            when (key) {
                "S3_ENDPOINT" -> "https://r2.example.com/"
                "S3_BUCKET" -> "my-bucket"
                "S3_REGION" -> "auto"
                "S3_ACCESS_KEY" -> "ak"
                "S3_SECRET_KEY" -> "sk"
                "S3_PUBLIC_URL" -> "https://media.martinrevert.com.ar/"
                "S3_FORCE_PATH_STYLE" -> "false"
                else -> null
            }
        }
        assertEquals("https://r2.example.com", cfg.endpoint)
        assertEquals("https://media.martinrevert.com.ar", cfg.publicUrlBase)
        assertFalse(cfg.forcePathStyle)

        val storage = S3MediaStorage(cfg)
        assertEquals("https://media.martinrevert.com.ar/blog/a.webp", storage.publicUrl("/blog/a.webp"))

        val defaults = S3Config.fromEnv { null }
        assertEquals("http://garage:3900", defaults.endpoint)
        assertEquals("garage", defaults.region)
        assertTrue(defaults.forcePathStyle)

        assertFailsWith<IllegalArgumentException> { S3MediaStorage.sanitizeKey("../secret") }
        assertFailsWith<IllegalArgumentException> { S3MediaStorage.sanitizeKey("   ") }
        assertFailsWith<IllegalArgumentException> { S3MediaStorage.sanitizeKey("a\u0000b") }

        // Virtual-host style URI & error responses
        val vhostCfg = S3Config(
            endpoint = "http://127.0.0.1:${server.address.port}",
            bucket = "media",
            region = "garage",
            accessKey = "ak",
            secretKey = "sk",
            forcePathStyle = false
        )
        assertTrue(S3MediaStorage(vhostCfg).publicUrl("x.png").startsWith("/api/media?key="))
    }

    @Test
    fun throwsOnNon2xxS3Responses() {
        val errServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        errServer.createContext("/") { ex ->
            ex.sendResponseHeaders(500, -1)
            ex.close()
        }
        errServer.start()
        try {
            val storage = S3MediaStorage(
                S3Config(
                    endpoint = "http://127.0.0.1:${errServer.address.port}",
                    bucket = "b",
                    region = "garage",
                    accessKey = "ak",
                    secretKey = "sk"
                )
            )
            assertFailsWith<IllegalStateException> { storage.putObject("a.png", ByteArray(4), "image/png") }
            assertFailsWith<IllegalStateException> { storage.getObject("a.png") }
            assertFailsWith<IllegalStateException> { storage.deleteObject("a.png") }
        } finally {
            errServer.stop(0)
        }
    }
}
