package ai.saniou.thread.data.cache

import ai.saniou.thread.db.Database

/**
 * Local `(sourceId, channelId, messageId) -> bookmarkId` map for chat bookmarks.
 *
 * Discourse returns the bookmark id only in the create response and in a message's `bookmark`
 * payload. Unbookmarking needs that id, so it is persisted locally instead of being re-invented
 * from the message id (the two ids are unrelated).
 */
interface ChatBookmarkIdStore {
    suspend fun get(sourceId: String, channelId: String, messageId: String): String?

    suspend fun put(sourceId: String, channelId: String, messageId: String, bookmarkId: String)

    suspend fun remove(sourceId: String, channelId: String, messageId: String)
}

/**
 * SQLDelight-backed store. Keys live in the shared `KeyValue` table:
 * `chat_bookmark:{sourceId}:{channelId}:{messageId}`.
 */
class SqliteChatBookmarkIdStore(
    private val database: Database,
) : ChatBookmarkIdStore {

    override suspend fun get(sourceId: String, channelId: String, messageId: String): String? =
        database.keyValueQueries.getKeyValue(key(sourceId, channelId, messageId))
            .executeAsOneOrNull()
            ?.content
            ?.takeIf(String::isNotBlank)

    override suspend fun put(
        sourceId: String,
        channelId: String,
        messageId: String,
        bookmarkId: String,
    ) {
        require(bookmarkId.isNotBlank()) { "Bookmark id must not be blank" }
        database.keyValueQueries.insertKeyValue(
            key(sourceId, channelId, messageId),
            bookmarkId,
        )
    }

    override suspend fun remove(sourceId: String, channelId: String, messageId: String) {
        database.keyValueQueries.deleteKeyValue(key(sourceId, channelId, messageId))
    }

    private fun key(sourceId: String, channelId: String, messageId: String): String =
        "chat_bookmark:$sourceId:$channelId:$messageId"
}
