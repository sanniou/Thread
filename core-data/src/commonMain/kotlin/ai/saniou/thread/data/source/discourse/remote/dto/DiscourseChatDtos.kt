package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Discourse ids are integers in JSON but plugins occasionally emit them as strings. The domain
 * keeps every id as `String`, so the DTOs decode either shape into the same value.
 */
object DiscourseIdSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("DiscourseId", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String =
        decodeFlexibleId(decoder).orEmpty()

    override fun serialize(encoder: Encoder, value: String) {
        encoder.encodeString(value)
    }
}

/** Nullable variant of [DiscourseIdSerializer] for optional foreign keys. */
object DiscourseNullableIdSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("DiscourseNullableId", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String? = decodeFlexibleId(decoder)

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

private fun decodeFlexibleId(decoder: Decoder): String? {
    if (decoder !is JsonDecoder) return decoder.decodeString()
    return decoder.decodeJsonElement().flexibleId()
}

private fun JsonElement?.flexibleId(): String? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> content.takeIf(String::isNotBlank)
    else -> null
}

@Serializable
data class DiscourseChatChannelsResponse(
    @SerialName("public_channels")
    val publicChannels: List<DiscourseChatChannel> = emptyList(),
    @SerialName("direct_message_channels")
    val directMessageChannels: List<DiscourseChatChannel> = emptyList(),
    val tracking: DiscourseChatTracking = DiscourseChatTracking(),
    val meta: DiscourseChatMeta = DiscourseChatMeta(),
)

/** One channel answer (`POST /chat/api/direct-message-channels`). */
@Serializable
data class DiscourseChatChannelResponse(
    val channel: DiscourseChatChannel? = null,
)

/**
 * `POST /chat/api/direct-message-channels` body (`CFluxDo/lib/services/discourse/_chat.dart:36-63`).
 *
 * The server decides group vs 1:1: more than two participants (including the caller) or a
 * non-blank `name` makes a group DM. `upsert` is deliberately not modelled — the reference only
 * sets it for its 1:1 "open existing conversation" path, which this client reaches by opening the
 * existing channel row instead of creating one.
 */
@Serializable
data class DiscourseCreateDirectMessageChannelRequest(
    @SerialName("target_usernames")
    val targetUsernames: List<String>,
    val name: String? = null,
)

@Serializable
data class DiscourseChatChannelsListResponse(
    val channels: List<DiscourseChatChannel> = emptyList(),
    val meta: DiscourseChatMeta = DiscourseChatMeta(),
)

@Serializable
data class DiscourseChatMeta(
    @SerialName("message_bus_last_ids")
    val messageBusLastIds: Map<String, Long> = emptyMap(),
    @SerialName("load_more_url")
    val loadMoreUrl: String? = null,
)

@Serializable
data class DiscourseChatTracking(
    @SerialName("channel_tracking")
    val channelTracking: Map<String, DiscourseChatChannelTracking> = emptyMap(),
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("last_read_message_id")
    val lastReadMessageId: String? = null,
)

@Serializable
data class DiscourseChatChannelTracking(
    @SerialName("unread_count")
    val unreadCount: Int = 0,
    @SerialName("mention_count")
    val mentionCount: Int = 0,
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("last_read_message_id")
    val lastReadMessageId: String? = null,
)

@Serializable
data class DiscourseChatChannel(
    @Serializable(with = DiscourseIdSerializer::class)
    val id: String = "",
    val title: String? = null,
    @SerialName("unicode_title")
    val unicodeTitle: String? = null,
    val slug: String? = null,
    val description: String? = null,
    @SerialName("chatable_type")
    val chatableType: String? = null,
    val chatable: DiscourseChatable? = null,
    @SerialName("memberships_count")
    val membershipsCount: Int? = null,
    @SerialName("current_user_membership")
    val currentUserMembership: DiscourseChatChannelMembership? = null,
    @SerialName("last_message")
    val lastMessage: DiscourseChatMessage? = null,
    @SerialName("threading_enabled")
    val threadingEnabled: Boolean = false,
    @SerialName("pinned_messages_count")
    val pinnedMessagesCount: Int = 0,
    /** Per-channel permission flags (`meta.can_*`); absent on responses that do not send them. */
    val meta: DiscourseChatChannelMeta? = null,
) {
    val isDirect: Boolean get() = chatableType == DIRECT_MESSAGE_TYPE

    private companion object {
        const val DIRECT_MESSAGE_TYPE = "DirectMessage"
    }
}

/**
 * Channel-level permission flags.
 *
 * The reference client reads these from the channel's own `meta` object
 * (`CFluxDo/lib/models/chat/chat_channel.dart:172-207`). The fields stay nullable so "the server
 * did not report a permission" is never confused with "the server denied it".
 */
@Serializable
data class DiscourseChatChannelMeta(
    @SerialName("can_moderate")
    val canModerate: Boolean? = null,
    @SerialName("can_manage_pins")
    val canManagePins: Boolean? = null,
    @SerialName("can_delete_self")
    val canDeleteSelf: Boolean? = null,
    @SerialName("can_delete_others")
    val canDeleteOthers: Boolean? = null,
    @SerialName("can_remove_members")
    val canRemoveMembers: Boolean? = null,
    @SerialName("can_flag")
    val canFlag: Boolean? = null,
)

@Serializable
data class DiscourseChatable(
    val group: Boolean = false,
    val name: String? = null,
    val color: String? = null,
    val users: List<DiscourseChatUser> = emptyList(),
)

@Serializable
data class DiscourseChatChannelMembership(
    val following: Boolean = false,
    val muted: Boolean = false,
    val starred: Boolean = false,
    @SerialName("notification_level")
    val notificationLevel: String? = null,
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("last_read_message_id")
    val lastReadMessageId: String? = null,
    @SerialName("last_viewed_at")
    val lastViewedAt: String? = null,
    @SerialName("last_viewed_pins_at")
    val lastViewedPinsAt: String? = null,
    @SerialName("has_unseen_pins")
    val hasUnseenPins: Boolean = false,
)

@Serializable
data class DiscourseChatUser(
    @Serializable(with = DiscourseIdSerializer::class)
    val id: String = "",
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String? = null,
)

@Serializable
data class DiscourseChatUpload(
    @Serializable(with = DiscourseIdSerializer::class)
    val id: String = "",
    val url: String? = null,
    @SerialName("short_url")
    val shortUrl: String? = null,
    @SerialName("original_filename")
    val originalFilename: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class DiscourseChatMessageReaction(
    val emoji: String = "",
    val count: Int = 0,
    val reacted: Boolean = false,
    val users: List<DiscourseChatUser> = emptyList(),
)

@Serializable
data class DiscourseChatInReplyTo(
    @Serializable(with = DiscourseIdSerializer::class)
    val id: String = "",
    val excerpt: String? = null,
    val user: DiscourseChatUser? = null,
)

@Serializable
data class DiscourseChatMessage(
    @Serializable(with = DiscourseIdSerializer::class)
    val id: String = "",
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("chat_channel_id")
    val channelId: String? = null,
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("channel_id")
    val channelIdFallback: String? = null,
    val message: String = "",
    val cooked: String = "",
    val excerpt: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("deleted_at")
    val deletedAt: String? = null,
    @SerialName("deleted_by_id")
    val deletedById: String? = null,
    val edited: Boolean = false,
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("thread_id")
    val threadId: String? = null,
    val user: DiscourseChatUser? = null,
    val uploads: List<DiscourseChatUpload> = emptyList(),
    val reactions: List<DiscourseChatMessageReaction> = emptyList(),
    @SerialName("in_reply_to")
    val inReplyTo: DiscourseChatInReplyTo? = null,
    val thread: DiscourseChatThread? = null,
    val pinned: Boolean = false,
    /**
     * `bookmark` is sent by Discourse only when the current user bookmarked this message; it
     * carries the id the delete endpoint needs. Absent means "not bookmarked".
     */
    val bookmark: DiscourseChatMessageBookmark? = null,
    /** `available_flags` are the flag name keys the server allows for this message. */
    @SerialName("available_flags")
    val availableFlags: List<String> = emptyList(),
    /** `user_flag_status` is this user's own flag state; `null` when the server omits it. */
    @SerialName("user_flag_status")
    val userFlagStatus: Int? = null,
) {
    val resolvedChannelId: String?
        get() = channelId ?: channelIdFallback
}

/** `bookmark` object embedded in a chat message payload. */
@Serializable
data class DiscourseChatMessageBookmark(
    val id: Long? = null,
    val name: String? = null,
    @SerialName("reminder_at")
    val reminderAt: String? = null,
)

@Serializable
data class DiscourseChatMessagesResponse(
    val messages: List<DiscourseChatMessage> = emptyList(),
    val tracking: DiscourseChatTracking = DiscourseChatTracking(),
    val meta: DiscourseChatMessagesMeta = DiscourseChatMessagesMeta(),
)

@Serializable
data class DiscourseChatMessagesMeta(
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("target_message_id")
    val targetMessageId: String? = null,
    @SerialName("can_load_more_past")
    val canLoadMorePast: Boolean = false,
    @SerialName("can_load_more_future")
    val canLoadMoreFuture: Boolean = false,
)

@Serializable
data class DiscourseChatSendMessageResponse(
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("message_id")
    val messageId: String? = null,
)

@Serializable
data class DiscourseChatThread(
    @Serializable(with = DiscourseIdSerializer::class)
    val id: String = "",
    val title: String? = null,
    val status: String? = null,
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("channel_id")
    val channelId: String? = null,
    @SerialName("reply_count")
    val replyCount: Int = 0,
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("last_message_id")
    val lastMessageId: String? = null,
    @SerialName("original_message")
    val originalMessage: DiscourseChatMessage? = null,
    val preview: DiscourseChatThreadPreview? = null,
    @SerialName("current_user_membership")
    val currentUserMembership: DiscourseChatChannelMembership? = null,
)

@Serializable
data class DiscourseChatThreadPreview(
    @SerialName("reply_count")
    val replyCount: Int = 0,
    @SerialName("last_reply_created_at")
    val lastReplyCreatedAt: String? = null,
    @SerialName("last_reply_excerpt")
    val lastReplyExcerpt: String? = null,
    @SerialName("last_reply_user")
    val lastReplyUser: DiscourseChatUser? = null,
    @SerialName("participant_users")
    val participantUsers: List<DiscourseChatUser> = emptyList(),
)

@Serializable
data class DiscourseChatThreadsResponse(
    val threads: List<DiscourseChatThread> = emptyList(),
    val tracking: DiscourseChatTracking = DiscourseChatTracking(),
    val meta: DiscourseChatMeta = DiscourseChatMeta(),
)

@Serializable
data class DiscourseChatPin(
    @Serializable(with = DiscourseIdSerializer::class)
    val id: String = "",
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("chat_message_id")
    val chatMessageId: String? = null,
    @SerialName("pinned_at")
    val pinnedAt: String? = null,
    val excerpt: String? = null,
    @SerialName("pinned_by")
    val pinnedBy: DiscourseChatUser? = null,
    val message: DiscourseChatMessage? = null,
)

@Serializable
data class DiscourseChatPinsResponse(
    @SerialName("pinned_messages")
    val pinnedMessages: List<DiscourseChatPin> = emptyList(),
    val membership: DiscourseChatChannelMembership? = null,
)

@Serializable
data class DiscourseChatMembership(
    val user: DiscourseChatUser? = null,
    val following: Boolean = false,
    val muted: Boolean = false,
)

@Serializable
data class DiscourseChatMembershipsResponse(
    val memberships: List<DiscourseChatMembership> = emptyList(),
    val meta: DiscourseChatMeta = DiscourseChatMeta(),
)

@Serializable
data class DiscourseChatSearchResponse(
    val messages: List<DiscourseChatMessage> = emptyList(),
    val meta: DiscourseChatSearchMeta = DiscourseChatSearchMeta(),
)

@Serializable
data class DiscourseChatSearchMeta(
    @SerialName("has_more")
    val hasMore: Boolean = false,
    val limit: Int = 0,
    val offset: Int = 0,
)

@Serializable
data class DiscourseChatDraft(
    @Serializable(with = DiscourseIdSerializer::class)
    @SerialName("channel_id")
    val channelId: String = "",
    @Serializable(with = DiscourseNullableIdSerializer::class)
    @SerialName("thread_id")
    val threadId: String? = null,
    val data: String = "",
)

@Serializable
data class DiscourseCurrentUser(
    @Serializable(with = DiscourseIdSerializer::class)
    val id: String = "",
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String? = null,
    /** `CurrentUserSerializer` serializes the role flags; staff = admin || moderator. */
    val admin: Boolean = false,
    val moderator: Boolean = false,
    @SerialName("chat_drafts")
    val chatDrafts: List<DiscourseChatDraft> = emptyList(),
)

@Serializable
data class DiscourseCurrentSessionResponse(
    @SerialName("current_user")
    val currentUser: DiscourseCurrentUser? = null,
)

// ---------------------------------------------------------------------------------------------
// Request bodies
// ---------------------------------------------------------------------------------------------

@Serializable
data class DiscourseChatSendMessageRequest(
    val message: String,
    @SerialName("thread_id")
    val threadId: Long? = null,
    @SerialName("upload_ids")
    val uploadIds: List<Long> = emptyList(),
)

@Serializable
data class DiscourseChatEditMessageRequest(
    val message: String,
    @SerialName("upload_ids")
    val uploadIds: List<Long> = emptyList(),
)

@Serializable
data class DiscourseChatReactionRequest(
    val emoji: String,
    @SerialName("react_action")
    val reactAction: String,
)

@Serializable
data class DiscourseChatDraftRequest(
    val data: String,
)

/**
 * `PUT /chat/api/channels/{id}` body (`CFluxDo/lib/services/discourse/_chat.dart:597-615`).
 *
 * The reference sends only the fields it changes; the connector currently renames a group DM,
 * so only `name` is modelled. `description`/`threading_enabled` would be added the same way.
 */
@Serializable
data class DiscourseChatChannelUpdateRequest(
    val name: String? = null,
    val description: String? = null,
    @SerialName("threading_enabled")
    val threadingEnabled: Boolean? = null,
)

@Serializable
data class DiscourseChatNotificationsSettingsRequest(
    @SerialName("notifications_settings")
    val notificationsSettings: DiscourseChatNotificationsSettings,
)

@Serializable
data class DiscourseChatNotificationsSettings(
    val muted: Boolean? = null,
    @SerialName("notification_level")
    val notificationLevel: String? = null,
)

@Serializable
data class DiscourseChatFlagRequest(
    @SerialName("flag_type_id")
    val flagTypeId: Int,
    val message: String? = null,
)

/**
 * One presence channel state from `GET /presence/get`.
 *
 * Chat typing is presence-based: a user present in `/chat-reply/{channelId}` (or
 * `/chat-reply/{channelId}/thread/{threadId}`) is typing. [users] therefore carries the real
 * typing set; an absent/`null` channel means "nobody / not visible to this user".
 */
@Serializable
data class DiscoursePresenceState(
    val count: Int = 0,
    /** Cursor of the channel (the presence plugin sends `message_id`). */
    @SerialName("message_id")
    val messageId: Long? = null,
    @SerialName("last_message_id")
    val lastMessageId: Long? = null,
    val users: List<DiscourseUser> = emptyList(),
)

/**
 * `POST /t/{id}/invite.json` response.
 *
 * The server roots the invited user under `user` (`topics_controller.rb` `invite`); decoding a
 * flat object silently produced a participant with no id or username. The connector discards the
 * body, so this only makes the DTO truthful for any future reader.
 */
@Serializable
data class DiscourseInviteParticipantResponse(
    val user: DiscourseInvitedUser? = null,
)

@Serializable
data class DiscourseInvitedUser(
    @Serializable(with = DiscourseNullableIdSerializer::class)
    val id: String? = null,
    val username: String? = null,
    val name: String? = null,
)
