package ar.com.martinrevert.web.components

import androidx.compose.runtime.*
import ar.com.martinrevert.web.api.BlogClient
import ar.com.martinrevert.web.api.HomeClient
import ar.com.martinrevert.web.i18n.AppStrings
import ar.com.martinrevert.web.model.*
import kotlinx.browser.window
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.css.*
import org.jetbrains.compose.web.dom.*

private const val SECTION_NAVBAR = "__navbar__"
private const val SECTION_FOOTER = "__footer__"
internal const val SECTION_BLOG_HEADER = "__blog_header__"

private val ALL_LANGS = listOf("es", "en", "de", "fr", "pt", "it", "zh", "ja")
private val COL_SPANS = listOf(3, 4, 5, 6, 7, 8, 9, 10, 12)

@Composable
fun HomeCmsEditor(
    s: AppStrings,
    initialSectionId: String = "hero",
    onStatus: (message: String, isError: Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var adminState by remember { mutableStateOf<HomeAdminStateResponse?>(null) }
    var draftConfig by remember { mutableStateOf(HomeConfigDefaults.defaultSpanish()) }
    var draftTranslations by remember { mutableStateOf<Map<String, HomePageConfig>>(emptyMap()) }
    var editingLang by remember { mutableStateOf("es") }
    var selectedSectionId by remember(initialSectionId) { mutableStateOf(initialSectionId) }
    var selectedCardId by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busyAction by remember { mutableStateOf<String?>(null) }
    val translationJob = adminState?.translationJob ?: HomeTranslationJobStatus()
    val isTranslating = translationJob.status == "RUNNING"
    val anyBusy = busyAction != null || isTranslating

    var showPreview by remember { mutableStateOf(false) }
    var previewLang by remember { mutableStateOf("es") }
    var previewMobile by remember { mutableStateOf(false) }
    var previewPosts by remember { mutableStateOf<List<BlogPost>>(emptyList()) }

    fun applyState(state: HomeAdminStateResponse) {
        adminState = state
        draftConfig = state.draft
        draftTranslations = state.draftTranslations
        if (selectedSectionId != SECTION_NAVBAR &&
            selectedSectionId != SECTION_FOOTER &&
            selectedSectionId != SECTION_BLOG_HEADER &&
            state.draft.sections.none { it.id == selectedSectionId }
        ) {
            selectedSectionId = state.draft.sections.firstOrNull()?.id ?: "hero"
        }
    }

    LaunchedEffect(Unit) {
        loading = true
        runCatching { HomeClient.fetchAdminState() }
            .onSuccess { applyState(it) }
            .onFailure { onStatus("${s.blogErrorPrefix}${it.message}", true) }
        runCatching { BlogClient.fetchPosts(includeDrafts = false, lang = "es") }
            .onSuccess { previewPosts = it.take(3) }
        loading = false
    }

    LaunchedEffect(isTranslating) {
        if (!isTranslating) return@LaunchedEffect
        while (true) {
            delay(3000)
            val refreshed = runCatching { HomeClient.fetchAdminState() }.getOrNull() ?: continue
            adminState = refreshed
            draftTranslations = refreshed.draftTranslations
            val job = refreshed.translationJob
            if (job.status == "DONE") {
                onStatus("${s.homeCmsPublishedMsg} (${job.translatedCount}/8)", false)
                break
            } else if (job.status == "ERROR") {
                onStatus("${s.homeCmsTranslationErrorPrefix}${job.message}", true)
                break
            }
        }
    }

    fun activeConfig(): HomePageConfig {
        return if (editingLang == "es") draftConfig else (draftTranslations[editingLang] ?: draftConfig)
    }

    fun updateActiveConfig(transform: (HomePageConfig) -> HomePageConfig) {
        if (editingLang == "es") {
            draftConfig = transform(draftConfig)
        } else {
            val base = draftTranslations[editingLang] ?: draftConfig
            draftTranslations = draftTranslations + (editingLang to transform(base))
        }
    }

    fun runAction(
        action: String,
        successMsg: String,
        config: HomePageConfig? = null,
        lang: String? = null,
        historyId: Long? = null,
        actionKey: String = action
    ) {
        if (anyBusy) return
        scope.launch {
            busyAction = actionKey
            runCatching {
                HomeClient.executeAction(
                    HomeActionRequest(
                        action = action,
                        config = config,
                        lang = lang,
                        historyId = historyId
                    )
                )
            }.onSuccess { res ->
                res.state?.let { applyState(it) }
                val job = res.state?.translationJob
                if (job?.status == "RUNNING") {
                    onStatus(job.message.ifBlank { s.homeCmsTranslatingBg }, false)
                } else if (job?.status == "DONE" && (action == "publish" || action == "retranslate")) {
                    onStatus("$successMsg (${job.message})", false)
                } else {
                    val warn = if (res.warnings.isNotEmpty()) " (${res.warnings.joinToString("; ")})" else ""
                    onStatus("$successMsg$warn", false)
                }
            }.onFailure {
                onStatus("${s.blogErrorPrefix}${it.message}", true)
            }
            busyAction = null
        }
    }

    if (loading) {
        Div(attrs = { classes("glass-card"); style { padding(28.px) } }) {
            P(attrs = { style { property("color", "var(--text-muted)"); margin(0.px) } }) { Text(s.adminLoading) }
        }
        return
    }

    // TOP ACTION BAR
    Div(attrs = {
        classes("glass-card")
        style {
            padding(18.px, 22.px)
            marginBottom(20.px)
            display(DisplayStyle.Flex)
            justifyContent(JustifyContent.SpaceBetween)
            alignItems(AlignItems.Center)
            flexWrap(FlexWrap.Wrap)
            gap(12.px)
        }
    }) {
        Div(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(10.px); flexWrap(FlexWrap.Wrap) } }) {
            Span(attrs = { classes("pill") }) {
                Text(if (editingLang == "es") "ES (Base)" else "i18n: ${editingLang.uppercase()}")
            }
            Span(attrs = {
                classes("font-mono")
                style { fontSize(0.8.cssRem); property("color", "var(--text-muted)") }
            }) {
                val langsCount = (adminState?.publishedLangs ?: listOf("es")).size
                Text("Published: $langsCount/8 langs")
            }
        }

        Div(attrs = { style { display(DisplayStyle.Flex); gap(10.px); flexWrap(FlexWrap.Wrap) } }) {
            Button(attrs = {
                classes("btn-secondary")
                attr("type", "button")
                onClick { showPreview = !showPreview }
            }) { Text(if (showPreview) s.adminPreviewHide else s.adminPreviewShow) }

            if (editingLang == "es") {
                Button(attrs = {
                    classes("btn-secondary")
                    attr("type", "button")
                    if (anyBusy) attr("disabled", "true")
                    onClick { runAction("save_draft", s.homeCmsDraftSavedMsg, config = draftConfig) }
                }) {
                    if (busyAction == "save_draft") Span(attrs = { classes("btn-spinner") })
                    Text(if (busyAction == "save_draft") s.homeCmsProcessing else s.homeCmsSaveDraft)
                }

                Button(attrs = {
                    classes("btn-secondary")
                    attr("type", "button")
                    if (anyBusy) attr("disabled", "true")
                    onClick { runAction("retranslate", s.homeCmsTranslatedMsg, config = draftConfig) }
                }) {
                    if (busyAction == "retranslate" || isTranslating) Span(attrs = { classes("btn-spinner") })
                    Text(if (busyAction == "retranslate" || isTranslating) s.homeCmsProcessing else s.homeCmsRetranslate)
                }

                Button(attrs = {
                    classes("btn-secondary")
                    attr("type", "button")
                    if (anyBusy) attr("disabled", "true")
                    onClick { runAction("publish_only", s.homeCmsPublishedOnlyMsg, config = draftConfig) }
                }) {
                    if (busyAction == "publish_only") Span(attrs = { classes("btn-spinner") })
                    Text(if (busyAction == "publish_only") s.homeCmsProcessing else s.homeCmsPublishOnly)
                }

                Button(attrs = {
                    classes("btn-primary")
                    attr("type", "button")
                    if (anyBusy) attr("disabled", "true")
                    onClick { runAction("publish", s.homeCmsPublishedMsg, config = draftConfig) }
                }) {
                    if (busyAction == "publish" || isTranslating) Span(attrs = { classes("btn-spinner") })
                    Text(if (busyAction == "publish" || isTranslating) s.homeCmsProcessing else s.homeCmsPublishTranslate)
                }
            } else {
                Button(attrs = {
                    classes("btn-primary")
                    attr("type", "button")
                    if (anyBusy) attr("disabled", "true")
                    onClick {
                        runAction(
                            "update_translation",
                            s.homeCmsTranslationSavedMsg,
                            config = activeConfig(),
                            lang = editingLang
                        )
                    }
                }) {
                    if (busyAction == "update_translation") Span(attrs = { classes("btn-spinner") })
                    Text(
                        if (busyAction == "update_translation") s.homeCmsProcessing
                        else "${s.homeCmsSaveTranslationBtn} (${editingLang.uppercase()})"
                    )
                }
            }
        }
    }

    if (isTranslating) {
        Div(attrs = {
            classes("glass-card")
            style {
                padding(14.px, 18.px)
                marginBottom(20.px)
                display(DisplayStyle.Flex)
                alignItems(AlignItems.Center)
                gap(12.px)
                property("border-color", "var(--accent-primary)")
            }
        }) {
            Span(attrs = { classes("btn-spinner") })
            Span(attrs = { style { fontWeight(600); fontSize(0.92.cssRem) } }) {
                Text(translationJob.message.ifBlank { s.homeCmsTranslatingBg })
            }
        }
    }

    if (showPreview) {
        Div(attrs = {
            classes("glass-card")
            style { padding(20.px); marginBottom(20.px) }
        }) {
            Div(attrs = {
                style {
                    display(DisplayStyle.Flex)
                    justifyContent(JustifyContent.SpaceBetween)
                    alignItems(AlignItems.Center)
                    flexWrap(FlexWrap.Wrap)
                    gap(10.px)
                    marginBottom(16.px)
                }
            }) {
                Div(attrs = { style { display(DisplayStyle.Flex); gap(6.px); flexWrap(FlexWrap.Wrap) } }) {
                    ALL_LANGS.forEach { lc ->
                        Button(attrs = {
                            classes(if (previewLang == lc) "btn-primary" else "btn-secondary")
                            attr("type", "button")
                            style { padding(6.px, 12.px); fontSize(0.82.cssRem) }
                            onClick { previewLang = lc }
                        }) { Text(lc.uppercase()) }
                    }
                }
                Div(attrs = { style { display(DisplayStyle.Flex); gap(6.px) } }) {
                    Button(attrs = {
                        classes(if (!previewMobile) "btn-primary" else "btn-secondary")
                        attr("type", "button")
                        style { padding(6.px, 12.px); fontSize(0.82.cssRem) }
                        onClick { previewMobile = false }
                    }) { Text(s.homeCmsPreviewDesktop) }
                    Button(attrs = {
                        classes(if (previewMobile) "btn-primary" else "btn-secondary")
                        attr("type", "button")
                        style { padding(6.px, 12.px); fontSize(0.82.cssRem) }
                        onClick { previewMobile = true }
                    }) { Text(s.homeCmsPreviewMobile) }
                }
            }

            val previewConfig = if (previewLang == "es") draftConfig else (draftTranslations[previewLang] ?: draftConfig)
            Div(attrs = {
                style {
                    property("border", "1px solid var(--glass-border-strong)")
                    borderRadius(18.px)
                    property("overflow", "hidden")
                    property("margin", "0 auto")
                    if (previewMobile) maxWidth(390.px) else width(100.percent)
                }
            }) {
                SiteHeader(previewConfig.navbar)
                if (selectedSectionId == SECTION_BLOG_HEADER) {
                    Section(attrs = { classes("section") }) {
                        Div(attrs = { classes("container") }) {
                            BlogHeaderRenderer(
                                previewConfig.blogHeader ?: HomeConfigDefaults.defaultBlogHeaderSpanish()
                            )
                        }
                    }
                } else {
                    HomeRenderer(
                        config = previewConfig,
                        recentPosts = previewPosts,
                        postsLoading = false,
                        s = s
                    )
                }
                SiteFooter(previewConfig.footer)
            }
        }
        return
    }

    Div(attrs = { classes("bento-grid") }) {
        // LEFT SIDEBAR: SECTIONS + TRANSLATIONS + HISTORY
        Aside(attrs = {
            classes("col-span-4")
            style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(20.px); property("align-self", "start") }
        }) {
            // 1. SECTIONS LIST
            Div(attrs = { classes("glass-card"); style { padding(20.px) } }) {
                H2(attrs = {
                    classes("font-display")
                    style { margin(0.px, 0.px, 14.px, 0.px); fontSize(1.1.cssRem) }
                }) { Text(s.homeCmsSectionsHeading) }

                val sortedSections = activeConfig().sections.sortedBy { it.order }
                val navCfg = activeConfig().navbar ?: HomeConfigDefaults.defaultNavbarSpanish()
                val footCfg = activeConfig().footer ?: HomeConfigDefaults.defaultFooterSpanish()
                val blogHeaderCfg = activeConfig().blogHeader ?: HomeConfigDefaults.defaultBlogHeaderSpanish()
                Div(attrs = { style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(8.px) } }) {
                    // NAVBAR ENTRY
                    ChromeSidebarItem(
                        title = "🧭 ${s.homeCmsNavbarTitle}",
                        visible = navCfg.visible,
                        selected = selectedSectionId == SECTION_NAVBAR,
                        canToggle = editingLang == "es",
                        s = s,
                        onSelect = { selectedSectionId = SECTION_NAVBAR },
                        onToggle = {
                            updateActiveConfig { cfg ->
                                val cur = cfg.navbar ?: HomeConfigDefaults.defaultNavbarSpanish()
                                cfg.copy(navbar = cur.copy(visible = !cur.visible))
                            }
                        }
                    )

                    sortedSections.forEachIndexed { idx, sec ->
                        val isSelected = selectedSectionId == sec.id
                        Div(attrs = {
                            style {
                                padding(12.px)
                                borderRadius(12.px)
                                property("background", if (isSelected) "var(--pill-bg)" else "var(--bg-elevated)")
                                property("border", if (isSelected) "1px solid var(--accent-primary)" else "1px solid var(--glass-border)")
                                display(DisplayStyle.Flex)
                                justifyContent(JustifyContent.SpaceBetween)
                                alignItems(AlignItems.Center)
                                gap(8.px)
                                cursor("pointer")
                            }
                            onClick {
                                selectedSectionId = sec.id
                                selectedCardId = sec.cards.firstOrNull()?.id
                            }
                        }) {
                            Div {
                                Div(attrs = { style { fontWeight(600); fontSize(0.92.cssRem) } }) {
                                    Text(sec.title.ifBlank { sec.type.name })
                                }
                                Span(attrs = {
                                    style {
                                        fontSize(0.72.cssRem)
                                        property("color", if (sec.visible) "var(--success)" else "var(--warning)")
                                    }
                                }) { Text(if (sec.visible) s.homeCmsVisibleLabel else s.homeCmsHiddenLabel) }
                            }

                            if (editingLang == "es") {
                                Div(attrs = { style { display(DisplayStyle.Flex); gap(4.px) } }) {
                                    SmallIconBtn("↑", disabled = idx == 0) {
                                        updateActiveConfig { cfg -> moveSection(cfg, sec.id, -1) }
                                    }
                                    SmallIconBtn("↓", disabled = idx == sortedSections.lastIndex) {
                                        updateActiveConfig { cfg -> moveSection(cfg, sec.id, +1) }
                                    }
                                    SmallIconBtn(if (sec.visible) "On" else "Off") {
                                        updateActiveConfig { cfg ->
                                            cfg.copy(sections = cfg.sections.map {
                                                if (it.id == sec.id) it.copy(visible = !it.visible) else it
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // FOOTER ENTRY
                    ChromeSidebarItem(
                        title = "🦶 ${s.homeCmsFooterTitle}",
                        visible = footCfg.visible,
                        selected = selectedSectionId == SECTION_FOOTER,
                        canToggle = editingLang == "es",
                        s = s,
                        onSelect = { selectedSectionId = SECTION_FOOTER },
                        onToggle = {
                            updateActiveConfig { cfg ->
                                val cur = cfg.footer ?: HomeConfigDefaults.defaultFooterSpanish()
                                cfg.copy(footer = cur.copy(visible = !cur.visible))
                            }
                        }
                    )

                    // BLOG HEADER ENTRY
                    ChromeSidebarItem(
                        title = "📰 ${s.homeCmsBlogHeaderTitle}",
                        visible = blogHeaderCfg.visible,
                        selected = selectedSectionId == SECTION_BLOG_HEADER,
                        canToggle = editingLang == "es",
                        s = s,
                        onSelect = { selectedSectionId = SECTION_BLOG_HEADER },
                        onToggle = {
                            updateActiveConfig { cfg ->
                                val cur = cfg.blogHeader ?: HomeConfigDefaults.defaultBlogHeaderSpanish()
                                cfg.copy(blogHeader = cur.copy(visible = !cur.visible))
                            }
                        }
                    )
                }
            }

            // 2. TRANSLATIONS INSPECTOR
            Div(attrs = { classes("glass-card"); style { padding(20.px) } }) {
                H3(attrs = {
                    classes("font-display")
                    style { margin(0.px, 0.px, 12.px, 0.px); fontSize(1.05.cssRem) }
                }) { Text(s.homeCmsTranslationsHeading) }

                Div(attrs = { style { display(DisplayStyle.Flex); flexWrap(FlexWrap.Wrap); gap(6.px) } }) {
                    ALL_LANGS.forEach { lc ->
                        val hasTranslation = lc == "es" || draftTranslations.containsKey(lc)
                        Button(attrs = {
                            classes(if (editingLang == lc) "btn-primary" else "btn-secondary")
                            attr("type", "button")
                            style { padding(6.px, 10.px); fontSize(0.8.cssRem) }
                            onClick { editingLang = lc }
                        }) {
                            Text(if (hasTranslation) "${lc.uppercase()} ✓" else lc.uppercase())
                        }
                    }
                }
            }

            // 3. HISTORY & RESET
            Div(attrs = { classes("glass-card"); style { padding(20.px) } }) {
                H3(attrs = {
                    classes("font-display")
                    style { margin(0.px, 0.px, 12.px, 0.px); fontSize(1.05.cssRem) }
                }) { Text(s.homeCmsHistoryHeading) }

                val history = adminState?.history.orEmpty()
                Div(attrs = { style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(8.px); marginBottom(14.px) } }) {
                    history.take(6).forEach { h ->
                        Div(attrs = {
                            style {
                                padding(10.px)
                                borderRadius(10.px)
                                property("background", "var(--bg-elevated)")
                                property("border", "1px solid var(--glass-border)")
                                display(DisplayStyle.Flex)
                                justifyContent(JustifyContent.SpaceBetween)
                                alignItems(AlignItems.Center)
                                gap(8.px)
                            }
                        }) {
                            Div {
                                Div(attrs = { style { fontSize(0.82.cssRem); fontWeight(600) } }) {
                                    Text("#${h.id} · ${h.status}")
                                }
                                Div(attrs = { style { fontSize(0.74.cssRem); property("color", "var(--text-muted)") } }) {
                                    Text(h.updatedAt.take(16).replace("T", " "))
                                }
                            }
                            val rbKey = "rollback_${h.id}"
                            Button(attrs = {
                                classes("btn-secondary")
                                attr("type", "button")
                                if (anyBusy) attr("disabled", "true")
                                style { padding(4.px, 10.px); fontSize(0.76.cssRem) }
                                onClick {
                                    editingLang = "es"
                                    runAction("rollback", s.homeCmsRollbackMsg, historyId = h.id, actionKey = rbKey)
                                }
                            }) {
                                if (busyAction == rbKey) Span(attrs = { classes("btn-spinner") })
                                Text(if (busyAction == rbKey) s.homeCmsProcessing else s.homeCmsRestoreBtn)
                            }
                        }
                    }
                }

                Button(attrs = {
                    classes("btn-danger")
                    attr("type", "button")
                    if (anyBusy) attr("disabled", "true")
                    style { width(100.percent) }
                    onClick {
                        if (window.confirm(s.homeCmsResetConfirm)) {
                            editingLang = "es"
                            runAction("reset_default", s.homeCmsResetMsg)
                        }
                    }
                }) {
                    if (busyAction == "reset_default") Span(attrs = { classes("btn-spinner") })
                    Text(if (busyAction == "reset_default") s.homeCmsProcessing else s.homeCmsResetDefault)
                }
            }
        }

        // RIGHT PANEL: ACTIVE SECTION EDITOR
        Div(attrs = {
            classes("glass-card", "col-span-8")
            style { padding(26.px) }
        }) {
            val currentCfg = activeConfig()
            when (selectedSectionId) {
                SECTION_NAVBAR -> {
                    val nav = currentCfg.navbar ?: HomeConfigDefaults.defaultNavbarSpanish()
                    key(editingLang) {
                        NavbarSectionEditor(nav, editingLang == "es", s) { updatedNav ->
                            updateActiveConfig { it.copy(navbar = updatedNav) }
                        }
                    }
                }

                SECTION_FOOTER -> {
                    val foot = currentCfg.footer ?: HomeConfigDefaults.defaultFooterSpanish()
                    key(editingLang) {
                        FooterSectionEditor(foot, editingLang == "es", s) { updatedFoot ->
                            updateActiveConfig { it.copy(footer = updatedFoot) }
                        }
                    }
                }

                SECTION_BLOG_HEADER -> {
                    val bh = currentCfg.blogHeader ?: HomeConfigDefaults.defaultBlogHeaderSpanish()
                    key(editingLang) {
                        BlogHeaderSectionEditor(bh, editingLang == "es", s) { updatedBh ->
                            updateActiveConfig { it.copy(blogHeader = updatedBh) }
                        }
                    }
                }

                else -> {
                    val selectedSection = currentCfg.sections.firstOrNull { it.id == selectedSectionId }
                        ?: currentCfg.sections.firstOrNull()

                    if (selectedSection != null) {
                        SectionTitleBar(selectedSection, editingLang == "es", s) { updated ->
                            updateActiveConfig { cfg ->
                                cfg.copy(sections = cfg.sections.map { if (it.id == updated.id) updated else it })
                            }
                        }

                        when (selectedSection.type) {
                            HomeSectionType.HERO -> selectedSection.hero?.let { hero ->
                                HeroSectionEditor(hero, s) { newHero ->
                                    updateSection(selectedSection.id, ::updateActiveConfig) { it.copy(hero = newHero) }
                                }
                            }

                            HomeSectionType.BENTO_GRID -> BentoGridSectionEditor(
                                cards = selectedSection.cards,
                                selectedCardId = selectedCardId,
                                isBaseLang = editingLang == "es",
                                s = s,
                                onSelectCard = { selectedCardId = it },
                                onChangeCards = { newCards ->
                                    updateSection(selectedSection.id, ::updateActiveConfig) { it.copy(cards = newCards) }
                                }
                            )

                            HomeSectionType.CV -> selectedSection.cv?.let { cv ->
                                CvSectionEditor(cv, editingLang == "es", s) { newCv ->
                                    updateSection(selectedSection.id, ::updateActiveConfig) { it.copy(cv = newCv) }
                                }
                            }

                            HomeSectionType.CONTACT -> selectedSection.contact?.let { contact ->
                                key(editingLang) {
                                    ContactSectionEditor(contact, editingLang == "es", s) { newContact ->
                                        updateSection(selectedSection.id, ::updateActiveConfig) { it.copy(contact = newContact) }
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

private fun updateSection(
    sectionId: String,
    updateActiveConfig: ((HomePageConfig) -> HomePageConfig) -> Unit,
    transform: (HomeSectionConfig) -> HomeSectionConfig
) {
    updateActiveConfig { cfg ->
        cfg.copy(sections = cfg.sections.map { if (it.id == sectionId) transform(it) else it })
    }
}

private fun moveSection(cfg: HomePageConfig, sectionId: String, delta: Int): HomePageConfig {
    val sorted = cfg.sections.sortedBy { it.order }.toMutableList()
    val idx = sorted.indexOfFirst { it.id == sectionId }
    val target = idx + delta
    if (idx < 0 || target !in sorted.indices) return cfg
    val item = sorted.removeAt(idx)
    sorted.add(target, item)
    return cfg.copy(sections = sorted.mapIndexed { i, s -> s.copy(order = i) })
}

@Composable
private fun SectionTitleBar(
    section: HomeSectionConfig,
    isBaseLang: Boolean,
    s: AppStrings,
    onChange: (HomeSectionConfig) -> Unit
) {
    Div(attrs = {
        style {
            display(DisplayStyle.Flex)
            justifyContent(JustifyContent.SpaceBetween)
            alignItems(AlignItems.Center)
            flexWrap(FlexWrap.Wrap)
            gap(12.px)
            marginBottom(20.px)
            paddingBottom(14.px)
            property("border-bottom", "1px solid var(--glass-border)")
        }
    }) {
        H2(attrs = {
            classes("font-display")
            style { margin(0.px); fontSize(1.3.cssRem) }
        }) { Text(section.title.ifBlank { section.type.name }) }

        if (isBaseLang) {
            Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); cursor("pointer") } }) {
                Input(type = InputType.Checkbox, attrs = {
                    checked(section.visible)
                    onChange { onChange(section.copy(visible = it.value)) }
                })
                Text(s.homeCmsVisibleLabel)
            }
        }
    }
}

@Composable
private fun HeroSectionEditor(
    hero: HomeHeroConfig,
    s: AppStrings,
    onChange: (HomeHeroConfig) -> Unit
) {
    Field(s.homeCmsPillLabel) {
        Input(InputType.Text, attrs = {
            classes("input-field"); value(hero.badge)
            onInput { onChange(hero.copy(badge = it.value)) }
        })
    }
    Div(attrs = { classes("bento-grid") }) {
        Div(attrs = { classes("col-span-6") }) {
            Field(s.homeCmsTitleLabel) {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(hero.titlePrefix)
                    onInput { onChange(hero.copy(titlePrefix = it.value)) }
                })
            }
        }
        Div(attrs = { classes("col-span-6") }) {
            Field("${s.homeCmsTitleLabel} (Gradient)") {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(hero.titleGradient)
                    onInput { onChange(hero.copy(titleGradient = it.value)) }
                })
            }
        }
    }
    Field(s.homeCmsSubtitleLabel) {
        TextArea(attrs = {
            classes("input-field"); attr("rows", "3"); value(hero.subtitle)
            onInput { onChange(hero.copy(subtitle = it.value)) }
        })
    }
    LinksListEditor(hero.ctas, s, includeStyle = true) { newCtas ->
        onChange(hero.copy(ctas = newCtas))
    }
}

@Composable
private fun BentoGridSectionEditor(
    cards: List<HomeCardConfig>,
    selectedCardId: String?,
    isBaseLang: Boolean,
    s: AppStrings,
    onSelectCard: (String) -> Unit,
    onChangeCards: (List<HomeCardConfig>) -> Unit
) {
    val sorted = cards.sortedBy { it.order }
    var newCardType by remember { mutableStateOf(HomeCardType.TEXT) }

    if (isBaseLang) {
        Div(attrs = {
            style {
                display(DisplayStyle.Flex)
                gap(10.px)
                flexWrap(FlexWrap.Wrap)
                alignItems(AlignItems.Center)
                marginBottom(16.px)
            }
        }) {
            Select(attrs = {
                classes("input-field")
                style { width(220.px) }
                onChange { e ->
                    newCardType = HomeCardType.entries.firstOrNull { it.name == e.value } ?: HomeCardType.TEXT
                }
            }) {
                HomeCardType.entries.forEach { t ->
                    Option(t.name, attrs = { if (t == newCardType) attr("selected", "true") }) { Text(t.name) }
                }
            }
            Button(attrs = {
                classes("btn-primary")
                attr("type", "button")
                onClick {
                    val id = "card-${js("Date.now()")}"
                    val added = HomeCardConfig(
                        id = id,
                        type = newCardType,
                        visible = true,
                        order = sorted.size,
                        colSpan = if (newCardType == HomeCardType.BLOG_RECENT || newCardType == HomeCardType.ROBOTITO_CHAT) 8 else 4,
                        rowSpan = 1,
                        pill = "Nuevo",
                        title = "Nueva card"
                    )
                    onChangeCards(sorted + added)
                    onSelectCard(id)
                }
            }) { Text(s.homeCmsAddCard) }
        }
    }

    // CARDS LIST
    Div(attrs = { style { display(DisplayStyle.Flex); flexDirection(FlexDirection.Column); gap(8.px); marginBottom(20.px) } }) {
        sorted.forEachIndexed { idx, card ->
            val selected = card.id == selectedCardId
            Div(attrs = {
                style {
                    padding(12.px)
                    borderRadius(12.px)
                    property("background", if (selected) "var(--pill-bg)" else "var(--bg-elevated)")
                    property("border", if (selected) "1px solid var(--accent-primary)" else "1px solid var(--glass-border)")
                    display(DisplayStyle.Flex)
                    justifyContent(JustifyContent.SpaceBetween)
                    alignItems(AlignItems.Center)
                    flexWrap(FlexWrap.Wrap)
                    gap(8.px)
                    cursor("pointer")
                }
                onClick { onSelectCard(card.id) }
            }) {
                Div {
                    Div(attrs = { style { fontWeight(600); fontSize(0.92.cssRem) } }) {
                        Text("${card.title.ifBlank { card.type.name }} (${card.colSpan}×${card.rowSpan})")
                    }
                    Span(attrs = {
                        classes("font-mono")
                        style { fontSize(0.74.cssRem); property("color", "var(--text-muted)") }
                    }) { Text("${card.type.name} · ${if (card.visible) s.homeCmsVisibleLabel else s.homeCmsHiddenLabel}") }
                }

                if (isBaseLang) {
                    Div(attrs = { style { display(DisplayStyle.Flex); gap(4.px); flexWrap(FlexWrap.Wrap) } }) {
                        SmallIconBtn("↑", disabled = idx == 0) {
                            onChangeCards(moveCard(sorted, card.id, -1))
                        }
                        SmallIconBtn("↓", disabled = idx == sorted.lastIndex) {
                            onChangeCards(moveCard(sorted, card.id, +1))
                        }
                        SmallIconBtn(if (card.visible) "On" else "Off") {
                            onChangeCards(sorted.map { if (it.id == card.id) it.copy(visible = !it.visible) else it })
                        }
                        SmallIconBtn(s.homeCmsDuplicateCard) {
                            val copyId = "card-${js("Date.now()")}"
                            val copy = card.copy(id = copyId, order = sorted.size, title = "${card.title} (copia)")
                            onChangeCards(sorted + copy)
                            onSelectCard(copyId)
                        }
                        SmallIconBtn(s.homeCmsDeleteCard) {
                            onChangeCards(sorted.filterNot { it.id == card.id }.mapIndexed { i, c -> c.copy(order = i) })
                        }
                    }
                }
            }
        }
    }

    val activeCard = sorted.firstOrNull { it.id == selectedCardId } ?: sorted.firstOrNull()
    if (activeCard != null) {
        key(activeCard.id, isBaseLang) {
            SingleCardEditor(activeCard, isBaseLang, s) { updated ->
                onChangeCards(sorted.map { if (it.id == updated.id) updated else it })
            }
        }
    }
}

private fun moveCard(cards: List<HomeCardConfig>, cardId: String, delta: Int): List<HomeCardConfig> {
    val list = cards.toMutableList()
    val idx = list.indexOfFirst { it.id == cardId }
    val target = idx + delta
    if (idx < 0 || target !in list.indices) return cards
    val item = list.removeAt(idx)
    list.add(target, item)
    return list.mapIndexed { i, c -> c.copy(order = i) }
}

@Composable
private fun SingleCardEditor(
    card: HomeCardConfig,
    isBaseLang: Boolean,
    s: AppStrings,
    onChange: (HomeCardConfig) -> Unit
) {
    Div(attrs = {
        style {
            padding(18.px)
            borderRadius(14.px)
            property("background", "var(--bg-elevated)")
            property("border", "1px solid var(--glass-border-strong)")
        }
    }) {
        if (isBaseLang) {
            Div(attrs = { classes("bento-grid") }) {
                Div(attrs = { classes("col-span-4") }) {
                    Field(s.homeCmsCardTypeLabel) {
                        Select(attrs = {
                            classes("input-field")
                            onChange { e ->
                                val t = HomeCardType.entries.firstOrNull { it.name == e.value } ?: card.type
                                onChange(card.copy(type = t))
                            }
                        }) {
                            HomeCardType.entries.forEach { t ->
                                Option(t.name, attrs = { if (t == card.type) attr("selected", "true") }) { Text(t.name) }
                            }
                        }
                    }
                }
                Div(attrs = { classes("col-span-4") }) {
                    Field(s.homeCmsCardWidthLabel) {
                        Select(attrs = {
                            classes("input-field")
                            onChange { e ->
                                val w = e.value?.toIntOrNull() ?: card.colSpan
                                onChange(card.copy(colSpan = w))
                            }
                        }) {
                            COL_SPANS.forEach { w ->
                                Option(w.toString(), attrs = { if (w == card.colSpan) attr("selected", "true") }) {
                                    Text("$w / 12")
                                }
                            }
                        }
                    }
                }
                Div(attrs = { classes("col-span-4") }) {
                    Field(s.homeCmsCardHeightLabel) {
                        Select(attrs = {
                            classes("input-field")
                            onChange { e ->
                                val h = e.value?.toIntOrNull() ?: card.rowSpan
                                onChange(card.copy(rowSpan = h))
                            }
                        }) {
                            listOf(1, 2).forEach { h ->
                                Option(h.toString(), attrs = { if (h == card.rowSpan) attr("selected", "true") }) {
                                    Text("${h}x")
                                }
                            }
                        }
                    }
                }
            }

            Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); marginBottom(14.px); cursor("pointer") } }) {
                Input(InputType.Checkbox, attrs = {
                    checked(card.interactive)
                    onChange { onChange(card.copy(interactive = it.value)) }
                })
                Text(s.homeCmsInteractiveLabel)
            }
        }

        if (card.type != HomeCardType.ROBOTITO_CHAT) {
            Div(attrs = { classes("bento-grid") }) {
                Div(attrs = { classes("col-span-4") }) {
                    Field(s.homeCmsPillLabel) {
                        Input(InputType.Text, attrs = {
                            classes("input-field"); value(card.pill)
                            onInput { onChange(card.copy(pill = it.value)) }
                        })
                    }
                }
                Div(attrs = { classes("col-span-4") }) {
                    Field(s.homeCmsTitleLabel) {
                        Input(InputType.Text, attrs = {
                            classes("input-field"); value(card.title)
                            onInput { onChange(card.copy(title = it.value)) }
                        })
                    }
                }
                Div(attrs = { classes("col-span-4") }) {
                    Field(s.homeCmsSubtitleLabel) {
                        Input(InputType.Text, attrs = {
                            classes("input-field"); value(card.subtitle)
                            onInput { onChange(card.copy(subtitle = it.value)) }
                        })
                    }
                }
            }

            if (card.type in setOf(HomeCardType.TEXT, HomeCardType.METRIC, HomeCardType.LINKS, HomeCardType.LIST)) {
                Field(s.homeCmsBodyLabel) {
                    TextArea(attrs = {
                        classes("input-field"); attr("rows", "3"); value(card.body)
                        onInput { onChange(card.copy(body = it.value)) }
                    })
                }
            }

            if (card.type == HomeCardType.RICH_HTML) {
                Field(s.homeCmsHtmlLabel) {
                    TextArea(attrs = {
                        classes("input-field", "font-mono"); attr("rows", "5"); value(card.htmlContent)
                        onInput { onChange(card.copy(htmlContent = it.value)) }
                    })
                }
            }

            if (card.type == HomeCardType.LIST) {
                Field(s.homeCmsListItemsLabel) {
                    TextArea(attrs = {
                        classes("input-field"); attr("rows", "4")
                        value(card.listItems.joinToString("\n"))
                        onInput { e ->
                            onChange(card.copy(listItems = e.value.lines().filter { it.isNotBlank() }))
                        }
                    })
                }
            }

            if (card.type == HomeCardType.LINKS || card.type == HomeCardType.BLOG_RECENT) {
                LinksListEditor(card.links, s, includeStyle = false) { newLinks ->
                    onChange(card.copy(links = newLinks))
                }
            }
        }
    }
}

@Composable
private fun CvSectionEditor(
    cv: HomeCvConfig,
    isBaseLang: Boolean,
    s: AppStrings,
    onChange: (HomeCvConfig) -> Unit
) {
    Div(attrs = { classes("bento-grid") }) {
        Div(attrs = { classes("col-span-4") }) {
            Field(s.homeCmsPillLabel) {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(cv.pill)
                    onInput { onChange(cv.copy(pill = it.value)) }
                })
            }
        }
        Div(attrs = { classes("col-span-8") }) {
            Field(s.homeCmsTitleLabel) {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(cv.title)
                    onInput { onChange(cv.copy(title = it.value)) }
                })
            }
        }
    }
    Field(s.homeCmsSubtitleLabel) {
        TextArea(attrs = {
            classes("input-field"); attr("rows", "2"); value(cv.subtitle)
            onInput { onChange(cv.copy(subtitle = it.value)) }
        })
    }
    Div(attrs = { classes("bento-grid") }) {
        Div(attrs = { classes("col-span-6") }) {
            Field("LinkedIn CTA") {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(cv.linkedinCta)
                    onInput { onChange(cv.copy(linkedinCta = it.value)) }
                })
            }
        }
        Div(attrs = { classes("col-span-6") }) {
            Field("LinkedIn URL") {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(cv.linkedinUrl)
                    onInput { onChange(cv.copy(linkedinUrl = it.value)) }
                })
            }
        }
    }

    // EXPERIENCES
    Div(attrs = { style { display(DisplayStyle.Flex); justifyContent(JustifyContent.SpaceBetween); alignItems(AlignItems.Center); margin(16.px, 0.px, 10.px, 0.px) } }) {
        H3(attrs = { classes("font-display"); style { margin(0.px); fontSize(1.05.cssRem) } }) { Text(cv.expTitle) }
        if (isBaseLang) {
            Button(attrs = {
                classes("btn-secondary"); attr("type", "button")
                onClick {
                    val added = HomeCvExperience(id = "exp-${js("Date.now()")}", role = "Role", company = "Company", period = "2024 - Present")
                    onChange(cv.copy(experiences = cv.experiences + added))
                }
            }) { Text(s.homeCmsAddExp) }
        }
    }
    cv.experiences.forEachIndexed { idx, exp ->
        Div(attrs = { style { padding(12.px); borderRadius(12.px); property("background", "var(--bg-elevated)"); marginBottom(10.px) } }) {
            Div(attrs = { classes("bento-grid") }) {
                Div(attrs = { classes("col-span-6") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(exp.role); attr("placeholder", "Role")
                        onInput { e -> onChange(cv.copy(experiences = cv.experiences.mapIndexed { i, x -> if (i == idx) x.copy(role = e.value) else x })) }
                    })
                }
                Div(attrs = { classes("col-span-6") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(exp.company); attr("placeholder", "Company")
                        onInput { e -> onChange(cv.copy(experiences = cv.experiences.mapIndexed { i, x -> if (i == idx) x.copy(company = e.value) else x })) }
                    })
                }
                Div(attrs = { classes("col-span-6") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(exp.period); attr("placeholder", "Period")
                        onInput { e -> onChange(cv.copy(experiences = cv.experiences.mapIndexed { i, x -> if (i == idx) x.copy(period = e.value) else x })) }
                    })
                }
                Div(attrs = { classes("col-span-6") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(exp.location); attr("placeholder", "Location")
                        onInput { e -> onChange(cv.copy(experiences = cv.experiences.mapIndexed { i, x -> if (i == idx) x.copy(location = e.value) else x })) }
                    })
                }
            }
            Div(attrs = { style { marginTop(8.px) } }) {
                TextArea(attrs = {
                    classes("input-field"); attr("rows", "2"); value(exp.summary)
                    onInput { e -> onChange(cv.copy(experiences = cv.experiences.mapIndexed { i, x -> if (i == idx) x.copy(summary = e.value) else x })) }
                })
            }
            if (isBaseLang) {
                Div(attrs = { style { marginTop(6.px) } }) {
                    SmallIconBtn(s.homeCmsDeleteCard) {
                        onChange(cv.copy(experiences = cv.experiences.filterIndexed { i, _ -> i != idx }))
                    }
                }
            }
        }
    }

    // EDUCATION
    Div(attrs = { style { display(DisplayStyle.Flex); justifyContent(JustifyContent.SpaceBetween); alignItems(AlignItems.Center); margin(16.px, 0.px, 10.px, 0.px) } }) {
        H3(attrs = { classes("font-display"); style { margin(0.px); fontSize(1.05.cssRem) } }) { Text(cv.eduTitle) }
        if (isBaseLang) {
            Button(attrs = {
                classes("btn-secondary"); attr("type", "button")
                onClick {
                    val added = HomeCvEducation(id = "edu-${js("Date.now()")}", degree = "Degree", institution = "Institution", period = "2020")
                    onChange(cv.copy(education = cv.education + added))
                }
            }) { Text(s.homeCmsAddEdu) }
        }
    }
    cv.education.forEachIndexed { idx, edu ->
        Div(attrs = { style { padding(12.px); borderRadius(12.px); property("background", "var(--bg-elevated)"); marginBottom(10.px) } }) {
            Div(attrs = { classes("bento-grid") }) {
                Div(attrs = { classes("col-span-4") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(edu.degree); attr("placeholder", "Degree")
                        onInput { e -> onChange(cv.copy(education = cv.education.mapIndexed { i, x -> if (i == idx) x.copy(degree = e.value) else x })) }
                    })
                }
                Div(attrs = { classes("col-span-4") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(edu.institution); attr("placeholder", "Institution")
                        onInput { e -> onChange(cv.copy(education = cv.education.mapIndexed { i, x -> if (i == idx) x.copy(institution = e.value) else x })) }
                    })
                }
                Div(attrs = { classes("col-span-4") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(edu.period); attr("placeholder", "Period")
                        onInput { e -> onChange(cv.copy(education = cv.education.mapIndexed { i, x -> if (i == idx) x.copy(period = e.value) else x })) }
                    })
                }
            }
            if (isBaseLang) {
                Div(attrs = { style { marginTop(6.px) } }) {
                    SmallIconBtn(s.homeCmsDeleteCard) {
                        onChange(cv.copy(education = cv.education.filterIndexed { i, _ -> i != idx }))
                    }
                }
            }
        }
    }

    // SKILLS
    Div(attrs = { style { display(DisplayStyle.Flex); justifyContent(JustifyContent.SpaceBetween); alignItems(AlignItems.Center); margin(16.px, 0.px, 10.px, 0.px) } }) {
        H3(attrs = { classes("font-display"); style { margin(0.px); fontSize(1.05.cssRem) } }) { Text(cv.skillsTitle) }
        if (isBaseLang) {
            Button(attrs = {
                classes("btn-secondary"); attr("type", "button")
                onClick {
                    val added = HomeSkillCategory(id = "skill-${js("Date.now()")}", title = "Category", skills = listOf("Kotlin"))
                    onChange(cv.copy(skillCategories = cv.skillCategories + added))
                }
            }) { Text(s.homeCmsAddSkillCat) }
        }
    }
    cv.skillCategories.forEachIndexed { idx, cat ->
        Div(attrs = { style { padding(12.px); borderRadius(12.px); property("background", "var(--bg-elevated)"); marginBottom(10.px) } }) {
            Div(attrs = { classes("bento-grid") }) {
                Div(attrs = { classes("col-span-4") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(cat.title)
                        onInput { e -> onChange(cv.copy(skillCategories = cv.skillCategories.mapIndexed { i, x -> if (i == idx) x.copy(title = e.value) else x })) }
                    })
                }
                Div(attrs = { classes("col-span-8") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(cat.skills.joinToString(", "))
                        onInput { e ->
                            val parsed = e.value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            onChange(cv.copy(skillCategories = cv.skillCategories.mapIndexed { i, x -> if (i == idx) x.copy(skills = parsed) else x }))
                        }
                    })
                }
            }
            if (isBaseLang) {
                Div(attrs = { style { marginTop(6.px) } }) {
                    SmallIconBtn(s.homeCmsDeleteCard) {
                        onChange(cv.copy(skillCategories = cv.skillCategories.filterIndexed { i, _ -> i != idx }))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactSectionEditor(
    contact: HomeContactConfig,
    isBaseLang: Boolean,
    s: AppStrings,
    onChange: (HomeContactConfig) -> Unit
) {
    Div(attrs = { classes("bento-grid") }) {
        Div(attrs = { classes("col-span-4") }) {
            Field(s.homeCmsPillLabel) {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(contact.pill)
                    onInput { onChange(contact.copy(pill = it.value)) }
                })
            }
        }
        Div(attrs = { classes("col-span-8") }) {
            Field(s.homeCmsTitleLabel) {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(contact.title)
                    onInput { onChange(contact.copy(title = it.value)) }
                })
            }
        }
    }
    Field(s.homeCmsBodyLabel) {
        TextArea(attrs = {
            classes("input-field"); attr("rows", "3"); value(contact.body)
            onInput { onChange(contact.copy(body = it.value)) }
        })
    }

    if (isBaseLang) {
        Div(attrs = { classes("bento-grid") }) {
            Div(attrs = { classes("col-span-6") }) {
                Field("${s.homeCmsCardWidthLabel} (Info)") {
                    Select(attrs = {
                        classes("input-field")
                        onChange { e -> onChange(contact.copy(infoColSpan = e.value?.toIntOrNull() ?: contact.infoColSpan)) }
                    }) {
                        COL_SPANS.forEach { w ->
                            Option(w.toString(), attrs = { if (w == contact.infoColSpan) attr("selected", "true") }) { Text("$w / 12") }
                        }
                    }
                }
            }
            Div(attrs = { classes("col-span-6") }) {
                Field("${s.homeCmsCardWidthLabel} (Robotito)") {
                    Select(attrs = {
                        classes("input-field")
                        onChange { e -> onChange(contact.copy(chatColSpan = e.value?.toIntOrNull() ?: contact.chatColSpan)) }
                    }) {
                        COL_SPANS.forEach { w ->
                            Option(w.toString(), attrs = { if (w == contact.chatColSpan) attr("selected", "true") }) { Text("$w / 12") }
                        }
                    }
                }
            }
        }

        Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); marginBottom(14.px); cursor("pointer") } }) {
            Input(InputType.Checkbox, attrs = {
                checked(contact.chatFirst)
                onChange { onChange(contact.copy(chatFirst = it.value)) }
            })
            Text(s.homeCmsChatFirstLabel)
        }
    }

    LinksListEditor(contact.links, s, includeStyle = true) { newLinks ->
        onChange(contact.copy(links = newLinks))
    }
}

@Composable
private fun LinksListEditor(
    links: List<HomeLinkItem>,
    s: AppStrings,
    includeStyle: Boolean,
    onChange: (List<HomeLinkItem>) -> Unit
) {
    Div(attrs = { style { display(DisplayStyle.Flex); justifyContent(JustifyContent.SpaceBetween); alignItems(AlignItems.Center); margin(10.px, 0.px, 8.px, 0.px) } }) {
        Span(attrs = { style { fontSize(0.86.cssRem); fontWeight(600); property("color", "var(--text-secondary)") } }) {
            Text(s.homeCmsLinksLabel)
        }
        Button(attrs = {
            classes("btn-secondary"); attr("type", "button")
            style { padding(5.px, 10.px); fontSize(0.8.cssRem) }
            onClick {
                onChange(links + HomeLinkItem(id = "lnk-${js("Date.now()")}", label = "Link", href = "#"))
            }
        }) { Text(s.homeCmsAddLink) }
    }

    links.forEachIndexed { idx, lnk ->
        Div(attrs = { style { padding(10.px); borderRadius(10.px); property("background", "var(--bg-elevated)"); marginBottom(8.px) } }) {
            Div(attrs = { classes("bento-grid") }) {
                Div(attrs = { classes("col-span-4") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(lnk.label); attr("placeholder", "Label")
                        onInput { e -> onChange(links.mapIndexed { i, x -> if (i == idx) x.copy(label = e.value) else x }) }
                    })
                }
                Div(attrs = { classes("col-span-4") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(lnk.subtitle); attr("placeholder", "Subtitle")
                        onInput { e -> onChange(links.mapIndexed { i, x -> if (i == idx) x.copy(subtitle = e.value) else x }) }
                    })
                }
                Div(attrs = { classes("col-span-4") }) {
                    Input(InputType.Text, attrs = {
                        classes("input-field"); value(lnk.href); attr("placeholder", "URL / #anchor")
                        onInput { e -> onChange(links.mapIndexed { i, x -> if (i == idx) x.copy(href = e.value) else x }) }
                    })
                }
            }
            Div(attrs = { style { display(DisplayStyle.Flex); gap(10.px); alignItems(AlignItems.Center); marginTop(6.px); flexWrap(FlexWrap.Wrap) } }) {
                if (includeStyle) {
                    Select(attrs = {
                        classes("input-field"); style { width(140.px); padding(6.px, 10.px) }
                        onChange { e ->
                            val st = HomeLinkStyle.entries.firstOrNull { it.name == e.value } ?: lnk.style
                            onChange(links.mapIndexed { i, x -> if (i == idx) x.copy(style = st) else x })
                        }
                    }) {
                        HomeLinkStyle.entries.forEach { st ->
                            Option(st.name, attrs = { if (st == lnk.style) attr("selected", "true") }) { Text(st.name) }
                        }
                    }
                }
                Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(6.px); fontSize(0.8.cssRem); cursor("pointer") } }) {
                    Input(InputType.Checkbox, attrs = {
                        checked(lnk.openInNewTab)
                        onChange { e -> onChange(links.mapIndexed { i, x -> if (i == idx) x.copy(openInNewTab = e.value) else x }) }
                    })
                    Text(s.homeCmsOpenNewTabLabel)
                }
                SmallIconBtn("↑", disabled = idx == 0) {
                    val m = links.toMutableList()
                    val item = m.removeAt(idx)
                    m.add(idx - 1, item)
                    onChange(m)
                }
                SmallIconBtn("↓", disabled = idx == links.lastIndex) {
                    val m = links.toMutableList()
                    val item = m.removeAt(idx)
                    m.add(idx + 1, item)
                    onChange(m)
                }
                SmallIconBtn(s.homeCmsDeleteCard) {
                    onChange(links.filterIndexed { i, _ -> i != idx })
                }
            }
        }
    }
}

@Composable
private fun ChromeSidebarItem(
    title: String,
    visible: Boolean,
    selected: Boolean,
    canToggle: Boolean,
    s: AppStrings,
    onSelect: () -> Unit,
    onToggle: () -> Unit
) {
    Div(attrs = {
        style {
            padding(12.px)
            borderRadius(12.px)
            property("background", if (selected) "var(--pill-bg)" else "var(--bg-elevated)")
            property("border", if (selected) "1px solid var(--accent-primary)" else "1px solid var(--glass-border)")
            display(DisplayStyle.Flex)
            justifyContent(JustifyContent.SpaceBetween)
            alignItems(AlignItems.Center)
            gap(8.px)
            cursor("pointer")
        }
        onClick { onSelect() }
    }) {
        Div {
            Div(attrs = { style { fontWeight(600); fontSize(0.92.cssRem) } }) { Text(title) }
            Span(attrs = {
                style {
                    fontSize(0.72.cssRem)
                    property("color", if (visible) "var(--success)" else "var(--warning)")
                }
            }) { Text(if (visible) s.homeCmsVisibleLabel else s.homeCmsHiddenLabel) }
        }
        if (canToggle) {
            SmallIconBtn(if (visible) "On" else "Off") { onToggle() }
        }
    }
}

@Composable
private fun NavbarSectionEditor(
    nav: HomeNavbarConfig,
    isBaseLang: Boolean,
    s: AppStrings,
    onChange: (HomeNavbarConfig) -> Unit
) {
    Div(attrs = {
        style {
            display(DisplayStyle.Flex)
            justifyContent(JustifyContent.SpaceBetween)
            alignItems(AlignItems.Center)
            flexWrap(FlexWrap.Wrap)
            gap(12.px)
            marginBottom(20.px)
            paddingBottom(14.px)
            property("border-bottom", "1px solid var(--glass-border)")
        }
    }) {
        H2(attrs = { classes("font-display"); style { margin(0.px); fontSize(1.3.cssRem) } }) {
            Text(s.homeCmsNavbarTitle)
        }
        if (isBaseLang) {
            Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); cursor("pointer") } }) {
                Input(InputType.Checkbox, attrs = {
                    checked(nav.visible)
                    onChange { onChange(nav.copy(visible = it.value)) }
                })
                Text(s.homeCmsVisibleLabel)
            }
        }
    }

    if (isBaseLang) {
        Div(attrs = { style { display(DisplayStyle.Flex); flexWrap(FlexWrap.Wrap); gap(16.px); marginBottom(16.px) } }) {
            Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); cursor("pointer") } }) {
                Input(InputType.Checkbox, attrs = { checked(nav.sticky); onChange { onChange(nav.copy(sticky = it.value)) } })
                Text(s.homeCmsNavStickyLabel)
            }
            Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); cursor("pointer") } }) {
                Input(InputType.Checkbox, attrs = { checked(nav.showLogo); onChange { onChange(nav.copy(showLogo = it.value)) } })
                Text(s.homeCmsNavShowLogoLabel)
            }
            Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); cursor("pointer") } }) {
                Input(InputType.Checkbox, attrs = { checked(nav.showLanguageSelector); onChange { onChange(nav.copy(showLanguageSelector = it.value)) } })
                Text(s.homeCmsNavShowLangLabel)
            }
            Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); cursor("pointer") } }) {
                Input(InputType.Checkbox, attrs = { checked(nav.showThemeToggle); onChange { onChange(nav.copy(showThemeToggle = it.value)) } })
                Text(s.homeCmsNavShowThemeLabel)
            }
        }
    }

    Field("Brand Aria Label") {
        Input(InputType.Text, attrs = {
            classes("input-field"); value(nav.brandAriaLabel)
            onInput { onChange(nav.copy(brandAriaLabel = it.value)) }
        })
    }

    LinksListEditor(nav.links, s, includeStyle = true) { newLinks ->
        onChange(nav.copy(links = newLinks))
    }
}

@Composable
private fun FooterSectionEditor(
    foot: HomeFooterConfig,
    isBaseLang: Boolean,
    s: AppStrings,
    onChange: (HomeFooterConfig) -> Unit
) {
    Div(attrs = {
        style {
            display(DisplayStyle.Flex)
            justifyContent(JustifyContent.SpaceBetween)
            alignItems(AlignItems.Center)
            flexWrap(FlexWrap.Wrap)
            gap(12.px)
            marginBottom(20.px)
            paddingBottom(14.px)
            property("border-bottom", "1px solid var(--glass-border)")
        }
    }) {
        H2(attrs = { classes("font-display"); style { margin(0.px); fontSize(1.3.cssRem) } }) {
            Text(s.homeCmsFooterTitle)
        }
        if (isBaseLang) {
            Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); cursor("pointer") } }) {
                Input(InputType.Checkbox, attrs = {
                    checked(foot.visible)
                    onChange { onChange(foot.copy(visible = it.value)) }
                })
                Text(s.homeCmsVisibleLabel)
            }
        }
    }

    if (isBaseLang) {
        Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); marginBottom(16.px); cursor("pointer") } }) {
            Input(InputType.Checkbox, attrs = { checked(foot.centered); onChange { onChange(foot.copy(centered = it.value)) } })
            Text(s.homeCmsFooterCenteredLabel)
        }
    }

    Div(attrs = { classes("bento-grid") }) {
        Div(attrs = { classes("col-span-6") }) {
            Field(s.homeCmsFooterBrandLabel) {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(foot.brandTitle)
                    onInput { onChange(foot.copy(brandTitle = it.value)) }
                })
            }
        }
        Div(attrs = { classes("col-span-6") }) {
            Field(s.homeCmsFooterCopyrightLabel) {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(foot.copyright)
                    onInput { onChange(foot.copy(copyright = it.value)) }
                })
            }
        }
    }

    Field(s.homeCmsFooterTaglineLabel) {
        TextArea(attrs = {
            classes("input-field"); attr("rows", "2"); value(foot.tagline)
            onInput { onChange(foot.copy(tagline = it.value)) }
        })
    }

    LinksListEditor(foot.links, s, includeStyle = false) { newLinks ->
        onChange(foot.copy(links = newLinks))
    }
}

@Composable
private fun BlogHeaderSectionEditor(
    header: HomeBlogHeaderConfig,
    isBaseLang: Boolean,
    s: AppStrings,
    onChange: (HomeBlogHeaderConfig) -> Unit
) {
    Div(attrs = {
        style {
            display(DisplayStyle.Flex)
            justifyContent(JustifyContent.SpaceBetween)
            alignItems(AlignItems.Center)
            flexWrap(FlexWrap.Wrap)
            gap(12.px)
            marginBottom(20.px)
            paddingBottom(14.px)
            property("border-bottom", "1px solid var(--glass-border)")
        }
    }) {
        H2(attrs = { classes("font-display"); style { margin(0.px); fontSize(1.3.cssRem) } }) {
            Text(s.homeCmsBlogHeaderTitle)
        }
        if (isBaseLang) {
            Label(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(8.px); cursor("pointer") } }) {
                Input(InputType.Checkbox, attrs = {
                    checked(header.visible)
                    onChange { onChange(header.copy(visible = it.value)) }
                })
                Text(s.homeCmsVisibleLabel)
            }
        }
    }

    Field(s.homeCmsPillLabel) {
        Input(InputType.Text, attrs = {
            classes("input-field"); value(header.pill)
            onInput { onChange(header.copy(pill = it.value)) }
        })
    }

    Div(attrs = { classes("bento-grid") }) {
        Div(attrs = { classes("col-span-6") }) {
            Field(s.homeCmsTitleLabel) {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(header.titlePrefix)
                    onInput { onChange(header.copy(titlePrefix = it.value)) }
                })
            }
        }
        Div(attrs = { classes("col-span-6") }) {
            Field("${s.homeCmsTitleLabel} (Gradient)") {
                Input(InputType.Text, attrs = {
                    classes("input-field"); value(header.titleGradient)
                    onInput { onChange(header.copy(titleGradient = it.value)) }
                })
            }
        }
    }

    Field(s.homeCmsSubtitleLabel) {
        TextArea(attrs = {
            classes("input-field"); attr("rows", "3"); value(header.subtitle)
            onInput { onChange(header.copy(subtitle = it.value)) }
        })
    }

    LinksListEditor(header.ctas, s, includeStyle = true) { newCtas ->
        onChange(header.copy(ctas = newCtas))
    }

    Div(attrs = {
        style {
            marginTop(20.px)
            padding(20.px)
            borderRadius(14.px)
            property("background", "var(--bg-elevated)")
            property("border", "1px solid var(--glass-border)")
        }
    }) {
        Div(attrs = {
            classes("font-mono")
            style {
                fontSize(0.75.cssRem)
                property("color", "var(--text-muted)")
                marginBottom(12.px)
            }
        }) { Text("/blog/ — ${s.adminPreviewShow}") }
        if (header.visible) {
            BlogHeaderRenderer(header)
        } else {
            P(attrs = { style { margin(0.px); property("color", "var(--warning)"); fontSize(0.88.cssRem) } }) {
                Text(s.homeCmsHiddenLabel)
            }
        }
    }
}

@Composable
private fun Field(label: String, content: @Composable () -> Unit) {
    Div(attrs = { style { marginBottom(14.px) } }) {
        Label(attrs = {
            style {
                display(DisplayStyle.Block)
                fontSize(0.84.cssRem)
                fontWeight(600)
                property("color", "var(--text-secondary)")
                marginBottom(6.px)
            }
        }) { Text(label) }
        content()
    }
}

@Composable
private fun SmallIconBtn(label: String, disabled: Boolean = false, onClickAction: () -> Unit) {
    Button(attrs = {
        classes("btn-secondary")
        attr("type", "button")
        if (disabled) attr("disabled", "true")
        style { padding(4.px, 9.px); fontSize(0.76.cssRem) }
        onClick { ev ->
            ev.stopPropagation()
            onClickAction()
        }
    }) { Text(label) }
}
