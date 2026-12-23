package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.TestSupport
import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.model.MediaAsset
import ar.com.martinrevert.web.storage.MediaStorage
import ar.com.martinrevert.web.storage.S3MediaStorage
import ar.com.martinrevert.web.storage.S3ObjectData
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.bytes
import com.varabyte.kobweb.api.http.text
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaApiTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fakeStore = mutableMapOf<String, Pair<String, ByteArray>>()

    private val fakeStorage = object : MediaStorage {
        override fun putObject(key: String, bytes: ByteArray, contentType: String): String {
            fakeStore[key] = contentType to bytes
            return publicUrl(key)
        }

        override fun getObject(key: String, rangeHeader: String?): S3ObjectData? {
            val item = fakeStore[key] ?: return null
            return S3ObjectData(
                statusCode = if (rangeHeader != null) 206 else 200,
                bytes = item.second,
                contentType = item.first,
                contentLength = item.second.size.toLong(),
                contentRange = if (rangeHeader != null) "bytes 0-${item.second.size - 1}/${item.second.size}" else null,
                etag = "\"etag\""
            )
        }

        override fun deleteObject(key: String): Boolean = fakeStore.remove(key) != null

        override fun publicUrl(key: String): String = "/api/media?key=$key"
    }

    private fun validPngBytes(): ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
    )

    @BeforeTest
    fun setUp() {
        fakeStore.clear()
        BlogDatabase.dataSourceOverride = TestSupport.createH2DataSource()
        S3MediaStorage.storageOverride = fakeStorage
    }

    @AfterTest
    fun tearDown() {
        BlogDatabase.dataSourceOverride = null
        S3MediaStorage.storageOverride = null
    }

    @Test
    fun uploadListStreamAndDeleteLifecycle() = runTest {
        // Upload valid PNG
        val png = validPngBytes()
        val uploadCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            params = mapOf("filename" to "../demo photo!.png", "contentType" to "image/png", "alt" to "Demo"),
            bodyBytes = png,
            contentType = "image/png"
        )
        media(uploadCtx)
        assertEquals(201, uploadCtx.res.status)
        val asset = json.decodeFromString<MediaAsset>(uploadCtx.res.body!!.text())
        assertEquals("image/png", asset.contentType)
        assertEquals("Demo", asset.altText)
        assertEquals("demo_photo_.png", asset.originalName)
        assertTrue(asset.objectKey.endsWith(".png"))

        // List media
        val listCtx = TestSupport.apiContext(method = HttpMethod.GET)
        media(listCtx)
        assertEquals(200, listCtx.res.status)
        val items = json.decodeFromString<List<MediaAsset>>(listCtx.res.body!!.text())
        assertEquals(1, items.size)

        // Stream media with Range
        val getCtx = TestSupport.apiContext(
            method = HttpMethod.GET,
            params = mapOf("key" to asset.objectKey),
            headers = mapOf("Range" to listOf("bytes=0-11"))
        )
        media(getCtx)
        assertEquals(206, getCtx.res.status)
        assertContentEquals(png, getCtx.res.body!!.bytes())
        assertEquals("bytes", getCtx.res.headers["Accept-Ranges"])

        // Invalid key (path traversal) & missing key
        val badKeyCtx = TestSupport.apiContext(method = HttpMethod.GET, params = mapOf("key" to "../evil.png"))
        media(badKeyCtx)
        assertEquals(400, badKeyCtx.res.status)

        val missingKeyCtx = TestSupport.apiContext(method = HttpMethod.GET, params = mapOf("key" to "blog/nope.png"))
        media(missingKeyCtx)
        assertEquals(404, missingKeyCtx.res.status)

        // Delete missing param / not found / success
        val delBadCtx = TestSupport.apiContext(method = HttpMethod.DELETE)
        media(delBadCtx)
        assertEquals(400, delBadCtx.res.status)

        val delMissingCtx = TestSupport.apiContext(method = HttpMethod.DELETE, params = mapOf("id" to "999999"))
        media(delMissingCtx)
        assertEquals(404, delMissingCtx.res.status)

        val delCtx = TestSupport.apiContext(method = HttpMethod.DELETE, params = mapOf("id" to asset.id.toString()))
        media(delCtx)
        assertEquals(200, delCtx.res.status)
        assertTrue(BlogDatabase.listMedia().isEmpty())
    }

    @Test
    fun rejectsEmptyUnsupportedMismatchedAndDisallowedMethods() = runTest {
        val emptyCtx = TestSupport.apiContext(method = HttpMethod.POST)
        media(emptyCtx)
        assertEquals(400, emptyCtx.res.status)

        val badMimeCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            params = mapOf("contentType" to "application/x-msdownload"),
            bodyBytes = ByteArray(20),
            contentType = "application/x-msdownload"
        )
        media(badMimeCtx)
        assertEquals(415, badMimeCtx.res.status)

        val badMagicCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            params = mapOf("contentType" to "image/png"),
            bodyBytes = "not a real png file".toByteArray(),
            contentType = "image/png"
        )
        media(badMagicCtx)
        assertEquals(400, badMagicCtx.res.status)

        val methodCtx = TestSupport.apiContext(method = HttpMethod.PATCH)
        media(methodCtx)
        assertEquals(405, methodCtx.res.status)

        // Helper magic bytes checks (both true and false branches)
        assertTrue(MediaUploadRules.matchesMagicBytes("image/jpeg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/jpeg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/jpeg", byteArrayOf(0xFF.toByte(), 0x00, 0xFF.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/jpeg", byteArrayOf(0x00, 0xD8.toByte(), 0xFF.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertTrue(MediaUploadRules.matchesMagicBytes("image/jpg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertTrue(MediaUploadRules.matchesMagicBytes("image/gif", "GIF89a000000".toByteArray()))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/gif", "GIX89a000000".toByteArray()))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/gif", "GX89a0000000".toByteArray()))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/gif", "XIF89a000000".toByteArray()))
        assertTrue(MediaUploadRules.matchesMagicBytes("image/webp", "RIFF0000WEBP".toByteArray()))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/webp", "RIFF0000WAVE".toByteArray()))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/webp", "RIFX0000WEBP".toByteArray()))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/webp", "XXXX0000WEBP".toByteArray()))
        assertTrue(MediaUploadRules.matchesMagicBytes("video/mp4", byteArrayOf(0, 0, 0, 0, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 0, 0, 0, 0)))
        assertFalse(MediaUploadRules.matchesMagicBytes("video/mp4", "0000abcd0000".toByteArray()))
        assertFalse(MediaUploadRules.matchesMagicBytes("video/mp4", "0000ftyp".toByteArray()))
        assertTrue(MediaUploadRules.matchesMagicBytes("video/webm", byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)))
        assertFalse(MediaUploadRules.matchesMagicBytes("video/webm", byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0x00, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertFalse(MediaUploadRules.matchesMagicBytes("video/webm", byteArrayOf(0x00, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/png", byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x00, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertFalse(MediaUploadRules.matchesMagicBytes("image/png", byteArrayOf(1, 2, 3)))
        assertFalse(MediaUploadRules.matchesMagicBytes("application/octet-stream", ByteArray(16)))
        assertEquals("bin", MediaUploadRules.extensionForMime("application/octet-stream"))
        assertEquals("png", MediaUploadRules.extensionForMime("image/png"))
        assertEquals("", MediaUploadRules.normalizeMime(null))
        assertEquals("image/png", MediaUploadRules.normalizeMime("IMAGE/PNG; charset=utf-8"))
        assertEquals("upload", MediaUploadRules.sanitizeOriginalName(null))
        assertEquals("upload", MediaUploadRules.sanitizeOriginalName("///"))
        assertEquals("file.png", MediaUploadRules.sanitizeOriginalName("dir\\file.png"))
        assertEquals(MediaUploadRules.MAX_VIDEO_BYTES, MediaUploadRules.maxBytesForMime("video/mp4"))
        assertEquals(MediaUploadRules.MAX_IMAGE_BYTES, MediaUploadRules.maxBytesForMime("image/png"))

        // Header fallback for contentType and lowercase range header
        val headerCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            headers = mapOf("Content-Type" to listOf("image/png")),
            bodyBytes = validPngBytes(),
            contentType = "image/png"
        )
        media(headerCtx)
        assertEquals(201, headerCtx.res.status)

        // 500 error branch when DB throws
        BlogDatabase.dataSourceOverride = TestSupport.failingDataSource()
        val errCtx = TestSupport.apiContext(method = HttpMethod.GET)
        media(errCtx)
        assertEquals(500, errCtx.res.status)
    }
}
