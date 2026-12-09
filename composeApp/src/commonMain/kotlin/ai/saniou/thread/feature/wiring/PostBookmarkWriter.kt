package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.bookmark.BookmarkMutation
import ai.saniou.thread.domain.model.bookmark.BookmarkTarget
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * One 收藏 writer for every surface that can save a topic or a floor.
 *
 * Two stores exist behind the same button:
 * - a source with a server bookmark API (Discourse) keeps the entry server-side, so
 *   the reader must create/update/delete through [ConnectorRegistry.bookmarks];
 * - a source without one (Tieba, NMB) saves into the local [BookmarkRepository],
 *   whose Tieba mirror still calls the official `addstore`/`rmstore` endpoints for
 *   topic saves.
 *
 * Both paths use the same id shape as the legacy topic page
 * (`<sourceId>.Topic.<topicId>` / `<sourceId>.Comment.<postId>`), so a topic saved
 * from the feed appears in the Library, and vice versa. Nothing here reports
 * success unless a store really accepted the write.
 */
@OptIn(ExperimentalTime::class)
class PostBookmarkWriter(
    private val bookmarkRepository: BookmarkRepository?,
    private val registry: ConnectorRegistry?,
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    /** Bookmark entry ids created on a server, keyed by target identity. */
    private val serverIds = mutableMapOf<String, String>()

    suspend fun setSaved(
        sourceId: String,
        topicId: String,
        postId: String,
        saved: Boolean,
        title: String? = null,
        content: String? = null,
        floor: Long? = null,
    ): Result<Unit> {
        val server = registry?.bookmarks(sourceId)
        if (server != null) return saveOnServer(server, sourceId, topicId, postId, saved)
        return saveLocally(sourceId, topicId, postId, saved, title, content, floor)
    }

    private suspend fun saveOnServer(
        server: ai.saniou.thread.domain.source.BookmarkConnector,
        sourceId: String,
        topicId: String,
        postId: String,
        saved: Boolean,
    ): Result<Unit> {
        val key = identityKey(sourceId, topicId, postId)
        val known = serverIds[key]
        if (saved) {
            // Re-saving a post we already bookmarked updates the existing entry; a
            // stale id falls back to creating a new bookmark instead of failing.
            if (known != null) {
                if (server.updateBookmark(known, BookmarkMutation()).isSuccess) {
                    return Result.success(Unit)
                }
                serverIds.remove(key)
            }
            val target = if (isOriginalPost(topicId, postId)) {
                BookmarkTarget(BookmarkableType.TOPIC, topicId)
            } else {
                BookmarkTarget(BookmarkableType.POST, postId)
            }
            return server.createBookmark(target).map { entry -> serverIds[key] = entry.id }
        }
        val id = known ?: return Result.failure(
            UnsupportedOperationException("未取得收藏记录 ID，无法取消收藏"),
        )
        return server.deleteBookmark(id).map { serverIds.remove(key) }
    }

    private suspend fun saveLocally(
        sourceId: String,
        topicId: String,
        postId: String,
        saved: Boolean,
        title: String?,
        content: String?,
        floor: Long? = null,
    ): Result<Unit> {
        val repository = bookmarkRepository
            ?: return Result.failure(UnsupportedOperationException("该来源未接入收藏"))
        val original = isOriginalPost(topicId, postId)
        val id = if (original) {
            "$sourceId.${BOOKMARK_TOPIC}.$topicId"
        } else {
            "$sourceId.${BOOKMARK_COMMENT}.$postId"
        }
        return try {
            if (saved) {
                repository.addBookmark(
                    Bookmark.Quote(
                        id = id,
                        createdAt = Instant.fromEpochMilliseconds(nowMs()),
                        tags = emptyList(),
                        content = content ?: title.orEmpty(),
                        // For a topic bookmark the source id is the thread id; the
                        // Tieba mirror reads it to call addstore for this thread.
                        sourceId = if (original) topicId else postId,
                        sourceType = if (original) {
                            "$sourceId.$BOOKMARK_TOPIC"
                        } else {
                            "$sourceId.$BOOKMARK_COMMENT"
                        },
                        // A floor bookmark names a post, not a thread. The Library
                        // needs the parent topic to open it, so the row keeps it here
                        // instead of relying on the comment cache being warm later.
                        topicId = if (original) null else topicId,
                        postId = if (original) null else postId,
                        floor = if (original) null else floor,
                    ),
                )
            } else {
                repository.removeBookmark(id)
            }
            Result.success(Unit)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    /** Drop the remembered server bookmark id after the target itself was deleted. */
    fun forget(sourceId: String, topicId: String, postId: String) {
        serverIds.remove(identityKey(sourceId, topicId, postId))
    }

    private fun identityKey(sourceId: String, topicId: String, postId: String): String =
        if (isOriginalPost(topicId, postId)) {
            "$sourceId:topic:$topicId"
        } else {
            "$sourceId:post:$postId"
        }

    private fun isOriginalPost(topicId: String, postId: String): Boolean =
        postId == topicId || postId == "op-$topicId"

    companion object {
        const val BOOKMARK_TOPIC = "Topic"
        const val BOOKMARK_COMMENT = "Comment"
    }
}
