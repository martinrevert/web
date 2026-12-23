package ar.com.martinrevert.web.security

object HtmlSanitizer {
    private val scriptBlockRegex = Regex(
        "<script\\b[^>]*>[\\s\\S]*?</script\\s*>",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val styleBlockRegex = Regex(
        "<style\\b[^>]*>[\\s\\S]*?</style\\s*>",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val dangerousVoidTagRegex = Regex(
        "<(object|embed|applet|base|meta|link|form|input|button|textarea|select)\\b[^>]*>",
        RegexOption.IGNORE_CASE
    )
    private val dangerousCloseTagRegex = Regex(
        "</(object|embed|applet|form|button|textarea|select|script|style)\\s*>",
        RegexOption.IGNORE_CASE
    )
    private val inlineEventAttrRegex = Regex(
        "\\s+on[a-zA-Z]+\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)",
        RegexOption.IGNORE_CASE
    )
    private val jsUriAttrRegex = Regex(
        "(href|src|action|poster)\\s*=\\s*([\"'])\\s*(?:javascript|vbscript):[^\"']*\\2",
        RegexOption.IGNORE_CASE
    )
    private val iframeTagRegex = Regex(
        "<iframe\\b([^>]*)>([\\s\\S]*?)</iframe\\s*>",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val iframeSrcAttrRegex = Regex(
        "\\bsrc\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
        RegexOption.IGNORE_CASE
    )
    private val imgTagRegex = Regex("<img\\b([^>]*?)\\s*/?>", RegexOption.IGNORE_CASE)
    private val youtubeWatchRegex = Regex(
        "https?://(?:www\\.|m\\.)?youtube\\.com/watch\\?[^\"'\\s]*\\bv=([a-zA-Z0-9_-]{6,15})",
        RegexOption.IGNORE_CASE
    )
    private val youtubeShortRegex = Regex(
        "https?://youtu\\.be/([a-zA-Z0-9_-]{6,15})",
        RegexOption.IGNORE_CASE
    )
    private val youtubeEmbedRegex = Regex(
        "https?://(?:www\\.)?youtube\\.com/embed/([a-zA-Z0-9_-]{6,15})",
        RegexOption.IGNORE_CASE
    )

    private val allowedIframeHosts = setOf(
        "www.youtube-nocookie.com",
        "youtube-nocookie.com",
        "www.youtube.com",
        "youtube.com",
        "player.vimeo.com",
        "codepen.io",
        "gist.github.com"
    )

    fun sanitize(rawHtml: String): String {
        if (rawHtml.isBlank()) return ""
        var out = rawHtml
        out = scriptBlockRegex.replace(out, "")
        out = styleBlockRegex.replace(out, "")
        out = dangerousVoidTagRegex.replace(out, "")
        out = dangerousCloseTagRegex.replace(out, "")
        out = inlineEventAttrRegex.replace(out, "")
        out = jsUriAttrRegex.replace(out) { match ->
            val attr = match.groupValues[1]
            val quote = match.groupValues[2]
            "$attr=$quote#$quote"
        }
        out = sanitizeIframes(out)
        out = normalizeImages(out)
        return out
    }

    private fun sanitizeIframes(html: String): String {
        return iframeTagRegex.replace(html) { match ->
            val attrs = match.groupValues[1]
            val srcMatch = iframeSrcAttrRegex.find(attrs)
            val rawSrc = srcMatch?.let { m ->
                m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
            }.orEmpty().trim()
            val normalizedSrc = normalizeYouTubeUrl(rawSrc)
            val host = runCatching { java.net.URI(normalizedSrc).host?.lowercase() }.getOrNull().orEmpty()
            if (host !in allowedIframeHosts) {
                ""
            } else {
                var cleanAttrs = if (srcMatch != null && normalizedSrc != rawSrc) {
                    attrs.replace(srcMatch.value, "src=\"$normalizedSrc\"")
                } else {
                    attrs
                }
                if (!cleanAttrs.contains("loading=", ignoreCase = true)) {
                    cleanAttrs += " loading=\"lazy\""
                }
                "<iframe$cleanAttrs></iframe>"
            }
        }
    }

    private fun normalizeImages(html: String): String {
        return imgTagRegex.replace(html) { match ->
            var attrs = match.groupValues[1].trim()
            if (!attrs.contains("loading=", ignoreCase = true)) {
                attrs += " loading=\"lazy\""
            }
            if (!attrs.contains("decoding=", ignoreCase = true)) {
                attrs += " decoding=\"async\""
            }
            "<img $attrs>"
        }
    }

    fun normalizeYouTubeUrl(url: String): String {
        if (url.isBlank()) return ""
        youtubeWatchRegex.find(url)?.let { m ->
            return "https://www.youtube-nocookie.com/embed/${m.groupValues[1]}"
        }
        youtubeShortRegex.find(url)?.let { m ->
            return "https://www.youtube-nocookie.com/embed/${m.groupValues[1]}"
        }
        youtubeEmbedRegex.find(url)?.let { m ->
            return "https://www.youtube-nocookie.com/embed/${m.groupValues[1]}"
        }
        return url
    }
}
