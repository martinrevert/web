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
import ar.com.martinrevert.web.model.BlogTranslationJobStatus
import ar.com.martinrevert.web.model.MediaAsset
import com.varabyte.kobweb.core.Page
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.accept
import org.jetbrains.compose.web.attributes.placeholder
import org.jetbrains.compose.web.css.*
import org.jetbrains.compose.web.dom.*
import org.w3c.dom.HTMLInputElement
import org.w3c.files.File
import org.w3c.files.get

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
    var splitView by remember { mutableStateOf(false) }
    var zenMode by remember { mutableStateOf(false) }
    var isDirty by remember { mutableStateOf(false) }
    var showMediaModal by remember { mutableStateOf(false) }
    var mediaAssets by remember { mutableStateOf<List<MediaAsset>>(emptyList()) }
    var mediaLoading by remember { mutableStateOf(false) }
    var mediaUploading by remember { mutableStateOf(false) }
    var localDraftBanner by remember { mutableStateOf<String?>(null) }
    var translationJob by remember { mutableStateOf<BlogTranslationJobStatus?>(null) }
    var editorInstance by remember { mutableStateOf<dynamic>(null) }
    var previewHostEl by remember { mutableStateOf<org.w3c.dom.HTMLElement?>(null) }

    val draftStorageKey = "mr_blog_unsaved_draft"

    fun setEditorContent(html: String) {
        contentHtml = html
        val ed = editorInstance
        if (ed != null) ed.setHtml(html)
    }

    fun getCurrentEditorHtml(): String {
        val ed = editorInstance
        return if (ed != null) (ed.getHtml() as? String) ?: contentHtml else contentHtml
    }

    fun clearLocalDraft() {
        runCatching { window.localStorage.removeItem(draftStorageKey) }
        localDraftBanner = null
        isDirty = false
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
        setEditorContent("")
        showPreview = false
        splitView = false
        zenMode = false
        clearLocalDraft()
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
        setEditorContent(p.contentHtml)
        showPreview = false
        statusMsg = null
        clearLocalDraft()
    }

    suspend fun reloadMedia() {
        mediaLoading = true
        runCatching { BlogClient.fetchMedia() }
            .onSuccess { mediaAssets = it }
            .onFailure {
                isError = true
                statusMsg = "Media error: ${it.message}"
            }
        mediaLoading = false
    }

    fun uploadFileAndMaybeInsert(file: File, insertIntoEditor: Boolean) {
        if (mediaUploading) return
        mediaUploading = true
        scope.launch {
            runCatching { BlogClient.uploadMedia(file) }
                .onSuccess { asset ->
                    mediaAssets = listOf(asset) + mediaAssets
                    isError = false
                    statusMsg = "S3: ${asset.originalName}"
                    if (insertIntoEditor) {
                        val inserted = insertMediaAssetIntoEditor(
                            editorInstance = editorInstance,
                            asset = asset,
                            currentHtml = getCurrentEditorHtml(),
                            onUpdateHtml = { updated ->
                                contentHtml = updated
                                isDirty = true
                            }
                        )
                        if (inserted) {
                            statusMsg = "S3: ${asset.originalName}"
                        }
                    }
                }
                .onFailure {
                    isError = true
                    statusMsg = "Upload error: ${it.message}"
                }
            mediaUploading = false
        }
    }

    suspend fun reloadPosts() {
        loading = true
        runCatching { BlogClient.fetchPosts(includeDrafts = true) }
            .onSuccess { posts = it }
            .onFailure {
                if (it is CancellationException) throw it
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
                if (it is CancellationException) throw it
                isError = true
                statusMsg = "${s.blogErrorPrefix}${it.message}"
            }
        loadingComments = false
    }

    LaunchedEffect(Unit) {
        reloadPosts()
        reloadComments()
        val savedDraft = runCatching { window.localStorage.getItem(draftStorageKey) }.getOrNull()
        if (!savedDraft.isNullOrBlank()) {
            localDraftBanner = savedDraft
        }
    }

    LaunchedEffect(contentHtml, previewHostEl, showPreview, splitView) {
        val host = previewHostEl
        if (host != null && (showPreview || splitView)) {
            host.innerHTML = contentHtml
            ensureAdminReaderLoaded {
                val opts = js("{}")
                opts.copyLabel = s.blogCopyCode
                opts.copiedLabel = s.blogCopiedCode
                opts.lightbox = false
                opts.highlight = true
                js("window.BlogReader && window.BlogReader.enhance(host, opts)")
            }
        }
    }

    LaunchedEffect(isDirty, contentHtml, title) {
        if (isDirty && (title.isNotBlank() || contentHtml.isNotBlank())) {
            runCatching { window.localStorage.setItem(draftStorageKey, contentHtml) }
        }
    }

    DisposableEffect(isDirty) {
        val handler: (org.w3c.dom.events.Event) -> Unit = { e ->
            if (isDirty) {
                e.preventDefault()
                js("e.returnValue = ''")
            }
        }
        window.addEventListener("beforeunload", handler)
        onDispose { window.removeEventListener("beforeunload", handler) }
    }

    DisposableEffect(translationJob?.postId, translationJob?.status) {
        val job = translationJob
        if (job == null || job.status != "RUNNING" || job.postId <= 0) {
            return@DisposableEffect onDispose {}
        }
        val es = openTranslationEventSource(
            postId = job.postId,
            onEvent = { jsonPayload ->
                runCatching { BlogClient.decodeTranslationStatus(jsonPayload) }
                    .onSuccess { updated ->
                        if (updated.status != "RUNNING") {
                            if (updated.status == "DONE") {
                                isError = false
                                statusMsg = "${s.adminRetranslatedMsg} (${updated.translatedCount}/8 · ${updated.elapsedSeconds}s)"
                                scope.launch { reloadPosts() }
                            } else if (updated.status == "ERROR") {
                                isError = true
                                statusMsg = updated.message.ifBlank { s.homeCmsTranslationErrorPrefix }
                            }
                            translationJob = updated
                        } else {
                            translationJob = updated
                        }
                    }
            }
        )
        onDispose {
            runCatching { es.close() }
        }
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

                translationJob?.takeIf { it.status == "RUNNING" }?.let { job ->
                    Div(attrs = {
                        classes("glass-card")
                        style {
                            padding(14.px, 18.px)
                            marginBottom(20.px)
                            property("border-color", "var(--accent-primary)")
                        }
                    }) {
                        Div(attrs = {
                            style {
                                display(DisplayStyle.Flex)
                                alignItems(AlignItems.Center)
                                justifyContent(JustifyContent.SpaceBetween)
                                gap(12.px)
                                flexWrap(FlexWrap.Wrap)
                            }
                        }) {
                            Div(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(10.px) } }) {
                                Span(attrs = { classes("btn-spinner") })
                                Span(attrs = { style { fontWeight(600); fontSize(0.92.cssRem) } }) {
                                    Text("${s.homeCmsTranslatingBg} (${job.elapsedSeconds}s)")
                                }
                            }
                            Span(attrs = {
                                classes("font-mono")
                                style { fontSize(0.78.cssRem); property("color", "var(--text-muted)") }
                            }) { Text("${job.translatedCount}/${job.totalCount}") }
                        }
                        Div(attrs = { classes("translation-progress-track") }) {
                            Div(attrs = { classes("translation-progress-fill", "is-running") })
                        }
                    }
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
                            Div(attrs = { style { display(DisplayStyle.Flex); gap(8.px); flexWrap(FlexWrap.Wrap) } }) {
                                Button(attrs = {
                                    classes("btn-secondary")
                                    attr("type", "button")
                                    onClick {
                                        showMediaModal = true
                                        scope.launch { reloadMedia() }
                                    }
                                }) { Text("☁ ${s.adminMediaLibrary}") }
                                Button(attrs = {
                                    classes(if (splitView) "btn-primary" else "btn-secondary")
                                    attr("type", "button")
                                    onClick {
                                        contentHtml = getCurrentEditorHtml()
                                        splitView = !splitView
                                        if (splitView) showPreview = false
                                    }
                                }) { Text(s.adminSplitView) }
                                Button(attrs = {
                                    classes(if (zenMode) "btn-primary" else "btn-secondary")
                                    attr("type", "button")
                                    onClick { zenMode = !zenMode }
                                }) { Text(if (zenMode) s.adminZenExit else s.adminZenMode) }
                                Button(attrs = {
                                    classes("btn-secondary")
                                    attr("type", "button")
                                    onClick {
                                        contentHtml = getCurrentEditorHtml()
                                        showPreview = !showPreview
                                        if (showPreview) splitView = false
                                    }
                                }) { Text(if (showPreview) s.adminPreviewHide else s.adminPreviewShow) }
                            }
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

                        if (localDraftBanner != null) {
                            Div(attrs = {
                                style {
                                    display(DisplayStyle.Flex)
                                    justifyContent(JustifyContent.SpaceBetween)
                                    alignItems(AlignItems.Center)
                                    gap(12.px)
                                    flexWrap(FlexWrap.Wrap)
                                    padding(12.px, 16.px)
                                    marginBottom(16.px)
                                    borderRadius(12.px)
                                    property("background", "rgba(245,158,11,0.14)")
                                    property("border", "1px solid var(--warning)")
                                }
                            }) {
                                Span(attrs = { style { fontSize(0.88.cssRem); fontWeight(600) } }) { Text(s.adminUnsavedDraftFound) }
                                Div(attrs = { style { display(DisplayStyle.Flex); gap(8.px) } }) {
                                    Button(attrs = {
                                        classes("btn-primary")
                                        attr("type", "button")
                                        style { padding(6.px, 12.px); fontSize(0.8.cssRem) }
                                        onClick {
                                            setEditorContent(localDraftBanner ?: "")
                                            localDraftBanner = null
                                            isDirty = true
                                        }
                                    }) { Text(s.adminRestoreDraft) }
                                    Button(attrs = {
                                        classes("btn-secondary")
                                        attr("type", "button")
                                        style { padding(6.px, 12.px); fontSize(0.8.cssRem) }
                                        onClick { clearLocalDraft() }
                                    }) { Text(s.adminDiscardDraft) }
                                }
                            }
                        }

                        Div(attrs = {
                            if (zenMode) classes("editor-zen-overlay")
                            style { marginBottom(20.px) }
                        }) {
                            Div(attrs = {
                                style {
                                    display(DisplayStyle.Flex)
                                    justifyContent(JustifyContent.SpaceBetween)
                                    alignItems(AlignItems.Center)
                                    marginBottom(8.px)
                                }
                            }) {
                                Label(attrs = {
                                    style {
                                        display(DisplayStyle.Block)
                                        fontSize(0.86.cssRem)
                                        fontWeight(600)
                                        property("color", "var(--text-secondary)")
                                    }
                                }) { Text(s.adminLabelContent) }
                                if (zenMode) {
                                    Button(attrs = {
                                        classes("btn-secondary")
                                        attr("type", "button")
                                        style { padding(6.px, 12.px); fontSize(0.82.cssRem) }
                                        onClick { zenMode = false }
                                    }) { Text(s.adminZenExit) }
                                }
                            }

                            if (showPreview && !splitView) {
                                Div(attrs = {
                                    classes("prose")
                                    style {
                                        padding(24.px)
                                        borderRadius(14.px)
                                        property("background", "var(--bg-elevated)")
                                        property("border", "1px solid var(--glass-border-strong)")
                                        minHeight(360.px)
                                    }
                                    ref { el ->
                                        previewHostEl = el
                                        onDispose { previewHostEl = null }
                                    }
                                })
                            } else {
                                Div(attrs = {
                                    if (splitView) classes("editor-split-grid")
                                }) {
                                    Div(attrs = {
                                        id("tiptap-editor-host")
                                        ref { el ->
                                            loadTipTapAndInit(
                                                hostElement = el,
                                                initialHtml = contentHtml,
                                                placeholderText = s.adminEditorPlaceholder,
                                                onReady = { ed -> editorInstance = ed },
                                                onChange = { updatedHtml ->
                                                    contentHtml = updatedHtml
                                                    isDirty = true
                                                },
                                                onUploadFile = { file -> uploadFileAndMaybeInsert(file, insertIntoEditor = true) },
                                                onOpenMediaLibrary = {
                                                    showMediaModal = true
                                                    scope.launch { reloadMedia() }
                                                }
                                            )
                                            onDispose {
                                                editorInstance?.destroy()
                                                editorInstance = null
                                            }
                                        }
                                    })

                                    if (splitView) {
                                        Div(attrs = {
                                            classes("prose")
                                            style {
                                                padding(24.px)
                                                borderRadius(14.px)
                                                property("background", "var(--bg-elevated)")
                                                property("border", "1px solid var(--glass-border-strong)")
                                                minHeight(360.px)
                                            }
                                            ref { el ->
                                                previewHostEl = el
                                                onDispose { previewHostEl = null }
                                            }
                                        })
                                    }
                                }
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
                                                    .onSuccess { res ->
                                                        val updated = res.post
                                                        isError = false
                                                        if (res.translationStatus == "queued") {
                                                            translationJob = BlogTranslationJobStatus(
                                                                postId = updated.id,
                                                                status = "RUNNING",
                                                                message = s.homeCmsTranslatingBg,
                                                                translatedCount = updated.translatedLangs.size,
                                                                totalCount = 8,
                                                                elapsedSeconds = 0
                                                            )
                                                            statusMsg = s.homeCmsTranslatingBg
                                                        } else {
                                                            statusMsg = "${s.adminRetranslatedMsg} (${updated.translatedLangs.size}/8)"
                                                            reloadPosts()
                                                        }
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

                                val savePostAction: (Boolean) -> Unit = { shouldTranslate ->
                                    if (!saving) {
                                        val currentHtml = getCurrentEditorHtml()
                                        if (title.isBlank()) {
                                            isError = true
                                            statusMsg = s.adminTitleRequired
                                        } else {
                                            saving = true
                                            busyPostAction = if (shouldTranslate) "save_translate" else "save_only"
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
                                                val wasNew = editingId == null
                                                val result = runCatching {
                                                    val id = editingId
                                                    if (id == null) BlogClient.createPost(req, translate = shouldTranslate)
                                                    else BlogClient.updatePost(id, req, translate = shouldTranslate)
                                                }
                                                result.onSuccess { res ->
                                                    val saved = res.post
                                                    isError = false
                                                    statusMsg = when {
                                                        res.translationStatus == "queued" -> {
                                                            translationJob = BlogTranslationJobStatus(
                                                                postId = saved.id,
                                                                status = "RUNNING",
                                                                message = s.homeCmsTranslatingBg,
                                                                translatedCount = saved.translatedLangs.size,
                                                                totalCount = 8,
                                                                elapsedSeconds = 0
                                                            )
                                                            s.homeCmsTranslatingBg
                                                        }
                                                        res.translationStatus == "unchanged" -> s.adminSavedNoTextChangeMsg
                                                        res.translationStatus == "skipped" -> if (wasNew) "${s.adminSavedMsg}${saved.slug}" else s.adminUpdatedMsg
                                                        wasNew -> "${s.adminSavedMsg}${saved.slug} (${saved.translatedLangs.size}/8)"
                                                        else -> "${s.adminUpdatedMsg} (${saved.translatedLangs.size}/8)"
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
                                    }
                                }

                                Button(attrs = {
                                    classes("btn-secondary")
                                    attr("type", "button")
                                    if (saving) attr("disabled", "true")
                                    onClick { savePostAction(false) }
                                }) {
                                    if (busyPostAction == "save_only") Span(attrs = { classes("btn-spinner") })
                                    Text(if (busyPostAction == "save_only") s.adminSavingBtn else s.adminSaveNoTranslateBtn)
                                }

                                Button(attrs = {
                                    classes("btn-primary")
                                    attr("type", "button")
                                    if (saving) attr("disabled", "true")
                                    onClick { savePostAction(true) }
                                }) {
                                    if (busyPostAction == "save_translate") Span(attrs = { classes("btn-spinner") })
                                    Text(if (busyPostAction == "save_translate") s.adminSavingBtn else s.adminSaveAndTranslateBtn)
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

                if (showMediaModal) {
                    MediaLibraryModal(
                        assets = mediaAssets,
                        loading = mediaLoading,
                        uploading = mediaUploading,
                        s = s,
                        onClose = { showMediaModal = false },
                        onUpload = { file -> uploadFileAndMaybeInsert(file, insertIntoEditor = false) },
                        onInsert = { asset ->
                            val wasNull = editorInstance == null
                            insertMediaAssetIntoEditor(
                                editorInstance = editorInstance,
                                asset = asset,
                                currentHtml = getCurrentEditorHtml(),
                                onUpdateHtml = { updated ->
                                    contentHtml = updated
                                    isDirty = true
                                }
                            )
                            if (wasNull || showPreview) {
                                showPreview = false
                            }
                            isError = false
                            statusMsg = "${s.adminMediaInsert}: ${asset.originalName}"
                            showMediaModal = false
                        },
                        onSetCover = { asset ->
                            coverImageUrl = asset.url
                            isDirty = true
                            showMediaModal = false
                        },
                        onDelete = { asset ->
                            scope.launch {
                                runCatching { BlogClient.deleteMedia(asset.id) }
                                    .onSuccess {
                                        mediaAssets = mediaAssets.filterNot { it.id == asset.id }
                                    }
                                    .onFailure { err ->
                                        isError = true
                                        statusMsg = err.message
                                    }
                            }
                        }
                    )
                }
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

@Composable
private fun MediaLibraryModal(
    assets: List<MediaAsset>,
    loading: Boolean,
    uploading: Boolean,
    s: AppStrings,
    onClose: () -> Unit,
    onUpload: (File) -> Unit,
    onInsert: (MediaAsset) -> Unit,
    onSetCover: (MediaAsset) -> Unit,
    onDelete: (MediaAsset) -> Unit
) {
    Div(attrs = {
        style {
            position(Position.Fixed)
            top(0.px); left(0.px); right(0.px); bottom(0.px)
            property("z-index", "110")
            property("background", "rgba(2,6,23,0.8)")
            display(DisplayStyle.Flex)
            alignItems(AlignItems.Center)
            justifyContent(JustifyContent.Center)
            padding(20.px)
        }
        onClick { onClose() }
    }) {
        Div(attrs = {
            classes("glass-card")
            style {
                width(100.percent)
                maxWidth(900.px)
                maxHeight(85.vh)
                overflowY("auto")
                padding(24.px)
            }
            onClick { it.stopPropagation() }
        }) {
            Div(attrs = {
                style {
                    display(DisplayStyle.Flex)
                    justifyContent(JustifyContent.SpaceBetween)
                    alignItems(AlignItems.Center)
                    flexWrap(FlexWrap.Wrap)
                    gap(12.px)
                    marginBottom(18.px)
                }
            }) {
                H2(attrs = { classes("font-display"); style { margin(0.px); fontSize(1.25.cssRem) } }) {
                    Text("☁ ${s.adminMediaLibrary}")
                }
                Div(attrs = { style { display(DisplayStyle.Flex); gap(10.px); alignItems(AlignItems.Center) } }) {
                    Label(attrs = { classes("btn-primary"); style { cursor("pointer"); padding(8.px, 14.px); fontSize(0.84.cssRem) } }) {
                        Text(if (uploading) s.adminMediaUploading else "+ ${s.adminMediaUpload}")
                        Input(type = InputType.File, attrs = {
                            accept("image/png,image/jpeg,image/webp,image/gif,video/mp4,video/webm")
                            style { display(DisplayStyle.None) }
                            onChange { ev ->
                                val input = ev.target as? HTMLInputElement
                                val file = input?.files?.get(0)
                                if (file != null) onUpload(file)
                                input?.value = ""
                            }
                        })
                    }
                    Button(attrs = { classes("btn-secondary"); attr("type", "button"); onClick { onClose() } }) { Text("✕") }
                }
            }

            if (loading) {
                P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.adminLoading) }
            } else if (assets.isEmpty()) {
                P(attrs = { style { property("color", "var(--text-muted)") } }) { Text(s.adminMediaEmpty) }
            } else {
                Div(attrs = { classes("bento-grid") }) {
                    assets.forEach { asset ->
                        val isVideo = asset.contentType.startsWith("video/")
                        Div(attrs = {
                            classes("col-span-4")
                            style {
                                padding(10.px)
                                borderRadius(12.px)
                                property("background", "var(--bg-elevated)")
                                property("border", "1px solid var(--glass-border)")
                                display(DisplayStyle.Flex)
                                flexDirection(FlexDirection.Column)
                                gap(8.px)
                            }
                        }) {
                            if (isVideo) {
                                Video(attrs = {
                                    attr("src", asset.url)
                                    attr("preload", "metadata")
                                    style { width(100.percent); height(130.px); property("object-fit", "cover"); borderRadius(8.px) }
                                })
                            } else {
                                Img(src = asset.url, alt = asset.altText.ifBlank { asset.originalName }, attrs = {
                                    style { width(100.percent); height(130.px); property("object-fit", "cover"); borderRadius(8.px) }
                                })
                            }
                            Div(attrs = {
                                style { fontSize(0.76.cssRem); property("color", "var(--text-secondary)"); property("word-break", "break-all") }
                            }) { Text(asset.originalName) }
                            Div(attrs = { style { display(DisplayStyle.Flex); gap(6.px); flexWrap(FlexWrap.Wrap) } }) {
                                Button(attrs = {
                                    classes("btn-primary")
                                    attr("type", "button")
                                    style { padding(4.px, 9.px); fontSize(0.75.cssRem) }
                                    onClick { onInsert(asset) }
                                }) { Text(s.adminMediaInsert) }
                                if (!isVideo) {
                                    Button(attrs = {
                                        classes("btn-secondary")
                                        attr("type", "button")
                                        style { padding(4.px, 9.px); fontSize(0.75.cssRem) }
                                        onClick { onSetCover(asset) }
                                    }) { Text(s.adminMediaSetCover) }
                                }
                                Button(attrs = {
                                    classes("btn-danger")
                                    attr("type", "button")
                                    style { padding(4.px, 9.px); fontSize(0.75.cssRem) }
                                    onClick { onDelete(asset) }
                                }) { Text(s.adminMediaDelete) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openTranslationEventSource(
    postId: Long,
    onEvent: (String) -> Unit
): dynamic {
    val url = "/api/posts?action=translation_stream&id=$postId"
    val es = js("new EventSource(url)")
    es.addEventListener("translation") { ev: dynamic ->
        val data = ev.data as? String
        if (!data.isNullOrBlank()) {
            onEvent(data)
        }
    }
    return es
}

private fun buildMediaHtml(asset: MediaAsset): String {
    val safeAlt = asset.altText.ifBlank { asset.originalName }.replace("\"", "&quot;")
    return if (asset.contentType.startsWith("video/")) {
        """<div class="video-embed"><video controls preload="metadata" src="${asset.url}" title="$safeAlt"></video></div>"""
    } else {
        """<figure class="media-figure media-align-center w-100"><img src="${asset.url}" alt="$safeAlt" loading="lazy" decoding="async"></figure>"""
    }
}

private fun insertMediaAssetIntoEditor(
    editorInstance: dynamic,
    asset: MediaAsset,
    currentHtml: String,
    onUpdateHtml: (String) -> Unit
): Boolean {
    if (editorInstance != null) {
        val result = runCatching {
            editorInstance.insertMedia(toJsMediaAsset(asset)) as? Boolean == true
        }.getOrDefault(false)
        if (result) {
            val nextHtml = (editorInstance.getHtml() as? String) ?: currentHtml
            onUpdateHtml(nextHtml)
            return true
        }
    }
    val appended = currentHtml + buildMediaHtml(asset)
    onUpdateHtml(appended)
    if (editorInstance != null) {
        runCatching { editorInstance.setHtml(appended) }
    }
    return true
}

private fun toJsMediaAsset(asset: MediaAsset): dynamic {
    val obj = js("{}")
    obj.url = asset.url
    obj.contentType = asset.contentType
    obj.originalName = asset.originalName
    obj.altText = asset.altText
    return obj
}

private fun ensureAdminReaderLoaded(onReady: () -> Unit) {
    if (js("typeof window.BlogReader !== 'undefined'") as Boolean) {
        onReady()
        return
    }
    val existing = document.getElementById("blog-reader-js")
    if (existing != null) {
        existing.addEventListener("load", { onReady() })
        return
    }
    val script = document.createElement("script")
    script.id = "blog-reader-js"
    script.setAttribute("src", "/blog-reader.js")
    script.addEventListener("load", { onReady() })
    document.head?.appendChild(script)
}

private fun loadTipTapAndInit(
    hostElement: org.w3c.dom.HTMLElement,
    initialHtml: String,
    placeholderText: String,
    onReady: (dynamic) -> Unit,
    onChange: (String) -> Unit,
    onUploadFile: (File) -> Unit,
    onOpenMediaLibrary: () -> Unit
) {
    fun mountNow() {
        val opts = js("{}")
        opts.initialHtml = initialHtml
        opts.placeholder = placeholderText
        opts.onChange = { html: String -> onChange(html) }
        opts.onUploadFile = { file: File -> onUploadFile(file) }
        opts.onOpenMediaLibrary = { onOpenMediaLibrary() }
        val instance = js("window.BlogEditor && window.BlogEditor.mount(hostElement, opts)")
        if (instance != null && instance != undefined) {
            onReady(instance)
        }
    }

    if (js("typeof window.BlogEditor !== 'undefined'") as Boolean) {
        mountNow()
        return
    }

    val existingScript = document.getElementById("tiptap-editor-js")
    if (existingScript != null) {
        existingScript.addEventListener("load", { mountNow() })
        return
    }

    val script = document.createElement("script")
    script.id = "tiptap-editor-js"
    script.setAttribute("src", "/blog-editor.bundle.js")
    script.addEventListener("load", { mountNow() })
    document.head?.appendChild(script)
}
