package ar.com.martinrevert.web

import androidx.compose.runtime.*
import ar.com.martinrevert.web.i18n.AppI18n
import ar.com.martinrevert.web.i18n.LocalAppLang
import ar.com.martinrevert.web.i18n.LocalAppStrings
import com.varabyte.kobweb.core.App
import com.varabyte.kobweb.silk.SilkApp
import com.varabyte.kobweb.silk.init.InitSilk
import com.varabyte.kobweb.silk.init.InitSilkContext
import com.varabyte.kobweb.silk.theme.colors.ColorMode
import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.compose.web.dom.Div

private const val THEME_STORAGE_KEY = "mr_theme"

@InitSilk
fun initTheme(ctx: InitSilkContext) {
    val saved = runCatching { window.localStorage.getItem(THEME_STORAGE_KEY) }.getOrNull()
    val initial = if (saved == "light") ColorMode.LIGHT else ColorMode.DARK
    ctx.config.initialColorMode = initial
    applyHtmlTheme(initial == ColorMode.DARK)
    AppI18n.syncHtmlLang()
}

fun applyHtmlTheme(isDark: Boolean) {
    val theme = if (isDark) "dark" else "light"
    document.documentElement?.setAttribute("data-theme", theme)
    runCatching { window.localStorage.setItem(THEME_STORAGE_KEY, theme) }
}

@App
@Composable
fun AppEntry(content: @Composable () -> Unit) {
    SilkApp {
        var colorMode by ColorMode.currentState
        var activeLang by remember { mutableStateOf(AppI18n.currentLang) }

        DisposableEffect(Unit) {
            AppI18n.setListener { activeLang = it }
            onDispose { AppI18n.setListener(null) }
        }

        LaunchedEffect(colorMode) {
            applyHtmlTheme(colorMode == ColorMode.DARK)
        }
        LaunchedEffect(activeLang) {
            AppI18n.syncHtmlLang()
        }
        LaunchedEffect(Unit) {
            pushGtmPageView()
        }
        Div(attrs = { classes("ambient-bg") })
        CompositionLocalProvider(
            LocalAppLang provides activeLang,
            LocalAppStrings provides AppI18n.stringsFor(activeLang)
        ) {
            key(activeLang) {
                content()
            }
        }
    }
}

private fun pushGtmPageView() {
    val path = runCatching { window.location.pathname + window.location.search }.getOrDefault("/")
    if (path.startsWith("/admin")) return
    val gtagFn = js("window.gtag")
    if (gtagFn != undefined) {
        val params = js("{}")
        params.page_path = path
        params.page_title = document.title
        params.page_lang = AppI18n.currentLang.code
        gtagFn("event", "page_view", params)
    }
}
