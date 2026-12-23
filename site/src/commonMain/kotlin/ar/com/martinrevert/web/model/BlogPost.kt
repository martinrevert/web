package ar.com.martinrevert.web.model

import kotlinx.serialization.Serializable

@Serializable
data class BlogPost(
    val id: Long = 0,
    val slug: String = "",
    val title: String = "",
    val excerpt: String = "",
    val contentHtml: String = "",
    val coverImageUrl: String = "",
    val tags: List<String> = emptyList(),
    val seoDescription: String = "",
    val published: Boolean = true,
    val readingTimeMinutes: Int = 3,
    val createdAt: String = "",
    val updatedAt: String = "",
    val lang: String = "en",
    val translatedLangs: List<String> = emptyList()
)

@Serializable
data class BlogPostRequest(
    val title: String,
    val slug: String = "",
    val excerpt: String = "",
    val contentHtml: String = "",
    val coverImageUrl: String = "",
    val tags: List<String> = emptyList(),
    val seoDescription: String = "",
    val published: Boolean = true
)

@Serializable
data class PostTranslation(
    val title: String = "",
    val excerpt: String = "",
    val contentHtml: String = "",
    val seoDescription: String = "",
    val tags: List<String> = emptyList()
)

@Serializable
data class TranslateWebhookResponse(
    val ok: Boolean = false,
    val translations: Map<String, PostTranslation> = emptyMap()
)

@Serializable
data class ApiResponse(
    val ok: Boolean,
    val message: String,
    val id: Long? = null
)

@Serializable
data class BlogTranslationJobStatus(
    val postId: Long = 0,
    val status: String = "IDLE", // IDLE | RUNNING | DONE | ERROR
    val message: String = "",
    val translatedCount: Int = 0,
    val totalCount: Int = 8,
    val elapsedSeconds: Long = 0,
    val updatedAt: String = ""
)
