package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.source.ChatConnector
import ai.saniou.thread.feature.chat.ChatFlagReason
import ai.saniou.thread.feature.chat.ChatMemberV2

/**
 * Member, flag and bookmark operations for [DomainChatDependencies], kept in their own file.
 *
 * Every function takes the already-resolved connector so the adapter keeps its single loud
 * "no chat connector" failure and these stay pure mappings. Nothing here invents a permission:
 * `flagReasons` reports exactly what `post_action_types.json` offered and the sheet intersects it
 * with the message's own `available_flags`.
 */
internal object DomainChatModeration {
    private const val MEMBER_LIMIT = 50

    suspend fun flagReasons(connector: ChatConnector): Result<List<ChatFlagReason>> =
        connector.flagReasons().map { reasons ->
            reasons.filter { it.enabled }.map { reason ->
                ChatFlagReason(
                    id = reason.id,
                    nameKey = reason.nameKey,
                    label = reason.description?.takeIf(String::isNotBlank) ?: reason.name,
                    requireMessage = reason.requireMessage,
                )
            }
        }

    suspend fun members(
        connector: ChatConnector,
        channelId: String,
        query: String?,
    ): Result<List<ChatMemberV2>> = connector.getMembers(
        channelId = channelId,
        offset = 0,
        limit = MEMBER_LIMIT,
        username = query,
    ).map { members -> members.map { it.toMember() } }

    suspend fun addMembers(
        connector: ChatConnector,
        channelId: String,
        usernames: List<String>,
    ): Result<Unit> = connector.addMembers(channelId, usernames)

    suspend fun removeMember(
        connector: ChatConnector,
        channelId: String,
        userId: String,
    ): Result<Unit> = connector.removeMember(channelId, userId)

    suspend fun renameChannel(
        connector: ChatConnector,
        channelId: String,
        name: String,
    ): Result<Unit> = connector.renameChannel(channelId, name)

    suspend fun flag(
        connector: ChatConnector,
        channelId: String,
        messageId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<Unit> = connector.flag(channelId, messageId, flagTypeId, message)

    suspend fun bookmark(
        connector: ChatConnector,
        channelId: String,
        messageId: String,
    ): Result<String> = connector.bookmarkMessage(channelId, messageId)

    suspend fun unbookmark(
        connector: ChatConnector,
        channelId: String,
        messageId: String,
        bookmarkId: String?,
    ): Result<Unit> = connector.unbookmarkMessage(channelId, messageId, bookmarkId)
}
