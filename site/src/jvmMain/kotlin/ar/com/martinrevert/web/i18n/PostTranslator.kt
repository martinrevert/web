package ar.com.martinrevert.web.i18n

import ar.com.martinrevert.web.model.BlogPostRequest
import ar.com.martinrevert.web.model.PostTranslation
import ar.com.martinrevert.web.model.TranslateWebhookResponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

@Serializable
private data class TranslatePayload(
    val title: String,
    val excerpt: String,
    val contentHtml: String,
    val seoDescription: String,
    val tags: List<String>
)

object PostTranslator {
    val SUPPORTED_LANGS = setOf("es", "en", "de", "fr", "pt", "it", "zh", "ja")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    internal var webhookUrlProvider: () -> String? = { System.getenv("N8N_TRANSLATE_WEBHOOK_URL") }

    fun normalizeLang(raw: String?): String {
        if (raw.isNullOrBlank()) return "en"
        val primary = raw.trim().lowercase().substringBefore("-").substringBefore("_")
        return if (primary in SUPPORTED_LANGS) primary else "en"
    }

    private val stripTagsRegex = Regex("<[^>]+>")
    private val collapseWhitespaceRegex = Regex("\\s+")
    private val htmlEntitiesRegex = Regex("&(nbsp|amp|lt|gt|quot|#39);")

    /**
     * Extracts normalized visible text from HTML so media swaps, image resizing,
     * alignment classes, or layout-only changes do not trigger unnecessary n8n translations.
     */
    fun extractTranslatableText(html: String): String {
        if (html.isBlank()) return ""
        val withoutTags = stripTagsRegex.replace(html, " ")
        val decoded = htmlEntitiesRegex.replace(withoutTags) { match ->
            when (match.groupValues[1].lowercase()) {
                "nbsp" -> " "
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "#39" -> "'"
                else -> " "
            }
        }
        return collapseWhitespaceRegex.replace(decoded, " ").trim()
    }

    /**
     * Returns true if any human-readable translatable field differs between the stored post
     * and the incoming save request. Ignores coverImageUrl, slug, published flag, and media/layout HTML attributes.
     */
    fun hasTranslatableTextChanged(
        previous: ar.com.martinrevert.web.model.BlogPost,
        next: BlogPostRequest
    ): Boolean {
        val prevTitle = previous.title.trim()
        val nextTitle = next.title.trim()
        if (prevTitle != nextTitle) return true

        val prevExcerpt = previous.excerpt.trim()
        val nextExcerpt = next.excerpt.trim()
        if (prevExcerpt != nextExcerpt) return true

        val prevSeo = previous.seoDescription.ifBlank { prevExcerpt.take(160) }.trim()
        val nextSeo = next.seoDescription.ifBlank { nextExcerpt.take(160) }.trim()
        if (prevSeo != nextSeo) return true

        val prevTags = previous.tags.map { it.trim() }.filter { it.isNotEmpty() }
        val nextTags = next.tags.map { it.trim() }.filter { it.isNotEmpty() }
        if (prevTags != nextTags) return true

        val prevBody = extractTranslatableText(previous.contentHtml)
        val nextBody = extractTranslatableText(next.contentHtml)
        return prevBody != nextBody
    }

    fun translate(req: BlogPostRequest): Map<String, PostTranslation> {
        val webhookUrl = webhookUrlProvider()
            ?: return emptyMap()

        val payload = TranslatePayload(
            title = req.title,
            excerpt = req.excerpt,
            contentHtml = req.contentHtml,
            seoDescription = req.seoDescription.ifBlank { req.excerpt.take(160) },
            tags = req.tags
        )

        return runCatching {
            val httpReq = HttpRequest.newBuilder()
                .uri(URI.create(webhookUrl))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.encodeToString(payload)))
                .build()

            val res = httpClient.send(httpReq, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() !in 200..299) {
                println("PostTranslator warning: n8n returned HTTP ${res.statusCode()}: ${res.body().take(300)}")
                return emptyMap()
            }

            val parsed = json.decodeFromString<TranslateWebhookResponse>(res.body())
            parsed.translations.filterKeys { it.lowercase() in SUPPORTED_LANGS }
                .mapKeys { it.key.lowercase() }
        }.onFailure {
            println("PostTranslator warning: translation failed: ${it.message}")
        }.getOrDefault(emptyMap())
    }
}
