package ar.com.martinrevert.web.security

import ar.com.martinrevert.web.model.BlogCommentRequest
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

data class AntiSpamChallenge(
    val prompt: String,
    val token: String
)

sealed class AntiSpamResult {
    data object Ok : AntiSpamResult()
    data class Rejected(val statusCode: Int, val reason: String) : AntiSpamResult()
}

/**
 * Multi-layer, zero-dependency anti-spam protection for blog comments:
 * 1. Honeypot field (`website`)
 * 2. HMAC-signed math challenge + minimum submit time (1.5s) + expiry (1h)
 * 3. Per-IP sliding-window rate limiting
 * 4. Author/content length and spam-heuristic validation
 */
object CommentAntiSpam {
    internal const val MIN_SUBMIT_MS = 1_500L
    internal const val MAX_CHALLENGE_AGE_MS = 3_600_000L
    internal const val RATE_WINDOW_MS = 600_000L
    internal const val MAX_COMMENTS_PER_WINDOW = 5

    private val hmacSecret: ByteArray by lazy {
        val envSecret = System.getenv("COMMENT_HMAC_SECRET")?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString()
        envSecret.toByteArray(Charsets.UTF_8)
    }

    private val ipTimestamps = ConcurrentHashMap<String, MutableList<Long>>()

    private val spamPatterns = listOf(
        Regex("https?://\\S+", RegexOption.IGNORE_CASE),
        Regex("\\bwww\\.\\S+", RegexOption.IGNORE_CASE)
    )

    private val blockedSubstrings = listOf(
        "<script",
        "javascript:",
        "viagra",
        "cialis",
        "casino online",
        "crypto giveaway"
    )

    internal fun resetRateLimitsForTest() {
        ipTimestamps.clear()
    }

    fun hashIp(rawIp: String): String {
        val normalized = rawIp.trim().ifBlank { "unknown" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun createChallenge(nowMs: Long = System.currentTimeMillis()): AntiSpamChallenge {
        val a = Random.nextInt(1, 10)
        val b = Random.nextInt(1, 10)
        return createChallengeWithNumbers(a, b, nowMs)
    }

    internal fun createChallengeWithNumbers(a: Int, b: Int, nowMs: Long): AntiSpamChallenge {
        val payload = "$a:$b:$nowMs"
        val sig = sign(payload)
        return AntiSpamChallenge(
            prompt = "$a + $b",
            token = "$payload:$sig"
        )
    }

    fun validate(
        req: BlogCommentRequest,
        ipHash: String,
        nowMs: Long = System.currentTimeMillis()
    ): AntiSpamResult {
        if (req.website.isNotBlank()) {
            return AntiSpamResult.Rejected(400, "Spam detected")
        }

        val author = req.authorName.trim()
        if (author.length !in 2..80) {
            return AntiSpamResult.Rejected(400, "Author name must be between 2 and 80 characters")
        }

        val content = req.content.trim()
        if (content.length !in 3..2000) {
            return AntiSpamResult.Rejected(400, "Comment must be between 3 and 2000 characters")
        }

        val lower = content.lowercase()
        if (blockedSubstrings.any { lower.contains(it) }) {
            return AntiSpamResult.Rejected(400, "Comment rejected by anti-spam filter")
        }

        val urlCount = spamPatterns.sumOf { it.findAll(content).count() }
        if (urlCount > 2) {
            return AntiSpamResult.Rejected(400, "Too many links in comment")
        }

        val challengeCheck = verifyChallenge(req.challengeToken, req.challengeAnswer, nowMs)
        if (challengeCheck != null) {
            return challengeCheck
        }

        if (!checkAndRecordRateLimit(ipHash, nowMs)) {
            return AntiSpamResult.Rejected(429, "Too many comments. Please wait a few minutes.")
        }

        return AntiSpamResult.Ok
    }

    private fun verifyChallenge(token: String, answer: String, nowMs: Long): AntiSpamResult.Rejected? {
        val parts = token.split(":")
        if (parts.size != 4) {
            return AntiSpamResult.Rejected(400, "Invalid anti-spam challenge")
        }
        val a = parts[0].toIntOrNull()
        val b = parts[1].toIntOrNull()
        val issuedAt = parts[2].toLongOrNull()
        val providedSig = parts[3]
        if (a == null || b == null || issuedAt == null) {
            return AntiSpamResult.Rejected(400, "Invalid anti-spam challenge")
        }

        val expectedSig = sign("$a:$b:$issuedAt")
        if (!MessageDigest.isEqual(expectedSig.toByteArray(), providedSig.toByteArray())) {
            return AntiSpamResult.Rejected(400, "Invalid anti-spam challenge")
        }

        val elapsed = nowMs - issuedAt
        if (elapsed < MIN_SUBMIT_MS) {
            return AntiSpamResult.Rejected(400, "Submitted too quickly. Please try again.")
        }
        if (elapsed > MAX_CHALLENGE_AGE_MS) {
            return AntiSpamResult.Rejected(400, "Challenge expired. Please refresh and try again.")
        }

        val parsedAnswer = answer.trim().toIntOrNull()
        if (parsedAnswer == null || parsedAnswer != a + b) {
            return AntiSpamResult.Rejected(400, "Incorrect anti-spam answer")
        }

        return null
    }

    private fun checkAndRecordRateLimit(ipHash: String, nowMs: Long): Boolean {
        val list = ipTimestamps.computeIfAbsent(ipHash) { mutableListOf() }
        synchronized(list) {
            val cutoff = nowMs - RATE_WINDOW_MS
            list.removeAll { it < cutoff }
            if (list.size >= MAX_COMMENTS_PER_WINDOW) {
                return false
            }
            list.add(nowMs)
            return true
        }
    }

    private fun sign(payload: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(hmacSecret, "HmacSHA256"))
        return mac.doFinal(payload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
