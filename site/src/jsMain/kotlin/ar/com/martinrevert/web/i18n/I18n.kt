package ar.com.martinrevert.web.i18n

import androidx.compose.runtime.*
import kotlinx.browser.document
import kotlinx.browser.window

private const val LANG_STORAGE_KEY = "mr_lang"

enum class Lang(val code: String, val nativeLabel: String) {
    EN("en", "EN"),
    ES("es", "ES"),
    DE("de", "DE"),
    FR("fr", "FR"),
    PT("pt", "PT"),
    IT("it", "IT"),
    ZH("zh", "中文"),
    JA("ja", "日本語");

    companion object {
        fun fromCode(raw: String?): Lang? {
            if (raw.isNullOrBlank()) return null
            val primary = raw.trim().lowercase().substringBefore("-").substringBefore("_")
            return entries.firstOrNull { it.code == primary }
        }
    }
}

fun detectBrowserLang(): Lang {
    val navLangs = runCatching {
        val langs = window.navigator.languages
        buildList {
            for (i in 0 until langs.length) {
                add(langs[i])
            }
        }
    }.getOrDefault(emptyList())

    for (candidate in navLangs) {
        Lang.fromCode(candidate)?.let { return it }
    }
    Lang.fromCode(runCatching { window.navigator.language }.getOrNull())?.let { return it }
    return Lang.EN
}

fun detectDeviceLang(): Lang {
    val saved = runCatching { window.localStorage.getItem(LANG_STORAGE_KEY) }.getOrNull()
    Lang.fromCode(saved)?.let { return it }
    return detectBrowserLang()
}

val LocalAppLangState = compositionLocalOf<MutableState<Lang>> {
    mutableStateOf(Lang.EN)
}

object AppI18n {
    var currentLang: Lang = detectDeviceLang()
        private set

    fun hasManualLangPreference(): Boolean {
        val saved = runCatching { window.localStorage.getItem(LANG_STORAGE_KEY) }.getOrNull()
        return Lang.fromCode(saved) != null
    }

    fun syncToDeviceLang(): Lang {
        val detected = detectBrowserLang()
        currentLang = detected
        document.documentElement?.setAttribute("lang", detected.code)
        return detected
    }

    fun selectLang(lang: Lang) {
        currentLang = lang
        document.documentElement?.setAttribute("lang", lang.code)
        runCatching { window.localStorage.setItem(LANG_STORAGE_KEY, lang.code) }
    }

    fun syncHtmlLang() {
        document.documentElement?.setAttribute("lang", currentLang.code)
    }

    fun stringsFor(lang: Lang): AppStrings = when (lang) {
        Lang.EN -> StringsEn
        Lang.ES -> StringsEs
        Lang.DE -> StringsDe
        Lang.FR -> StringsFr
        Lang.PT -> StringsPt
        Lang.IT -> StringsIt
        Lang.ZH -> StringsZh
        Lang.JA -> StringsJa
    }

    val strings: AppStrings
        get() = stringsFor(currentLang)
}

/**
 * Android-style strongly-typed string dictionary.
 * Adding a field here enforces updating all 8 language files at compile time.
 */
data class AppStrings(
    // Document titles
    val homePageTitle: String,
    val blogPageTitle: String,
    val adminPageTitle: String,

    // Navigation & Footer
    val navHome: String,
    val navCv: String,
    val navBlog: String,
    val navContact: String,
    val navAdmin: String,
    val themeDay: String,
    val themeNight: String,
    val footerTagline: String,

    // Hero
    val heroBadge: String,
    val heroTitlePrefix: String,
    val heroTitleGradient: String,
    val heroSubtitle: String,
    val heroCtaContact: String,
    val heroCtaCv: String,
    val heroCtaBlog: String,

    // Bento Grid
    val bentoFocusPill: String,
    val bentoFocusTitle: String,
    val bentoFocusBody: String,
    val bentoEcosystemPill: String,
    val bentoEcosystemTitle: String,
    val bentoEcosystemBody: String,
    val bentoProfilesPill: String,
    val bentoProfilesTitle: String,
    val bentoStackOverflowSub: String,
    val bentoBlogPill: String,
    val bentoBlogTitle: String,
    val bentoBlogViewAll: String,
    val bentoBlogLoading: String,
    val bentoBlogEmpty: String,
    val readingTimeShort: String,

    // CV Section
    val cvPill: String,
    val cvTitle: String,
    val cvSubtitle: String,
    val cvLinkedinCta: String,
    val cvExpTitle: String,
    val cvExpEmptyTitle: String,
    val cvExpEmptyBody: String,
    val cvEduTitle: String,
    val cvEduEmptyBody: String,
    val cvSkillsTitle: String,
    val cvSkillCatLang: String,
    val cvSkillCatMobileWeb: String,
    val cvSkillCatBackendCloud: String,

    // Contact Section
    val contactPill: String,
    val contactTitle: String,
    val contactBody: String,
    val contactLinkedinCta: String,
    val contactGithubCta: String,

    // Robotito Chat
    val robotitoTitle: String,
    val robotitoSubtitle: String,
    val robotitoLivePill: String,
    val robotitoWelcome: String,
    val robotitoThinking: String,
    val robotitoError: String,
    val robotitoPrompt1: String,
    val robotitoPrompt2: String,
    val robotitoPrompt3: String,
    val robotitoPlaceholder: String,
    val robotitoSend: String,

    // Blog List & Post
    val blogPill: String,
    val blogTitlePrefix: String,
    val blogTitleGradient: String,
    val blogSubtitle: String,
    val blogSearchPlaceholder: String,
    val blogFilterAll: String,
    val blogLoading: String,
    val blogErrorPrefix: String,
    val blogEmptyFilter: String,
    val blogReadingTimeSuffix: String,
    val blogBackLink: String,
    val blogPostLoading: String,
    val blogPostNotFoundTitle: String,
    val blogPostNotFoundBody: String,
    val blogPostGoList: String,
    val blogByAuthor: String,

    // Admin CMS
    val adminPill: String,
    val adminTitle: String,
    val adminNewPost: String,
    val adminViewBlog: String,
    val adminPostsHeading: String,
    val adminLoading: String,
    val adminNoPosts: String,
    val adminStatusPublished: String,
    val adminStatusDraft: String,
    val adminCreateHeading: String,
    val adminEditHeadingPrefix: String,
    val adminPreviewShow: String,
    val adminPreviewHide: String,
    val adminLabelTitle: String,
    val adminPlaceholderTitle: String,
    val adminLabelSlug: String,
    val adminLabelTags: String,
    val adminLabelExcerpt: String,
    val adminPlaceholderExcerpt: String,
    val adminLabelCover: String,
    val adminLabelSeo: String,
    val adminPlaceholderSeo: String,
    val adminLabelContent: String,
    val adminEditorPlaceholder: String,
    val adminPublishedLabel: String,
    val adminDraftLabel: String,
    val adminDeleteBtn: String,
    val adminDeleteConfirm: String,
    val adminRetranslateBtn: String,
    val adminSavingBtn: String,
    val adminPublishBtn: String,
    val adminSaveBtn: String,
    val adminTitleRequired: String,
    val adminSavedMsg: String,
    val adminUpdatedMsg: String,
    val adminDeletedMsg: String,
    val adminRetranslatedMsg: String,

    // Blog Comments & Moderation
    val commentsHeading: String,
    val commentsEmpty: String,
    val commentsLoading: String,
    val commentAuthorLabel: String,
    val commentAuthorPlaceholder: String,
    val commentContentLabel: String,
    val commentContentPlaceholder: String,
    val commentChallengePrefix: String,
    val commentChallengePlaceholder: String,
    val commentSubmitBtn: String,
    val commentSubmittingBtn: String,
    val commentSubmittedMsg: String,
    val commentValidationMsg: String,
    val adminCommentsHeading: String,
    val adminCommentsEmpty: String,
    val adminCommentVisible: String,
    val adminCommentHidden: String,
    val adminCommentShowBtn: String,
    val adminCommentHideBtn: String,
    val adminCommentDeleteBtn: String,
    val adminCommentFilterAll: String,
    val adminCommentFilterVisible: String,
    val adminCommentFilterHidden: String,
    val adminCommentVisibilityUpdated: String,
    val adminCommentDeleted: String,

    // Admin Tabs & Home CMS
    val adminTabHome: String,
    val adminTabBlog: String,
    val adminViewHome: String,
    val homeCmsSaveDraft: String,
    val homeCmsPublishTranslate: String,
    val homeCmsRetranslate: String,
    val homeCmsResetDefault: String,
    val homeCmsResetConfirm: String,
    val homeCmsPreviewDesktop: String,
    val homeCmsPreviewMobile: String,
    val homeCmsSectionsHeading: String,
    val homeCmsHistoryHeading: String,
    val homeCmsRestoreBtn: String,
    val homeCmsTranslationsHeading: String,
    val homeCmsSaveTranslationBtn: String,
    val homeCmsVisibleLabel: String,
    val homeCmsHiddenLabel: String,
    val homeCmsAddCard: String,
    val homeCmsDuplicateCard: String,
    val homeCmsDeleteCard: String,
    val homeCmsCardTypeLabel: String,
    val homeCmsCardWidthLabel: String,
    val homeCmsCardHeightLabel: String,
    val homeCmsInteractiveLabel: String,
    val homeCmsPillLabel: String,
    val homeCmsTitleLabel: String,
    val homeCmsSubtitleLabel: String,
    val homeCmsBodyLabel: String,
    val homeCmsHtmlLabel: String,
    val homeCmsLinksLabel: String,
    val homeCmsAddLink: String,
    val homeCmsListItemsLabel: String,
    val homeCmsAddExp: String,
    val homeCmsAddEdu: String,
    val homeCmsAddSkillCat: String,
    val homeCmsChatFirstLabel: String,
    val homeCmsDraftSavedMsg: String,
    val homeCmsPublishedMsg: String,
    val homeCmsTranslatedMsg: String,
    val homeCmsTranslationSavedMsg: String,
    val homeCmsRollbackMsg: String,
    val homeCmsResetMsg: String,
    val homeCmsProcessing: String,
    val homeCmsTranslatingBg: String,
    val homeCmsTranslationErrorPrefix: String,
    val homeCmsPublishOnly: String,
    val homeCmsPublishedOnlyMsg: String,
    val homeCmsNavbarTitle: String,
    val homeCmsFooterTitle: String,
    val homeCmsNavStickyLabel: String,
    val homeCmsNavShowLogoLabel: String,
    val homeCmsNavShowLangLabel: String,
    val homeCmsNavShowThemeLabel: String,
    val homeCmsFooterCenteredLabel: String,
    val homeCmsFooterBrandLabel: String,
    val homeCmsFooterTaglineLabel: String,
    val homeCmsFooterCopyrightLabel: String,
    val homeCmsOpenNewTabLabel: String,
    val homeCmsBlogHeaderTitle: String,
    val adminEditBlogHeader: String,

    // Rich Blog Reader & Media Library
    val blogCopyCode: String,
    val blogCopiedCode: String,
    val blogTocHeading: String,
    val blogShareHeading: String,
    val blogCopyLink: String,
    val blogLinkCopied: String,
    val blogRelatedHeading: String,
    val blogPrevPost: String,
    val blogNextPost: String,
    val adminSplitView: String,
    val adminZenMode: String,
    val adminZenExit: String,
    val adminMediaLibrary: String,
    val adminMediaUpload: String,
    val adminMediaUploading: String,
    val adminMediaEmpty: String,
    val adminMediaInsert: String,
    val adminMediaSetCover: String,
    val adminMediaDelete: String,
    val adminUnsavedDraftFound: String,
    val adminRestoreDraft: String,
    val adminDiscardDraft: String,
    val adminSaveNoTranslateBtn: String,
    val adminSaveAndTranslateBtn: String,
    val adminSavedNoTextChangeMsg: String
)
