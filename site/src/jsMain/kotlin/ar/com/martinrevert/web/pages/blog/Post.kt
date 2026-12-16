package ar.com.martinrevert.web.pages.blog

import androidx.compose.runtime.*
import ar.com.martinrevert.web.api.BlogClient
import ar.com.martinrevert.web.components.PageLayout
import ar.com.martinrevert.web.i18n.AppI18n
import ar.com.martinrevert.web.i18n.AppStrings
import ar.com.martinrevert.web.i18n.LocalAppLangState
import ar.com.martinrevert.web.model.BlogComment
import ar.com.martinrevert.web.model.BlogCommentRequest
import ar.com.martinrevert.web.model.BlogPost
import com.varabyte.kobweb.core.Page
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.disabled
import org.jetbrains.compose.web.attributes.placeholder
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

                        CommentsSection(postId = p.id, s = s)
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

@Composable
private fun CommentsSection(postId: Long, s: AppStrings) {
    val scope = rememberCoroutineScope()
    var comments by remember { mutableStateOf<List<BlogComment>>(emptyList()) }
    var challengePrompt by remember { mutableStateOf("") }
    var challengeToken by remember { mutableStateOf("") }
    var loadingComments by remember { mutableStateOf(true) }

    var authorName by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var websiteHoneypot by remember { mutableStateOf("") }
    var challengeAnswer by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }
    var feedbackError by remember { mutableStateOf(false) }

    suspend fun loadComments() {
        loadingComments = true
        runCatching { BlogClient.fetchComments(postId) }
            .onSuccess { res ->
                comments = res.comments
                challengePrompt = res.challengePrompt
                challengeToken = res.challengeToken
            }
        loadingComments = false
    }

    LaunchedEffect(postId) {
        loadComments()
    }

    Div(attrs = {
        classes("glass-card")
        style {
            padding(32.px)
            marginTop(28.px)
        }
    }) {
        H2(attrs = {
            classes("font-display")
            style { margin(0.px, 0.px, 20.px, 0.px); fontSize(1.45.cssRem) }
        }) { Text("${s.commentsHeading} (${comments.size})") }

        if (loadingComments) {
            P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.commentsLoading) }
        } else if (comments.isEmpty()) {
            P(attrs = { style { property("color", "var(--text-secondary)"); marginBottom(24.px) } }) {
                Text(s.commentsEmpty)
            }
        } else {
            Div(attrs = {
                style {
                    display(DisplayStyle.Flex)
                    flexDirection(FlexDirection.Column)
                    gap(14.px)
                    marginBottom(28.px)
                }
            }) {
                comments.forEach { c ->
                    Div(attrs = {
                        style {
                            padding(16.px, 18.px)
                            borderRadius(14.px)
                            property("background", "var(--bg-elevated)")
                            property("border", "1px solid var(--glass-border)")
                        }
                    }) {
                        Div(attrs = {
                            style {
                                display(DisplayStyle.Flex)
                                justifyContent(JustifyContent.SpaceBetween)
                                alignItems(AlignItems.Center)
                                gap(10.px)
                                marginBottom(8.px)
                            }
                        }) {
                            Span(attrs = {
                                style { fontWeight(700); fontSize(0.95.cssRem); property("color", "var(--text-primary)") }
                            }) { Text(c.authorName) }
                            Span(attrs = {
                                classes("font-mono")
                                style { fontSize(0.78.cssRem); property("color", "var(--text-muted)") }
                            }) { Text(c.createdAt.take(10)) }
                        }
                        P(attrs = {
                            style {
                                margin(0.px)
                                property("color", "var(--text-secondary)")
                                property("white-space", "pre-wrap")
                                property("line-height", "1.6")
                                fontSize(0.95.cssRem)
                            }
                        }) { Text(c.content) }
                    }
                }
            }
        }

        if (feedbackMsg != null) {
            Div(attrs = {
                style {
                    padding(12.px, 16.px)
                    borderRadius(12.px)
                    marginBottom(16.px)
                    property("background", if (feedbackError) "rgba(244,63,94,0.12)" else "rgba(16,185,129,0.12)")
                    property("border", if (feedbackError) "1px solid var(--danger)" else "1px solid var(--success)")
                    property("color", if (feedbackError) "var(--danger)" else "var(--success)")
                    fontWeight(600)
                    fontSize(0.9.cssRem)
                }
            }) { Text(feedbackMsg!!) }
        }

        fun submitCommentForm() {
            if (submitting) return
            if (authorName.isBlank() || content.isBlank() || challengeAnswer.isBlank()) {
                feedbackError = true
                feedbackMsg = s.commentValidationMsg
                return
            }
            submitting = true
            feedbackMsg = null
            scope.launch {
                runCatching {
                    BlogClient.submitComment(
                        BlogCommentRequest(
                            postId = postId,
                            authorName = authorName,
                            content = content,
                            website = websiteHoneypot,
                            challengeToken = challengeToken,
                            challengeAnswer = challengeAnswer
                        )
                    )
                }.onSuccess {
                    authorName = ""
                    content = ""
                    websiteHoneypot = ""
                    challengeAnswer = ""
                    feedbackError = false
                    feedbackMsg = s.commentSubmittedMsg
                    loadComments()
                }.onFailure { err ->
                    feedbackError = true
                    feedbackMsg = err.message ?: "Error"
                    loadComments()
                }
                submitting = false
            }
        }

        Div {
            // Honeypot field (hidden from human users)
            Div(attrs = {
                attr("aria-hidden", "true")
                style {
                    position(Position.Absolute)
                    left((-9999).px)
                    opacity(0)
                    property("pointer-events", "none")
                }
            }) {
                Input(type = InputType.Text, attrs = {
                    attr("tabindex", "-1")
                    attr("autocomplete", "off")
                    value(websiteHoneypot)
                    onInput { websiteHoneypot = it.value }
                })
            }

            Div(attrs = { style { marginBottom(14.px) } }) {
                Label(attrs = {
                    style {
                        display(DisplayStyle.Block)
                        fontSize(0.86.cssRem)
                        fontWeight(600)
                        property("color", "var(--text-secondary)")
                        marginBottom(6.px)
                    }
                }) { Text(s.commentAuthorLabel) }
                Input(type = InputType.Text, attrs = {
                    classes("input-field")
                    attr("maxlength", "80")
                    placeholder(s.commentAuthorPlaceholder)
                    value(authorName)
                    onInput { authorName = it.value }
                })
            }

            Div(attrs = { style { marginBottom(14.px) } }) {
                Label(attrs = {
                    style {
                        display(DisplayStyle.Block)
                        fontSize(0.86.cssRem)
                        fontWeight(600)
                        property("color", "var(--text-secondary)")
                        marginBottom(6.px)
                    }
                }) { Text(s.commentContentLabel) }
                TextArea(attrs = {
                    classes("input-field")
                    attr("rows", "4")
                    attr("maxlength", "2000")
                    placeholder(s.commentContentPlaceholder)
                    value(content)
                    onInput { content = it.value }
                })
            }

            Div(attrs = {
                style {
                    display(DisplayStyle.Flex)
                    alignItems(AlignItems.FlexEnd)
                    justifyContent(JustifyContent.SpaceBetween)
                    flexWrap(FlexWrap.Wrap)
                    gap(14.px)
                }
            }) {
                Div(attrs = { style { property("min-width", "200px") } }) {
                    Label(attrs = {
                        style {
                            display(DisplayStyle.Block)
                            fontSize(0.86.cssRem)
                            fontWeight(600)
                            property("color", "var(--text-secondary)")
                            marginBottom(6.px)
                        }
                    }) {
                        val promptText = if (challengePrompt.isNotBlank()) "$challengePrompt = ?" else "..."
                        Text("${s.commentChallengePrefix}$promptText")
                    }
                    Input(type = InputType.Text, attrs = {
                        classes("input-field", "font-mono")
                        attr("inputmode", "numeric")
                        style { maxWidth(140.px) }
                        placeholder(s.commentChallengePlaceholder)
                        value(challengeAnswer)
                        onInput { challengeAnswer = it.value }
                    })
                }

                Button(attrs = {
                    classes("btn-primary")
                    attr("type", "button")
                    if (submitting) disabled()
                    onClick { submitCommentForm() }
                }) { Text(if (submitting) s.commentSubmittingBtn else s.commentSubmitBtn) }
            }
        }
    }
}
