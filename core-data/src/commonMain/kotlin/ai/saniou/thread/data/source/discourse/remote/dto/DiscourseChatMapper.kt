package ai.saniou.thread.data.source.discourse.remote.dto

import ai.saniou.thread.domain.model.chat.ChatChannel
import ai.saniou.thread.domain.model.chat.ChatDraft
import ai.saniou.thread.domain.model.chat.ChatMember
import ai.saniou.thread.domain.model.chat.ChatMessage
import ai.saniou.thread.domain.model.chat.ChatMessageReaction
import ai.saniou.thread.domain.model.chat.ChatPin
import ai.saniou.thread.domain.model.chat.ChatThread
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

private val chatDraftJson = Json { ignoreUnknownKeys = true; isLenient = true }

internal fun DiscourseChatChannel.toDomain(
    tracking: Map<String, DiscourseChatChannelTracking> = emptyMap(),
): ChatChannel {
    val channelTracking = tracking[id]
    val fallbackTitle = unicodeTitle
        ?: chatable?.name
        ?: chatable?.users
            ?.mapNotNull { it.username.takeIf(String::isNotBlank) }
            ?.joinToString(", ") { "@$it" }
    return ChatChannel(
        id = id,
        title = title ?: fallbackTitle.orEmpty(),
        slug = slug,
        description = description,
        unreadCount = channelTracking?.unreadCount ?: 0,
        mentionCount = channelTracking?.mentionCount ?: 0,
        muted = currentUserMembership?.muted ?: false,
        starred = currentUserMembership?.starred ?: false,
        isDirect = isDirect,
        isGroupDm = isDirect && chatable?.group == true,
        lastMessageAt = lastMessage?.createdAt.parseInstantOrNull(),
        membersCount = membershipsCount,
        canRemoveMembers = meta?.canRemoveMembers,
    )
}

internal fun DiscourseChatMessage.toDomain(
    baseUrl: String,
    fallbackChannelId: String,
): ChatMessage = ChatMessage(
    id = id,
    channelId = resolvedChannelId ?: fallbackChannelId,
    userId = user?.id.orEmpty(),
    username = user?.username.orEmpty(),
    name = user?.name,
    avatar = user?.avatarTemplate
        ?.replace("{size}", "80")
        ?.resolveDiscourseUrl(baseUrl),
    message = message,
    createdAt = createdAt.parseInstant(),
    editedAt = null,
    deletedAt = deletedAt.parseInstantOrNull(),
    threadId = threadId,
    uploadIds = uploads.map { it.id },
    reactions = reactions.map {
        ChatMessageReaction(emoji = it.emoji, count = it.count, reacted = it.reacted)
    },
    edited = edited,
    inReplyToId = inReplyTo?.id,
    pinned = pinned,
    bookmarkId = bookmark?.id?.takeIf { it > 0 }?.toString(),
    bookmarked = bookmark != null,
    availableFlagKeys = availableFlags.filter(String::isNotBlank),
    userFlagStatus = userFlagStatus,
)

internal fun DiscourseChatThread.toDomain(fallbackChannelId: String): ChatThread = ChatThread(
    id = id,
    channelId = channelId ?: fallbackChannelId,
    title = title ?: originalMessage?.excerpt,
    replyCount = replyCount.takeIf { it > 0 } ?: preview?.replyCount ?: 0,
    lastReplyAt = (preview?.lastReplyCreatedAt ?: originalMessage?.createdAt).parseInstantOrNull(),
    originalMessageId = originalMessage?.id ?: lastMessageId,
    participantUsernames = preview?.participantUsers.orEmpty()
        .mapNotNull { it.username.takeIf(String::isNotBlank) },
)

internal fun DiscourseChatPin.toDomain(
    baseUrl: String,
    fallbackChannelId: String,
): ChatPin? {
    val pinnedMessage = message ?: return null
    return ChatPin(
        message = pinnedMessage.toDomain(baseUrl, fallbackChannelId),
        pinnedAt = pinnedAt.parseInstantOrNull(),
        pinnedByUsername = pinnedBy?.username,
        excerpt = excerpt,
    )
}

internal fun DiscourseChatMembership.toDomain(baseUrl: String): ChatMember? {
    val member = user ?: return null
    return ChatMember(
        userId = member.id,
        username = member.username,
        name = member.name,
        avatar = member.avatarTemplate?.replace("{size}", "80")?.resolveDiscourseUrl(baseUrl),
        following = following,
        muted = muted,
    )
}

/**
 * Chat drafts are stored as a JSON string inside `current_user.chat_drafts[].data`
 * (`{"message": "...", "uploads": [...], "replyToMsg": ..., "editing": false}`).
 * The shape is not versioned by Discourse, so every field is read defensively.
 */
internal fun DiscourseChatDraft.toDomain(): ChatDraft {
    val payload = runCatching {
        chatDraftJson.parseToJsonElement(data) as? JsonObject
    }.getOrNull()
    return ChatDraft(
        channelId = channelId,
        threadId = threadId,
        message = payload?.get("message").asJsonString().orEmpty(),
        uploadIds = payload?.get("uploads").asJsonIdList(),
        replyToMessageId = payload?.get("replyToMsg").asJsonId()
            ?: payload?.get("reply_to_id").asJsonId(),
        editing = payload?.get("editing").asJsonBoolean() ?: false,
    )
}

/** Serialises a [ChatDraft] into the `data` string Discourse expects on the draft endpoint. */
internal fun ChatDraft.toDiscourseDraftData(): String = buildJsonObject {
    put("message", message)
    put(
        "uploads",
        buildJsonArray {
            uploadIds.forEach { id ->
                val numeric = id.toLongOrNull()
                if (numeric != null) add(numeric) else add(id)
            }
        },
    )
    replyToMessageId?.let { id ->
        val numeric = id.toLongOrNull()
        if (numeric != null) put("replyToMsg", numeric) else put("replyToMsg", id)
    }
    put("editing", editing)
}.toString()

private fun JsonElement?.asJsonString(): String? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> content
    else -> null
}

private fun JsonElement?.asJsonId(): String? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> content.takeIf(String::isNotBlank)
    is JsonObject -> this["id"].asJsonId()
    else -> null
}

private fun JsonElement?.asJsonIdList(): List<String> = when (this) {
    null, JsonNull -> emptyList()
    is JsonArray -> mapNotNull { it.asJsonId() }
    else -> listOfNotNull(asJsonId())
}

private fun JsonElement?.asJsonBoolean(): Boolean? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> content.toBooleanStrictOrNull()
    else -> null
}

internal fun String?.parseInstantOrNull(): Instant? =
    this?.let { value -> runCatching { Instant.parse(value) }.getOrNull() }
