package ar.com.martinrevert.web.components

import androidx.compose.runtime.*
import ar.com.martinrevert.web.i18n.AppI18n
import ar.com.martinrevert.web.i18n.LocalAppLangState
import ar.com.martinrevert.web.model.ChatRequest
import ar.com.martinrevert.web.model.ChatResponse
import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.placeholder
import org.jetbrains.compose.web.css.*
import org.jetbrains.compose.web.dom.*
import org.w3c.fetch.Headers
import org.w3c.fetch.RequestInit
import kotlin.random.Random

private data class ChatMsg(val isUser: Boolean, val text: String)

private val widgetJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private fun getOrCreateSessionId(): String {
    val key = "robotito_session_id"
    val existing = runCatching { window.localStorage.getItem(key) }.getOrNull()
    if (!existing.isNullOrBlank()) return existing
    val created = "web-${Random.nextLong(100_000_000L, 999_999_999L)}"
    runCatching { window.localStorage.setItem(key, created) }
    return created
}

@Composable
fun RobotitoChatBox() {
    val currentLang = LocalAppLangState.current.value
    val s = AppI18n.stringsFor(currentLang)
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val sessionId = remember { getOrCreateSessionId() }
    var messages by remember { mutableStateOf<List<ChatMsg>>(emptyList()) }

    fun send(textToSend: String) {
        val clean = textToSend.trim()
        if (clean.isEmpty() || sending) return
        messages = messages + ChatMsg(isUser = true, text = clean)
        input = ""
        sending = true
        val activeLangCode = currentLang.code
        scope.launch {
            val reply = runCatching {
                val headers = Headers().apply { append("Content-Type", "application/json") }
                val payload = widgetJson.encodeToString(ChatRequest(sessionId, clean, activeLangCode))
                val res = window.fetch("/api/chat", RequestInit(method = "POST", headers = headers, body = payload)).await()
                val text = res.text().await()
                val parsed = widgetJson.decodeFromString<ChatResponse>(text)
                parsed.reply
            }.getOrElse { s.robotitoError }
            messages = messages + ChatMsg(isUser = false, text = reply)
            sending = false
        }
    }

    Div(attrs = {
        classes("glass-card")
        style {
            display(DisplayStyle.Flex)
            flexDirection(FlexDirection.Column)
            overflow("hidden")
            height(460.px)
            textAlign("left")
        }
    }) {
        // Header
        Div(attrs = {
            style {
                display(DisplayStyle.Flex)
                justifyContent(JustifyContent.SpaceBetween)
                alignItems(AlignItems.Center)
                padding(16.px, 20.px)
                property("border-bottom", "1px solid var(--glass-border)")
            }
        }) {
            Div(attrs = { style { display(DisplayStyle.Flex); alignItems(AlignItems.Center); gap(10.px) } }) {
                Span(attrs = { classes("status-dot") })
                Div {
                    Div(attrs = { classes("font-display"); style { fontWeight(700); fontSize(1.02.cssRem) } }) {
                        Text(s.robotitoTitle)
                    }
                    Div(attrs = { style { fontSize(0.76.cssRem); property("color", "var(--text-muted)") } }) {
                        Text(s.robotitoSubtitle)
                    }
                }
            }
            Span(attrs = { classes("pill") }) { Text(s.robotitoLivePill) }
        }

        // Messages area
        Div(attrs = { classes("robotito-messages") }) {
            Div(attrs = { classes("robotito-bubble-bot") }) {
                Text(s.robotitoWelcome)
            }
            messages.forEach { msg ->
                Div(attrs = {
                    classes(if (msg.isUser) "robotito-bubble-user" else "robotito-bubble-bot")
                }) {
                    Text(msg.text)
                }
            }
            if (sending) {
                Div(attrs = {
                    classes("robotito-bubble-bot")
                    style { property("color", "var(--text-muted)"); fontSize(0.86.cssRem) }
                }) {
                    Text(s.robotitoThinking)
                }
            }
        }

        // Quick suggestions
        if (messages.isEmpty() && !sending) {
            Div(attrs = {
                style {
                    display(DisplayStyle.Flex)
                    flexWrap(FlexWrap.Wrap)
                    gap(8.px)
                    padding(0.px, 16.px, 12.px, 16.px)
                }
            }) {
                listOf(s.robotitoPrompt1, s.robotitoPrompt2, s.robotitoPrompt3).forEach { prompt ->
                    Button(attrs = {
                        classes("pill")
                        attr("type", "button")
                        style { cursor("pointer"); fontSize(0.76.cssRem) }
                        onClick { send(prompt) }
                    }) { Text(prompt) }
                }
            }
        }

        // Input bar
        Div(attrs = {
            style {
                display(DisplayStyle.Flex)
                gap(10.px)
                padding(14.px, 16.px)
                property("border-top", "1px solid var(--glass-border)")
            }
        }) {
            Input(type = InputType.Text, attrs = {
                classes("input-field")
                placeholder(s.robotitoPlaceholder)
                attr("maxlength", "800")
                value(input)
                style { padding(11.px, 14.px); fontSize(0.92.cssRem) }
                onInput { input = it.value }
                onKeyDown { ev ->
                    if (ev.key == "Enter") {
                        ev.preventDefault()
                        send(input)
                    }
                }
            })
            Button(attrs = {
                classes("btn-primary")
                attr("type", "button")
                style { padding(11.px, 20.px); fontSize(0.9.cssRem) }
                onClick { send(input) }
            }) { Text(if (sending) "..." else s.robotitoSend) }
        }
    }
}
