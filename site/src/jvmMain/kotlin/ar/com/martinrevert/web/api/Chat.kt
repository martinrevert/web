package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.model.ChatRequest
import ar.com.martinrevert.web.model.ChatResponse
import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.bodyOf
import com.varabyte.kobweb.api.http.text
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

private val chatJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private val httpClient: HttpClient = HttpClient.newBuilder()
    .version(HttpClient.Version.HTTP_1_1)
    .connectTimeout(Duration.ofSeconds(10))
    .build()

internal const val MAX_CHAT_INPUT_LENGTH = 800
internal const val MAX_SESSION_TURNS = 15
internal const val RATE_LIMIT_WINDOW_MS = 60_000L
internal const val RATE_LIMIT_MAX_REQUESTS = 10
private const val SESSION_TTL_MS = 24 * 60 * 60 * 1000L
private val SESSION_ID_REGEX = Regex("^[a-zA-Z0-9_-]{3,64}$")

internal var chatWebhookUrlProvider: () -> String? = { System.getenv("N8N_CHAT_WEBHOOK_URL") }

internal var chatWebhookAuthProvider: () -> Pair<String, String>? = {
    val user = System.getenv("N8N_CHAT_BASIC_AUTH_USER")?.trim().orEmpty()
    val pass = System.getenv("N8N_CHAT_BASIC_AUTH_PASS")?.trim().orEmpty()
    if (user.isNotEmpty() && pass.isNotEmpty()) user to pass else null
}

internal var chatClock: () -> Long = { System.currentTimeMillis() }

private data class SessionTurnRecord(val count: Int, val lastSeenMs: Long)

private val ipRequestTimestamps = ConcurrentHashMap<String, MutableList<Long>>()
private val sessionTurns = ConcurrentHashMap<String, SessionTurnRecord>()

internal fun resetChatGuardsForTest() {
    ipRequestTimestamps.clear()
    sessionTurns.clear()
}

internal fun isRateLimited(clientKey: String, nowMs: Long = chatClock()): Boolean {
    val list = ipRequestTimestamps.computeIfAbsent(clientKey) { mutableListOf() }
    synchronized(list) {
        val cutoff = nowMs - RATE_LIMIT_WINDOW_MS
        list.removeAll { it < cutoff }
        if (list.size >= RATE_LIMIT_MAX_REQUESTS) {
            return true
        }
        list.add(nowMs)
        return false
    }
}

internal fun incrementAndCheckSessionTurn(sessionId: String, nowMs: Long = chatClock()): Boolean {
    sessionTurns.entries.removeIf { nowMs - it.value.lastSeenMs > SESSION_TTL_MS }
    var exceeded = false
    sessionTurns.compute(sessionId) { _, existing ->
        val current = existing?.count ?: 0
        if (current >= MAX_SESSION_TURNS) {
            exceeded = true
            SessionTurnRecord(current, nowMs)
        } else {
            SessionTurnRecord(current + 1, nowMs)
        }
    }
    return exceeded
}

private fun extractClientIp(ctx: ApiContext): String {
    val cfIp = ctx.req.headers["CF-Connecting-IP"]?.trim()
    if (!cfIp.isNullOrBlank()) return cfIp
    val xff = ctx.req.headers["X-Forwarded-For"]
        ?.split(",")
        ?.firstOrNull()
        ?.trim()
    if (!xff.isNullOrBlank()) return xff
    return "direct"
}

@Api
suspend fun chat(ctx: ApiContext) {
    if (ctx.req.method != HttpMethod.POST) {
        ctx.res.status = 405
        ctx.res.body = bodyOf(chatJson.encodeToString(ChatResponse(false, "Método no permitido")), "application/json")
        return
    }

    try {
        val raw = ctx.req.body?.text() ?: ""
        val req = chatJson.decodeFromString<ChatRequest>(raw)
        val normalizedLang = normalizeChatLang(req.lang)
        val cleanInput = req.chatInput.trim()
        val cleanSession = req.sessionId.trim()

        if (cleanInput.isBlank()) {
            ctx.res.status = 400
            ctx.res.body = bodyOf(chatJson.encodeToString(ChatResponse(false, "Escribí un mensaje.")), "application/json")
            return
        }

        if (!SESSION_ID_REGEX.matches(cleanSession)) {
            ctx.res.status = 400
            ctx.res.body = bodyOf(chatJson.encodeToString(ChatResponse(false, "Invalid session identifier.")), "application/json")
            return
        }

        if (cleanInput.length > MAX_CHAT_INPUT_LENGTH) {
            ctx.res.status = 400
            ctx.res.body = bodyOf(
                chatJson.encodeToString(ChatResponse(false, chatMessageTooLong(normalizedLang))),
                "application/json"
            )
            return
        }

        val clientIp = extractClientIp(ctx)
        if (isRateLimited(clientIp)) {
            ctx.res.status = 429
            ctx.res.body = bodyOf(
                chatJson.encodeToString(ChatResponse(false, chatRateLimited(normalizedLang))),
                "application/json"
            )
            return
        }

        if (incrementAndCheckSessionTurn(cleanSession)) {
            ctx.res.status = 200
            ctx.res.body = bodyOf(
                chatJson.encodeToString(ChatResponse(true, chatTurnLimitReached(normalizedLang))),
                "application/json"
            )
            return
        }

        val webhookUrl = chatWebhookUrlProvider()
            ?: run {
                ctx.res.status = 503
                ctx.res.body = bodyOf(
                    chatJson.encodeToString(ChatResponse(false, "Chat service is not configured.")),
                    "application/json"
                )
                return
            }

        val n8nPayload = """{"action":"sendMessage","sessionId":${chatJson.encodeToString(cleanSession)},"chatInput":${chatJson.encodeToString(cleanInput)},"metadata":{"lang":${chatJson.encodeToString(normalizedLang)}}}"""

        val httpReqBuilder = HttpRequest.newBuilder()
            .uri(URI.create(webhookUrl))
            .timeout(Duration.ofSeconds(45))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")

        chatWebhookAuthProvider()?.let { (user, pass) ->
            val encoded = Base64.getEncoder().encodeToString("$user:$pass".toByteArray(Charsets.UTF_8))
            httpReqBuilder.header("Authorization", "Basic $encoded")
        }

        val httpReq = httpReqBuilder
            .POST(HttpRequest.BodyPublishers.ofString(n8nPayload))
            .build()

        val httpRes = httpClient.send(httpReq, HttpResponse.BodyHandlers.ofString())
        if (httpRes.statusCode() !in 200..299) {
            ctx.res.status = 502
            ctx.res.body = bodyOf(
                chatJson.encodeToString(ChatResponse(false, "Robotito no pudo responder ahora (HTTP ${httpRes.statusCode()}).")),
                "application/json"
            )
            return
        }

        val replyText = extractReply(httpRes.body())
        ctx.res.body = bodyOf(chatJson.encodeToString(ChatResponse(true, replyText)), "application/json")
    } catch (e: Exception) {
        ctx.res.status = 500
        ctx.res.body = bodyOf(
            chatJson.encodeToString(ChatResponse(false, "Error al conectar con Robotito: ${e.message ?: "desconocido"}")),
            "application/json"
        )
    }
}

private val supportedChatLangs = setOf("en", "es", "de", "fr", "pt", "it", "zh", "ja")

internal fun normalizeChatLang(raw: String?): String {
    val primary = raw?.trim()?.lowercase()?.substringBefore("-")?.substringBefore("_").orEmpty()
    return if (primary in supportedChatLangs) primary else "en"
}

internal fun chatMessageTooLong(lang: String): String = when (lang) {
    "es" -> "Tu mensaje es demasiado largo (máximo $MAX_CHAT_INPUT_LENGTH caracteres). ¿Podés resumirlo un poco?"
    "de" -> "Deine Nachricht ist zu lang (maximal $MAX_CHAT_INPUT_LENGTH Zeichen). Kannst du sie etwas kürzen?"
    "fr" -> "Votre message est trop long ($MAX_CHAT_INPUT_LENGTH caractères maximum). Pouvez-vous le raccourcir un peu ?"
    "pt" -> "Sua mensagem é muito longa (máximo de $MAX_CHAT_INPUT_LENGTH caracteres). Pode resumi-la um pouco?"
    "it" -> "Il tuo messaggio è troppo lungo (massimo $MAX_CHAT_INPUT_LENGTH caratteri). Puoi riassumerlo un po'?"
    "zh" -> "您的消息太长（最多 $MAX_CHAT_INPUT_LENGTH 个字符）。能否稍微精简一下？"
    "ja" -> "メッセージが長すぎます（最大 $MAX_CHAT_INPUT_LENGTH 文字）。もう少し短くしていただけますか？"
    else -> "Your message is too long (maximum $MAX_CHAT_INPUT_LENGTH characters). Could you shorten it a bit?"
}

internal fun chatRateLimited(lang: String): String = when (lang) {
    "es" -> "Estás enviando mensajes muy rápido. Esperá unos segundos y volvé a intentarlo."
    "de" -> "Du sendest Nachrichten etwas zu schnell. Bitte warte ein paar Sekunden und versuche es erneut."
    "fr" -> "Vous envoyez des messages trop rapidement. Veuillez patienter quelques secondes et réessayer."
    "pt" -> "Você está enviando mensagens rápido demais. Aguarde alguns segundos e tente novamente."
    "it" -> "Stai inviando messaggi troppo velocemente. Attendi qualche secondo e riprova."
    "zh" -> "您发送消息太快了，请稍等几秒后再试。"
    "ja" -> "メッセージの送信が速すぎます。数秒待ってからもう一度お試しください。"
    else -> "You're sending messages a bit too quickly. Please wait a few seconds and try again."
}

internal fun chatTurnLimitReached(lang: String): String = when (lang) {
    "es" -> "¡Gracias por charlar conmigo! Llegamos al límite de $MAX_SESSION_TURNS mensajes para esta sesión. Si querés seguir conversando o hablar directamente con Martin, podés escribirle por LinkedIn (https://www.linkedin.com/in/martinrevert) o desde la sección de Contacto en https://martinrevert.com.ar/#contacto."
    "de" -> "Vielen Dank für das nette Gespräch! Wir haben das Limit von $MAX_SESSION_TURNS Nachrichten für diese Sitzung erreicht. Wenn du weiterplaudern oder Martin direkt erreichen möchtest, schreib ihm gerne über LinkedIn (https://www.linkedin.com/in/martinrevert) oder über den Kontaktbereich auf https://martinrevert.com.ar/#contacto."
    "fr" -> "Merci d'avoir discuté avec moi ! Nous avons atteint la limite de $MAX_SESSION_TURNS messages pour cette session. Si vous souhaitez poursuivre la conversation ou contacter Martin directement, n'hésitez pas à lui écrire sur LinkedIn (https://www.linkedin.com/in/martinrevert) ou via la section Contact sur https://martinrevert.com.ar/#contacto."
    "pt" -> "Obrigado por conversar comigo! Chegamos ao limite de $MAX_SESSION_TURNS mensagens nesta sessão. Se quiser continuar a conversa ou falar diretamente com o Martin, pode chamá-lo no LinkedIn (https://www.linkedin.com/in/martinrevert) ou pela seção de Contato em https://martinrevert.com.ar/#contacto."
    "it" -> "Grazie per aver chiacchierato con me! Abbiamo raggiunto il limite di $MAX_SESSION_TURNS messaggi per questa sessione. Se vuoi continuare la conversazione o contattare direttamente Martin, puoi scrivergli su LinkedIn (https://www.linkedin.com/in/martinrevert) oppure dalla sezione Contatti su https://martinrevert.com.ar/#contacto."
    "zh" -> "感谢与我交流！本次会话已达到 $MAX_SESSION_TURNS 条消息的上限。如果您想继续沟通或直接联系 Martin，欢迎通过 LinkedIn（https://www.linkedin.com/in/martinrevert）或网站的联系页面（https://martinrevert.com.ar/#contacto）与他联系。"
    "ja" -> "お話しいただきありがとうございました！このセッションのメッセージ上限（$MAX_SESSION_TURNS 件）に達しました。引き続きご相談や Martin への直接のご連絡をご希望の場合は、LinkedIn（https://www.linkedin.com/in/martinrevert）またはサイトの連絡先セクション（https://martinrevert.com.ar/#contacto）からお気軽にご連絡ください。"
    else -> "Thanks for chatting with me! We've reached the $MAX_SESSION_TURNS-message limit for this session. If you'd like to continue the conversation or reach out to Martin directly, feel free to connect on LinkedIn (https://www.linkedin.com/in/martinrevert) or via the Contact section at https://martinrevert.com.ar/#contacto."
}

internal fun extractReply(body: String): String {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return "No recibí respuesta de Robotito."
    return runCatching {
        val el = chatJson.parseToJsonElement(trimmed)
        val obj = when (el) {
            is JsonObject -> el
            is JsonArray -> el.firstOrNull() as? JsonObject
            else -> null
        }
        obj?.get("output")?.jsonPrimitive?.contentOrNull
            ?: obj?.get("text")?.jsonPrimitive?.contentOrNull
            ?: obj?.get("response")?.jsonPrimitive?.contentOrNull
            ?: obj?.get("message")?.jsonPrimitive?.contentOrNull
            ?: trimmed
    }.getOrDefault(trimmed)
}
