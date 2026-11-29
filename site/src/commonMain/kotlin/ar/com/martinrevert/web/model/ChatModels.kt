package ar.com.martinrevert.web.model

import kotlinx.serialization.Serializable

@Serializable
data class ChatRequest(
    val sessionId: String,
    val chatInput: String
)

@Serializable
data class ChatResponse(
    val ok: Boolean,
    val reply: String
)
