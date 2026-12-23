package ar.com.martinrevert.web.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HtmlSanitizerTest {

    @Test
    fun blankInputReturnsEmpty() {
        assertEquals("", HtmlSanitizer.sanitize("   "))
    }

    @Test
    fun removesScriptsStylesDangerousTagsAndInlineHandlers() {
        val raw = """
            <p onclick="alert(1)">Hello</p>
            <script>alert('xss')</script>
            <style>body { color: red; }</style>
            <object data="evil.swf"></object>
            <form action="javascript:evil()"><input type="text"></form>
            <a href="javascript:void(0)">Bad</a>
            <a href='vbscript:msgbox(1)'>Bad2</a>
        """.trimIndent()

        val clean = HtmlSanitizer.sanitize(raw)
        assertFalse(clean.contains("<script", ignoreCase = true))
        assertFalse(clean.contains("<style", ignoreCase = true))
        assertFalse(clean.contains("<object", ignoreCase = true))
        assertFalse(clean.contains("<form", ignoreCase = true))
        assertFalse(clean.contains("onclick=", ignoreCase = true))
        assertFalse(clean.contains("javascript:", ignoreCase = true))
        assertFalse(clean.contains("vbscript:", ignoreCase = true))
        assertTrue(clean.contains("<p>Hello</p>"))
    }

    @Test
    fun normalizesImagesAndPreservesRichLayoutMarkup() {
        val raw = """
            <figure class="media-figure media-align-left w-50"><img src="/api/media?key=a.png" alt="Demo"><figcaption>Pie</figcaption></figure>
            <div class="post-columns cols-2"><div class="post-col"><p>Col 1</p></div><div class="post-col"><p>Col 2</p></div></div>
            <img src="https://example.com/b.webp" loading="eager" decoding="sync">
        """.trimIndent()

        val clean = HtmlSanitizer.sanitize(raw)
        assertTrue(clean.contains("media-align-left w-50"))
        assertTrue(clean.contains("post-columns cols-2"))
        assertTrue(clean.contains("""loading="lazy""""))
        assertTrue(clean.contains("""decoding="async""""))
        assertTrue(clean.contains("""loading="eager""""))
        assertTrue(clean.contains("""decoding="sync""""))
    }

    @Test
    fun sanitizesIframesAndNormalizesYouTubeUrls() {
        val raw = """
            <iframe src="https://www.youtube.com/watch?v=dQw4w9WgXcQ"></iframe>
            <iframe src="https://evil.example.com/embed/123"></iframe>
            <iframe src="https://player.vimeo.com/video/123456" loading="eager"></iframe>
        """.trimIndent()

        val clean = HtmlSanitizer.sanitize(raw)
        assertTrue(clean.contains("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"))
        assertTrue(clean.contains("""loading="lazy""""))
        assertTrue(clean.contains("player.vimeo.com/video/123456"))
        assertFalse(clean.contains("evil.example.com"))

        assertEquals("", HtmlSanitizer.normalizeYouTubeUrl(""))
        assertEquals(
            "https://www.youtube-nocookie.com/embed/abc1234",
            HtmlSanitizer.normalizeYouTubeUrl("https://youtu.be/abc1234")
        )
        assertEquals(
            "https://www.youtube-nocookie.com/embed/abc1234",
            HtmlSanitizer.normalizeYouTubeUrl("https://www.youtube.com/embed/abc1234")
        )
        assertEquals(
            "https://player.vimeo.com/video/999",
            HtmlSanitizer.normalizeYouTubeUrl("https://player.vimeo.com/video/999")
        )
    }
}
