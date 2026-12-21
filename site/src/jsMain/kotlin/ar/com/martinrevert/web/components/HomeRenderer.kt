package ar.com.martinrevert.web.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import ar.com.martinrevert.web.i18n.AppStrings
import ar.com.martinrevert.web.model.BlogPost
import ar.com.martinrevert.web.model.HomeBlogHeaderConfig
import ar.com.martinrevert.web.model.HomeCardConfig
import ar.com.martinrevert.web.model.HomeCardType
import ar.com.martinrevert.web.model.HomeContactConfig
import ar.com.martinrevert.web.model.HomeCvConfig
import ar.com.martinrevert.web.model.HomeHeroConfig
import ar.com.martinrevert.web.model.HomeLinkItem
import ar.com.martinrevert.web.model.HomeLinkStyle
import ar.com.martinrevert.web.model.HomePageConfig
import ar.com.martinrevert.web.model.HomeSectionType
import org.jetbrains.compose.web.css.*
import org.jetbrains.compose.web.dom.*

private fun colSpanClass(colSpan: Int): String {
    return when (colSpan) {
        3, 4, 5, 6, 7, 8, 9, 10, 12 -> "col-span-$colSpan"
        11 -> "col-span-10"
        1, 2 -> "col-span-3"
        else -> "col-span-4"
    }
}

private fun rowSpanClass(rowSpan: Int): String = if (rowSpan >= 2) "row-span-2" else "row-span-1"

private fun isCjkChar(c: Char): Boolean =
    c in '\u4E00'..'\u9FFF' || c in '\u3040'..'\u309F' || c in '\u30A0'..'\u30FF'

@Composable
fun BlogHeaderRenderer(header: HomeBlogHeaderConfig) {
    if (!header.visible) return

    if (header.pill.isNotBlank()) {
        Span(attrs = { classes("pill") }) { Text(header.pill) }
    }

    if (header.titlePrefix.isNotBlank() || header.titleGradient.isNotBlank()) {
        val h1Bottom = if (header.subtitle.isNotBlank() || header.ctas.isNotEmpty()) 10.px else 24.px
        H1(attrs = {
            classes("font-display")
            style {
                property("font-size", "clamp(2.1rem, 5vw, 3.2rem)")
                margin(if (header.pill.isNotBlank()) 16.px else 0.px, 0.px, h1Bottom, 0.px)
            }
        }) {
            val prefix = header.titlePrefix
            val gradient = header.titleGradient
            val needsSpace = prefix.isNotBlank() &&
                gradient.isNotBlank() &&
                !prefix.last().isWhitespace() &&
                !gradient.first().isWhitespace() &&
                !(isCjkChar(prefix.last()) && isCjkChar(gradient.first()))
            Text(if (needsSpace) "$prefix " else prefix)
            if (gradient.isNotBlank()) {
                Span(attrs = { classes("gradient-text") }) { Text(gradient) }
            }
        }
    }

    if (header.subtitle.isNotBlank()) {
        P(attrs = {
            style {
                property("color", "var(--text-secondary)")
                maxWidth(620.px)
                margin(0.px, 0.px, if (header.ctas.isNotEmpty()) 18.px else 28.px, 0.px)
            }
        }) { Text(header.subtitle) }
    }

    if (header.ctas.isNotEmpty()) {
        Div(attrs = {
            style {
                display(DisplayStyle.Flex)
                flexWrap(FlexWrap.Wrap)
                gap(12.px)
                marginBottom(28.px)
            }
        }) {
            header.ctas.forEach { cta ->
                val btnClass = when (cta.style) {
                    HomeLinkStyle.PRIMARY -> "btn-primary"
                    HomeLinkStyle.SECONDARY, HomeLinkStyle.SUBTLE -> "btn-secondary"
                }
                A(href = cta.href.ifBlank { "#" }, attrs = {
                    classes(btnClass)
                    if (cta.openInNewTab) {
                        attr("target", "_blank")
                        attr("rel", "noopener noreferrer")
                    }
                }) { Text(cta.label) }
            }
        }
    }
}

@Composable
fun HomeRenderer(
    config: HomePageConfig,
    recentPosts: List<BlogPost>,
    postsLoading: Boolean,
    s: AppStrings
) {
    config.sections
        .filter { it.visible }
        .sortedBy { it.order }
        .forEach { section ->
            when (section.type) {
                HomeSectionType.HERO -> section.hero?.let { RenderHeroSection(it) }
                HomeSectionType.BENTO_GRID -> RenderBentoSection(section.cards, recentPosts, postsLoading, s)
                HomeSectionType.CV -> section.cv?.let { RenderCvSection(it) }
                HomeSectionType.CONTACT -> section.contact?.let { RenderContactSection(it) }
            }
        }
}

@Composable
private fun RenderHeroSection(hero: HomeHeroConfig) {
    Section(attrs = {
        classes("section")
        style {
            paddingTop(72.px)
            paddingBottom(56.px)
        }
    }) {
        Div(attrs = { classes("container") }) {
            Div(attrs = { style { maxWidth(860.px) } }) {
                if (hero.badge.isNotBlank()) {
                    Div(attrs = {
                        classes("pill")
                        style { marginBottom(24.px) }
                    }) {
                        Span(attrs = { classes("status-dot") })
                        Text(hero.badge)
                    }
                }

                H1(attrs = {
                    classes("font-display")
                    style {
                        property("font-size", "clamp(2.5rem, 6vw, 4.4rem)")
                        property("line-height", "1.06")
                        margin(0.px, 0.px, 22.px, 0.px)
                    }
                }) {
                    val prefix = hero.titlePrefix
                    val gradient = hero.titleGradient
                    val needsSpace = prefix.isNotBlank() &&
                        gradient.isNotBlank() &&
                        !prefix.last().isWhitespace() &&
                        !gradient.first().isWhitespace() &&
                        !(isCjkChar(prefix.last()) && isCjkChar(gradient.first()))
                    Text(if (needsSpace) "$prefix " else prefix)
                    if (gradient.isNotBlank()) {
                        Span(attrs = { classes("gradient-text") }) {
                            Text(gradient)
                        }
                    }
                }

                if (hero.subtitle.isNotBlank()) {
                    P(attrs = {
                        style {
                            fontSize(1.22.cssRem)
                            property("line-height", "1.65")
                            property("color", "var(--text-secondary)")
                            maxWidth(680.px)
                            margin(0.px, 0.px, 34.px, 0.px)
                        }
                    }) {
                        Text(hero.subtitle)
                    }
                }

                if (hero.ctas.isNotEmpty()) {
                    Div(attrs = {
                        style {
                            display(DisplayStyle.Flex)
                            flexWrap(FlexWrap.Wrap)
                            gap(14.px)
                        }
                    }) {
                        hero.ctas.forEach { cta ->
                            val btnClass = when (cta.style) {
                                HomeLinkStyle.PRIMARY -> "btn-primary"
                                HomeLinkStyle.SECONDARY, HomeLinkStyle.SUBTLE -> "btn-secondary"
                            }
                            A(href = cta.href.ifBlank { "#" }, attrs = {
                                classes(btnClass)
                                if (cta.openInNewTab) {
                                    attr("target", "_blank")
                                    attr("rel", "noopener noreferrer")
                                }
                            }) { Text(cta.label) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RenderBentoSection(
    cards: List<HomeCardConfig>,
    recentPosts: List<BlogPost>,
    postsLoading: Boolean,
    s: AppStrings
) {
    val visibleCards = cards.filter { it.visible }.sortedBy { it.order }
    if (visibleCards.isEmpty()) return

    Section(attrs = { style { paddingBottom(72.px) } }) {
        Div(attrs = { classes("container") }) {
            Div(attrs = { classes("bento-grid") }) {
                visibleCards.forEach { card ->
                    RenderBentoCard(card, recentPosts, postsLoading, s)
                }
            }
        }
    }
}

@Composable
private fun RenderBentoCard(
    card: HomeCardConfig,
    recentPosts: List<BlogPost>,
    postsLoading: Boolean,
    s: AppStrings
) {
    val baseClasses = buildList {
        if (card.type != HomeCardType.ROBOTITO_CHAT) {
            add("glass-card")
            if (card.interactive) add("glass-card-interactive")
        }
        add(colSpanClass(card.colSpan))
        add(rowSpanClass(card.rowSpan))
    }

    if (card.type == HomeCardType.ROBOTITO_CHAT) {
        Div(attrs = { classes(*baseClasses.toTypedArray()) }) {
            RobotitoChatBox()
        }
        return
    }

    Article(attrs = {
        classes(*baseClasses.toTypedArray())
        style {
            padding(if (card.colSpan >= 7) 32.px else 28.px)
            if (card.type == HomeCardType.METRIC) {
                display(DisplayStyle.Flex)
                flexDirection(FlexDirection.Column)
                justifyContent(JustifyContent.SpaceBetween)
            }
        }
    }) {
        when (card.type) {
            HomeCardType.TEXT -> {
                if (card.pill.isNotBlank()) Span(attrs = { classes("pill") }) { Text(card.pill) }
                if (card.title.isNotBlank()) {
                    H2(attrs = {
                        classes("font-display")
                        style { fontSize(1.75.cssRem); margin(16.px, 0.px, 12.px, 0.px) }
                    }) { Text(card.title) }
                }
                if (card.subtitle.isNotBlank()) {
                    Div(attrs = {
                        style {
                            fontSize(0.95.cssRem)
                            fontWeight(600)
                            property("color", "var(--accent-secondary)")
                            marginBottom(8.px)
                        }
                    }) { Text(card.subtitle) }
                }
                if (card.body.isNotBlank()) {
                    P(attrs = {
                        style {
                            property("color", "var(--text-secondary)")
                            property("line-height", "1.7")
                            margin(0.px)
                        }
                    }) { Text(card.body) }
                }
            }

            HomeCardType.METRIC -> {
                if (card.pill.isNotBlank()) Span(attrs = { classes("pill") }) { Text(card.pill) }
                Div(attrs = { style { marginTop(18.px) } }) {
                    if (card.title.isNotBlank()) {
                        Div(attrs = {
                            classes("font-display", "gradient-text")
                            style { fontSize(2.2.cssRem); fontWeight(700) }
                        }) { Text(card.title) }
                    }
                    if (card.subtitle.isNotBlank()) {
                        Div(attrs = {
                            style {
                                marginTop(6.px)
                                fontWeight(600)
                                fontSize(1.0.cssRem)
                            }
                        }) { Text(card.subtitle) }
                    }
                    if (card.body.isNotBlank()) {
                        P(attrs = {
                            style {
                                property("color", "var(--text-secondary)")
                                margin(8.px, 0.px, 0.px, 0.px)
                                fontSize(0.95.cssRem)
                            }
                        }) { Text(card.body) }
                    }
                }
            }

            HomeCardType.LINKS -> {
                if (card.pill.isNotBlank()) Span(attrs = { classes("pill") }) { Text(card.pill) }
                if (card.title.isNotBlank()) {
                    H3(attrs = {
                        classes("font-display")
                        style { margin(14.px, 0.px, 16.px, 0.px); fontSize(1.25.cssRem) }
                    }) { Text(card.title) }
                }
                if (card.body.isNotBlank()) {
                    P(attrs = {
                        style {
                            property("color", "var(--text-secondary)")
                            margin(0.px, 0.px, 14.px, 0.px)
                            fontSize(0.92.cssRem)
                        }
                    }) { Text(card.body) }
                }
                Div(attrs = {
                    style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(10.px) }
                }) {
                    card.links.forEach { link ->
                        ExternalProfileLink(link)
                    }
                }
            }

            HomeCardType.LIST -> {
                if (card.pill.isNotBlank()) Span(attrs = { classes("pill") }) { Text(card.pill) }
                if (card.title.isNotBlank()) {
                    H3(attrs = {
                        classes("font-display")
                        style { margin(14.px, 0.px, 12.px, 0.px); fontSize(1.3.cssRem) }
                    }) { Text(card.title) }
                }
                if (card.body.isNotBlank()) {
                    P(attrs = {
                        style {
                            property("color", "var(--text-secondary)")
                            margin(0.px, 0.px, 14.px, 0.px)
                            fontSize(0.94.cssRem)
                        }
                    }) { Text(card.body) }
                }
                if (card.listItems.isNotEmpty()) {
                    Ul(attrs = {
                        style {
                            margin(0.px)
                            paddingLeft(18.px)
                            display(DisplayStyle.Flex)
                            flexDirection(FlexDirection.Column)
                            gap(8.px)
                            property("color", "var(--text-secondary)")
                        }
                    }) {
                        card.listItems.forEach { item ->
                            Li(attrs = { style { property("line-height", "1.55") } }) { Text(item) }
                        }
                    }
                }
            }

            HomeCardType.RICH_HTML -> {
                if (card.pill.isNotBlank()) Span(attrs = { classes("pill") }) { Text(card.pill) }
                if (card.title.isNotBlank()) {
                    H3(attrs = {
                        classes("font-display")
                        style { margin(14.px, 0.px, 12.px, 0.px); fontSize(1.35.cssRem) }
                    }) { Text(card.title) }
                }
                key(card.htmlContent) {
                    Div(attrs = {
                        classes("prose")
                        ref { el ->
                            el.innerHTML = card.htmlContent
                            onDispose { }
                        }
                    })
                }
            }

            HomeCardType.BLOG_RECENT -> {
                val viewAllLink = card.links.firstOrNull()
                Div(attrs = {
                    style {
                        display(DisplayStyle.Flex)
                        justifyContent(JustifyContent.SpaceBetween)
                        alignItems(AlignItems.Center)
                        marginBottom(18.px)
                        gap(12.px)
                        flexWrap(FlexWrap.Wrap)
                    }
                }) {
                    Div {
                        if (card.pill.isNotBlank()) Span(attrs = { classes("pill") }) { Text(card.pill) }
                        if (card.title.isNotBlank()) {
                            H3(attrs = {
                                classes("font-display")
                                style { margin(12.px, 0.px, 0.px, 0.px); fontSize(1.35.cssRem) }
                            }) { Text(card.title) }
                        }
                    }
                    A(href = viewAllLink?.href?.ifBlank { "/blog" } ?: "/blog", attrs = { classes("btn-secondary") }) {
                        Text(viewAllLink?.label?.ifBlank { s.bentoBlogViewAll } ?: s.bentoBlogViewAll)
                    }
                }

                Div(attrs = { style { minHeight(140.px) } }) {
                    if (postsLoading) {
                        P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.bentoBlogLoading) }
                    } else if (recentPosts.isEmpty()) {
                        P(attrs = { style { property("color", "var(--text-secondary)") } }) { Text(s.bentoBlogEmpty) }
                    } else {
                        Div(attrs = {
                            style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(12.px) }
                        }) {
                            recentPosts.forEach { post ->
                                A(href = "/blog/post?slug=${post.slug}", attrs = {
                                    style {
                                        display(DisplayStyle.Block)
                                        padding(16.px)
                                        borderRadius(14.px)
                                        property("background", "var(--bg-elevated)")
                                        property("border", "1px solid var(--glass-border)")
                                    }
                                }) {
                                    Div(attrs = {
                                        style {
                                            display(DisplayStyle.Flex)
                                            justifyContent(JustifyContent.SpaceBetween)
                                            gap(12.px)
                                            flexWrap(FlexWrap.Wrap)
                                        }
                                    }) {
                                        B(attrs = { style { fontSize(1.02.cssRem) } }) { Text(post.title) }
                                        Span(attrs = {
                                            classes("font-mono")
                                            style { fontSize(0.78.cssRem); property("color", "var(--text-muted)") }
                                        }) { Text("${post.readingTimeMinutes} ${s.readingTimeShort}") }
                                    }
                                    if (post.excerpt.isNotBlank()) {
                                        P(attrs = {
                                            style {
                                                margin(6.px, 0.px, 0.px, 0.px)
                                                fontSize(0.9.cssRem)
                                                property("color", "var(--text-secondary)")
                                            }
                                        }) { Text(post.excerpt) }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HomeCardType.ROBOTITO_CHAT -> Unit
        }
    }
}

@Composable
private fun RenderCvSection(cv: HomeCvConfig) {
    Section(attrs = { id("cv"); classes("section") }) {
        Div(attrs = { classes("container") }) {
            Div(attrs = {
                style {
                    display(DisplayStyle.Flex)
                    justifyContent(JustifyContent.SpaceBetween)
                    alignItems(AlignItems.FlexEnd)
                    flexWrap(FlexWrap.Wrap)
                    gap(16.px)
                    marginBottom(32.px)
                }
            }) {
                Div {
                    if (cv.pill.isNotBlank()) Span(attrs = { classes("pill") }) { Text(cv.pill) }
                    if (cv.title.isNotBlank()) {
                        H2(attrs = {
                            classes("font-display")
                            style {
                                property("font-size", "clamp(1.9rem, 4vw, 2.8rem)")
                                margin(14.px, 0.px, 8.px, 0.px)
                            }
                        }) { Text(cv.title) }
                    }
                    if (cv.subtitle.isNotBlank()) {
                        P(attrs = {
                            style { margin(0.px); property("color", "var(--text-secondary)"); maxWidth(620.px) }
                        }) { Text(cv.subtitle) }
                    }
                }
                if (cv.linkedinCta.isNotBlank()) {
                    A(
                        href = cv.linkedinUrl.ifBlank { "https://www.linkedin.com/in/martinrevert" },
                        attrs = { classes("btn-secondary"); attr("target", "_blank"); attr("rel", "noopener noreferrer") }
                    ) { Text(cv.linkedinCta) }
                }
            }

            Div(attrs = { classes("bento-grid") }) {
                Div(attrs = {
                    classes("glass-card", "col-span-7")
                    style { padding(30.px) }
                }) {
                    H3(attrs = {
                        classes("font-display")
                        style { margin(0.px, 0.px, 20.px, 0.px); fontSize(1.35.cssRem) }
                    }) { Text(cv.expTitle) }

                    if (cv.experiences.isEmpty()) {
                        Div(attrs = {
                            style {
                                padding(24.px)
                                borderRadius(16.px)
                                property("border", "1px dashed var(--glass-border-strong)")
                                property("background", "var(--bg-elevated)")
                            }
                        }) {
                            P(attrs = { style { margin(0.px, 0.px, 10.px, 0.px); fontWeight(600) } }) {
                                Text(cv.expEmptyTitle)
                            }
                            P(attrs = {
                                style {
                                    margin(0.px)
                                    fontSize(0.92.cssRem)
                                    property("color", "var(--text-secondary)")
                                    property("line-height", "1.6")
                                }
                            }) { Text(cv.expEmptyBody) }
                        }
                    } else {
                        cv.experiences.forEach { exp ->
                            Div(attrs = {
                                style {
                                    paddingLeft(18.px)
                                    property("border-left", "2px solid var(--accent-primary)")
                                    marginBottom(22.px)
                                }
                            }) {
                                Div(attrs = {
                                    classes("font-mono")
                                    style { fontSize(0.8.cssRem); property("color", "var(--accent-secondary)") }
                                }) {
                                    val meta = listOf(exp.period, exp.location).filter { it.isNotBlank() }.joinToString(" · ")
                                    Text(meta)
                                }
                                H4(attrs = { style { margin(6.px, 0.px, 4.px, 0.px) } }) {
                                    val heading = listOf(exp.role, exp.company).filter { it.isNotBlank() }.joinToString(" — ")
                                    Text(heading)
                                }
                                if (exp.summary.isNotBlank()) {
                                    P(attrs = { style { margin(0.px); property("color", "var(--text-secondary)") } }) {
                                        Text(exp.summary)
                                    }
                                }
                            }
                        }
                    }
                }

                Div(attrs = {
                    classes("col-span-5")
                    style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(20.px) }
                }) {
                    Div(attrs = { classes("glass-card"); style { padding(28.px) } }) {
                        H3(attrs = {
                            classes("font-display")
                            style { margin(0.px, 0.px, 16.px, 0.px); fontSize(1.25.cssRem) }
                        }) { Text(cv.eduTitle) }

                        if (cv.education.isEmpty()) {
                            P(attrs = {
                                style { margin(0.px); fontSize(0.92.cssRem); property("color", "var(--text-secondary)") }
                            }) { Text(cv.eduEmptyBody) }
                        } else {
                            cv.education.forEach { edu ->
                                Div(attrs = { style { marginBottom(14.px) } }) {
                                    B { Text(edu.degree) }
                                    Div(attrs = { style { fontSize(0.88.cssRem); property("color", "var(--text-secondary)") } }) {
                                        val meta = listOf(edu.institution, edu.period).filter { it.isNotBlank() }.joinToString(" · ")
                                        Text(meta)
                                    }
                                    if (edu.details.isNotBlank()) {
                                        Div(attrs = { style { fontSize(0.84.cssRem); property("color", "var(--text-muted)"); marginTop(2.px) } }) {
                                            Text(edu.details)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Div(attrs = { classes("glass-card"); style { padding(28.px) } }) {
                        H3(attrs = {
                            classes("font-display")
                            style { margin(0.px, 0.px, 16.px, 0.px); fontSize(1.25.cssRem) }
                        }) { Text(cv.skillsTitle) }

                        cv.skillCategories.forEach { cat ->
                            Div(attrs = { style { marginBottom(16.px) } }) {
                                Div(attrs = {
                                    style {
                                        fontSize(0.82.cssRem)
                                        fontWeight(600)
                                        property("color", "var(--text-muted)")
                                        marginBottom(8.px)
                                        property("text-transform", "uppercase")
                                    }
                                }) { Text(cat.title) }
                                Div(attrs = {
                                    style { display(DisplayStyle.Flex); flexWrap(FlexWrap.Wrap); gap(8.px) }
                                }) {
                                    cat.skills.forEach { skill -> Span(attrs = { classes("pill") }) { Text(skill) } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RenderContactSection(contact: HomeContactConfig) {
    Section(attrs = {
        id("contacto")
        classes("section")
        style { paddingTop(32.px) }
    }) {
        Div(attrs = { classes("container") }) {
            Div(attrs = { classes("bento-grid") }) {
                val infoBlock: @Composable () -> Unit = {
                    Div(attrs = {
                        classes("glass-card", colSpanClass(contact.infoColSpan))
                        style {
                            padding(36.px, 30.px)
                            display(DisplayStyle.Flex)
                            flexDirection(FlexDirection.Column)
                            justifyContent(JustifyContent.SpaceBetween)
                            gap(24.px)
                        }
                    }) {
                        Div {
                            if (contact.pill.isNotBlank()) Span(attrs = { classes("pill") }) { Text(contact.pill) }
                            if (contact.title.isNotBlank()) {
                                H2(attrs = {
                                    classes("font-display")
                                    style {
                                        property("font-size", "clamp(1.8rem, 3.6vw, 2.4rem)")
                                        margin(16.px, 0.px, 12.px, 0.px)
                                    }
                                }) { Text(contact.title) }
                            }
                            if (contact.body.isNotBlank()) {
                                P(attrs = {
                                    style {
                                        property("color", "var(--text-secondary)")
                                        margin(0.px)
                                        property("line-height", "1.65")
                                    }
                                }) { Text(contact.body) }
                            }
                        }

                        if (contact.links.isNotEmpty()) {
                            Div(attrs = {
                                style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(12.px) }
                            }) {
                                contact.links.forEach { link ->
                                    val cls = if (link.style == HomeLinkStyle.PRIMARY) "btn-primary" else "btn-secondary"
                                    A(
                                        href = link.href.ifBlank { "#" },
                                        attrs = {
                                            classes(cls)
                                            if (link.openInNewTab) {
                                                attr("target", "_blank")
                                                attr("rel", "noopener noreferrer")
                                            }
                                        }
                                    ) { Text(link.label) }
                                }
                            }
                        }
                    }
                }

                val chatBlock: @Composable () -> Unit = {
                    Div(attrs = { classes(colSpanClass(contact.chatColSpan)) }) {
                        RobotitoChatBox()
                    }
                }

                if (contact.chatFirst) {
                    chatBlock()
                    infoBlock()
                } else {
                    infoBlock()
                    chatBlock()
                }
            }
        }
    }
}

@Composable
private fun ExternalProfileLink(link: HomeLinkItem) {
    A(href = link.href.ifBlank { "#" }, attrs = {
        if (link.openInNewTab) {
            attr("target", "_blank")
            attr("rel", "noopener noreferrer")
        }
        style {
            display(DisplayStyle.Flex)
            justifyContent(JustifyContent.SpaceBetween)
            alignItems(AlignItems.Center)
            padding(12.px, 14.px)
            borderRadius(12.px)
            property("background", "var(--bg-elevated)")
            property("border", "1px solid var(--glass-border)")
        }
    }) {
        Div {
            Div(attrs = { style { fontWeight(600); fontSize(0.94.cssRem) } }) { Text(link.label) }
            if (link.subtitle.isNotBlank()) {
                Div(attrs = { style { fontSize(0.8.cssRem); property("color", "var(--text-muted)") } }) { Text(link.subtitle) }
            }
        }
        Span(attrs = { style { property("color", "var(--accent-secondary)") } }) { Text("↗") }
    }
}
