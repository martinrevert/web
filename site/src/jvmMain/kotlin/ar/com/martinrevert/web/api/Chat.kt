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

private val chatJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private val httpClient: HttpClient = HttpClient.newBuilder()
    .version(HttpClient.Version.HTTP_1_1)
    .connectTimeout(Duration.ofSeconds(10))
    .build()

internal var chatWebhookUrlProvider: () -> String? = { System.getenv("N8N_CHAT_WEBHOOK_URL") }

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
        if (req.chatInput.isBlank()) {
            ctx.res.status = 400
            ctx.res.body = bodyOf(chatJson.encodeToString(ChatResponse(false, "Escribí un mensaje.")), "application/json")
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

        val normalizedLang = normalizeChatLang(req.lang)
        val n8nPayload = """{"action":"sendMessage","sessionId":${chatJson.encodeToString(req.sessionId)},"chatInput":${chatJson.encodeToString(req.chatInput)},"metadata":{"lang":${chatJson.encodeToString(normalizedLang)}}}"""

        val httpReq = HttpRequest.newBuilder()
            .uri(URI.create(webhookUrl))
            .timeout(Duration.ofSeconds(45))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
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
