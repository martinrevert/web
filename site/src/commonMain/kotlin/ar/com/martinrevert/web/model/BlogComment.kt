package ar.com.martinrevert.web.model

import kotlinx.serialization.Serializable

@Serializable
data class BlogComment(
    val id: Long = 0,
    val postId: Long = 0,
    val postTitle: String = "",
    val authorName: String = "",
    val content: String = "",
    val visible: Boolean = true,
    val createdAt: String = ""
)

@Serializable
data class CommentsResponse(
    val comments: List<BlogComment> = emptyList(),
    val challengePrompt: String = "",
    val challengeToken: String = ""
)

@Serializable
data class BlogCommentRequest(
    val postId: Long,
    val authorName: String,
    val content: String,
    val website: String = "",
    val challengeToken: String = "",
    val challengeAnswer: String = ""
)

@Serializable
data class CommentVisibilityRequest(
    val visible: Boolean
)
