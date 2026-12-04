package ai.saniou.thread.v2.chat

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * The narrow port the Chat list needs. The production adapter maps
 * `ChatConnector` and `PrivateMessageConnector`; previews and tests supply fakes.
 *
 * Every read is a suspend call because the domain connectors expose no flows for
 * chat tracking; the list is refreshed explicitly, never polled.
 */
interface ChatListDependenciesV2 {
    suspend fun loadChannels(): Result<List<ChatChannelV2>>

    suspend fun browseChannels(filter: String?): Result<List<ChatChannelV2>>

    suspend fun join(channelId: String): Result<Unit>

    suspend fun leave(channelId: String): Result<Unit>

    /**
     * One mailbox page. [anchor] is `Start` for the first read and `After(previous
     * nextToken)` for load-more; the adapter owns the connector's page number.
     */
    suspend fun loadPrivateMessages(
        folder: ChatPmFolderV2,
        anchor: PageAnchor = PageAnchor.Start,
    ): Result<ChatPrivateMessagePageV2>

    /** Returns the created PM topic id when the connector reports one. */
    suspend fun composePrivateMessage(
        recipients: List<String>,
        title: String,
        body: String,
    ): Result<String?>

    suspend fun archivePrivateMessage(topicId: String, archive: Boolean): Result<Unit>

    /** Navigation belongs to the shell; the page only reports the row. */
    fun openChannel(channel: ChatChannelV2) = Unit

    fun openPrivateMessage(message: ChatPrivateMessageV2) = Unit

    /**
     * Honest no-op port used by shell tests that never open the Chat destination.
     * Every read fails loudly instead of fabricating a channel list.
     */
    companion object {
        val Empty: ChatListDependenciesV2 = object : ChatListDependenciesV2 {
            override suspend fun loadChannels(): Result<List<ChatChannelV2>> =
                Result.failure(UnsupportedOperationException("聊天尚未接入"))

            override suspend fun browseChannels(
                filter: String?,
            ): Result<List<ChatChannelV2>> =
                Result.failure(UnsupportedOperationException("频道浏览尚未接入"))

            override suspend fun join(channelId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("加入频道尚未接入"))

            override suspend fun leave(channelId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("退出频道尚未接入"))

            override suspend fun loadPrivateMessages(
                folder: ChatPmFolderV2,
                anchor: PageAnchor,
            ): Result<ChatPrivateMessagePageV2> =
                Result.failure(UnsupportedOperationException("站内信尚未接入"))

            override suspend fun composePrivateMessage(
                recipients: List<String>,
                title: String,
                body: String,
            ): Result<String?> =
                Result.failure(UnsupportedOperationException("发送站内信尚未接入"))

            override suspend fun archivePrivateMessage(
                topicId: String,
                archive: Boolean,
            ): Result<Unit> =
                Result.failure(UnsupportedOperationException("站内信归档尚未接入"))
        }
    }
}
