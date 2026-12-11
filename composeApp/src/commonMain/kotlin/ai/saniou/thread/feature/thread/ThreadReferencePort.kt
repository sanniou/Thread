package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.feature.dialect.ThreadDialect
import androidx.compose.runtime.Immutable

/**
 * Source-side resolution of an in-body `>>No.N` quote.
 *
 * NMB's reply id is **not** a floor: jumping to it as a page asks the API for page
 * 65-million-something and fails with 页码超出范围. The reference endpoint
 * (`GET /Home/Forum/ref?id=`) is the only way to turn that id into a real post, so the
 * reader asks this port instead of reusing [ThreadEvent.JumpToFloor] for every source.
 *
 * The defaults are honest: a source without the endpoint reports unsupported and the
 * reader shows 引用不可用 rather than inventing a location.
 */
interface ThreadReferencePort {
    /** True when [resolveReference] is backed by a real endpoint for [sourceId]. */
    fun resolvesReferences(sourceId: String): Boolean = false

    suspend fun resolveReference(sourceId: String, id: Long): Result<Comment> =
        Result.failure(UnsupportedOperationException("该来源没有引用接口"))
}

/**
 * One referenced post, reduced to what the reference sheet draws.
 *
 * Kept as presentation data instead of the domain [Comment] because the sheet only needs
 * the reference's own identity, author hash, time, body and images — and because a
 * `Comment` is not stable enough to sit inside [ThreadState].
 */
@Immutable
data class ThreadReference(
    /** The id the chip asked for; this is what `>>No.<id>` copies. */
    val requestedId: Long,
    /** The server's own post id when it returned a different one. */
    val postId: String,
    val topicId: String,
    /** `No.<id>` exactly as the reference renders it. */
    val label: String,
    val authorName: String,
    val authorHash: String,
    /** Epoch millis, null when the payload carried no usable time. */
    val timeMs: Long?,
    val body: String,
    val images: List<PostMedia>,
    val isAdmin: Boolean = false,
)

/** The one reference sheet the reader can have open. */
@Immutable
data class ThreadReferenceState(
    val requestedId: Long? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val reference: ThreadReference? = null,
) {
    val open: Boolean get() = requestedId != null
}

/** The payload's blank-name sentinel; absence, never a name the sheet may print. */
private const val AnonymousNameSentinel = "无名氏"

/**
 * The reference's author line, resolved with the same dialect rule the reader uses.
 *
 * A hash-identity source (NMB) prints `user_hash`; 无名氏 is only its blank default, so it
 * must never reach the sheet. 匿名 is the fallback only when both the hash and a real name
 * are absent. Name-based sources (Tieba/Discourse) keep their display name untouched.
 */
private fun Author.referenceDisplayName(dialect: ThreadDialect): String {
    val rawName = name.trim()
    val sentinel = rawName == AnonymousNameSentinel &&
        (dialect.usesPlaceholderSentinels || dialect.authorIdentityIsId)
    if (dialect.authorIdentityIsId) {
        return id.ifBlank {
            rawName.takeUnless { sentinel }.orEmpty().ifBlank { "匿名" }
        }
    }
    return if (rawName.isBlank() || sentinel) "匿名" else rawName
}

/** Maps the fetched domain post onto the sheet's presentation model. */
internal fun Comment.toThreadReference(
    requestedId: Long,
    dialect: ThreadDialect,
): ThreadReference = ThreadReference(
    requestedId = requestedId,
    postId = id,
    topicId = topicId,
    label = postLabel?.takeIf { it.isNotBlank() } ?: "No.$id",
    authorName = author.referenceDisplayName(dialect),
    authorHash = author.id,
    timeMs = createdAt.toEpochMilliseconds().takeIf { it > 0 },
    body = content,
    images = images.mapIndexed { index, image ->
        PostMedia(
            id = "$requestedId-image-$index",
            url = image.originalUrl,
            thumbnailUrl = image.thumbnailUrl,
            description = image.name,
        )
    },
    isAdmin = isAdmin,
)
