package ar.com.martinrevert.web.components

import androidx.compose.runtime.*
import ar.com.martinrevert.web.api.HomeClient
import ar.com.martinrevert.web.applyHtmlTheme
import ar.com.martinrevert.web.i18n.AppI18n
import ar.com.martinrevert.web.i18n.Lang
import ar.com.martinrevert.web.i18n.LocalAppLangState
import ar.com.martinrevert.web.model.HomeFooterConfig
import ar.com.martinrevert.web.model.HomeLinkStyle
import ar.com.martinrevert.web.model.HomeNavbarConfig
import ar.com.martinrevert.web.model.HomePageConfig
import com.varabyte.kobweb.silk.theme.colors.ColorMode
import kotlinx.browser.document
import org.jetbrains.compose.web.attributes.selected
import org.jetbrains.compose.web.css.*
import org.jetbrains.compose.web.dom.*
import org.w3c.dom.svg.SVGElement

@Composable
fun PageLayout(
    homeConfigOverride: HomePageConfig? = null,
    content: @Composable () -> Unit
) {
    val currentLang = LocalAppLangState.current.value
    val s = AppI18n.stringsFor(currentLang)
    var loadedConfig by remember(currentLang) {
        mutableStateOf(homeConfigOverride ?: HomeClient.loadCachedHome(currentLang.code))
    }

    LaunchedEffect(currentLang, homeConfigOverride) {
        if (homeConfigOverride != null) {
            loadedConfig = homeConfigOverride
            return@LaunchedEffect
        }
        runCatching { HomeClient.fetchPublishedHome(currentLang.code) }
            .onSuccess { fetched ->
                if (!(fetched.isDefaultSeed && currentLang.code != "es")) {
                    loadedConfig = fetched
                }
            }
    }

    val effectiveConfig = homeConfigOverride ?: loadedConfig
    val navConfig = effectiveConfig?.navbar ?: HomeClient.defaultNavbarForStrings(s)
    val footerConfig = effectiveConfig?.footer ?: HomeClient.defaultFooterForStrings(s)

    Div(attrs = {
        style {
            minHeight(100.vh)
            display(DisplayStyle.Flex)
            flexDirection(FlexDirection.Column)
        }
    }) {
        SiteHeader(navConfig)
        Main(attrs = {
            style {
                flex(1)
            }
        }) {
            content()
        }
        SiteFooter(footerConfig)
    }
}

@Composable
fun SiteHeader(config: HomeNavbarConfig? = null) {
    var colorMode by ColorMode.currentState
    val isDark = colorMode == ColorMode.DARK
    var currentLang by LocalAppLangState.current
    val s = AppI18n.stringsFor(currentLang)
    val nav = config ?: HomeClient.defaultNavbarForStrings(s)
    if (!nav.visible) return

    Header(attrs = {
        style {
            padding(16.px, 24.px, 0.px, 24.px)
            position(if (nav.sticky) Position.Sticky else Position.Relative)
            if (nav.sticky) top(0.px)
            property("z-index", "50")
        }
    }) {
        Nav(attrs = {
            classes("glass-nav")
            attr("aria-label", "Main navigation")
        }) {
            if (nav.showLogo) {
                A(href = "/", attrs = {
                    attr("aria-label", nav.brandAriaLabel.ifBlank { "martinrevert.com.ar" })
                    style {
                        display(DisplayStyle.Flex)
                        alignItems(AlignItems.Center)
                        property("flex-shrink", "0")
                        color(Color("var(--text-primary)"))
                    }
                }) {
                    HorizontalBrandLogo()
                }
            }

            Div(attrs = { classes("nav-links") }) {
                nav.links.forEach { link ->
                    val cls = when (link.style) {
                        HomeLinkStyle.PRIMARY -> "btn-primary"
                        HomeLinkStyle.SECONDARY -> "btn-secondary"
                        HomeLinkStyle.SUBTLE -> "nav-link"
                    }
                    A(href = link.href.ifBlank { "/" }, attrs = {
                        classes(cls)
                        if (link.style != HomeLinkStyle.SUBTLE) {
                            style {
                                padding(7.px, 14.px)
                                borderRadius(999.px)
                                fontSize(0.84.cssRem)
                            }
                        }
                        if (link.openInNewTab) {
                            attr("target", "_blank")
                            attr("rel", "noopener noreferrer")
                        }
                    }) { Text(link.label) }
                }

                if (nav.showLanguageSelector) {
                    Select(attrs = {
                        attr("aria-label", "Language")
                        style {
                            padding(7.px, 10.px)
                            borderRadius(999.px)
                            fontSize(0.82.cssRem)
                            fontWeight(600)
                            property("background", "var(--glass-bg)")
                            property("color", "var(--text-primary)")
                            property("border", "1px solid var(--glass-border-strong)")
                            cursor("pointer")
                            outline("none")
                        }
                        onChange { ev ->
                            val picked = Lang.fromCode(ev.target.value)
                            if (picked != null) {
                                currentLang = picked
                                AppI18n.selectLang(picked)
                            }
                        }
                    }) {
                        Lang.entries.forEach { lang ->
                            Option(value = lang.code, attrs = {
                                if (lang == currentLang) selected()
                                style {
                                    property("background", "var(--bg-elevated)")
                                    property("color", "var(--text-primary)")
                                }
                            }) {
                                Text(lang.nativeLabel)
                            }
                        }
                    }
                }

                if (nav.showThemeToggle) {
                    Button(attrs = {
                        classes("btn-secondary")
                        attr("type", "button")
                        style {
                            padding(8.px, 14.px)
                            borderRadius(999.px)
                            fontSize(0.84.cssRem)
                            property("display", "inline-flex")
                            alignItems(AlignItems.Center)
                            gap(6.px)
                        }
                        onClick {
                            val next = if (isDark) ColorMode.LIGHT else ColorMode.DARK
                            colorMode = next
                            applyHtmlTheme(next == ColorMode.DARK)
                        }
                    }) {
                        Span(attrs = {
                            attr("aria-hidden", "true")
                            style {
                                fontSize(1.0.cssRem)
                                property("line-height", "1")
                            }
                        }) {
                            Text(if (isDark) "\u2600\uFE0F" else "\uD83C\uDF19")
                        }
                        Text(if (isDark) s.themeDay else s.themeNight)
                    }
                }
            }
        }
    }
}

@Composable
fun SiteFooter(config: HomeFooterConfig? = null) {
    val s = AppI18n.stringsFor(LocalAppLangState.current.value)
    val foot = config ?: HomeClient.defaultFooterForStrings(s)
    if (!foot.visible) return

    Footer(attrs = {
        style {
            padding(48.px, 24.px, 40.px, 24.px)
            property("border-top", "1px solid var(--glass-border)")
            marginTop(64.px)
        }
    }) {
        Div(attrs = {
            classes("container")
            style {
                display(DisplayStyle.Flex)
                if (foot.centered) {
                    flexDirection(FlexDirection.Column)
                    alignItems(AlignItems.Center)
                    property("text-align", "center")
                } else {
                    flexWrap(FlexWrap.Wrap)
                    justifyContent(JustifyContent.SpaceBetween)
                    alignItems(AlignItems.Center)
                }
                gap(20.px)
            }
        }) {
            Div {
                if (foot.brandTitle.isNotBlank()) {
                    Div(attrs = {
                        classes("font-display")
                        style {
                            fontWeight(700)
                            fontSize(1.05.cssRem)
                            marginBottom(6.px)
                        }
                    }) {
                        Text(foot.brandTitle)
                    }
                }
                if (foot.tagline.isNotBlank()) {
                    P(attrs = {
                        style {
                            margin(0.px)
                            fontSize(0.88.cssRem)
                            property("color", "var(--text-muted)")
                        }
                    }) {
                        Text(foot.tagline)
                    }
                }
                if (foot.copyright.isNotBlank()) {
                    P(attrs = {
                        style {
                            margin(6.px, 0.px, 0.px, 0.px)
                            fontSize(0.8.cssRem)
                            property("color", "var(--text-muted)")
                        }
                    }) {
                        Text(foot.copyright)
                    }
                }
            }

            if (foot.links.isNotEmpty()) {
                Div(attrs = {
                    style {
                        display(DisplayStyle.Flex)
                        flexWrap(FlexWrap.Wrap)
                        if (foot.centered) justifyContent(JustifyContent.Center)
                        gap(18.px)
                        fontSize(0.88.cssRem)
                        property("color", "var(--text-secondary)")
                    }
                }) {
                    foot.links.forEach { link ->
                        val href = link.href.ifBlank { "#" }
                        val isLlmsLink = href.trim().endsWith("/llms.txt", ignoreCase = true)
                        A(href = href, attrs = {
                            if (isLlmsLink) {
                                classes("llms-crawler-link")
                                attr("aria-hidden", "true")
                                attr("tabindex", "-1")
                                attr("rel", if (link.openInNewTab) "nofollow noopener noreferrer" else "nofollow")
                            } else if (link.openInNewTab) {
                                attr("rel", "noopener noreferrer")
                            }
                            if (link.openInNewTab) {
                                attr("target", "_blank")
                            }
                        }) { Text(link.label) }
                    }
                }
            }
        }
    }
}

private fun svgTag(tagName: String): ElementBuilder<SVGElement> = object : ElementBuilder<SVGElement> {
    override fun create(): SVGElement = document.createElementNS("http://www.w3.org/2000/svg", tagName) as SVGElement
}

@Composable
private fun SvgRect(x: String, y: String, width: String, height: String, rx: String, fill: String) {
    TagElement(
        elementBuilder = svgTag("rect"),
        applyAttrs = {
            attr("x", x)
            attr("y", y)
            attr("width", width)
            attr("height", height)
            attr("rx", rx)
            attr("fill", fill)
        },
        content = null
    )
}

/**
 * Horizontal brand logo matching `/logohorizontal.svg`, adapting foreground color to Dark/Light theme.
 */
@Composable
private fun HorizontalBrandLogo() {
    TagElement(
        elementBuilder = svgTag("svg"),
        applyAttrs = {
            attr("viewBox", "0 0 336 64")
            attr("width", "189")
            attr("height", "36")
            attr("aria-hidden", "true")
            style {
                display(DisplayStyle.Block)
                height(36.px)
                property("width", "auto")
                maxWidth(100.percent)
            }
        }
    ) {
        TagElement(elementBuilder = svgTag("g"), applyAttrs = { attr("id", "simbolo") }) {
            SvgRect(x = "8", y = "17", width = "11", height = "37", rx = "2", fill = "currentColor")
            SvgRect(x = "23", y = "10", width = "11", height = "28", rx = "2", fill = "var(--accent-primary)")
            SvgRect(x = "23", y = "42", width = "11", height = "12", rx = "2", fill = "currentColor")
            SvgRect(x = "38", y = "17", width = "11", height = "37", rx = "2", fill = "currentColor")
        }
        TagElement(
            elementBuilder = svgTag("text"),
            applyAttrs = {
                attr("x", "64")
                attr("y", "41")
                attr("font-family", "'Inter', 'Segoe UI', system-ui, -apple-system, sans-serif")
                attr("font-size", "24")
                attr("letter-spacing", "-0.5")
            }
        ) {
            TagElement(
                elementBuilder = svgTag("tspan"),
                applyAttrs = {
                    attr("font-weight", "700")
                    attr("fill", "currentColor")
                }
            ) {
                Text("martinrevert")
            }
            TagElement(
                elementBuilder = svgTag("tspan"),
                applyAttrs = {
                    attr("font-weight", "500")
                    attr("fill", "var(--accent-primary)")
                }
            ) {
                Text(".com.ar")
            }
        }
    }
}
