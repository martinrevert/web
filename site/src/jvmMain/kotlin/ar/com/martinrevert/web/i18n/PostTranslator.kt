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
