package ai.saniou.thread.feature.chat

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * The three lists the Chat destination owns. Channels and direct messages come
 * from `ChatConnector.getChannels`; private messages are Discourse PM topics
 * (`PrivateMessageConnector.list`) and are kept in their own mailbox tab because
 * they have folders and reply counts, not unread chat counters.
 */
enum class ChatListTab(val label: String) {
    Channels("频道"),
    DirectMessages("私信"),
    PrivateMessages("站内信"),
}

/** Private-message mailbox folders; each maps 1:1 to `PrivateMessageFolder`. */
enum class ChatPmFolder(val label: String) {
    Inbox("收件箱"),
    Sent("已发送"),
    Archive("归档"),
}

enum class ChatListPhase { Loading, Ready, Error }

/**
 * One chat channel row. [muted]/[starred] are server tracking flags, never a
 * local toggle: the connector exposes no star endpoint and mute is set through
 * the notification level in the conversation header.
 */
@Immutable
data class ChatChannelV2(
    val id: String,
    val title: String,
    val description: String = "",
    val unreadCount: Int = 0,
    val mentionCount: Int = 0,
    val muted: Boolean = false,
    val starred: Boolean = false,
    val direct: Boolean = false,
    val membersCount: Int? = null,
    val lastActivityLabel: String = "",
) {
    init {
        require(id.isNotBlank()) { "Chat channel needs an id" }
        require(title.isNotBlank()) { "Chat channel needs a title" }
        require(unreadCount >= 0) { "Unread count must not be negative" }
        require(mentionCount >= 0) { "Mention count must not be negative" }
    }

    val hasUnread: Boolean get() = unreadCount > 0

    /** Mentions are the stronger badge; the plain unread count is the fallback. */
    val badgeCount: Int get() = if (mentionCount > 0) mentionCount else unreadCount

    val metaLabel: String
        get() = listOf(
            description,
            membersCount?.let { "$it 位成员" }.orEmpty(),
            lastActivityLabel,
        ).filter { it.isNotBlank() }.joinToString(" · ")
}

/** One private-message topic row. PMs are topics, so they open the thread route. */
@Immutable
data class ChatPrivateMessage(
    val sourceId: String,
    val topicId: String,
    val title: String,
    val excerpt: String = "",
    val authorName: String = "",
    val replyCount: Long = 0,
    val lastActivityLabel: String = "",
    val accent: ThreadSourceV2 = ThreadSourceV2.Discourse,
) {
    init {
        require(sourceId.isNotBlank()) { "Private message needs a source id" }
        require(topicId.isNotBlank()) { "Private message needs a topic id" }
        require(title.isNotBlank()) { "Private message needs a title" }
    }

    val metaLabel: String
        get() = listOf(
            authorName,
            if (replyCount > 0) "$replyCount 条回复" else "",
            lastActivityLabel,
        ).filter { it.isNotBlank() }.joinToString(" · ")
}

/**
 * One PM mailbox page. [nextToken] is the opaque connector token for the next read, or
 * `null` when the connector declared no further page; [hasMore] is derived so it can
 * never disagree with the token.
 */
@Immutable
data class ChatPrivateMessagePage(
    val items: List<ChatPrivateMessage> = emptyList(),
    val nextToken: PageToken? = null,
) {
    val hasMore: Boolean get() = nextToken != null
}

/**
 * Compose-PM sheet. [recipients] is raw text so a half-typed username never
 * disappears; [recipientList] is the parsed form the connector receives.
 */
@Immutable
data class ChatComposeDialog(
    val recipients: String = "",
    val title: String = "",
    val body: String = "",
    val error: String? = null,
    val saving: Boolean = false,
    /** Stable Discourse draft key sent with the post; it never changes while this sheet is open. */
    val draftKey: String = "",
    /** Signed-in username, used only to reject a PM addressed to the sender. */
    val selfUsername: String? = null,
) {
    /** All non-blank tokens, before de-duplication (the raw list catches duplicates). */
    val parsedRecipients: List<String>
        get() = recipients
            .split(',', '，', ';', '；', ' ', '\n')
            .map { it.trim().removePrefix("@") }
            .filter { it.isNotBlank() }

    val recipientList: List<String>
        get() = parsedRecipients.distinctBy { it.lowercase() }

    /** Names that appeared more than once; submitting them is a validation error, not a silent drop. */
    val duplicateRecipients: List<String>
        get() = parsedRecipients
            .groupBy { it.lowercase() }
            .filterValues { it.size > 1 }
            .values
            .map { it.first() }

    /** The sender's own username when it is among the recipients. */
    val selfRecipient: String?
        get() = selfUsername
            ?.takeIf(String::isNotBlank)
            ?.let { self -> recipientList.firstOrNull { it.equals(self, ignoreCase = true) } }

    val canSubmit: Boolean
        get() = !saving &&
            recipientList.isNotEmpty() &&
            duplicateRecipients.isEmpty() &&
            selfRecipient == null &&
            title.isNotBlank() &&
            body.isNotBlank()
}

/**
 * The one immutable state of the Chat destination list.
 *
 * Channel search is local over the loaded `getChannels` window; the browse panel
 * is the server-backed `browseChannels` read and never pretends the local filter
 * queried the server. PM rows keep the mailbox page returned by the connector.
 */
@Immutable
data class ChatListState(
    val sourceId: String = "",
    val sourceName: String = "",
    val accent: ThreadSourceV2 = ThreadSourceV2.Discourse,
    val privateMessagesSupported: Boolean = true,
    val tab: ChatListTab = ChatListTab.Channels,
    val phase: ChatListPhase = ChatListPhase.Loading,
    val errorMessage: String? = null,
    val refreshing: Boolean = false,
    val channels: List<ChatChannelV2> = emptyList(),
    val query: String = "",
    val browseOpen: Boolean = false,
    val browseLoading: Boolean = false,
    val browseResults: List<ChatChannelV2> = emptyList(),
    val browseError: String? = null,
    val joiningIds: Set<String> = emptySet(),
    val joinedIds: Set<String> = emptySet(),
    val pendingLeaveId: String? = null,
    val leavingIds: Set<String> = emptySet(),
    val pmFolder: ChatPmFolder = ChatPmFolder.Inbox,
    val pmPhase: ChatListPhase = ChatListPhase.Loading,
    val pmError: String? = null,
    val pmItems: List<ChatPrivateMessage> = emptyList(),
    val pmNextToken: PageToken? = null,
    val pmLoadingMore: Boolean = false,
    val pmCompose: ChatComposeDialog? = null,
    /** Signed-in username for this source, loaded once; compose rejects self-addressed PMs. */
    val selfUsername: String? = null,
    /** Monotonic session counter used to keep each new PM's draft key distinct. */
    val composeDraftSeq: Long = 0,
    /**
     * New-conversation sheet (the reference's `new_chat_sheet.dart`). More than one recipient or a
     * name creates a group DM; the server decides, this state only carries the form.
     */
    val newChat: ChatNewChatDialog? = null,
    val creatingChat: Boolean = false,
    /**
     * Channel the server just created. The list is re-read first, so the row is opened from the
     * refreshed server data instead of a channel object assembled from the form.
     */
    val pendingOpenChannelId: String? = null,
    val pendingArchiveId: String? = null,
    val archiving: Boolean = false,
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false,
) {
    val loadedChannelIds: Set<String>
        get() = channels.mapTo(HashSet()) { it.id } + joinedIds

    /** Continuation is exactly "the adapter returned a token"; a full page is not proof. */
    val pmHasMore: Boolean
        get() = pmNextToken != null

    /** Rows for the selected channel/DM tab before the local query is applied. */
    val tabChannels: List<ChatChannelV2>
        get() = when (tab) {
            ChatListTab.Channels -> channels.filterNot { it.direct }
            ChatListTab.DirectMessages -> channels.filter { it.direct }
            ChatListTab.PrivateMessages -> emptyList()
        }

    val visibleChannels: List<ChatChannelV2>
        get() {
            val term = query.trim()
            if (term.isEmpty()) return tabChannels
            return tabChannels.filter { channel ->
                channel.title.contains(term, ignoreCase = true) ||
                    channel.description.contains(term, ignoreCase = true)
            }
        }

    val pendingLeaveChannel: ChatChannelV2?
        get() = pendingLeaveId?.let { id -> channels.firstOrNull { it.id == id } }

    val pendingArchiveMessage: ChatPrivateMessage?
        get() = pendingArchiveId?.let { id -> pmItems.firstOrNull { it.topicId == id } }

    val totalUnread: Int
        get() = channels.sumOf { it.unreadCount }

    val totalMentions: Int
        get() = channels.sumOf { it.mentionCount }

    val isInitialLoading: Boolean
        get() = phase == ChatListPhase.Loading && channels.isEmpty()

    val isFiltering: Boolean
        get() = query.isNotBlank()

    /** True when the mailbox was never loaded for the current folder. */
    val pmNeedsLoad: Boolean
        get() = pmPhase == ChatListPhase.Loading && pmItems.isEmpty()

    fun channel(channelId: String): ChatChannelV2? =
        channels.firstOrNull { it.id == channelId }
            ?: browseResults.firstOrNull { it.id == channelId }

    fun countFor(tab: ChatListTab): Int = when (tab) {
        ChatListTab.Channels -> channels.count { !it.direct }
        ChatListTab.DirectMessages -> channels.count { it.direct }
        ChatListTab.PrivateMessages -> pmItems.size
    }

    /** Empty-state reason for the active tab; `null` while rows can render. */
    fun emptyReason(): ThreadEmptyReasonV2? = when (tab) {
        ChatListTab.Channels,
        ChatListTab.DirectMessages,
        -> when {
            phase == ChatListPhase.Error -> ThreadEmptyReasonV2.Error
            phase == ChatListPhase.Loading -> null
            isFiltering && tabChannels.isNotEmpty() -> ThreadEmptyReasonV2.FilteredEmpty
            tabChannels.isEmpty() -> ThreadEmptyReasonV2.NoContent
            else -> null
        }

        ChatListTab.PrivateMessages -> when {
            pmPhase == ChatListPhase.Error -> ThreadEmptyReasonV2.Error
            pmPhase == ChatListPhase.Loading -> null
            else -> ThreadEmptyReasonV2.NoContent
        }
    }

    val activeError: String?
        get() = when (tab) {
            ChatListTab.PrivateMessages -> pmError
            ChatListTab.Channels,
            ChatListTab.DirectMessages,
            -> errorMessage
        }
}

/** Every chat-list mutation flows through [ChatListReducer]. */
sealed interface ChatListEvent {
    data object Start : ChatListEvent
    data object Refresh : ChatListEvent
    data object Retry : ChatListEvent

    data class ChannelsLoaded(val channels: List<ChatChannelV2>) : ChatListEvent
    data class ChannelsFailed(val message: String) : ChatListEvent

    data class SelectTab(val tab: ChatListTab) : ChatListEvent
    data class QueryChanged(val value: String) : ChatListEvent
    data object SearchSubmitted : ChatListEvent
    data object ClearQuery : ChatListEvent

    data object ToggleBrowse : ChatListEvent
    data object DismissBrowse : ChatListEvent
    data class BrowseLoaded(val channels: List<ChatChannelV2>) : ChatListEvent
    data class BrowseFailed(val message: String) : ChatListEvent

    data class JoinChannel(val channelId: String) : ChatListEvent
    data class Joined(val channelId: String) : ChatListEvent
    data class JoinFailed(val channelId: String, val message: String) : ChatListEvent

    data class LeaveChannel(val channelId: String) : ChatListEvent
    data object CancelLeave : ChatListEvent
    data object ConfirmLeave : ChatListEvent
    data class Left(val channelId: String) : ChatListEvent
    data class LeaveFailed(val channelId: String, val message: String) : ChatListEvent

    data class SelectPmFolder(val folder: ChatPmFolder) : ChatListEvent
    data class PrivateMessagesLoaded(
        val folder: ChatPmFolder,
        val items: List<ChatPrivateMessage>,
        val nextToken: PageToken?,
        val append: Boolean,
    ) : ChatListEvent

    data class PrivateMessagesFailed(
        val folder: ChatPmFolder,
        val message: String,
        val append: Boolean,
        /** The connector rejected the anchor as stale; the mailbox restarts once. */
        val staleToken: Boolean = false,
    ) : ChatListEvent

    data object LoadMorePrivateMessages : ChatListEvent

    data object ShowCompose : ChatListEvent
    data class ComposeIdentityLoaded(val username: String?) : ChatListEvent
    data class ComposeRecipientRemoved(val username: String) : ChatListEvent
    data class ComposeRecipientsChanged(val value: String) : ChatListEvent
    data class ComposeTitleChanged(val value: String) : ChatListEvent
    data class ComposeBodyChanged(val value: String) : ChatListEvent
    data object DismissCompose : ChatListEvent
    data object SubmitCompose : ChatListEvent
    data class ComposeSettled(val topicId: String?) : ChatListEvent
    data class ComposeFailed(val message: String) : ChatListEvent

    data object ShowNewChat : ChatListEvent
    data object DismissNewChat : ChatListEvent
    data class NewChatRecipientsChanged(val value: String) : ChatListEvent
    data class NewChatNameChanged(val value: String) : ChatListEvent
    data object SubmitNewChat : ChatListEvent
    data class NewChatCreated(val channelId: String) : ChatListEvent
    data class NewChatFailed(val message: String) : ChatListEvent

    data class RequestArchive(val topicId: String) : ChatListEvent
    data object CancelArchive : ChatListEvent
    data object ConfirmArchive : ChatListEvent
    data class Archived(val topicId: String) : ChatListEvent
    data class ArchiveFailed(val topicId: String, val message: String) : ChatListEvent

    data class OpenChannel(val channelId: String) : ChatListEvent
    data class OpenPrivateMessage(val topicId: String) : ChatListEvent

    data object DismissBanner : ChatListEvent
}

/** One-shot side effects executed by [ChatListStore]. */
sealed interface ChatListEffect {
    data object LoadChannels : ChatListEffect
    data class SearchChannels(val filter: String?) : ChatListEffect
    data class JoinChannel(val channelId: String) : ChatListEffect
    data class LeaveChannel(val channelId: String) : ChatListEffect
    data class LoadPrivateMessages(
        val folder: ChatPmFolder,
        val anchor: PageAnchor,
        val append: Boolean,
    ) : ChatListEffect

    data class ComposePrivateMessage(
        val recipients: List<String>,
        val title: String,
        val body: String,
        val draftKey: String,
    ) : ChatListEffect

    data object LoadComposeIdentity : ChatListEffect

    data class ArchivePrivateMessage(val topicId: String, val archive: Boolean) : ChatListEffect
    data class CreateDirectMessageChannel(
        val usernames: List<String>,
        val name: String?,
    ) : ChatListEffect

    data class OpenChannel(val channel: ChatChannelV2) : ChatListEffect
    data class OpenPrivateMessage(val message: ChatPrivateMessage) : ChatListEffect
}

/** Reducer result; effects run only after the state is committed. */
@Immutable
data class ChatListReduction(
    val state: ChatListState,
    val effects: List<ChatListEffect> = emptyList(),
)
