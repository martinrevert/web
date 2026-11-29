package ar.com.martinrevert.web.pages.blog

import androidx.compose.runtime.*
import ar.com.martinrevert.web.api.BlogClient
import ar.com.martinrevert.web.components.PageLayout
import ar.com.martinrevert.web.i18n.AppI18n
import ar.com.martinrevert.web.i18n.LocalAppLangState
import ar.com.martinrevert.web.model.BlogPost
import com.varabyte.kobweb.core.Page
import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.compose.web.css.*
import org.jetbrains.compose.web.dom.*
import org.w3c.dom.url.URLSearchParams

@Page
@Composable
fun BlogPostPage() {
    val lang = LocalAppLangState.current.value
    val s = AppI18n.stringsFor(lang)
    var post by remember { mutableStateOf<BlogPost?>(null) }
    var loading by remember { mutableStateOf(true) }
    var notFound by remember { mutableStateOf(false) }

    LaunchedEffect(lang) {
        loading = true
        notFound = false
        val params = URLSearchParams(window.location.search)
        val slug = params.get("slug") ?: ""
        if (slug.isBlank()) {
            notFound = true
            loading = false
            return@LaunchedEffect
        }
        runCatching { BlogClient.fetchPostBySlug(slug, lang = lang.code) }
            .onSuccess { found ->
                if (found == null) {
                    notFound = true
                } else {
                    post = found
                    applyPostSeo(found, lang.code)
                }
            }
            .onFailure { notFound = true }
        loading = false
    }

    PageLayout {
        Section(attrs = { classes("section") }) {
            Div(attrs = {
                classes("container")
                style { maxWidth(820.px) }
            }) {
                A(href = "/blog", attrs = {
                    classes("nav-link")
                    style { display(DisplayStyle.InlineBlock); marginBottom(24.px) }
                }) { Text(s.blogBackLink) }

                when {
                    loading -> P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.blogPostLoading) }
                    notFound || post == null -> Div(attrs = {
                        classes("glass-card")
                        style { padding(36.px); textAlign("center") }
                    }) {
                        H1(attrs = { classes("font-display") }) { Text(s.blogPostNotFoundTitle) }
                        P(attrs = { style { property("color", "var(--text-secondary)") } }) { Text(s.blogPostNotFoundBody) }
                        A(href = "/blog", attrs = { classes("btn-primary") }) { Text(s.blogPostGoList) }
                    }
                    else -> {
                        val p = post!!
                        Article(attrs = {
                            classes("glass-card")
                            style { padding(40.px) }
                        }) {
                            Div(attrs = {
                                style { display(DisplayStyle.Flex); flexWrap(FlexWrap.Wrap); gap(8.px); marginBottom(16.px) }
                            }) {
                                p.tags.forEach { t -> Span(attrs = { classes("pill") }) { Text("#$t") } }
                            }

                            H1(attrs = {
                                classes("font-display")
                                style {
                                    property("font-size", "clamp(1.9rem, 4.5vw, 2.8rem)")
                                    property("line-height", "1.15")
                                    margin(0.px, 0.px, 16.px, 0.px)
                                }
                            }) { Text(p.title) }

                            Div(attrs = {
                                classes("font-mono")
                                style { fontSize(0.84.cssRem); property("color", "var(--text-muted)"); marginBottom(28.px) }
                            }) {
                                Text("${s.blogByAuthor} · ${p.createdAt.take(10)} · ${p.readingTimeMinutes} ${s.readingTimeShort}")
                            }

                            if (p.coverImageUrl.isNotBlank()) {
                                Img(src = p.coverImageUrl, alt = p.title, attrs = {
                                    style {
                                        width(100.percent)
                                        maxHeight(380.px)
                                        property("object-fit", "cover")
                                        borderRadius(16.px)
                                        marginBottom(28.px)
                                    }
                                })
                            }

                            Div(attrs = {
                                classes("prose")
                                ref { el ->
                                    el.innerHTML = p.contentHtml
                                    onDispose {}
                                }
                            })
                        }
                    }
                }
            }
        }
    }
}

private fun applyPostSeo(post: BlogPost, langCode: String) {
    document.title = "${post.title} — Martin Revert"
    val desc = post.seoDescription.ifBlank { post.excerpt }
    document.querySelector("meta[name='description']")?.setAttribute("content", desc)

    document.getElementById("post-jsonld")?.remove()
    val script = document.createElement("script")
    script.id = "post-jsonld"
    script.setAttribute("type", "application/ld+json")
    val safeTitle = post.title.replace("\"", "\\\"")
    val safeDesc = desc.replace("\"", "\\\"")
    script.textContent = """
        {
          "@context": "https://schema.org",
          "@type": "BlogPosting",
          "inLanguage": "$langCode",
          "headline": "$safeTitle",
          "description": "$safeDesc",
          "datePublished": "${post.createdAt}",
          "dateModified": "${post.updatedAt}",
          "author": {
            "@type": "Person",
            "name": "Martin Revert",
            "url": "https://martinrevert.com.ar/"
          },
          "mainEntityOfPage": "https://martinrevert.com.ar/blog/post?slug=${post.slug}"
        }
    """.trimIndent()
    document.head?.appendChild(script)
}
