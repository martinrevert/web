package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.TestSupport
import ar.com.martinrevert.web.db.BlogDatabase
import ar.com.martinrevert.web.model.ApiResponse
import ar.com.martinrevert.web.model.BlogComment
import ar.com.martinrevert.web.model.BlogCommentRequest
import ar.com.martinrevert.web.model.BlogPostRequest
import ar.com.martinrevert.web.model.CommentVisibilityRequest
import ar.com.martinrevert.web.model.CommentsResponse
import ar.com.martinrevert.web.security.AntiSpamResult
import ar.com.martinrevert.web.security.CommentAntiSpam
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.text
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommentsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @BeforeTest
    fun setUp() {
        BlogDatabase.dataSourceOverride = TestSupport.createH2DataSource()
        CommentAntiSpam.resetRateLimitsForTest()
    }

    @AfterTest
    fun tearDown() {
        BlogDatabase.dataSourceOverride = null
        CommentAntiSpam.resetRateLimitsForTest()
    }

    @Test
    fun antiSpamValidatesHoneypotLengthsLinksChallengeAndRateLimit() {
        val t0 = 1_700_000_000_000L
        val challenge = CommentAntiSpam.createChallengeWithNumbers(3, 4, t0)
        val ipHash = CommentAntiSpam.hashIp("203.0.113.10")

        val valid = BlogCommentRequest(
            postId = 1L,
            authorName = "Ana",
            content = "Muy buen artículo sobre Kotlin.",
            website = "",
            challengeToken = challenge.token,
            challengeAnswer = "7"
        )
        assertEquals(AntiSpamResult.Ok, CommentAntiSpam.validate(valid, ipHash, t0 + 3_000L))

        val honeypot = CommentAntiSpam.validate(valid.copy(website = "https://spam.example"), ipHash, t0 + 3_000L)
        assertTrue(honeypot is AntiSpamResult.Rejected && honeypot.statusCode == 400)

        val shortAuthor = CommentAntiSpam.validate(valid.copy(authorName = "A"), ipHash, t0 + 3_000L)
        assertTrue(shortAuthor is AntiSpamResult.Rejected && shortAuthor.statusCode == 400)

        val shortContent = CommentAntiSpam.validate(valid.copy(content = "ok"), ipHash, t0 + 3_000L)
        assertTrue(shortContent is AntiSpamResult.Rejected && shortContent.statusCode == 400)

        val xssContent = CommentAntiSpam.validate(valid.copy(content = "Hello <script>alert(1)</script>"), ipHash, t0 + 3_000L)
        assertTrue(xssContent is AntiSpamResult.Rejected && xssContent.statusCode == 400)

        val tooManyLinks = CommentAntiSpam.validate(
            valid.copy(content = "Visit https://a.com https://b.com https://c.com now"),
            ipHash,
            t0 + 3_000L
        )
        assertTrue(tooManyLinks is AntiSpamResult.Rejected && tooManyLinks.statusCode == 400)

        val tooFast = CommentAntiSpam.validate(valid, ipHash, t0 + 500L)
        assertTrue(tooFast is AntiSpamResult.Rejected && tooFast.statusCode == 400)

        val expired = CommentAntiSpam.validate(valid, ipHash, t0 + CommentAntiSpam.MAX_CHALLENGE_AGE_MS + 1000L)
        assertTrue(expired is AntiSpamResult.Rejected && expired.statusCode == 400)

        val wrongAnswer = CommentAntiSpam.validate(valid.copy(challengeAnswer = "99"), ipHash, t0 + 3_000L)
        assertTrue(wrongAnswer is AntiSpamResult.Rejected && wrongAnswer.statusCode == 400)

        val badToken = CommentAntiSpam.validate(valid.copy(challengeToken = "bad:token"), ipHash, t0 + 3_000L)
        assertTrue(badToken is AntiSpamResult.Rejected && badToken.statusCode == 400)

        val tamperedSig = CommentAntiSpam.validate(valid.copy(challengeToken = "3:4:$t0:0000"), ipHash, t0 + 3_000L)
        assertTrue(tamperedSig is AntiSpamResult.Rejected && tamperedSig.statusCode == 400)

        // Rate limit: 1 already recorded above; 4 more pass, 6th fails with 429
        repeat(4) {
            assertEquals(AntiSpamResult.Ok, CommentAntiSpam.validate(valid, ipHash, t0 + 3_000L + it))
        }
        val rateLimited = CommentAntiSpam.validate(valid, ipHash, t0 + 4_000L)
        assertTrue(rateLimited is AntiSpamResult.Rejected && rateLimited.statusCode == 429)
    }

    @Test
    fun databaseCommentCrudAndVisibilityWork() {
        val publishedPost = BlogDatabase.createPost(BlogPostRequest(title = "Post 1", excerpt = "E", contentHtml = "<p>Hi</p>", published = true))
        val draftPost = BlogDatabase.createPost(BlogPostRequest(title = "Draft", excerpt = "E", contentHtml = "<p>Hi</p>", published = false))

        assertNull(BlogDatabase.createComment(draftPost.id, "Ana", "Cannot comment on draft", "hash"))
        assertNull(BlogDatabase.createComment(9999L, "Ana", "Missing post", "hash"))

        val created = BlogDatabase.createComment(publishedPost.id, "Carlos", "Gran post!", "hash1")
        assertNotNull(created)
        assertTrue(created.visible)
        assertEquals("Post 1", created.postTitle)

        assertEquals(1, BlogDatabase.listCommentsForPost(publishedPost.id, includeHidden = false).size)

        val hidden = BlogDatabase.updateCommentVisibility(created.id, false)
        assertNotNull(hidden)
        assertFalse(hidden.visible)

        assertEquals(0, BlogDatabase.listCommentsForPost(publishedPost.id, includeHidden = false).size)
        assertEquals(1, BlogDatabase.listCommentsForPost(publishedPost.id, includeHidden = true).size)
        assertEquals(1, BlogDatabase.listAllComments().size)

        assertNull(BlogDatabase.updateCommentVisibility(9999L, true))
        assertTrue(BlogDatabase.deleteComment(created.id))
        assertFalse(BlogDatabase.deleteComment(created.id))
    }

    @Test
    fun commentsEndpointFullLifecycleAndErrorPaths() = runBlocking {
        val post = BlogDatabase.createPost(BlogPostRequest(title = "API Post", excerpt = "E", contentHtml = "<p>Body</p>", published = true))

        // GET missing postId -> 400
        val badGet = TestSupport.apiContext(HttpMethod.GET)
        comments(badGet)
        assertEquals(400, badGet.res.status)

        // GET challenge + empty comments
        val getCtx = TestSupport.apiContext(HttpMethod.GET, params = mapOf("postId" to post.id.toString()))
        comments(getCtx)
        assertEquals(200, getCtx.res.status)
        val initialRes = json.decodeFromString<CommentsResponse>(getCtx.res.body!!.text()!!)
        assertTrue(initialRes.comments.isEmpty())
        assertTrue(initialRes.challengePrompt.contains("+"))

        // POST empty body -> 400
        val emptyPost = TestSupport.apiContext(HttpMethod.POST, bodyText = "")
        comments(emptyPost)
        assertEquals(400, emptyPost.res.status)

        // POST invalid JSON -> 400
        val badJsonPost = TestSupport.apiContext(HttpMethod.POST, bodyText = "{bad")
        comments(badJsonPost)
        assertEquals(400, badJsonPost.res.status)

        // POST valid comment using issued challenge after > 1.5s
        val tIssued = System.currentTimeMillis() - 3_000L
        val validChallenge = CommentAntiSpam.createChallengeWithNumbers(2, 5, tIssued)
        val postReq = BlogCommentRequest(
            postId = post.id,
            authorName = "Lucía",
            content = "Excelente explicación",
            challengeToken = validChallenge.token,
            challengeAnswer = "7"
        )
        val postCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            headers = mapOf("CF-Connecting-IP" to listOf("198.51.100.42")),
            bodyText = json.encodeToString(postReq)
        )
        comments(postCtx)
        assertEquals(201, postCtx.res.status)
        val created = json.decodeFromString<BlogComment>(postCtx.res.body!!.text()!!)
        assertEquals("Lucía", created.authorName)

        // POST to non-existent post -> 404
        val c2 = CommentAntiSpam.createChallengeWithNumbers(1, 2, tIssued)
        val missingPostCtx = TestSupport.apiContext(
            method = HttpMethod.POST,
            headers = mapOf("X-Forwarded-For" to listOf("198.51.100.43, 10.0.0.1")),
            bodyText = json.encodeToString(postReq.copy(postId = 9999L, challengeToken = c2.token, challengeAnswer = "3"))
        )
        comments(missingPostCtx)
        assertEquals(404, missingPostCtx.res.status)

        // PUT hide comment -> 200
        val hideCtx = TestSupport.apiContext(
            method = HttpMethod.PUT,
            params = mapOf("id" to created.id.toString()),
            bodyText = json.encodeToString(CommentVisibilityRequest(false))
        )
        comments(hideCtx)
        assertEquals(200, hideCtx.res.status)
        assertFalse(json.decodeFromString<BlogComment>(hideCtx.res.body!!.text()!!).visible)

        // GET public comments -> 0 visible; GET all=true -> 1 comment
        val publicGet = TestSupport.apiContext(HttpMethod.GET, params = mapOf("postId" to post.id.toString()))
        comments(publicGet)
        assertEquals(0, json.decodeFromString<CommentsResponse>(publicGet.res.body!!.text()!!).comments.size)

        val adminGetAll = TestSupport.apiContext(HttpMethod.GET, params = mapOf("all" to "true"))
        comments(adminGetAll)
        assertEquals(1, json.decodeFromString<List<BlogComment>>(adminGetAll.res.body!!.text()!!).size)

        val adminGetByPost = TestSupport.apiContext(HttpMethod.GET, params = mapOf("all" to "true", "postId" to post.id.toString()))
        comments(adminGetByPost)
        assertEquals(1, json.decodeFromString<List<BlogComment>>(adminGetByPost.res.body!!.text()!!).size)

        // PUT invalid id / missing comment
        val badPut = TestSupport.apiContext(HttpMethod.PUT, bodyText = "{}")
        comments(badPut)
        assertEquals(400, badPut.res.status)

        val notFoundPut = TestSupport.apiContext(
            HttpMethod.PUT,
            params = mapOf("id" to "9999"),
            bodyText = json.encodeToString(CommentVisibilityRequest(true))
        )
        comments(notFoundPut)
        assertEquals(404, notFoundPut.res.status)

        // DELETE comment -> 200, then 404
        val delCtx = TestSupport.apiContext(HttpMethod.DELETE, params = mapOf("id" to created.id.toString()))
        comments(delCtx)
        assertEquals(200, delCtx.res.status)
        assertTrue(json.decodeFromString<ApiResponse>(delCtx.res.body!!.text()!!).ok)

        val delAgain = TestSupport.apiContext(HttpMethod.DELETE, params = mapOf("id" to created.id.toString()))
        comments(delAgain)
        assertEquals(404, delAgain.res.status)

        val badDel = TestSupport.apiContext(HttpMethod.DELETE)
        comments(badDel)
        assertEquals(400, badDel.res.status)

        // Unsupported method -> 405
        val patchCtx = TestSupport.apiContext(HttpMethod.PATCH)
        comments(patchCtx)
        assertEquals(405, patchCtx.res.status)

        // DB outage -> 500
        BlogDatabase.dataSourceOverride = TestSupport.failingDataSource()
        val outageCtx = TestSupport.apiContext(HttpMethod.GET, params = mapOf("all" to "true"))
        comments(outageCtx)
        assertEquals(500, outageCtx.res.status)
    }
}
