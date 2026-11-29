package ar.com.martinrevert.web.i18n

import ar.com.martinrevert.web.data.CvData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class I18nAndCvTest {

    @Test
    fun langFromCodeParsesAllSupportedLanguagesAndLocales() {
        assertEquals(Lang.EN, Lang.fromCode("en"))
        assertEquals(Lang.ES, Lang.fromCode("es-AR"))
        assertEquals(Lang.DE, Lang.fromCode("de_DE"))
        assertEquals(Lang.FR, Lang.fromCode("FR"))
        assertEquals(Lang.PT, Lang.fromCode("pt-BR"))
        assertEquals(Lang.IT, Lang.fromCode("it"))
        assertEquals(Lang.ZH, Lang.fromCode("zh-Hans"))
        assertEquals(Lang.JA, Lang.fromCode("ja-JP"))
        assertNull(Lang.fromCode(null))
        assertNull(Lang.fromCode(""))
        assertNull(Lang.fromCode("ko"))
    }

    @Test
    fun allEightLanguageDictionariesAreCompleteAndNonBlank() {
        val allDictionaries = mapOf(
            Lang.EN to StringsEn,
            Lang.ES to StringsEs,
            Lang.DE to StringsDe,
            Lang.FR to StringsFr,
            Lang.PT to StringsPt,
            Lang.IT to StringsIt,
            Lang.ZH to StringsZh,
            Lang.JA to StringsJa
        )
        assertEquals(Lang.entries.size, allDictionaries.size)

        for ((lang, s) in allDictionaries) {
            val fields = listOf(
                s.homePageTitle, s.blogPageTitle, s.adminPageTitle,
                s.navHome, s.navCv, s.navBlog, s.navContact, s.navAdmin,
                s.themeDay, s.themeNight, s.footerTagline,
                s.heroBadge, s.heroTitlePrefix, s.heroTitleGradient, s.heroSubtitle,
                s.heroCtaContact, s.heroCtaCv, s.heroCtaBlog,
                s.bentoFocusPill, s.bentoFocusTitle, s.bentoFocusBody,
                s.bentoEcosystemPill, s.bentoEcosystemTitle, s.bentoEcosystemBody,
                s.bentoProfilesPill, s.bentoProfilesTitle, s.bentoStackOverflowSub,
                s.bentoBlogPill, s.bentoBlogTitle, s.bentoBlogViewAll, s.bentoBlogLoading, s.bentoBlogEmpty,
                s.readingTimeShort,
                s.cvPill, s.cvTitle, s.cvSubtitle, s.cvLinkedinCta,
                s.cvExpTitle, s.cvExpEmptyTitle, s.cvExpEmptyBody,
                s.cvEduTitle, s.cvEduEmptyBody, s.cvSkillsTitle,
                s.cvSkillCatLang, s.cvSkillCatMobileWeb, s.cvSkillCatBackendCloud,
                s.contactPill, s.contactTitle, s.contactBody, s.contactLinkedinCta, s.contactGithubCta,
                s.robotitoTitle, s.robotitoSubtitle, s.robotitoLivePill, s.robotitoWelcome,
                s.robotitoThinking, s.robotitoError, s.robotitoPrompt1, s.robotitoPrompt2, s.robotitoPrompt3,
                s.robotitoPlaceholder, s.robotitoSend,
                s.blogPill, s.blogTitlePrefix, s.blogTitleGradient, s.blogSubtitle,
                s.blogSearchPlaceholder, s.blogFilterAll, s.blogLoading, s.blogErrorPrefix,
                s.blogEmptyFilter, s.blogReadingTimeSuffix, s.blogBackLink, s.blogPostLoading,
                s.blogPostNotFoundTitle, s.blogPostNotFoundBody, s.blogPostGoList, s.blogByAuthor,
                s.adminPill, s.adminTitle, s.adminNewPost, s.adminViewBlog, s.adminPostsHeading,
                s.adminLoading, s.adminNoPosts, s.adminStatusPublished, s.adminStatusDraft,
                s.adminCreateHeading, s.adminEditHeadingPrefix, s.adminPreviewShow, s.adminPreviewHide,
                s.adminLabelTitle, s.adminPlaceholderTitle, s.adminLabelSlug, s.adminLabelTags,
                s.adminLabelExcerpt, s.adminPlaceholderExcerpt, s.adminLabelCover,
                s.adminLabelSeo, s.adminPlaceholderSeo, s.adminLabelContent, s.adminEditorPlaceholder,
                s.adminPublishedLabel, s.adminDraftLabel, s.adminDeleteBtn, s.adminDeleteConfirm,
                s.adminRetranslateBtn, s.adminSavingBtn, s.adminPublishBtn, s.adminSaveBtn,
                s.adminTitleRequired, s.adminSavedMsg, s.adminUpdatedMsg, s.adminDeletedMsg, s.adminRetranslatedMsg
            )
            assertTrue(fields.all { it.isNotBlank() }, "Found blank translation field in $lang")
        }
    }

    @Test
    fun selectLangNotifiesListenerAndUpdatesStrings() {
        var notified: Lang? = null
        AppI18n.setListener { notified = it }
        try {
            AppI18n.selectLang(Lang.JA)
            assertEquals(Lang.JA, notified)
            assertEquals(Lang.JA, AppI18n.currentLang)
            assertEquals(StringsJa, AppI18n.strings)
            assertEquals(StringsEs, AppI18n.stringsFor(Lang.ES))
        } finally {
            AppI18n.setListener(null)
            AppI18n.selectLang(Lang.EN)
        }
    }

    @Test
    fun cvDataHasThreeNonEmptySkillCategories() {
        assertEquals(3, CvData.skillCategories.size)
        assertTrue(CvData.skillCategories.all { it.title.isNotBlank() && it.skills.isNotEmpty() })
    }
}
