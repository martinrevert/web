package ar.com.martinrevert.web.pages

import androidx.compose.runtime.*
import ar.com.martinrevert.web.api.BlogClient
import ar.com.martinrevert.web.components.PageLayout
import ar.com.martinrevert.web.components.RobotitoChatBox
import ar.com.martinrevert.web.data.CvData
import ar.com.martinrevert.web.i18n.AppI18n
import ar.com.martinrevert.web.i18n.LocalAppLangState
import ar.com.martinrevert.web.model.BlogPost
import com.varabyte.kobweb.core.Page
import kotlinx.browser.document
import org.jetbrains.compose.web.css.*
import org.jetbrains.compose.web.dom.*

@Page
@Composable
fun HomePage() {
    val lang = LocalAppLangState.current.value
    val s = AppI18n.stringsFor(lang)
    var recentPosts by remember { mutableStateOf<List<BlogPost>>(emptyList()) }
    var postsLoading by remember { mutableStateOf(true) }

    LaunchedEffect(lang) {
        document.title = s.homePageTitle
        postsLoading = true
        runCatching { BlogClient.fetchPosts(includeDrafts = false, lang = lang.code) }
            .onSuccess { recentPosts = it.take(3) }
        postsLoading = false
    }

    PageLayout {
        // 1. HERO SECTION
        Section(attrs = {
            classes("section")
            style {
                paddingTop(72.px)
                paddingBottom(56.px)
            }
        }) {
            Div(attrs = { classes("container") }) {
                Div(attrs = { style { maxWidth(860.px) } }) {
                    Div(attrs = {
                        classes("pill")
                        style { marginBottom(24.px) }
                    }) {
                        Span(attrs = { classes("status-dot") })
                        Text(s.heroBadge)
                    }

                    H1(attrs = {
                        classes("font-display")
                        style {
                            property("font-size", "clamp(2.5rem, 6vw, 4.4rem)")
                            property("line-height", "1.06")
                            margin(0.px, 0.px, 22.px, 0.px)
                        }
                    }) {
                        Text(s.heroTitlePrefix)
                        Span(attrs = { classes("gradient-text") }) {
                            Text(s.heroTitleGradient)
                        }
                    }

                    P(attrs = {
                        style {
                            fontSize(1.22.cssRem)
                            property("line-height", "1.65")
                            property("color", "var(--text-secondary)")
                            maxWidth(680.px)
                            margin(0.px, 0.px, 34.px, 0.px)
                        }
                    }) {
                        Text(s.heroSubtitle)
                    }

                    Div(attrs = {
                        style {
                            display(DisplayStyle.Flex)
                            flexWrap(FlexWrap.Wrap)
                            gap(14.px)
                        }
                    }) {
                        A(href = "#contacto", attrs = { classes("btn-primary") }) { Text(s.heroCtaContact) }
                        A(href = "#cv", attrs = { classes("btn-secondary") }) { Text(s.heroCtaCv) }
                        A(href = "/blog", attrs = { classes("btn-secondary") }) { Text(s.heroCtaBlog) }
                    }
                }
            }
        }

        // 2. BENTO GRID HIGHLIGHTS
        Section(attrs = { style { paddingBottom(72.px) } }) {
            Div(attrs = { classes("container") }) {
                Div(attrs = { classes("bento-grid") }) {
                    Article(attrs = {
                        classes("glass-card", "glass-card-interactive", "col-span-8")
                        style { padding(32.px) }
                    }) {
                        Span(attrs = { classes("pill") }) { Text(s.bentoFocusPill) }
                        H2(attrs = {
                            classes("font-display")
                            style { fontSize(1.75.cssRem); margin(16.px, 0.px, 12.px, 0.px) }
                        }) { Text(s.bentoFocusTitle) }
                        P(attrs = {
                            style {
                                property("color", "var(--text-secondary)")
                                property("line-height", "1.7")
                                margin(0.px)
                            }
                        }) { Text(s.bentoFocusBody) }
                    }

                    Article(attrs = {
                        classes("glass-card", "glass-card-interactive", "col-span-4")
                        style {
                            padding(32.px)
                            display(DisplayStyle.Flex)
                            flexDirection(FlexDirection.Column)
                            justifyContent(JustifyContent.SpaceBetween)
                        }
                    }) {
                        Span(attrs = { classes("pill") }) { Text(s.bentoEcosystemPill) }
                        Div(attrs = { style { marginTop(18.px) } }) {
                            Div(attrs = {
                                classes("font-display", "gradient-text")
                                style { fontSize(2.2.cssRem); fontWeight(700) }
                            }) { Text(s.bentoEcosystemTitle) }
                            P(attrs = {
                                style {
                                    property("color", "var(--text-secondary)")
                                    margin(8.px, 0.px, 0.px, 0.px)
                                    fontSize(0.95.cssRem)
                                }
                            }) { Text(s.bentoEcosystemBody) }
                        }
                    }

                    Article(attrs = {
                        classes("glass-card", "glass-card-interactive", "col-span-4")
                        style { padding(28.px) }
                    }) {
                        Span(attrs = { classes("pill") }) { Text(s.bentoProfilesPill) }
                        H3(attrs = {
                            classes("font-display")
                            style { margin(14.px, 0.px, 16.px, 0.px); fontSize(1.25.cssRem) }
                        }) { Text(s.bentoProfilesTitle) }
                        Div(attrs = {
                            style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(10.px) }
                        }) {
                            ExternalProfileLink("LinkedIn", "linkedin.com/in/martinrevert", "https://www.linkedin.com/in/martinrevert")
                            ExternalProfileLink("GitHub", "github.com/martinrevert", "https://github.com/martinrevert")
                            ExternalProfileLink("Stack Overflow", s.bentoStackOverflowSub, "https://stackoverflow.com/users/1392683/martin-revert")
                        }
                    }

                    Article(attrs = {
                        classes("glass-card", "col-span-8")
                        style { padding(28.px) }
                    }) {
                        Div(attrs = {
                            style {
                                display(DisplayStyle.Flex)
                                justifyContent(JustifyContent.SpaceBetween)
                                alignItems(AlignItems.Center)
                                marginBottom(18.px)
                                gap(12.px)
                            }
                        }) {
                            Div {
                                Span(attrs = { classes("pill") }) { Text(s.bentoBlogPill) }
                                H3(attrs = {
                                    classes("font-display")
                                    style { margin(12.px, 0.px, 0.px, 0.px); fontSize(1.35.cssRem) }
                                }) { Text(s.bentoBlogTitle) }
                            }
                            A(href = "/blog", attrs = { classes("btn-secondary") }) { Text(s.bentoBlogViewAll) }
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
                }
            }
        }

        // 3. CREATIVE CV SECTION (#cv)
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
                        Span(attrs = { classes("pill") }) { Text(s.cvPill) }
                        H2(attrs = {
                            classes("font-display")
                            style {
                                property("font-size", "clamp(1.9rem, 4vw, 2.8rem)")
                                margin(14.px, 0.px, 8.px, 0.px)
                            }
                        }) { Text(s.cvTitle) }
                        P(attrs = {
                            style { margin(0.px); property("color", "var(--text-secondary)"); maxWidth(620.px) }
                        }) { Text(s.cvSubtitle) }
                    }
                    A(
                        href = "https://www.linkedin.com/in/martinrevert",
                        attrs = { classes("btn-secondary"); attr("target", "_blank"); attr("rel", "noopener noreferrer") }
                    ) { Text(s.cvLinkedinCta) }
                }

                Div(attrs = { classes("bento-grid") }) {
                    Div(attrs = {
                        classes("glass-card", "col-span-7")
                        style { padding(30.px) }
                    }) {
                        H3(attrs = {
                            classes("font-display")
                            style { margin(0.px, 0.px, 20.px, 0.px); fontSize(1.35.cssRem) }
                        }) { Text(s.cvExpTitle) }

                        if (CvData.experiences.isEmpty()) {
                            Div(attrs = {
                                style {
                                    padding(24.px)
                                    borderRadius(16.px)
                                    property("border", "1px dashed var(--glass-border-strong)")
                                    property("background", "var(--bg-elevated)")
                                }
                            }) {
                                P(attrs = { style { margin(0.px, 0.px, 10.px, 0.px); fontWeight(600) } }) {
                                    Text(s.cvExpEmptyTitle)
                                }
                                P(attrs = {
                                    style {
                                        margin(0.px)
                                        fontSize(0.92.cssRem)
                                        property("color", "var(--text-secondary)")
                                        property("line-height", "1.6")
                                    }
                                }) { Text(s.cvExpEmptyBody) }
                            }
                        } else {
                            CvData.experiences.forEach { exp ->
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
                                    }) { Text("${exp.period} · ${exp.location}") }
                                    H4(attrs = { style { margin(6.px, 0.px, 4.px, 0.px) } }) {
                                        Text("${exp.role} — ${exp.company}")
                                    }
                                    P(attrs = { style { margin(0.px); property("color", "var(--text-secondary)") } }) {
                                        Text(exp.summary)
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
                            }) { Text(s.cvEduTitle) }

                            if (CvData.education.isEmpty()) {
                                P(attrs = {
                                    style { margin(0.px); fontSize(0.92.cssRem); property("color", "var(--text-secondary)") }
                                }) { Text(s.cvEduEmptyBody) }
                            } else {
                                CvData.education.forEach { edu ->
                                    Div(attrs = { style { marginBottom(14.px) } }) {
                                        B { Text(edu.degree) }
                                        Div(attrs = { style { fontSize(0.88.cssRem); property("color", "var(--text-secondary)") } }) {
                                            Text("${edu.institution} · ${edu.period}")
                                        }
                                    }
                                }
                            }
                        }

                        Div(attrs = { classes("glass-card"); style { padding(28.px) } }) {
                            H3(attrs = {
                                classes("font-display")
                                style { margin(0.px, 0.px, 16.px, 0.px); fontSize(1.25.cssRem) }
                            }) { Text(s.cvSkillsTitle) }

                            val localizedTitles = listOf(s.cvSkillCatLang, s.cvSkillCatMobileWeb, s.cvSkillCatBackendCloud)
                            CvData.skillCategories.forEachIndexed { idx, cat ->
                                Div(attrs = { style { marginBottom(16.px) } }) {
                                    Div(attrs = {
                                        style {
                                            fontSize(0.82.cssRem)
                                            fontWeight(600)
                                            property("color", "var(--text-muted)")
                                            marginBottom(8.px)
                                            property("text-transform", "uppercase")
                                        }
                                    }) { Text(localizedTitles.getOrElse(idx) { cat.title }) }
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

        // 4. CONTACT + EMBEDDED ROBOTITO AI CHAT
        Section(attrs = {
            id("contacto")
            classes("section")
            style { paddingTop(32.px) }
        }) {
            Div(attrs = { classes("container") }) {
                Div(attrs = { classes("bento-grid") }) {
                    Div(attrs = {
                        classes("glass-card", "col-span-5")
                        style {
                            padding(36.px, 30.px)
                            display(DisplayStyle.Flex)
                            flexDirection(FlexDirection.Column)
                            justifyContent(JustifyContent.SpaceBetween)
                            gap(24.px)
                        }
                    }) {
                        Div {
                            Span(attrs = { classes("pill") }) { Text(s.contactPill) }
                            H2(attrs = {
                                classes("font-display")
                                style {
                                    property("font-size", "clamp(1.8rem, 3.6vw, 2.4rem)")
                                    margin(16.px, 0.px, 12.px, 0.px)
                                }
                            }) { Text(s.contactTitle) }
                            P(attrs = {
                                style {
                                    property("color", "var(--text-secondary)")
                                    margin(0.px)
                                    property("line-height", "1.65")
                                }
                            }) { Text(s.contactBody) }
                        }

                        Div(attrs = {
                            style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(12.px) }
                        }) {
                            A(
                                href = "https://www.linkedin.com/in/martinrevert",
                                attrs = { classes("btn-primary"); attr("target", "_blank"); attr("rel", "noopener noreferrer") }
                            ) { Text(s.contactLinkedinCta) }
                            A(
                                href = "https://github.com/martinrevert",
                                attrs = { classes("btn-secondary"); attr("target", "_blank"); attr("rel", "noopener noreferrer") }
                            ) { Text(s.contactGithubCta) }
                        }
                    }

                    Div(attrs = { classes("col-span-7") }) {
                        RobotitoChatBox()
                    }
                }
            }
        }
    }
}

@Composable
private fun ExternalProfileLink(title: String, subtitle: String, href: String) {
    A(href = href, attrs = {
        attr("target", "_blank")
        attr("rel", "noopener noreferrer")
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
            Div(attrs = { style { fontWeight(600); fontSize(0.94.cssRem) } }) { Text(title) }
            Div(attrs = { style { fontSize(0.8.cssRem); property("color", "var(--text-muted)") } }) { Text(subtitle) }
        }
        Span(attrs = { style { property("color", "var(--accent-secondary)") } }) { Text("↗") }
    }
}
