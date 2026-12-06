package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.cache.ChatBookmarkIdStore
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.domain.model.chat.ChatMessage
import ai.saniou.thread.network.SaniouResult

/**
 * Bookmark read/write for chat messages, including the local id map.
 *
 * Discourse's bookmark endpoints identify a bookmark by its own id, not by the message id.
 * The reference client keeps that id in the message payload (`bookmark.id`); this client also
 * stores it locally after a create so an unbookmark still works when the payload omits it.
 */
internal class DiscourseChatBookmarkClient(
    private val context: DiscourseConnectorContext,
    private val store: ChatBookmarkIdStore?,
    private val storeBookmarkIds: Boolean = true,
) {
    suspend fun bookmark(channelId: String, messageId: String): Result<String> {
        val numericId = messageId.toLongOrNull()
            ?: return Result.failure(IllegalArgumentException("聊天消息 id 必须是数字：$messageId"))
        return discourseCall {
            context.api.createChatMessageBookmark(
                bookmarkableId = numericId.toString(),
                bookmarkableType = CHAT_MESSAGE_TYPE,
            )
        }.fold(
            onSuccess = { dto ->
                val id = dto.id.toString()
                remember(channelId, messageId, id)
                Result.success(id)
            },
            onFailure = { Result.failure(it) },
        )
    }

    suspend fun unbookmark(
        channelId: String,
        messageId: String,
        bookmarkId: String?,
    ): Result<Unit> {
        val id = resolveBookmarkId(channelId, messageId, bookmarkId).getOrElse {
            return Result.failure(it)
        }
        return discourseCall { context.api.deleteBookmark(id) }.fold(
            onSuccess = {
                store?.remove(context.sourceId, channelId, messageId)
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) },
        )
    }

    /** Record the id a message payload carried so a later unbookmark can find it. */
    suspend fun rememberFromMessage(channelId: String, message: ChatMessage) {
        message.bookmarkId?.let { remember(channelId, message.id, it) }
    }

    private suspend fun remember(channelId: String, messageId: String, bookmarkId: String) {
        if (!storeBookmarkIds) return
        store?.put(context.sourceId, channelId, messageId, bookmarkId)
    }

    private suspend fun resolveBookmarkId(
        channelId: String,
        messageId: String,
        explicit: String?,
    ): Result<String> {
        explicit?.takeIf(String::isNotBlank)?.let { return Result.success(it) }
        store?.get(context.sourceId, channelId, messageId)
            ?.takeIf(String::isNotBlank)
            ?.let { return Result.success(it) }
        return resolveFromServer(messageId)
    }

    /**
     * Fallback when neither the payload nor the local map knows the id: walk the signed-in
     * user's bookmark pages and match `Chat::Message` by `bookmarkable_id`. If no page contains
     * it, fail — deleting a guessed id could remove an unrelated bookmark.
     */
    private suspend fun resolveFromServer(messageId: String): Result<String> {
        val numericId = messageId.toLongOrNull()
            ?: return Result.failure(IllegalArgumentException("聊天消息 id 必须是数字：$messageId"))
        val username = try {
            currentUsername()
        } catch (error: Exception) {
            return Result.failure(error)
        }
        var page = 0
        while (page < MAX_BOOKMARK_PAGES) {
            val response = try {
                when (val result = context.api.getUserBookmarks(
                    username = username,
                    page = page.takeIf { it > 0 },
                    limit = BOOKMARK_PAGE_LIMIT,
                )) {
                    is SaniouResult.Success -> result.data
                    is SaniouResult.Error -> throw result.ex.asException()
                }
            } catch (error: Exception) {
                return Result.failure(error)
            }
            val match = response.userBookmarkList.bookmarks.firstOrNull { bookmark ->
                bookmark.bookmarkableType == CHAT_MESSAGE_TYPE &&
                    bookmark.bookmarkableId == numericId
            }
            if (match != null) return Result.success(match.id.toString())
            if (response.userBookmarkList.moreBookmarksUrl == null) break
            page += 1
        }
        return Result.failure(
            IllegalStateException("没有找到这条消息的收藏记录，无法取消收藏"),
        )
    }

    private suspend fun currentUsername(): String =
        when (val result = context.api.getCurrentSession()) {
            is SaniouResult.Success -> result.data.currentUser?.username
                ?.takeIf(String::isNotBlank)
                ?: error("Discourse did not return a current user; sign in first")
            is SaniouResult.Error -> throw result.ex.asException()
        }

    private companion object {
        /** Reference bookmarkable type; Discourse rejects `ChatMessage`. */
        const val CHAT_MESSAGE_TYPE = "Chat::Message"

        /** Server clamps `/u/{username}/bookmarks.json` to 20 rows; stay within it. */
        const val BOOKMARK_PAGE_LIMIT = 20

        /** A bounded walk; beyond this the list is not a reasonable lookup source. */
        const val MAX_BOOKMARK_PAGES = 10
    }
}
