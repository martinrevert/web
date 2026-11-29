package ar.com.martinrevert.web.pages.blog

import androidx.compose.runtime.*
import ar.com.martinrevert.web.api.BlogClient
import ar.com.martinrevert.web.components.PageLayout
import ar.com.martinrevert.web.i18n.AppI18n
import ar.com.martinrevert.web.i18n.LocalAppLangState
import ar.com.martinrevert.web.model.BlogPost
import com.varabyte.kobweb.core.Page
import kotlinx.browser.document
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.placeholder
import org.jetbrains.compose.web.css.*
import org.jetbrains.compose.web.dom.*

@Page
@Composable
fun BlogIndexPage() {
    val lang = LocalAppLangState.current.value
    val s = AppI18n.stringsFor(lang)
    var posts by remember { mutableStateOf<List<BlogPost>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(lang) {
        document.title = s.blogPageTitle
        loading = true
        error = null
        runCatching { BlogClient.fetchPosts(includeDrafts = false, lang = lang.code) }
            .onSuccess { posts = it }
            .onFailure { error = it.message ?: "Error" }
        loading = false
    }

    val allTags = remember(posts) {
        posts.flatMap { it.tags }.distinct().sorted()
    }

    val filtered = remember(posts, search, selectedTag) {
        posts.filter { p ->
            val matchesTag = selectedTag == null || p.tags.any { it.equals(selectedTag, ignoreCase = true) }
            val q = search.trim()
            val matchesQuery = q.isEmpty() ||
                p.title.contains(q, ignoreCase = true) ||
                p.excerpt.contains(q, ignoreCase = true) ||
                p.tags.any { it.contains(q, ignoreCase = true) }
            matchesTag && matchesQuery
        }
    }

    PageLayout {
        Section(attrs = { classes("section") }) {
            Div(attrs = { classes("container") }) {
                Span(attrs = { classes("pill") }) { Text(s.blogPill) }
                H1(attrs = {
                    classes("font-display")
                    style {
                        property("font-size", "clamp(2.1rem, 5vw, 3.2rem)")
                        margin(16.px, 0.px, 10.px, 0.px)
                    }
                }) {
                    Text(s.blogTitlePrefix)
                    Span(attrs = { classes("gradient-text") }) { Text(s.blogTitleGradient) }
                }
                P(attrs = {
                    style {
                        property("color", "var(--text-secondary)")
                        maxWidth(620.px)
                        margin(0.px, 0.px, 28.px, 0.px)
                    }
                }) { Text(s.blogSubtitle) }

                Div(attrs = {
                    classes("glass-card")
                    style {
                        padding(20.px)
                        marginBottom(28.px)
                        display(DisplayStyle.Flex)
                        flexDirection(FlexDirection.Column)
                        gap(14.px)
                    }
                }) {
                    Input(type = InputType.Search, attrs = {
                        classes("input-field")
                        placeholder(s.blogSearchPlaceholder)
                        value(search)
                        onInput { search = it.value }
                    })

                    if (allTags.isNotEmpty()) {
                        Div(attrs = {
                            style { display(DisplayStyle.Flex); flexWrap(FlexWrap.Wrap); gap(8.px) }
                        }) {
                            Button(attrs = {
                                classes("pill")
                                style {
                                    cursor("pointer")
                                    if (selectedTag == null) {
                                        property("background", "var(--accent-primary)")
                                        property("color", "#ffffff")
                                    }
                                }
                                onClick { selectedTag = null }
                            }) { Text("${s.blogFilterAll} (${posts.size})") }

                            allTags.forEach { tag ->
                                Button(attrs = {
                                    classes("pill")
                                    style {
                                        cursor("pointer")
                                        if (selectedTag == tag) {
                                            property("background", "var(--accent-primary)")
                                            property("color", "#ffffff")
                                        }
                                    }
                                    onClick { selectedTag = if (selectedTag == tag) null else tag }
                                }) { Text("#$tag") }
                            }
                        }
                    }
                }

                when {
                    loading -> P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.blogLoading) }
                    error != null -> Div(attrs = {
                        classes("glass-card")
                        style { padding(24.px); property("border-color", "var(--danger)") }
                    }) { Text("${s.blogErrorPrefix}$error") }
                    filtered.isEmpty() -> Div(attrs = {
                        classes("glass-card")
                        style { padding(32.px); textAlign("center") }
                    }) {
                        P(attrs = { style { property("color", "var(--text-secondary)") } }) { Text(s.blogEmptyFilter) }
                    }
                    else -> {
                        Div(attrs = { classes("bento-grid") }) {
                            filtered.forEach { post ->
                                A(href = "/blog/post?slug=${post.slug}", attrs = {
                                    classes("glass-card", "glass-card-interactive", "col-span-6")
                                    style {
                                        padding(28.px)
                                        display(DisplayStyle.Flex)
                                        flexDirection(FlexDirection.Column)
                                        justifyContent(JustifyContent.SpaceBetween)
                                        gap(14.px)
                                    }
                                }) {
                                    Div {
                                        if (post.coverImageUrl.isNotBlank()) {
                                            Img(src = post.coverImageUrl, alt = post.title, attrs = {
                                                style {
                                                    width(100.percent)
                                                    height(180.px)
                                                    property("object-fit", "cover")
                                                    borderRadius(14.px)
                                                    marginBottom(16.px)
                                                }
                                            })
                                        }
                                        Div(attrs = {
                                            style { display(DisplayStyle.Flex); flexWrap(FlexWrap.Wrap); gap(6.px); marginBottom(12.px) }
                                        }) {
                                            post.tags.take(4).forEach { t -> Span(attrs = { classes("pill") }) { Text(t) } }
                                        }
                                        H2(attrs = {
                                            classes("font-display")
                                            style { fontSize(1.38.cssRem); margin(0.px, 0.px, 10.px, 0.px) }
                                        }) { Text(post.title) }
                                        P(attrs = {
                                            style {
                                                margin(0.px)
                                                property("color", "var(--text-secondary)")
                                                property("line-height", "1.6")
                                                fontSize(0.95.cssRem)
                                            }
                                        }) { Text(post.excerpt) }
                                    }

                                    Div(attrs = {
                                        classes("font-mono")
                                        style {
                                            display(DisplayStyle.Flex)
                                            justifyContent(JustifyContent.SpaceBetween)
                                            fontSize(0.8.cssRem)
                                            property("color", "var(--text-muted)")
                                            paddingTop(12.px)
                                            property("border-top", "1px solid var(--glass-border)")
                                        }
                                    }) {
                                        Span { Text(post.createdAt.take(10)) }
                                        Span { Text("${post.readingTimeMinutes} ${s.blogReadingTimeSuffix}") }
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
