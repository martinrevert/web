package ar.com.martinrevert.web.model

import kotlinx.serialization.Serializable

@Serializable
enum class HomeSectionType {
    HERO,
    BENTO_GRID,
    CV,
    CONTACT
}

@Serializable
enum class HomeCardType {
    TEXT,
    METRIC,
    LINKS,
    LIST,
    RICH_HTML,
    BLOG_RECENT,
    ROBOTITO_CHAT
}

@Serializable
enum class HomeLinkStyle {
    PRIMARY,
    SECONDARY,
    SUBTLE
}

@Serializable
data class HomeLinkItem(
    val id: String = "",
    val label: String = "",
    val subtitle: String = "",
    val href: String = "",
    val style: HomeLinkStyle = HomeLinkStyle.SECONDARY,
    val openInNewTab: Boolean = false
)

@Serializable
data class HomeHeroConfig(
    val badge: String = "",
    val titlePrefix: String = "",
    val titleGradient: String = "",
    val subtitle: String = "",
    val ctas: List<HomeLinkItem> = emptyList()
)

@Serializable
data class HomeCardConfig(
    val id: String = "",
    val type: HomeCardType = HomeCardType.TEXT,
    val visible: Boolean = true,
    val order: Int = 0,
    val colSpan: Int = 4,
    val rowSpan: Int = 1,
    val interactive: Boolean = true,
    val pill: String = "",
    val title: String = "",
    val subtitle: String = "",
    val body: String = "",
    val htmlContent: String = "",
    val links: List<HomeLinkItem> = emptyList(),
    val listItems: List<String> = emptyList()
)

@Serializable
data class HomeCvExperience(
    val id: String = "",
    val role: String = "",
    val company: String = "",
    val period: String = "",
    val location: String = "",
    val summary: String = ""
)

@Serializable
data class HomeCvEducation(
    val id: String = "",
    val degree: String = "",
    val institution: String = "",
    val period: String = "",
    val details: String = ""
)

@Serializable
data class HomeSkillCategory(
    val id: String = "",
    val title: String = "",
    val skills: List<String> = emptyList()
)

@Serializable
data class HomeCvConfig(
    val pill: String = "",
    val title: String = "",
    val subtitle: String = "",
    val linkedinUrl: String = "https://www.linkedin.com/in/martinrevert",
    val linkedinCta: String = "",
    val expTitle: String = "",
    val expEmptyTitle: String = "",
    val expEmptyBody: String = "",
    val eduTitle: String = "",
    val eduEmptyBody: String = "",
    val skillsTitle: String = "",
    val experiences: List<HomeCvExperience> = emptyList(),
    val education: List<HomeCvEducation> = emptyList(),
    val skillCategories: List<HomeSkillCategory> = emptyList()
)

@Serializable
data class HomeContactConfig(
    val pill: String = "",
    val title: String = "",
    val body: String = "",
    val links: List<HomeLinkItem> = emptyList(),
    val infoColSpan: Int = 5,
    val chatColSpan: Int = 7,
    val chatFirst: Boolean = false
)

@Serializable
data class HomeSectionConfig(
    val id: String = "",
    val type: HomeSectionType = HomeSectionType.BENTO_GRID,
    val visible: Boolean = true,
    val order: Int = 0,
    val title: String = "",
    val hero: HomeHeroConfig? = null,
    val cards: List<HomeCardConfig> = emptyList(),
    val cv: HomeCvConfig? = null,
    val contact: HomeContactConfig? = null
)

@Serializable
data class HomeNavbarConfig(
    val visible: Boolean = true,
    val sticky: Boolean = true,
    val showLogo: Boolean = true,
    val brandAriaLabel: String = "martinrevert.com.ar",
    val showLanguageSelector: Boolean = true,
    val showThemeToggle: Boolean = true,
    val links: List<HomeLinkItem> = emptyList()
)

@Serializable
data class HomeFooterConfig(
    val visible: Boolean = true,
    val brandTitle: String = "Martin Revert",
    val tagline: String = "",
    val copyright: String = "",
    val centered: Boolean = false,
    val links: List<HomeLinkItem> = emptyList()
)

@Serializable
data class HomeBlogHeaderConfig(
    val visible: Boolean = true,
    val pill: String = "",
    val titlePrefix: String = "",
    val titleGradient: String = "",
    val subtitle: String = "",
    val ctas: List<HomeLinkItem> = emptyList()
)

@Serializable
data class HomePageConfig(
    val version: Int = 1,
    val updatedAt: String = "",
    val isDefaultSeed: Boolean = false,
    val navbar: HomeNavbarConfig? = null,
    val footer: HomeFooterConfig? = null,
    val blogHeader: HomeBlogHeaderConfig? = null,
    val sections: List<HomeSectionConfig> = emptyList()
)

@Serializable
data class HomeHistorySummary(
    val id: Long = 0,
    val status: String = "",
    val note: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
    val translatedLangs: List<String> = emptyList()
)

@Serializable
data class HomeTranslationJobStatus(
    val status: String = "IDLE",
    val message: String = "",
    val translatedCount: Int = 0,
    val updatedAt: String = ""
)

@Serializable
data class HomeAdminStateResponse(
    val draft: HomePageConfig,
    val published: HomePageConfig? = null,
    val draftTranslations: Map<String, HomePageConfig> = emptyMap(),
    val publishedLangs: List<String> = emptyList(),
    val history: List<HomeHistorySummary> = emptyList(),
    val translationJob: HomeTranslationJobStatus = HomeTranslationJobStatus()
)

@Serializable
data class HomeActionRequest(
    val action: String,
    val config: HomePageConfig? = null,
    val lang: String? = null,
    val historyId: Long? = null,
    val note: String = ""
)

@Serializable
data class HomeActionResponse(
    val ok: Boolean,
    val message: String = "",
    val state: HomeAdminStateResponse? = null,
    val warnings: List<String> = emptyList()
)

object HomeConfigDefaults {
    fun defaultNavbarSpanish(): HomeNavbarConfig = HomeNavbarConfig(
        visible = true,
        sticky = true,
        showLogo = true,
        brandAriaLabel = "martinrevert.com.ar",
        showLanguageSelector = true,
        showThemeToggle = true,
        links = listOf(
            HomeLinkItem("nav-home", "Inicio", "", "/", HomeLinkStyle.SUBTLE),
            HomeLinkItem("nav-cv", "CV", "", "/#cv", HomeLinkStyle.SUBTLE),
            HomeLinkItem("nav-blog", "Blog", "", "/blog", HomeLinkStyle.SUBTLE),
            HomeLinkItem("nav-contact", "Contacto", "", "/#contacto", HomeLinkStyle.SUBTLE),
            HomeLinkItem("nav-admin", "Admin", "", "/admin", HomeLinkStyle.SUBTLE)
        )
    )

    fun defaultFooterSpanish(): HomeFooterConfig = HomeFooterConfig(
        visible = true,
        brandTitle = "Martin Revert",
        tagline = "Construido con Kotlin Multiplatform, Kobweb y Java 25 LTS.",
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

    fun defaultBlogHeaderSpanish(): HomeBlogHeaderConfig = HomeBlogHeaderConfig(
        visible = true,
        pill = "Blog Técnico",
        titlePrefix = "Artículos, notas y ",
        titleGradient = "arquitectura",
        subtitle = "Publicaciones dinámicas multilingües almacenadas en MariaDB sobre Kotlin, Android, Java 25, producto e infraestructura.",
        ctas = emptyList()
    )

    fun defaultSpanish(): HomePageConfig = HomePageConfig(
        version = 1,
        navbar = defaultNavbarSpanish(),
        footer = defaultFooterSpanish(),
        blogHeader = defaultBlogHeaderSpanish(),
        sections = listOf(
            HomeSectionConfig(
                id = "hero",
                type = HomeSectionType.HERO,
                visible = true,
                order = 0,
                title = "Hero",
                hero = HomeHeroConfig(
                    badge = "Argentina · Ingeniería de Software y Visión de Producto",
                    titlePrefix = "Construyo software ",
                    titleGradient = "con visión de producto.",
                    subtitle = "Passionate about building things. Technic, yes, but with product vision ALWAYS. Desarrollo soluciones sólidas en Kotlin Multiplatform, Android, JVM y arquitectura cloud con foco en impacto real.",
                    ctas = listOf(
                        HomeLinkItem(
                            id = "cta-contact",
                            label = "Hablemos de tu proyecto →",
                            href = "#contacto",
                            style = HomeLinkStyle.PRIMARY
                        ),
                        HomeLinkItem(
                            id = "cta-cv",
                            label = "Ver Curriculum Vitae",
                            href = "#cv",
                            style = HomeLinkStyle.SECONDARY
                        ),
                        HomeLinkItem(
                            id = "cta-blog",
                            label = "Leer el Blog",
                            href = "/blog",
                            style = HomeLinkStyle.SECONDARY
                        )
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
                        pill = "Enfoque",
                        title = "Ingeniería pragmática de punta a punta",
                        body = "Desde aplicaciones móviles nativas y multiplataforma en Kotlin hasta APIs de alto rendimiento en JVM / Java 25, compilación nativa con GraalVM e infraestructura self-hosted segura sobre Docker y Cloudflare Zero Trust."
                    ),
                    HomeCardConfig(
                        id = "card-ecosystem",
                        type = HomeCardType.METRIC,
                        visible = true,
                        order = 1,
                        colSpan = 4,
                        rowSpan = 1,
                        interactive = true,
                        pill = "Ecosistema",
                        title = "Kotlin First",
                        body = "Un solo lenguaje para Android, Web (Kobweb) y Backend JVM."
                    ),
                    HomeCardConfig(
                        id = "card-profiles",
                        type = HomeCardType.LINKS,
                        visible = true,
                        order = 2,
                        colSpan = 4,
                        rowSpan = 1,
                        interactive = true,
                        pill = "Perfiles",
                        title = "Código y Comunidad",
                        links = listOf(
                            HomeLinkItem(
                                id = "prof-linkedin",
                                label = "LinkedIn",
                                subtitle = "linkedin.com/in/martinrevert",
                                href = "https://www.linkedin.com/in/martinrevert",
                                openInNewTab = true
                            ),
                            HomeLinkItem(
                                id = "prof-github",
                                label = "GitHub",
                                subtitle = "github.com/martinrevert",
                                href = "https://github.com/martinrevert",
                                openInNewTab = true
                            ),
                            HomeLinkItem(
                                id = "prof-so",
                                label = "Stack Overflow",
                                subtitle = "Contribuciones Android y Java",
                                href = "https://stackoverflow.com/users/876001/martin-revert",
                                openInNewTab = true
                            )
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
                        pill = "Blog Dinámico · MariaDB",
                        title = "Últimas publicaciones",
                        links = listOf(
                            HomeLinkItem(
                                id = "blog-all",
                                label = "Ver todos →",
                                href = "/blog",
                                style = HomeLinkStyle.SECONDARY
                            )
                        )
                    )
                )
            ),
            HomeSectionConfig(
                id = "cv",
                type = HomeSectionType.CV,
                visible = true,
                order = 2,
                title = "Curriculum Vitae",
                cv = HomeCvConfig(
                    pill = "Curriculum Vitae",
                    title = "Trayectoria y Stack",
                    subtitle = "Una vista clara, interactiva y moderna de mi perfil técnico, diseñada para ir más allá de un CV tradicional.",
                    linkedinUrl = "https://www.linkedin.com/in/martinrevert",
                    linkedinCta = "Ver perfil en LinkedIn ↗",
                    expTitle = "Experiencia Profesional",
                    expEmptyTitle = "Sección de experiencia lista para poblar",
                    expEmptyBody = "Esta línea de tiempo interactiva se alimenta desde el CMS. Agregá tu experiencia desde /admin para mostrar roles, hitos e impacto por empresa.",
                    eduTitle = "Formación y Certificaciones",
                    eduEmptyBody = "Agregá tus títulos, cursos y certificaciones desde /admin.",
                    skillsTitle = "Stack Tecnológico",
                    skillCategories = listOf(
                        HomeSkillCategory(
                            id = "skill-lang",
                            title = "Lenguajes y Core",
                            skills = listOf("Kotlin", "Kotlin Multiplatform", "Java 25", "SQL", "TypeScript")
                        ),
                        HomeSkillCategory(
                            id = "skill-mobile",
                            title = "Mobile y Web",
                            skills = listOf("Android", "Jetpack Compose", "Kobweb", "HTML5 / CSS3", "SEO técnico")
                        ),
                        HomeSkillCategory(
                            id = "skill-cloud",
                            title = "Backend y Cloud",
                            skills = listOf("Ktor", "Spring Boot", "GraalVM", "MariaDB / MySQL", "Docker", "Cloudflare Zero Trust")
                        )
                    )
                )
            ),
            HomeSectionConfig(
                id = "contact",
                type = HomeSectionType.CONTACT,
                visible = true,
                order = 3,
                title = "Contacto & Robotito",
                contact = HomeContactConfig(
                    pill = "Contacto",
                    title = "¿Construimos algo juntos?",
                    body = "Chateá ahora mismo con Robotito para consultas rápidas sobre mi perfil y stack, o escribime directo por mis redes.",
                    links = listOf(
                        HomeLinkItem(
                            id = "contact-li",
                            label = "Conectar en LinkedIn →",
                            href = "https://www.linkedin.com/in/martinrevert",
                            style = HomeLinkStyle.PRIMARY,
                            openInNewTab = true
                        ),
                        HomeLinkItem(
                            id = "contact-gh",
                            label = "Explorar GitHub ↗",
                            href = "https://github.com/martinrevert",
                            style = HomeLinkStyle.SECONDARY,
                            openInNewTab = true
                        )
                    ),
                    infoColSpan = 5,
                    chatColSpan = 7,
                    chatFirst = false
                )
            )
        )
    )
}
