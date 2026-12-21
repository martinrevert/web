package ar.com.martinrevert.web.i18n

import ar.com.martinrevert.web.model.HomeCardConfig
import ar.com.martinrevert.web.model.HomeContactConfig
import ar.com.martinrevert.web.model.HomeCvConfig
import ar.com.martinrevert.web.model.HomeHeroConfig
import ar.com.martinrevert.web.model.HomeLinkItem
import ar.com.martinrevert.web.model.HomePageConfig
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

data class DeltaTranslationResult(
    val translations: Map<String, HomePageConfig>,
    val warnings: List<String>,
    val sentFieldCount: Int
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

    fun syncLayoutPreservingTexts(
        newBase: HomePageConfig,
        existingTranslations: Map<String, HomePageConfig>
    ): Map<String, HomePageConfig> {
        return existingTranslations
            .mapKeys { it.key.trim().lowercase() }
            .filterKeys { it in TARGET_LANGS }
            .mapValues { (_, existingCfg) ->
                val existingTexts = extractTexts(existingCfg)
                applyTranslations(newBase, existingTexts)
            }
    }

    fun computeDeltaTexts(
        previousBase: HomePageConfig?,
        newBase: HomePageConfig,
        existingTranslations: Map<String, HomePageConfig>
    ): Map<String, String> {
        val newTexts = extractTexts(newBase)
        if (newTexts.isEmpty()) return emptyMap()

        val normalizedExisting = existingTranslations.keys.map { it.trim().lowercase() }.toSet()
        val hasAllTargetLangs = TARGET_LANGS.all { it in normalizedExisting }
        if (previousBase == null || !hasAllTargetLangs) {
            return newTexts
        }

        val prevTexts = extractTexts(previousBase)
        return newTexts.filter { (key, value) -> prevTexts[key] != value }
    }

    fun translateDelta(
        previousBase: HomePageConfig?,
        newBase: HomePageConfig,
        existingTranslations: Map<String, HomePageConfig>
    ): DeltaTranslationResult {
        val synced = syncLayoutPreservingTexts(newBase, existingTranslations)
        val deltaTexts = computeDeltaTexts(previousBase, newBase, existingTranslations)
        if (deltaTexts.isEmpty()) {
            return DeltaTranslationResult(
                translations = synced,
                warnings = emptyList(),
                sentFieldCount = 0
            )
        }

        val (translatedMaps, warnings) = translateTexts(deltaTexts)
        if (translatedMaps.isEmpty()) {
            return DeltaTranslationResult(
                translations = synced,
                warnings = warnings,
                sentFieldCount = deltaTexts.size
            )
        }

        val merged = synced.toMutableMap()
        translatedMaps.forEach { (lang, deltaLangMap) ->
            val existingLangTexts = existingTranslations[lang]?.let { extractTexts(it) }.orEmpty()
            merged[lang] = applyTranslations(newBase, existingLangTexts + deltaLangMap)
        }

        return DeltaTranslationResult(
            translations = merged,
            warnings = warnings,
            sentFieldCount = deltaTexts.size
        )
    }

    fun translate(baseConfig: HomePageConfig): Pair<Map<String, HomePageConfig>, List<String>> {
        val res = translateDelta(previousBase = null, newBase = baseConfig, existingTranslations = emptyMap())
        return res.translations to res.warnings
    }

    private fun translateTexts(texts: Map<String, String>): Pair<Map<String, Map<String, String>>, List<String>> {
        val dedicatedUrl = homeWebhookUrlProvider()?.takeIf { it.isNotBlank() }
        if (dedicatedUrl != null) {
            return translateViaDedicatedWebhook(dedicatedUrl, texts)
        }

        val blogUrl = fallbackBlogWebhookUrlProvider()?.takeIf { it.isNotBlank() }
            ?: return emptyMap<String, Map<String, String>>() to listOf("N8N_TRANSLATE_WEBHOOK_URL not configured")

        return translateViaBlogWebhookBundle(blogUrl, texts)
    }

    private fun translateViaDedicatedWebhook(
        webhookUrl: String,
        texts: Map<String, String>
    ): Pair<Map<String, Map<String, String>>, List<String>> {
        val warnings = mutableListOf<String>()
        val result = runCatching {
            val req = HttpRequest.newBuilder()
                .uri(URI.create(webhookUrl))
                .timeout(Duration.ofSeconds(420))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.encodeToString(HomeTranslatePayload(texts = texts))))
                .build()

            val res = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() !in 200..299) {
                warnings += "n8n home translate returned HTTP ${res.statusCode()}"
                return emptyMap<String, Map<String, String>>() to warnings
            }
            val parsed = json.decodeFromString<HomeTranslateWebhookResponse>(res.body())
            parsed.translations
                .mapKeys { it.key.trim().lowercase() }
                .filterKeys { it in TARGET_LANGS }
        }.onFailure {
            warnings += "Home translation failed: ${it.message}"
        }.getOrDefault(emptyMap())

        return result to warnings
    }

    private fun translateViaBlogWebhookBundle(
        webhookUrl: String,
        texts: Map<String, String>
    ): Pair<Map<String, Map<String, String>>, List<String>> {
        val warnings = mutableListOf<String>()
        val keys = texts.keys.toList()
        val bundleHtml = buildString {
            keys.forEachIndexed { idx, key ->
                val value = texts[key].orEmpty()
                append("<p>[").append(idx).append("] ")
                append(value)
                append("</p>\n")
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
                .timeout(Duration.ofSeconds(420))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.encodeToString(payload)))
                .build()

            val res = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() !in 200..299) {
                warnings += "n8n translate returned HTTP ${res.statusCode()}"
                return emptyMap<String, Map<String, String>>() to warnings
            }

            val parsed = json.decodeFromString<TranslateWebhookResponse>(res.body())
            parsed.translations
                .mapKeys { it.key.trim().lowercase() }
                .filterKeys { it in TARGET_LANGS }
                .mapValues { (_, tr) -> parseBundleHtml(tr.contentHtml, keys) }
        }.onFailure {
            warnings += "Home translation failed: ${it.message}"
        }.getOrDefault(emptyMap())

        return result to warnings
    }

    internal fun parseBundleHtml(html: String, keys: List<String>): Map<String, String> {
        val out = mutableMapOf<String, String>()
        val tagRegex = Regex(
            """<(?:p|div)[^>]*>\s*\[K?(\d+)]\s*(.*?)</(?:p|div)>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        tagRegex.findAll(html).forEach { match ->
            val idx = match.groupValues[1].toIntOrNull() ?: return@forEach
            val key = keys.getOrNull(idx) ?: return@forEach
            val value = match.groupValues[2].trim()
            if (value.isNotBlank()) out[key] = value
        }
        val lineRegex = Regex("""\[K?(\d+)]\s*(.+)""")
        lineRegex.findAll(html).forEach { match ->
            val idx = match.groupValues[1].toIntOrNull() ?: return@forEach
            val key = keys.getOrNull(idx) ?: return@forEach
            if (!out.containsKey(key)) {
                val value = match.groupValues[2].replace(Regex("<[^>]+>"), "").trim()
                if (value.isNotBlank()) out[key] = value
            }
        }
        return out
    }

    private fun stableKey(id: String, idx: Int): String = id.trim().ifBlank { idx.toString() }

    fun extractTexts(config: HomePageConfig): Map<String, String> = buildMap {
        fun addIfNotBlank(key: String, value: String) {
            if (value.isNotBlank()) put(key, value)
        }

        fun addLinks(prefix: String, links: List<HomeLinkItem>) {
            links.forEachIndexed { idx, link ->
                val lk = "$prefix.link.${stableKey(link.id, idx)}"
                addIfNotBlank("$lk.label", link.label)
                addIfNotBlank("$lk.subtitle", link.subtitle)
            }
        }

        config.navbar?.let { nav ->
            addIfNotBlank("navbar.brandAriaLabel", nav.brandAriaLabel)
            addLinks("navbar", nav.links)
        }

        config.footer?.let { foot ->
            addIfNotBlank("footer.brandTitle", foot.brandTitle)
            addIfNotBlank("footer.tagline", foot.tagline)
            addIfNotBlank("footer.copyright", foot.copyright)
            addLinks("footer", foot.links)
        }

        config.blogHeader?.let { bh ->
            addIfNotBlank("blogHeader.pill", bh.pill)
            addIfNotBlank("blogHeader.titlePrefix", bh.titlePrefix)
            addIfNotBlank("blogHeader.titleGradient", bh.titleGradient)
            addIfNotBlank("blogHeader.subtitle", bh.subtitle)
            addLinks("blogHeader", bh.ctas)
        }

        config.sections.forEachIndexed { sIdx, sec ->
            val sp = "sec.${stableKey(sec.id, sIdx)}"
            addIfNotBlank("$sp.title", sec.title)

            sec.hero?.let { h ->
                addIfNotBlank("$sp.hero.badge", h.badge)
                addIfNotBlank("$sp.hero.titlePrefix", h.titlePrefix)
                addIfNotBlank("$sp.hero.titleGradient", h.titleGradient)
                addIfNotBlank("$sp.hero.subtitle", h.subtitle)
                addLinks("$sp.hero", h.ctas)
            }

            sec.cards.forEachIndexed { cIdx, card ->
                val cp = "$sp.card.${stableKey(card.id, cIdx)}"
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
                    val ep = "$sp.cv.exp.${stableKey(exp.id, eIdx)}"
                    addIfNotBlank("$ep.role", exp.role)
                    addIfNotBlank("$ep.company", exp.company)
                    addIfNotBlank("$ep.period", exp.period)
                    addIfNotBlank("$ep.location", exp.location)
                    addIfNotBlank("$ep.summary", exp.summary)
                }
                cv.education.forEachIndexed { edIdx, edu ->
                    val edp = "$sp.cv.edu.${stableKey(edu.id, edIdx)}"
                    addIfNotBlank("$edp.degree", edu.degree)
                    addIfNotBlank("$edp.institution", edu.institution)
                    addIfNotBlank("$edp.period", edu.period)
                    addIfNotBlank("$edp.details", edu.details)
                }
                cv.skillCategories.forEachIndexed { kIdx, cat ->
                    val kp = "$sp.cv.skill.${stableKey(cat.id, kIdx)}"
                    addIfNotBlank("$kp.title", cat.title)
                    cat.skills.forEachIndexed { skIdx, skill ->
                        addIfNotBlank("$kp.item.$skIdx", skill)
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
                val lk = "$prefix.link.${stableKey(link.id, idx)}"
                link.copy(
                    label = t("$lk.label", link.label),
                    subtitle = t("$lk.subtitle", link.subtitle)
                )
            }

        return base.copy(
            navbar = base.navbar?.let { nav ->
                nav.copy(
                    brandAriaLabel = t("navbar.brandAriaLabel", nav.brandAriaLabel),
                    links = translateLinks("navbar", nav.links)
                )
            },
            footer = base.footer?.let { foot ->
                foot.copy(
                    brandTitle = t("footer.brandTitle", foot.brandTitle),
                    tagline = t("footer.tagline", foot.tagline),
                    copyright = t("footer.copyright", foot.copyright),
                    links = translateLinks("footer", foot.links)
                )
            },
            blogHeader = base.blogHeader?.let { bh ->
                bh.copy(
                    pill = t("blogHeader.pill", bh.pill),
                    titlePrefix = t("blogHeader.titlePrefix", bh.titlePrefix),
                    titleGradient = t("blogHeader.titleGradient", bh.titleGradient),
                    subtitle = t("blogHeader.subtitle", bh.subtitle),
                    ctas = translateLinks("blogHeader", bh.ctas)
                )
            },
            sections = base.sections.mapIndexed { sIdx, sec ->
                val sp = "sec.${stableKey(sec.id, sIdx)}"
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
                        val cp = "$sp.card.${stableKey(card.id, cIdx)}"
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
                                val ep = "$sp.cv.exp.${stableKey(exp.id, eIdx)}"
                                exp.copy(
                                    role = t("$ep.role", exp.role),
                                    company = t("$ep.company", exp.company),
                                    period = t("$ep.period", exp.period),
                                    location = t("$ep.location", exp.location),
                                    summary = t("$ep.summary", exp.summary)
                                )
                            },
                            education = cv.education.mapIndexed { edIdx, edu ->
                                val edp = "$sp.cv.edu.${stableKey(edu.id, edIdx)}"
                                edu.copy(
                                    degree = t("$edp.degree", edu.degree),
                                    institution = t("$edp.institution", edu.institution),
                                    period = t("$edp.period", edu.period),
                                    details = t("$edp.details", edu.details)
                                )
                            },
                            skillCategories = cv.skillCategories.mapIndexed { kIdx, cat ->
                                val kp = "$sp.cv.skill.${stableKey(cat.id, kIdx)}"
                                cat.copy(
                                    title = t("$kp.title", cat.title),
                                    skills = cat.skills.mapIndexed { skIdx, skill ->
                                        t("$kp.item.$skIdx", skill)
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
