package ar.com.martinrevert.web.i18n

import ar.com.martinrevert.web.model.HomeCardConfig
import ar.com.martinrevert.web.model.HomeContactConfig
import ar.com.martinrevert.web.model.HomeCvConfig
import ar.com.martinrevert.web.model.HomeHeroConfig
import ar.com.martinrevert.web.model.HomeLinkItem
import ar.com.martinrevert.web.model.HomePageConfig
import ar.com.martinrevert.web.model.HomeSectionConfig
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
private data class HomeTranslatePayload(
    val sourceLang: String = "es",
    val targetLangs: List<String> = listOf("en", "de", "fr", "pt", "it", "zh", "ja"),
    val texts: Map<String, String>
)

@Serializable
private data class HomeTranslateWebhookResponse(
    val ok: Boolean = false,
    val translations: Map<String, Map<String, String>> = emptyMap()
)

@Serializable
private data class BundleTranslatePayload(
    val title: String,
    val excerpt: String,
    val contentHtml: String,
    val seoDescription: String,
    val tags: List<String>
)

object HomeTranslator {
    val TARGET_LANGS = listOf("en", "de", "fr", "pt", "it", "zh", "ja")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    internal var homeWebhookUrlProvider: () -> String? = { System.getenv("N8N_HOME_TRANSLATE_WEBHOOK_URL") }
    internal var fallbackBlogWebhookUrlProvider: () -> String? = { System.getenv("N8N_TRANSLATE_WEBHOOK_URL") }

    fun translate(baseConfig: HomePageConfig): Pair<Map<String, HomePageConfig>, List<String>> {
        val texts = extractTexts(baseConfig)
        if (texts.isEmpty()) return emptyMap<String, HomePageConfig>() to emptyList()

        val dedicatedUrl = homeWebhookUrlProvider()?.takeIf { it.isNotBlank() }
        if (dedicatedUrl != null) {
            return translateViaDedicatedWebhook(dedicatedUrl, baseConfig, texts)
        }

        val blogUrl = fallbackBlogWebhookUrlProvider()?.takeIf { it.isNotBlank() }
            ?: return emptyMap<String, HomePageConfig>() to listOf("N8N_TRANSLATE_WEBHOOK_URL not configured")

        return translateViaBlogWebhookBundle(blogUrl, baseConfig, texts)
    }

    private fun translateViaDedicatedWebhook(
        webhookUrl: String,
        baseConfig: HomePageConfig,
        texts: Map<String, String>
    ): Pair<Map<String, HomePageConfig>, List<String>> {
        val warnings = mutableListOf<String>()
        val result = runCatching {
            val req = HttpRequest.newBuilder()
                .uri(URI.create(webhookUrl))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.encodeToString(HomeTranslatePayload(texts = texts))))
                .build()

            val res = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() !in 200..299) {
                warnings += "n8n home translate returned HTTP ${res.statusCode()}"
                return emptyMap<String, HomePageConfig>() to warnings
            }
            val parsed = json.decodeFromString<HomeTranslateWebhookResponse>(res.body())
            parsed.translations
                .mapKeys { it.key.trim().lowercase() }
                .filterKeys { it in TARGET_LANGS }
                .mapValues { (_, translatedMap) -> applyTranslations(baseConfig, translatedMap) }
        }.onFailure {
            warnings += "Home translation failed: ${it.message}"
        }.getOrDefault(emptyMap())

        return result to warnings
    }

    private fun translateViaBlogWebhookBundle(
        webhookUrl: String,
        baseConfig: HomePageConfig,
        texts: Map<String, String>
    ): Pair<Map<String, HomePageConfig>, List<String>> {
        val warnings = mutableListOf<String>()
        val keys = texts.keys.toList()
        val bundleHtml = buildString {
            keys.forEachIndexed { idx, key ->
                val value = texts[key].orEmpty()
                append("<div data-idx=\"").append(idx).append("\">[K").append(idx).append("] ")
                append(value)
                append("</div>\n")
            }
        }

        val payload = BundleTranslatePayload(
            title = "Home CMS",
            excerpt = "Home CMS localization",
            contentHtml = bundleHtml,
            seoDescription = "Home CMS",
            tags = emptyList()
        )

        val result = runCatching {
            val req = HttpRequest.newBuilder()
                .uri(URI.create(webhookUrl))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.encodeToString(payload)))
                .build()

            val res = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() !in 200..299) {
                warnings += "n8n translate returned HTTP ${res.statusCode()}"
                return emptyMap<String, HomePageConfig>() to warnings
            }

            val parsed = json.decodeFromString<TranslateWebhookResponse>(res.body())
            parsed.translations
                .mapKeys { it.key.trim().lowercase() }
                .filterKeys { it in TARGET_LANGS }
                .mapValues { (_, tr) ->
                    val decodedMap = parseBundleHtml(tr.contentHtml, keys)
                    applyTranslations(baseConfig, decodedMap)
                }
        }.onFailure {
            warnings += "Home translation failed: ${it.message}"
        }.getOrDefault(emptyMap())

        return result to warnings
    }

    internal fun parseBundleHtml(html: String, keys: List<String>): Map<String, String> {
        val out = mutableMapOf<String, String>()
        val divRegex = Regex("""<div[^>]*>\s*\[K(\d+)]\s*(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        divRegex.findAll(html).forEach { match ->
            val idx = match.groupValues[1].toIntOrNull() ?: return@forEach
            val key = keys.getOrNull(idx) ?: return@forEach
            val value = match.groupValues[2].trim()
            if (value.isNotBlank()) out[key] = value
        }
        if (out.isEmpty()) {
            val lineRegex = Regex("""\[K(\d+)]\s*(.+)""")
            lineRegex.findAll(html).forEach { match ->
                val idx = match.groupValues[1].toIntOrNull() ?: return@forEach
                val key = keys.getOrNull(idx) ?: return@forEach
                val value = match.groupValues[2].replace(Regex("<[^>]+>"), "").trim()
                if (value.isNotBlank()) out[key] = value
            }
        }
        return out
    }

    fun extractTexts(config: HomePageConfig): Map<String, String> = buildMap {
        fun addIfNotBlank(key: String, value: String) {
            if (value.isNotBlank()) put(key, value)
        }

        fun addLinks(prefix: String, links: List<HomeLinkItem>) {
            links.forEachIndexed { idx, link ->
                addIfNotBlank("$prefix.link.$idx.label", link.label)
                addIfNotBlank("$prefix.link.$idx.subtitle", link.subtitle)
            }
        }

        config.sections.forEachIndexed { sIdx, sec ->
            val sp = "sec.$sIdx"
            addIfNotBlank("$sp.title", sec.title)

            sec.hero?.let { h ->
                addIfNotBlank("$sp.hero.badge", h.badge)
                addIfNotBlank("$sp.hero.titlePrefix", h.titlePrefix)
                addIfNotBlank("$sp.hero.titleGradient", h.titleGradient)
                addIfNotBlank("$sp.hero.subtitle", h.subtitle)
                addLinks("$sp.hero", h.ctas)
            }

            sec.cards.forEachIndexed { cIdx, card ->
                val cp = "$sp.card.$cIdx"
                addIfNotBlank("$cp.pill", card.pill)
                addIfNotBlank("$cp.title", card.title)
                addIfNotBlank("$cp.subtitle", card.subtitle)
                addIfNotBlank("$cp.body", card.body)
                addIfNotBlank("$cp.htmlContent", card.htmlContent)
                addLinks(cp, card.links)
                card.listItems.forEachIndexed { iIdx, item ->
                    addIfNotBlank("$cp.item.$iIdx", item)
                }
            }

            sec.cv?.let { cv ->
                addIfNotBlank("$sp.cv.pill", cv.pill)
                addIfNotBlank("$sp.cv.title", cv.title)
                addIfNotBlank("$sp.cv.subtitle", cv.subtitle)
                addIfNotBlank("$sp.cv.linkedinCta", cv.linkedinCta)
                addIfNotBlank("$sp.cv.expTitle", cv.expTitle)
                addIfNotBlank("$sp.cv.expEmptyTitle", cv.expEmptyTitle)
                addIfNotBlank("$sp.cv.expEmptyBody", cv.expEmptyBody)
                addIfNotBlank("$sp.cv.eduTitle", cv.eduTitle)
                addIfNotBlank("$sp.cv.eduEmptyBody", cv.eduEmptyBody)
                addIfNotBlank("$sp.cv.skillsTitle", cv.skillsTitle)
                cv.experiences.forEachIndexed { eIdx, exp ->
                    addIfNotBlank("$sp.cv.exp.$eIdx.role", exp.role)
                    addIfNotBlank("$sp.cv.exp.$eIdx.company", exp.company)
                    addIfNotBlank("$sp.cv.exp.$eIdx.period", exp.period)
                    addIfNotBlank("$sp.cv.exp.$eIdx.location", exp.location)
                    addIfNotBlank("$sp.cv.exp.$eIdx.summary", exp.summary)
                }
                cv.education.forEachIndexed { edIdx, edu ->
                    addIfNotBlank("$sp.cv.edu.$edIdx.degree", edu.degree)
                    addIfNotBlank("$sp.cv.edu.$edIdx.institution", edu.institution)
                    addIfNotBlank("$sp.cv.edu.$edIdx.period", edu.period)
                    addIfNotBlank("$sp.cv.edu.$edIdx.details", edu.details)
                }
                cv.skillCategories.forEachIndexed { kIdx, cat ->
                    addIfNotBlank("$sp.cv.skill.$kIdx.title", cat.title)
                    cat.skills.forEachIndexed { skIdx, skill ->
                        addIfNotBlank("$sp.cv.skill.$kIdx.item.$skIdx", skill)
                    }
                }
            }

            sec.contact?.let { ct ->
                addIfNotBlank("$sp.contact.pill", ct.pill)
                addIfNotBlank("$sp.contact.title", ct.title)
                addIfNotBlank("$sp.contact.body", ct.body)
                addLinks("$sp.contact", ct.links)
            }
        }
    }

    fun applyTranslations(base: HomePageConfig, tr: Map<String, String>): HomePageConfig {
        fun t(key: String, fallback: String): String = tr[key]?.takeIf { it.isNotBlank() } ?: fallback

        fun translateLinks(prefix: String, links: List<HomeLinkItem>): List<HomeLinkItem> =
            links.mapIndexed { idx, link ->
                link.copy(
                    label = t("$prefix.link.$idx.label", link.label),
                    subtitle = t("$prefix.link.$idx.subtitle", link.subtitle)
                )
            }

        return base.copy(
            sections = base.sections.mapIndexed { sIdx, sec ->
                val sp = "sec.$sIdx"
                sec.copy(
                    title = t("$sp.title", sec.title),
                    hero = sec.hero?.let { h ->
                        HomeHeroConfig(
                            badge = t("$sp.hero.badge", h.badge),
                            titlePrefix = t("$sp.hero.titlePrefix", h.titlePrefix),
                            titleGradient = t("$sp.hero.titleGradient", h.titleGradient),
                            subtitle = t("$sp.hero.subtitle", h.subtitle),
                            ctas = translateLinks("$sp.hero", h.ctas)
                        )
                    },
                    cards = sec.cards.mapIndexed { cIdx, card ->
                        val cp = "$sp.card.$cIdx"
                        HomeCardConfig(
                            id = card.id,
                            type = card.type,
                            visible = card.visible,
                            order = card.order,
                            colSpan = card.colSpan,
                            rowSpan = card.rowSpan,
                            interactive = card.interactive,
                            pill = t("$cp.pill", card.pill),
                            title = t("$cp.title", card.title),
                            subtitle = t("$cp.subtitle", card.subtitle),
                            body = t("$cp.body", card.body),
                            htmlContent = t("$cp.htmlContent", card.htmlContent),
                            links = translateLinks(cp, card.links),
                            listItems = card.listItems.mapIndexed { iIdx, item -> t("$cp.item.$iIdx", item) }
                        )
                    },
                    cv = sec.cv?.let { cv ->
                        HomeCvConfig(
                            pill = t("$sp.cv.pill", cv.pill),
                            title = t("$sp.cv.title", cv.title),
                            subtitle = t("$sp.cv.subtitle", cv.subtitle),
                            linkedinUrl = cv.linkedinUrl,
                            linkedinCta = t("$sp.cv.linkedinCta", cv.linkedinCta),
                            expTitle = t("$sp.cv.expTitle", cv.expTitle),
                            expEmptyTitle = t("$sp.cv.expEmptyTitle", cv.expEmptyTitle),
                            expEmptyBody = t("$sp.cv.expEmptyBody", cv.expEmptyBody),
                            eduTitle = t("$sp.cv.eduTitle", cv.eduTitle),
                            eduEmptyBody = t("$sp.cv.eduEmptyBody", cv.eduEmptyBody),
                            skillsTitle = t("$sp.cv.skillsTitle", cv.skillsTitle),
                            experiences = cv.experiences.mapIndexed { eIdx, exp ->
                                exp.copy(
                                    role = t("$sp.cv.exp.$eIdx.role", exp.role),
                                    company = t("$sp.cv.exp.$eIdx.company", exp.company),
                                    period = t("$sp.cv.exp.$eIdx.period", exp.period),
                                    location = t("$sp.cv.exp.$eIdx.location", exp.location),
                                    summary = t("$sp.cv.exp.$eIdx.summary", exp.summary)
                                )
                            },
                            education = cv.education.mapIndexed { edIdx, edu ->
                                edu.copy(
                                    degree = t("$sp.cv.edu.$edIdx.degree", edu.degree),
                                    institution = t("$sp.cv.edu.$edIdx.institution", edu.institution),
                                    period = t("$sp.cv.edu.$edIdx.period", edu.period),
                                    details = t("$sp.cv.edu.$edIdx.details", edu.details)
                                )
                            },
                            skillCategories = cv.skillCategories.mapIndexed { kIdx, cat ->
                                cat.copy(
                                    title = t("$sp.cv.skill.$kIdx.title", cat.title),
                                    skills = cat.skills.mapIndexed { skIdx, skill ->
                                        t("$sp.cv.skill.$kIdx.item.$skIdx", skill)
                                    }
                                )
                            }
                        )
                    },
                    contact = sec.contact?.let { ct ->
                        HomeContactConfig(
                            pill = t("$sp.contact.pill", ct.pill),
                            title = t("$sp.contact.title", ct.title),
                            body = t("$sp.contact.body", ct.body),
                            links = translateLinks("$sp.contact", ct.links),
                            infoColSpan = ct.infoColSpan,
                            chatColSpan = ct.chatColSpan,
                            chatFirst = ct.chatFirst
                        )
                    }
                )
            }
        )
    }
}
