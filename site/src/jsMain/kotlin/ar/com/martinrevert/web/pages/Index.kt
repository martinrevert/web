package ar.com.martinrevert.web.pages

import androidx.compose.runtime.*
import ar.com.martinrevert.web.api.BlogClient
import ar.com.martinrevert.web.api.HomeClient
import ar.com.martinrevert.web.components.HomeRenderer
import ar.com.martinrevert.web.components.PageLayout
import ar.com.martinrevert.web.i18n.AppI18n
import ar.com.martinrevert.web.i18n.LocalAppLangState
import ar.com.martinrevert.web.model.BlogPost
import com.varabyte.kobweb.core.Page
import kotlinx.browser.document

@Page
@Composable
fun HomePage() {
    val lang = LocalAppLangState.current.value
    val s = AppI18n.stringsFor(lang)
    var homeConfig by remember(lang) {
        mutableStateOf(HomeClient.loadCachedHome(lang.code) ?: HomeClient.defaultConfigForStrings(s))
    }
    var recentPosts by remember { mutableStateOf<List<BlogPost>>(emptyList()) }
    var postsLoading by remember { mutableStateOf(true) }

    LaunchedEffect(lang) {
        document.title = s.homePageTitle
        runCatching { HomeClient.fetchPublishedHome(lang.code) }
            .onSuccess { fetched ->
                if (fetched.sections.isNotEmpty() && !(fetched.isDefaultSeed && lang.code != "es")) {
                    homeConfig = fetched
                }
            }
        postsLoading = true
        runCatching { BlogClient.fetchPosts(includeDrafts = false, lang = lang.code) }
            .onSuccess { recentPosts = it.take(3) }
        postsLoading = false
    }

    PageLayout(homeConfigOverride = homeConfig) {
        HomeRenderer(
            config = homeConfig,
            recentPosts = recentPosts,
            postsLoading = postsLoading,
            s = s
        )
    }
}
