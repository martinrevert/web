package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.data.CvData
import ar.com.martinrevert.web.i18n.AppStrings
import ar.com.martinrevert.web.model.HomeActionRequest
import ar.com.martinrevert.web.model.HomeActionResponse
import ar.com.martinrevert.web.model.HomeAdminStateResponse
import ar.com.martinrevert.web.model.HomeBlogHeaderConfig
import ar.com.martinrevert.web.model.HomeCardConfig
import ar.com.martinrevert.web.model.HomeCardType
import ar.com.martinrevert.web.model.HomeContactConfig
import ar.com.martinrevert.web.model.HomeCvConfig
import ar.com.martinrevert.web.model.HomeCvEducation
import ar.com.martinrevert.web.model.HomeCvExperience
import ar.com.martinrevert.web.model.HomeFooterConfig
import ar.com.martinrevert.web.model.HomeHeroConfig
import ar.com.martinrevert.web.model.HomeLinkItem
import ar.com.martinrevert.web.model.HomeLinkStyle
import ar.com.martinrevert.web.model.HomeNavbarConfig
import ar.com.martinrevert.web.model.HomePageConfig
import ar.com.martinrevert.web.model.HomeSectionConfig
import ar.com.martinrevert.web.model.HomeSectionType
import ar.com.martinrevert.web.model.HomeSkillCategory
import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.w3c.fetch.Headers
import org.w3c.fetch.RequestInit

object HomeClient {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private const val CACHE_PREFIX = "mr_home_cache_"

    fun loadCachedHome(lang: String): HomePageConfig? {
        return runCatching {
            val raw = window.localStorage.getItem("$CACHE_PREFIX$lang") ?: return null
            json.decodeFromString<HomePageConfig>(raw)
        }.getOrNull()
    }

    fun cacheHome(lang: String, config: HomePageConfig) {
        runCatching {
            window.localStorage.setItem("$CACHE_PREFIX$lang", json.encodeToString(config))
        }
    }

    suspend fun fetchPublishedHome(lang: String): HomePageConfig {
        val res = window.fetch("/api/home?lang=$lang").await()
        if (!res.ok) throw IllegalStateException("HTTP ${res.status}")
        val text = res.text().await()
        return json.decodeFromString<HomePageConfig>(text).also {
            if (!(it.isDefaultSeed && lang != "es")) {
                cacheHome(lang, it)
            }
        }
    }

    suspend fun fetchAdminState(): HomeAdminStateResponse {
        val res = window.fetch("/api/home?mode=admin").await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        return json.decodeFromString(text)
    }

    suspend fun executeAction(req: HomeActionRequest): HomeActionResponse {
        val headers = Headers().apply { append("Content-Type", "application/json") }
        val init = RequestInit(method = "PUT", headers = headers, body = json.encodeToString(req))
        val res = window.fetch("/api/home", init).await()
        val text = res.text().await()
        if (!res.ok) throw IllegalStateException(parseError(text, res.status.toInt()))
        return json.decodeFromString(text)
    }

    private fun parseError(body: String, status: Int): String {
        return runCatching {
            json.decodeFromString<HomeActionResponse>(body).message
        }.getOrElse { "HTTP $status" }
    }

    fun defaultNavbarForStrings(s: AppStrings): HomeNavbarConfig = HomeNavbarConfig(
        visible = true,
        sticky = true,
        showLogo = true,
        brandAriaLabel = "martinrevert.com.ar",
        showLanguageSelector = true,
        showThemeToggle = true,
        links = listOf(
            HomeLinkItem("nav-home", s.navHome, "", "/", HomeLinkStyle.SUBTLE),
            HomeLinkItem("nav-cv", s.navCv, "", "/#cv", HomeLinkStyle.SUBTLE),
            HomeLinkItem("nav-blog", s.navBlog, "", "/blog", HomeLinkStyle.SUBTLE),
            HomeLinkItem("nav-contact", s.navContact, "", "/#contacto", HomeLinkStyle.SUBTLE),
            HomeLinkItem("nav-admin", s.navAdmin, "", "/admin", HomeLinkStyle.SUBTLE)
        )
    )

    fun defaultFooterForStrings(s: AppStrings): HomeFooterConfig = HomeFooterConfig(
        visible = true,
        brandTitle = "Martin Revert",
        tagline = s.footerTagline,
        copyright = "",
        centered = false,
        links = listOf(
            HomeLinkItem("foot-li", "LinkedIn", "", "https://www.linkedin.com/in/martinrevert", HomeLinkStyle.SUBTLE, true),
            HomeLinkItem("foot-gh", "GitHub", "", "https://github.com/martinrevert", HomeLinkStyle.SUBTLE, true),
            HomeLinkItem("foot-so", "Stack Overflow", "", "https://stackoverflow.com/users/876001/martin-revert", HomeLinkStyle.SUBTLE, true),
            HomeLinkItem("foot-llms", "llms.txt", "", "/llms.txt", HomeLinkStyle.SUBTLE, false),
            HomeLinkItem("foot-sitemap", "Sitemap", "", "/api/sitemap", HomeLinkStyle.SUBTLE, false)
        )
    )

    fun defaultBlogHeaderForStrings(s: AppStrings): HomeBlogHeaderConfig = HomeBlogHeaderConfig(
        visible = true,
        pill = s.blogPill,
        titlePrefix = s.blogTitlePrefix,
        titleGradient = s.blogTitleGradient,
        subtitle = s.blogSubtitle,
        ctas = emptyList()
    )

    fun defaultConfigForStrings(s: AppStrings): HomePageConfig = HomePageConfig(
        version = 1,
        navbar = defaultNavbarForStrings(s),
        footer = defaultFooterForStrings(s),
        blogHeader = defaultBlogHeaderForStrings(s),
        sections = listOf(
            HomeSectionConfig(
                id = "hero",
                type = HomeSectionType.HERO,
                visible = true,
                order = 0,
                title = "Hero",
                hero = HomeHeroConfig(
                    badge = s.heroBadge,
                    titlePrefix = s.heroTitlePrefix,
                    titleGradient = s.heroTitleGradient,
                    subtitle = s.heroSubtitle,
                    ctas = listOf(
                        HomeLinkItem("cta-contact", s.heroCtaContact, "", "#contacto", HomeLinkStyle.PRIMARY),
                        HomeLinkItem("cta-cv", s.heroCtaCv, "", "#cv", HomeLinkStyle.SECONDARY),
                        HomeLinkItem("cta-blog", s.heroCtaBlog, "", "/blog", HomeLinkStyle.SECONDARY)
                    )
                )
            ),
            HomeSectionConfig(
                id = "bento",
                type = HomeSectionType.BENTO_GRID,
                visible = true,
                order = 1,
                title = "Bento Grid",
                cards = listOf(
                    HomeCardConfig(
                        id = "card-focus",
                        type = HomeCardType.TEXT,
                        visible = true,
                        order = 0,
                        colSpan = 8,
                        rowSpan = 1,
                        interactive = true,
                        pill = s.bentoFocusPill,
                        title = s.bentoFocusTitle,
                        body = s.bentoFocusBody
                    ),
                    HomeCardConfig(
                        id = "card-ecosystem",
                        type = HomeCardType.METRIC,
                        visible = true,
                        order = 1,
                        colSpan = 4,
                        rowSpan = 1,
                        interactive = true,
                        pill = s.bentoEcosystemPill,
                        title = s.bentoEcosystemTitle,
                        body = s.bentoEcosystemBody
                    ),
                    HomeCardConfig(
                        id = "card-profiles",
                        type = HomeCardType.LINKS,
                        visible = true,
                        order = 2,
                        colSpan = 4,
                        rowSpan = 1,
                        interactive = true,
                        pill = s.bentoProfilesPill,
                        title = s.bentoProfilesTitle,
                        links = listOf(
                            HomeLinkItem("prof-linkedin", "LinkedIn", "linkedin.com/in/martinrevert", "https://www.linkedin.com/in/martinrevert", openInNewTab = true),
                            HomeLinkItem("prof-github", "GitHub", "github.com/martinrevert", "https://github.com/martinrevert", openInNewTab = true),
                            HomeLinkItem("prof-so", "Stack Overflow", s.bentoStackOverflowSub, "https://stackoverflow.com/users/876001/martin-revert", openInNewTab = true)
                        )
                    ),
                    HomeCardConfig(
                        id = "card-blog",
                        type = HomeCardType.BLOG_RECENT,
                        visible = true,
                        order = 3,
                        colSpan = 8,
                        rowSpan = 1,
                        interactive = false,
                        pill = s.bentoBlogPill,
                        title = s.bentoBlogTitle,
                        links = listOf(HomeLinkItem("blog-all", s.bentoBlogViewAll, "", "/blog", HomeLinkStyle.SECONDARY))
                    )
                )
            ),
            HomeSectionConfig(
                id = "cv",
                type = HomeSectionType.CV,
                visible = true,
                order = 2,
                title = s.cvPill,
                cv = HomeCvConfig(
                    pill = s.cvPill,
                    title = s.cvTitle,
                    subtitle = s.cvSubtitle,
                    linkedinUrl = "https://www.linkedin.com/in/martinrevert",
                    linkedinCta = s.cvLinkedinCta,
                    expTitle = s.cvExpTitle,
                    expEmptyTitle = s.cvExpEmptyTitle,
                    expEmptyBody = s.cvExpEmptyBody,
                    eduTitle = s.cvEduTitle,
                    eduEmptyBody = s.cvEduEmptyBody,
                    skillsTitle = s.cvSkillsTitle,
                    experiences = CvData.experiences.mapIndexed { i, e ->
                        HomeCvExperience("exp-$i", e.role, e.company, e.period, e.location, e.summary)
                    },
                    education = CvData.education.mapIndexed { i, e ->
                        HomeCvEducation("edu-$i", e.degree, e.institution, e.period, e.details)
                    },
                    skillCategories = listOf(
                        HomeSkillCategory("skill-0", s.cvSkillCatLang, CvData.skillCategories.getOrNull(0)?.skills ?: emptyList()),
                        HomeSkillCategory("skill-1", s.cvSkillCatMobileWeb, CvData.skillCategories.getOrNull(1)?.skills ?: emptyList()),
                        HomeSkillCategory("skill-2", s.cvSkillCatBackendCloud, CvData.skillCategories.getOrNull(2)?.skills ?: emptyList())
                    )
                )
            ),
            HomeSectionConfig(
                id = "contact",
                type = HomeSectionType.CONTACT,
                visible = true,
                order = 3,
                title = s.contactPill,
                contact = HomeContactConfig(
                    pill = s.contactPill,
                    title = s.contactTitle,
                    body = s.contactBody,
                    links = listOf(
                        HomeLinkItem("contact-li", s.contactLinkedinCta, "", "https://www.linkedin.com/in/martinrevert", HomeLinkStyle.PRIMARY, true),
                        HomeLinkItem("contact-gh", s.contactGithubCta, "", "https://github.com/martinrevert", HomeLinkStyle.SECONDARY, true)
                    ),
                    infoColSpan = 5,
                    chatColSpan = 7,
                    chatFirst = false
                )
            )
        )
    )
}
