package ar.com.martinrevert.web.pages

import androidx.compose.runtime.*
import ar.com.martinrevert.web.api.BlogClient
import ar.com.martinrevert.web.components.HomeCmsEditor
import ar.com.martinrevert.web.components.PageLayout
import ar.com.martinrevert.web.components.SECTION_BLOG_HEADER
import ar.com.martinrevert.web.i18n.AppI18n
import ar.com.martinrevert.web.i18n.AppStrings
import ar.com.martinrevert.web.i18n.LocalAppLangState
import ar.com.martinrevert.web.model.BlogComment
import ar.com.martinrevert.web.model.BlogPost
import ar.com.martinrevert.web.model.BlogPostRequest
import com.varabyte.kobweb.core.Page
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.placeholder
import org.jetbrains.compose.web.css.*
import org.jetbrains.compose.web.dom.*

@Page
@Composable
fun AdminPage() {
    val currentLang = LocalAppLangState.current.value
    val s = AppI18n.stringsFor(currentLang)
    val scope = rememberCoroutineScope()
    var posts by remember { mutableStateOf<List<BlogPost>>(emptyList()) }
    var comments by remember { mutableStateOf<List<BlogComment>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingComments by remember { mutableStateOf(true) }
    var commentFilter by remember { mutableStateOf("all") }
    var saving by remember { mutableStateOf(false) }
    var busyPostAction by remember { mutableStateOf<String?>(null) }
    var busyCommentKey by remember { mutableStateOf<String?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf("home") }
    var homeInitialSection by remember { mutableStateOf("hero") }

    var editingId by remember { mutableStateOf<Long?>(null) }
    var title by remember { mutableStateOf("") }
    var slug by remember { mutableStateOf("") }
    var excerpt by remember { mutableStateOf("") }
    var coverImageUrl by remember { mutableStateOf("") }
    var tagsText by remember { mutableStateOf("") }
    var seoDescription by remember { mutableStateOf("") }
    var published by remember { mutableStateOf(true) }
    var contentHtml by remember { mutableStateOf("") }
    var showPreview by remember { mutableStateOf(false) }
    var quillInstance by remember { mutableStateOf<dynamic>(null) }

    fun setQuillContent(html: String) {
        contentHtml = html
        val q = quillInstance
        if (q != null) q.root.innerHTML = html
    }

    fun resetForm() {
        editingId = null
        title = ""
        slug = ""
        excerpt = ""
        coverImageUrl = ""
        tagsText = ""
        seoDescription = ""
        published = true
        setQuillContent("")
        showPreview = false
    }

    fun selectPost(p: BlogPost) {
        editingId = p.id
        title = p.title
        slug = p.slug
        excerpt = p.excerpt
        coverImageUrl = p.coverImageUrl
        tagsText = p.tags.joinToString(", ")
        seoDescription = p.seoDescription
        published = p.published
        setQuillContent(p.contentHtml)
        showPreview = false
        statusMsg = null
    }

    suspend fun reloadPosts() {
        loading = true
        runCatching { BlogClient.fetchPosts(includeDrafts = true) }
            .onSuccess { posts = it }
            .onFailure {
                isError = true
                statusMsg = "${s.blogErrorPrefix}${it.message}"
            }
        loading = false
    }

    suspend fun reloadComments() {
        loadingComments = true
        runCatching { BlogClient.fetchAllComments() }
            .onSuccess { comments = it }
            .onFailure {
                isError = true
                statusMsg = "${s.blogErrorPrefix}${it.message}"
            }
        loadingComments = false
    }

    LaunchedEffect(Unit) {
        reloadPosts()
        reloadComments()
    }

    LaunchedEffect(currentLang) {
        document.title = s.adminPageTitle
    }

    PageLayout {
        Section(attrs = {
            classes("section")
            style { paddingTop(44.px) }
        }) {
            Div(attrs = { classes("container") }) {
                Div(attrs = {
                    style {
                        display(DisplayStyle.Flex)
                        justifyContent(JustifyContent.SpaceBetween)
                        alignItems(AlignItems.Center)
                        flexWrap(FlexWrap.Wrap)
                        gap(16.px)
                        marginBottom(28.px)
                    }
                }) {
                    Div {
                        Span(attrs = { classes("pill") }) { Text(s.adminPill) }
                        H1(attrs = {
                            classes("font-display")
                            style { margin(12.px, 0.px, 4.px, 0.px); fontSize(2.1.cssRem) }
                        }) { Text(s.adminTitle) }
                    }
                    Div(attrs = { style { display(DisplayStyle.Flex); gap(10.px); flexWrap(FlexWrap.Wrap) } }) {
                        if (activeTab == "blog") {
                            Button(attrs = {
                                classes("btn-primary")
                                attr("type", "button")
                                onClick { resetForm() }
                            }) { Text(s.adminNewPost) }
                            Button(attrs = {
                                classes("btn-secondary")
                                attr("type", "button")
                                onClick {
                                    homeInitialSection = SECTION_BLOG_HEADER
                                    activeTab = "home"
                                    statusMsg = null
                                }
                            }) { Text("✏️ ${s.adminEditBlogHeader}") }
                            A(href = "/blog", attrs = { classes("btn-secondary") }) { Text(s.adminViewBlog) }
                        } else {
                            A(href = "/", attrs = { classes("btn-secondary") }) { Text(s.adminViewHome) }
                        }
                    }
                }

                // CLEAR MODULE SEPARATION: HOME CMS vs BLOG & COMMENTS
                Div(attrs = {
                    style {
                        display(DisplayStyle.Flex)
                        gap(10.px)
                        marginBottom(24.px)
                        flexWrap(FlexWrap.Wrap)
                    }
                }) {
                    Button(attrs = {
                        classes(if (activeTab == "home") "btn-primary" else "btn-secondary")
                        attr("type", "button")
                        onClick {
                            if (activeTab != "home") homeInitialSection = "hero"
                            activeTab = "home"
                            statusMsg = null
                        }
                    }) { Text("🏠 ${s.adminTabHome}") }
                    Button(attrs = {
                        classes(if (activeTab == "blog") "btn-primary" else "btn-secondary")
                        attr("type", "button")
                        onClick {
                            activeTab = "blog"
                            statusMsg = null
                        }
                    }) { Text("📝 ${s.adminTabBlog}") }
                }

                if (statusMsg != null) {
                    Div(attrs = {
                        classes("glass-card")
                        style {
                            padding(14.px, 18.px)
                            marginBottom(20.px)
                            property("border-color", if (isError) "var(--danger)" else "var(--success)")
                            property("color", if (isError) "var(--danger)" else "var(--success)")
                            fontWeight(600)
                        }
                    }) { Text(statusMsg!!) }
                }

                if (activeTab == "home") {
                    HomeCmsEditor(
                        s = s,
                        initialSectionId = homeInitialSection,
                        onStatus = { msg, err ->
                            statusMsg = msg
                            isError = err
                        }
                    )
                } else {
                    Div(attrs = { classes("bento-grid") }) {
                    // LEFT SIDEBAR
                    Aside(attrs = {
                        classes("glass-card", "col-span-4")
                        style { padding(22.px); property("align-self", "start") }
                    }) {
                        H2(attrs = {
                            classes("font-display")
                            style { margin(0.px, 0.px, 16.px, 0.px); fontSize(1.15.cssRem) }
                        }) { Text("${s.adminPostsHeading} (${posts.size})") }

                        if (loading) {
                            P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.adminLoading) }
                        } else if (posts.isEmpty()) {
                            P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.adminNoPosts) }
                        } else {
                            Div(attrs = {
                                style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(10.px) }
                            }) {
                                posts.forEach { p ->
                                    val selected = editingId == p.id
                                    Div(attrs = {
                                        style {
                                            padding(14.px)
                                            borderRadius(14.px)
                                            cursor("pointer")
                                            property("background", if (selected) "var(--pill-bg)" else "var(--bg-elevated)")
                                            property("border", if (selected) "1px solid var(--accent-primary)" else "1px solid var(--glass-border)")
                                        }
                                        onClick { selectPost(p) }
                                    }) {
                                        Div(attrs = {
                                            style {
                                                display(DisplayStyle.Flex)
                                                justifyContent(JustifyContent.SpaceBetween)
                                                alignItems(AlignItems.Center)
                                                gap(8.px)
                                                marginBottom(6.px)
                                            }
                                        }) {
                                            Span(attrs = {
                                                style {
                                                    fontSize(0.72.cssRem)
                                                    fontWeight(700)
                                                    padding(2.px, 8.px)
                                                    borderRadius(999.px)
                                                    property("background", if (p.published) "rgba(16,185,129,0.16)" else "rgba(245,158,11,0.16)")
                                                    property("color", if (p.published) "var(--success)" else "var(--warning)")
                                                }
                                            }) { Text(if (p.published) s.adminStatusPublished else s.adminStatusDraft) }

                                            Span(attrs = {
                                                classes("font-mono")
                                                style { fontSize(0.72.cssRem); property("color", "var(--accent-secondary)") }
                                            }) { Text("i18n: ${p.translatedLangs.size}/8") }
                                        }
                                        Div(attrs = { style { fontWeight(600); fontSize(0.93.cssRem) } }) { Text(p.title) }
                                    }
                                }
                            }
                        }
                    }

                    // RIGHT PANEL
                    Div(attrs = {
                        classes("glass-card", "col-span-8")
                        style { padding(28.px) }
                    }) {
                        Div(attrs = {
                            style {
                                display(DisplayStyle.Flex)
                                justifyContent(JustifyContent.SpaceBetween)
                                alignItems(AlignItems.Center)
                                marginBottom(20.px)
                                flexWrap(FlexWrap.Wrap)
                                gap(12.px)
                            }
                        }) {
                            H2(attrs = {
                                classes("font-display")
                                style { margin(0.px); fontSize(1.3.cssRem) }
                            }) {
                                Text(if (editingId == null) s.adminCreateHeading else "${s.adminEditHeadingPrefix}$editingId")
                            }
                            Button(attrs = {
                                classes("btn-secondary")
                                attr("type", "button")
                                onClick {
                                    val q = quillInstance
                                    if (q != null) contentHtml = q.root.innerHTML as String
                                    showPreview = !showPreview
                                }
                            }) { Text(if (showPreview) s.adminPreviewHide else s.adminPreviewShow) }
                        }

                        FormField(s.adminLabelTitle) {
                            Input(type = InputType.Text, attrs = {
                                classes("input-field")
                                placeholder(s.adminPlaceholderTitle)
                                value(title)
                                onInput { title = it.value }
                            })
                        }

                        Div(attrs = { classes("bento-grid"); style { marginBottom(16.px) } }) {
                            Div(attrs = { classes("col-span-6") }) {
                                FormField(s.adminLabelSlug) {
                                    Input(type = InputType.Text, attrs = {
                                        classes("input-field", "font-mono")
                                        placeholder("my-tech-article")
                                        value(slug)
                                        onInput { slug = it.value }
                                    })
                                }
                            }
                            Div(attrs = { classes("col-span-6") }) {
                                FormField(s.adminLabelTags) {
                                    Input(type = InputType.Text, attrs = {
                                        classes("input-field")
                                        placeholder("Kotlin, Android, Architecture")
                                        value(tagsText)
                                        onInput { tagsText = it.value }
                                    })
                                }
                            }
                        }

                        FormField(s.adminLabelExcerpt) {
                            TextArea(attrs = {
                                classes("input-field")
                                attr("rows", "2")
                                placeholder(s.adminPlaceholderExcerpt)
                                value(excerpt)
                                onInput { excerpt = it.value }
                            })
                        }

                        Div(attrs = { classes("bento-grid"); style { marginBottom(16.px) } }) {
                            Div(attrs = { classes("col-span-6") }) {
                                FormField(s.adminLabelCover) {
                                    Input(type = InputType.Url, attrs = {
                                        classes("input-field")
                                        placeholder("https://...")
                                        value(coverImageUrl)
                                        onInput { coverImageUrl = it.value }
                                    })
                                }
                            }
                            Div(attrs = { classes("col-span-6") }) {
                                FormField(s.adminLabelSeo) {
                                    Input(type = InputType.Text, attrs = {
                                        classes("input-field")
                                        placeholder(s.adminPlaceholderSeo)
                                        value(seoDescription)
                                        onInput { seoDescription = it.value }
                                    })
                                }
                            }
                        }

                        Div(attrs = { style { marginBottom(20.px) } }) {
                            Label(attrs = {
                                style {
                                    display(DisplayStyle.Block)
                                    fontSize(0.86.cssRem)
                                    fontWeight(600)
                                    property("color", "var(--text-secondary)")
                                    marginBottom(8.px)
                                }
                            }) { Text(s.adminLabelContent) }

                            if (showPreview) {
                                Div(attrs = {
                                    classes("prose")
                                    style {
                                        padding(24.px)
                                        borderRadius(14.px)
                                        property("background", "var(--bg-elevated)")
                                        property("border", "1px solid var(--glass-border-strong)")
                                        minHeight(320.px)
                                    }
                                    ref { el ->
                                        el.innerHTML = contentHtml
                                        onDispose {}
                                    }
                                })
                            } else {
                                Div(attrs = {
                                    id("quill-editor-host")
                                    ref { el ->
                                        loadQuillAndInit(el, contentHtml, s.adminEditorPlaceholder, { q ->
                                            quillInstance = q
                                        }) { updatedHtml ->
                                            contentHtml = updatedHtml
                                        }
                                        onDispose { quillInstance = null }
                                    }
                                })
                            }
                        }

                        Div(attrs = {
                            style {
                                display(DisplayStyle.Flex)
                                justifyContent(JustifyContent.SpaceBetween)
                                alignItems(AlignItems.Center)
                                flexWrap(FlexWrap.Wrap)
                                gap(14.px)
                                paddingTop(16.px)
                                property("border-top", "1px solid var(--glass-border)")
                            }
                        }) {
                            Label(attrs = {
                                style {
                                    display(DisplayStyle.Flex)
                                    alignItems(AlignItems.Center)
                                    gap(10.px)
                                    cursor("pointer")
                                    fontWeight(600)
                                }
                            }) {
                                Input(type = InputType.Checkbox, attrs = {
                                    checked(published)
                                    onInput { published = it.value }
                                })
                                Text(if (published) s.adminPublishedLabel else s.adminDraftLabel)
                            }

                            Div(attrs = { style { display(DisplayStyle.Flex); gap(10.px); flexWrap(FlexWrap.Wrap) } }) {
                                if (editingId != null) {
                                    Button(attrs = {
                                        classes("btn-secondary")
                                        attr("type", "button")
                                        if (saving) attr("disabled", "true")
                                        onClick {
                                            val targetId = editingId ?: return@onClick
                                            if (saving) return@onClick
                                            saving = true
                                            busyPostAction = "retranslate"
                                            scope.launch {
                                                runCatching { BlogClient.retranslatePost(targetId) }
                                                    .onSuccess { updated ->
                                                        isError = false
                                                        statusMsg = "${s.adminRetranslatedMsg} (${updated.translatedLangs.size}/8)"
                                                        reloadPosts()
                                                    }
                                                    .onFailure {
                                                        isError = true
                                                        statusMsg = "Error: ${it.message}"
                                                    }
                                                saving = false
                                                busyPostAction = null
                                            }
                                        }
                                    }) {
                                        if (busyPostAction == "retranslate") Span(attrs = { classes("btn-spinner") })
                                        Text(if (busyPostAction == "retranslate") s.homeCmsProcessing else s.adminRetranslateBtn)
                                    }

                                    Button(attrs = {
                                        classes("btn-danger")
                                        attr("type", "button")
                                        if (saving) attr("disabled", "true")
                                        onClick {
                                            val targetId = editingId ?: return@onClick
                                            if (saving) return@onClick
                                            if (window.confirm(s.adminDeleteConfirm)) {
                                                saving = true
                                                busyPostAction = "delete"
                                                scope.launch {
                                                    runCatching { BlogClient.deletePost(targetId) }
                                                        .onSuccess {
                                                            isError = false
                                                            statusMsg = s.adminDeletedMsg
                                                            resetForm()
                                                            reloadPosts()
                                                        }
                                                        .onFailure {
                                                            isError = true
                                                            statusMsg = "Error: ${it.message}"
                                                        }
                                                    saving = false
                                                    busyPostAction = null
                                                }
                                            }
                                        }
                                    }) {
                                        if (busyPostAction == "delete") Span(attrs = { classes("btn-spinner") })
                                        Text(if (busyPostAction == "delete") s.homeCmsProcessing else s.adminDeleteBtn)
                                    }
                                }

                                Button(attrs = {
                                    classes("btn-primary")
                                    attr("type", "button")
                                    if (saving) attr("disabled", "true")
                                    onClick {
                                        if (saving) return@onClick
                                        val currentHtml = (quillInstance?.root?.innerHTML as? String) ?: contentHtml
                                        if (title.isBlank()) {
                                            isError = true
                                            statusMsg = s.adminTitleRequired
                                            return@onClick
                                        }
                                        saving = true
                                        busyPostAction = "save"
                                        statusMsg = null
                                        scope.launch {
                                            val req = BlogPostRequest(
                                                title = title,
                                                slug = slug,
                                                excerpt = excerpt,
                                                contentHtml = currentHtml,
                                                coverImageUrl = coverImageUrl,
                                                tags = tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                                seoDescription = seoDescription,
                                                published = published
                                            )
                                            val result = runCatching {
                                                val id = editingId
                                                if (id == null) BlogClient.createPost(req) else BlogClient.updatePost(id, req)
                                            }
                                            result.onSuccess { saved ->
                                                isError = false
                                                statusMsg = if (editingId == null) {
                                                    "${s.adminSavedMsg}${saved.slug} (${saved.translatedLangs.size}/8)"
                                                } else {
                                                    "${s.adminUpdatedMsg} (${saved.translatedLangs.size}/8)"
                                                }
                                                selectPost(saved)
                                                reloadPosts()
                                            }.onFailure {
                                                isError = true
                                                statusMsg = "Error: ${it.message}"
                                            }
                                            saving = false
                                            busyPostAction = null
                                        }
                                    }
                                }) {
                                    if (busyPostAction == "save") Span(attrs = { classes("btn-spinner") })
                                    Text(if (busyPostAction == "save") s.adminSavingBtn else if (editingId == null) s.adminPublishBtn else s.adminSaveBtn)
                                }
                            }
                        }
                    }
                }

                AdminCommentsSection(
                    comments = comments,
                    loading = loadingComments,
                    filter = commentFilter,
                    busyCommentKey = busyCommentKey,
                    onFilterChange = { commentFilter = it },
                    onToggleVisibility = { c ->
                        val key = "vis_${c.id}"
                        if (busyCommentKey != null) return@AdminCommentsSection
                        busyCommentKey = key
                        scope.launch {
                            runCatching { BlogClient.updateCommentVisibility(c.id, !c.visible) }
                                .onSuccess { updated ->
                                    comments = comments.map { if (it.id == updated.id) updated else it }
                                    isError = false
                                    statusMsg = s.adminCommentVisibilityUpdated
                                }
                                .onFailure { err ->
                                    isError = true
                                    statusMsg = err.message
                                }
                            busyCommentKey = null
                        }
                    },
                    onDelete = { c ->
                        val key = "del_${c.id}"
                        if (busyCommentKey != null) return@AdminCommentsSection
                        busyCommentKey = key
                        scope.launch {
                            runCatching { BlogClient.deleteComment(c.id) }
                                .onSuccess {
                                    comments = comments.filterNot { it.id == c.id }
                                    isError = false
                                    statusMsg = s.adminCommentDeleted
                                }
                                .onFailure { err ->
                                    isError = true
                                    statusMsg = err.message
                                }
                            busyCommentKey = null
                        }
                    },
                    s = s
                )
                }
            }
        }
    }
}

@Composable
private fun AdminCommentsSection(
    comments: List<BlogComment>,
    loading: Boolean,
    filter: String,
    busyCommentKey: String?,
    onFilterChange: (String) -> Unit,
    onToggleVisibility: (BlogComment) -> Unit,
    onDelete: (BlogComment) -> Unit,
    s: AppStrings
) {
    val filtered = when (filter) {
        "visible" -> comments.filter { it.visible }
        "hidden" -> comments.filter { !it.visible }
        else -> comments
    }

    Div(attrs = {
        classes("glass-card")
        style { padding(28.px); marginTop(28.px) }
    }) {
        Div(attrs = {
            style {
                display(DisplayStyle.Flex)
                justifyContent(JustifyContent.SpaceBetween)
                alignItems(AlignItems.Center)
                flexWrap(FlexWrap.Wrap)
                gap(12.px)
                marginBottom(20.px)
            }
        }) {
            H2(attrs = {
                classes("font-display")
                style { margin(0.px); fontSize(1.3.cssRem) }
            }) { Text("${s.adminCommentsHeading} (${comments.size})") }

            Div(attrs = { style { display(DisplayStyle.Flex); gap(8.px); flexWrap(FlexWrap.Wrap) } }) {
                listOf(
                    "all" to s.adminCommentFilterAll,
                    "visible" to s.adminCommentFilterVisible,
                    "hidden" to s.adminCommentFilterHidden
                ).forEach { (key, label) ->
                    val active = filter == key
                    Button(attrs = {
                        classes(if (active) "btn-primary" else "btn-secondary")
                        attr("type", "button")
                        style { padding(7.px, 14.px); fontSize(0.84.cssRem); borderRadius(999.px) }
                        onClick { onFilterChange(key) }
                    }) { Text(label) }
                }
            }
        }

        if (loading) {
            P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.adminLoading) }
        } else if (filtered.isEmpty()) {
            P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.adminCommentsEmpty) }
        } else {
            Div(attrs = { style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(12.px) } }) {
                filtered.forEach { c ->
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
                                flexWrap(FlexWrap.Wrap)
                                gap(10.px)
                                marginBottom(8.px)
                            }
                        }) {
                            Div(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(10.px); flexWrap(FlexWrap.Wrap) } }) {
                                Span(attrs = {
                                    style {
                                        fontSize(0.72.cssRem)
                                        fontWeight(700)
                                        padding(2.px, 9.px)
                                        borderRadius(999.px)
                                        property("background", if (c.visible) "rgba(16,185,129,0.16)" else "rgba(245,158,11,0.16)")
                                        property("color", if (c.visible) "var(--success)" else "var(--warning)")
                                    }
                                }) { Text(if (c.visible) s.adminCommentVisible else s.adminCommentHidden) }

                                Span(attrs = { style { fontWeight(700); fontSize(0.94.cssRem) } }) { Text(c.authorName) }
                                if (c.postTitle.isNotBlank()) {
                                    Span(attrs = {
                                        style { fontSize(0.82.cssRem); property("color", "var(--accent-secondary)") }
                                    }) { Text("· ${c.postTitle}") }
                                }
                                Span(attrs = {
                                    classes("font-mono")
                                    style { fontSize(0.76.cssRem); property("color", "var(--text-muted)") }
                                }) { Text(c.createdAt.take(10)) }
                            }

                            Div(attrs = { style { display(DisplayStyle.Flex); gap(8.px) } }) {
                                val visKey = "vis_${c.id}"
                                val delKey = "del_${c.id}"
                                Button(attrs = {
                                    classes("btn-secondary")
                                    attr("type", "button")
                                    if (busyCommentKey != null) attr("disabled", "true")
                                    style { padding(6.px, 12.px); fontSize(0.82.cssRem) }
                                    onClick { onToggleVisibility(c) }
                                }) {
                                    if (busyCommentKey == visKey) Span(attrs = { classes("btn-spinner") })
                                    Text(if (busyCommentKey == visKey) s.homeCmsProcessing else if (c.visible) s.adminCommentHideBtn else s.adminCommentShowBtn)
                                }

                                Button(attrs = {
                                    classes("btn-danger")
                                    attr("type", "button")
                                    if (busyCommentKey != null) attr("disabled", "true")
                                    style { padding(6.px, 12.px); fontSize(0.82.cssRem) }
                                    onClick { onDelete(c) }
                                }) {
                                    if (busyCommentKey == delKey) Span(attrs = { classes("btn-spinner") })
                                    Text(if (busyCommentKey == delKey) s.homeCmsProcessing else s.adminCommentDeleteBtn)
                                }
                            }
                        }

                        P(attrs = {
                            style {
                                margin(0.px)
                                property("color", "var(--text-secondary)")
                                property("white-space", "pre-wrap")
                                fontSize(0.92.cssRem)
                                property("line-height", "1.55")
                            }
                        }) { Text(c.content) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormField(label: String, content: @Composable () -> Unit) {
    Div(attrs = { style { marginBottom(16.px) } }) {
        Label(attrs = {
            style {
                display(DisplayStyle.Block)
                fontSize(0.86.cssRem)
                fontWeight(600)
                property("color", "var(--text-secondary)")
                marginBottom(6.px)
            }
        }) { Text(label) }
        content()
    }
}

private fun loadQuillAndInit(
    hostElement: org.w3c.dom.HTMLElement,
    initialHtml: String,
    placeholderText: String,
    onReady: (dynamic) -> Unit,
    onChange: (String) -> Unit
) {
    if (document.getElementById("quill-css") == null) {
        val link = document.createElement("link")
        link.id = "quill-css"
        link.setAttribute("rel", "stylesheet")
        link.setAttribute("href", "https://cdn.jsdelivr.net/npm/quill@2.0.3/dist/quill.snow.css")
        document.head?.appendChild(link)
    }

    if (js("typeof window.Quill !== 'undefined'") as Boolean) {
        onReady(initQuillEditor(hostElement, initialHtml, placeholderText, onChange))
        return
    }

    val existingScript = document.getElementById("quill-js")
    if (existingScript != null) {
        existingScript.addEventListener("load", {
            onReady(initQuillEditor(hostElement, initialHtml, placeholderText, onChange))
        })
        return
    }

    val script = document.createElement("script")
    script.id = "quill-js"
    script.setAttribute("src", "https://cdn.jsdelivr.net/npm/quill@2.0.3/dist/quill.js")
    script.addEventListener("load", {
        onReady(initQuillEditor(hostElement, initialHtml, placeholderText, onChange))
    })
    document.head?.appendChild(script)
}

private fun initQuillEditor(
    hostElement: org.w3c.dom.HTMLElement,
    initialHtml: String,
    placeholderText: String,
    onChange: (String) -> Unit
): dynamic {
    hostElement.innerHTML = ""
    val editorDiv = document.createElement("div")
    hostElement.appendChild(editorDiv)

    val toolbarOptions = arrayOf(
        arrayOf(js("{ header: [1, 2, 3, false] }")),
        arrayOf("bold", "italic", "underline", "strike"),
        arrayOf("blockquote", "code-block"),
        arrayOf(js("{ list: 'ordered' }"), js("{ list: 'bullet' }")),
        arrayOf("link", "image"),
        arrayOf("clean")
    )
    val options = js("{}")
    options.theme = "snow"
    options.placeholder = placeholderText
    options.modules = js("{}")
    options.modules.toolbar = toolbarOptions

    val quillCtor = js("window.Quill")
    if (quillCtor == undefined) return null

    val q = js("new quillCtor(editorDiv, options)")
    q.root.innerHTML = initialHtml
    q.on("text-change") {
        onChange(q.root.innerHTML as String)
    }
    return q
}
