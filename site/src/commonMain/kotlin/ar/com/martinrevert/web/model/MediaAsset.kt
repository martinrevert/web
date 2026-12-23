package ar.com.martinrevert.web.model

import kotlinx.serialization.Serializable

@Serializable
data class MediaAsset(
    val id: Long = 0,
    val objectKey: String,
    val originalName: String,
    val contentType: String,
    val sizeBytes: Long,
    val url: String,
    val altText: String = "",
    val createdAt: String = ""
)
