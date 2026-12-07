package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress

/** Deterministic clock for adapter/reducer tests (2023-11-14T22:13:20Z). */
const val CHAT_TEST_NOW_MS: Long = 1_700_000_000_000L

fun testChatChannel(
    id: String = "general",
    title: String = "综合频道",
    description: String = "随便聊聊",
    unreadCount: Int = 0,
    mentionCount: Int = 0,
    muted: Boolean = false,
    starred: Boolean = false,
    direct: Boolean = false,
    membersCount: Int? = 42,
    lastActivityLabel: String = "3 分钟前",
): ChatChannelV2 = ChatChannelV2(
    id = id,
    title = title,
    description = description,
    unreadCount = unreadCount,
    mentionCount = mentionCount,
    muted = muted,
    starred = starred,
    direct = direct,
    membersCount = membersCount,
    lastActivityLabel = lastActivityLabel,
)

fun testPrivateMessage(
    topicId: String = "pm-1",
    title: String = "关于置顶消息",
    authorName: String = "bob",
    sourceId: String = "discourse",
): ChatPrivateMessageV2 = ChatPrivateMessageV2(
    sourceId = sourceId,
    topicId = topicId,
    title = title,
    excerpt = "这是私信摘要",
    authorName = authorName,
    replyCount = 2,
    lastActivityLabel = "1 小时前",
    accent = ThreadSourceV2.Discourse,
)

fun testChatListState(
    channels: List<ChatChannelV2> = listOf(
        testChatChannel(unreadCount = 3, mentionCount = 1),
        testChatChannel(
            id = "ops",
            title = "运维频道",
            description = "值班与告警",
            starred = true,
            membersCount = 8,
        ),
        testChatChannel(
            id = "dm-akari",
            title = "akari",
            description = "",
            direct = true,
            unreadCount = 2,
            membersCount = null,
        ),
    ),
    privateMessages: List<ChatPrivateMessageV2> = listOf(testPrivateMessage()),
    tab: ChatListTabV2 = ChatListTabV2.Channels,
): ChatListStateV2 = ChatListStateV2(
    sourceId = "discourse",
    sourceName = "Discourse",
    accent = ThreadSourceV2.Discourse,
    tab = tab,
    phase = ChatListPhaseV2.Ready,
    channels = channels,
    pmPhase = if (privateMessages.isEmpty()) ChatListPhaseV2.Loading else ChatListPhaseV2.Ready,
    pmItems = privateMessages,
)

fun testChatMessage(
    id: String = "m1",
    channelId: String = "general",
    authorName: String = "alice",
    body: String = "早上好，今天的发布还顺利吗？",
    timeLabel: String = "09:12",
    createdAtMs: Long = CHAT_TEST_NOW_MS - 60_000,
    own: Boolean = false,
    edited: Boolean = false,
    deleted: Boolean = false,
    pending: Boolean = false,
    reactions: List<ChatReactionV2> = emptyList(),
    threadId: String? = null,
    replyToId: String? = null,
    pinned: Boolean = false,
    uploadIds: List<String> = emptyList(),
    bookmarked: Boolean = false,
    bookmarkId: String? = null,
    availableFlagKeys: List<String> = emptyList(),
): ChatMessageV2 = ChatMessageV2(
    id = id,
    channelId = channelId,
    authorId = "u-$authorName",
    authorName = authorName,
    body = body,
    timeLabel = timeLabel,
    createdAtMs = createdAtMs,
    own = own,
    edited = edited,
    deleted = deleted,
    pending = pending,
    reactions = reactions,
    threadId = threadId,
    replyToId = replyToId,
    pinned = pinned,
    uploadIds = uploadIds,
    bookmarked = bookmarked,
    bookmarkId = bookmarkId,
    availableFlagKeys = availableFlagKeys,
)

fun testChatChannelHeader(
    id: String = "general",
    title: String = "综合频道",
    muted: Boolean = false,
    direct: Boolean = false,
    isGroupDm: Boolean = false,
): ChatChannelHeaderV2 = ChatChannelHeaderV2(
    id = id,
    title = title,
    description = "随便聊聊",
    membersCount = 42,
    muted = muted,
    direct = direct,
    accent = ThreadSourceV2.Discourse,
    sourceName = "Discourse",
    isGroupDm = isGroupDm,
)

fun testChatThread(
    id: String = "t1",
    title: String = "发布清单",
    replyCount: Int = 4,
): ChatThreadV2 = ChatThreadV2(
    id = id,
    channelId = "general",
    title = title,
    replyCount = replyCount,
    lastReplyLabel = "5 分钟前",
    originalMessageId = "m2",
    participants = listOf("alice", "bob"),
)

fun testChatConversationState(
    messages: List<ChatMessageV2> = listOf(
        testChatMessage(id = "m1", authorName = "alice", body = "早上好"),
        testChatMessage(
            id = "m2",
            authorName = "bob",
            body = "发布清单已经更新",
            reactions = listOf(ChatReactionV2("👍", count = 2, reacted = true)),
            createdAtMs = CHAT_TEST_NOW_MS - 50_000,
        ),
        testChatMessage(
            id = "m3",
            authorName = "我",
            body = "收到，我看一下",
            own = true,
            createdAtMs = CHAT_TEST_NOW_MS - 40_000,
        ),
    ),
    composer: ChatComposerV2 = ChatComposerV2(),
    lastReadMessageId: String? = "m2",
    canLoadPast: Boolean = true,
    canLoadFuture: Boolean = false,
): ChatConversationStateV2 = ChatConversationStateV2(
    sourceId = "discourse",
    channelId = "general",
    sourceName = "Discourse",
    accent = ThreadSourceV2.Discourse,
    phase = ChatConversationPhaseV2.Ready,
    channel = testChatChannelHeader(),
    messages = messages,
    canLoadPast = canLoadPast,
    canLoadFuture = canLoadFuture,
    lastReadMessageId = lastReadMessageId,
    lastReadMarkerVisible = true,
    composer = composer,
    draftLoaded = true,
)

/**
 * In-memory list port. Every call is recorded so reducer/store tests can assert
 * exactly which connector action ran; results are overridable per test.
 */
class FakeChatListDependencies(
    var channels: Result<List<ChatChannelV2>> = Result.success(
        listOf(testChatChannel(unreadCount = 3, mentionCount = 1)),
    ),
    var browse: Result<List<ChatChannelV2>> = Result.success(
        listOf(
            testChatChannel(id = "akari", title = "Akari 频道", membersCount = 12),
        ),
    ),
    var privateMessages: Result<ChatPrivateMessagePageV2> =
        Result.success(ChatPrivateMessagePageV2(listOf(testPrivateMessage()))),
    var composeResult: Result<String?> = Result.success("pm-new"),
    var archiveResult: Result<Unit> = Result.success(Unit),
    var joinResult: Result<Unit> = Result.success(Unit),
    var leaveResult: Result<Unit> = Result.success(Unit),
    var selfUsername: String? = null,
) : ChatListDependenciesV2 {
    val loadChannelsCalls = mutableListOf<Unit>()
    val browseCalls = mutableListOf<String?>()
    val joined = mutableListOf<String>()
    val left = mutableListOf<String>()
    val pmCalls = mutableListOf<Pair<ChatPmFolderV2, PageAnchor>>()
    val composed = mutableListOf<Triple<List<String>, String, String>>()
    val draftKeys = mutableListOf<String?>()
    val archived = mutableListOf<Pair<String, Boolean>>()
    val openedChannels = mutableListOf<ChatChannelV2>()
    val openedPrivateMessages = mutableListOf<ChatPrivateMessageV2>()

    override suspend fun loadChannels(): Result<List<ChatChannelV2>> {
        loadChannelsCalls += Unit
        return channels
    }

    override suspend fun browseChannels(filter: String?): Result<List<ChatChannelV2>> {
        browseCalls += filter
        return browse
    }

    override suspend fun join(channelId: String): Result<Unit> {
        joined += channelId
        return joinResult
    }

    var createChannelResult: Result<String> = Result.success("901")
    val createChannelCalls: MutableList<Pair<List<String>, String?>> = mutableListOf()

    override suspend fun createDirectMessageChannel(
        usernames: List<String>,
        name: String?,
    ): Result<String> {
        createChannelCalls += usernames to name
        return createChannelResult
    }

    override suspend fun leave(channelId: String): Result<Unit> {
        left += channelId
        return leaveResult
    }

    override suspend fun loadPrivateMessages(
        folder: ChatPmFolderV2,
        anchor: PageAnchor,
    ): Result<ChatPrivateMessagePageV2> {
        pmCalls += folder to anchor
        return privateMessages
    }

    override suspend fun composePrivateMessage(
        recipients: List<String>,
        title: String,
        body: String,
        draftKey: String?,
    ): Result<String?> {
        composed += Triple(recipients, title, body)
        draftKeys += draftKey
        return composeResult
    }

    override suspend fun currentUsername(): String? = selfUsername

    override suspend fun archivePrivateMessage(
        topicId: String,
        archive: Boolean,
    ): Result<Unit> {
        archived += topicId to archive
        return archiveResult
    }

    override fun openChannel(channel: ChatChannelV2) {
        openedChannels += channel
    }

    override fun openPrivateMessage(message: ChatPrivateMessageV2) {
        openedPrivateMessages += message
    }
}

/** In-memory conversation port with recording + overridable results. */
class FakeChatConversationDependencies(
    var window: Result<ChatMessageWindowV2> = Result.success(
        ChatMessageWindowV2(
            messages = listOf(testChatMessage(id = "m1", body = "早上好")),
            canLoadPast = true,
        ),
    ),
    var channelResult: Result<ChatChannelHeaderV2?> = Result.success(testChatChannelHeader()),
    var sendResult: Result<String> = Result.success("m-sent"),
    var editResult: Result<Unit> = Result.success(Unit),
    var deleteResult: Result<Unit> = Result.success(Unit),
    var restoreResult: Result<Unit> = Result.success(Unit),
    var reactResult: Result<Unit> = Result.success(Unit),
    var threadsResult: Result<List<ChatThreadV2>> =
        Result.success(listOf(testChatThread())),
    var pinsResult: Result<List<ChatPinV2>> = Result.success(emptyList()),
    var pinResult: Result<Unit> = Result.success(Unit),
    var draftResult: Result<ChatDraftSnapshotV2?> = Result.success(null),
    var threadDraftResult: Result<ChatDraftSnapshotV2?> = Result.success(null),
    var saveDraftResult: Result<Unit> = Result.success(Unit),
    var levelResult: Result<Unit> = Result.success(Unit),
    var searchResult: Result<List<ChatMessageV2>> = Result.success(emptyList()),
    var membersResult: Result<List<ChatMemberV2>> =
        Result.success(listOf(ChatMemberV2(username = "alice", following = true))),
    override var supportsAttachments: Boolean = false,
    override var supportsTypingPresence: Boolean = false,
    override var supportsAiSummary: Boolean = false,
    var summaryResult: Result<String> = Result.success("最近 24 小时主要在讨论发布节奏。"),
    var pickResult: PostAttachment? = PostAttachment(
        fileName = "diagram.png",
        bytes = ByteArray(8) { 1 },
        contentType = "image/png",
    ),
    var uploadResult: Result<ChatUploadV2> = Result.success(
        ChatUploadV2(id = "77", url = "/uploads/diagram.png", fileName = "diagram.png"),
    ),
    var typingResult: Result<List<String>> = Result.success(emptyList()),
    var threadMessageResult: Result<ChatMessageWindowV2> =
        Result.success(ChatMessageWindowV2()),
    var threadReadResult: Result<Unit> = Result.success(Unit),
    var addMembersResult: Result<Unit> = Result.success(Unit),
    var removeMemberResult: Result<Unit> = Result.success(Unit),
    var renameChannelResult: Result<Unit> = Result.success(Unit),
    var flagReasonsResult: Result<List<ChatFlagReasonV2>> = Result.success(
        listOf(ChatFlagReasonV2(id = 4, nameKey = "spam", label = "垃圾信息")),
    ),
    var flagResult: Result<Unit> = Result.success(Unit),
    var bookmarkResult: Result<String> = Result.success("b1"),
    var unbookmarkResult: Result<Unit> = Result.success(Unit),
    var copyResult: Result<Unit> = Result.success(Unit),
) : ChatConversationDependenciesV2 {
    val windowCalls = mutableListOf<WindowCall>()
    val channelCalls = mutableListOf<String>()
    val sent = mutableListOf<SendCall>()
    val edits = mutableListOf<EditCall>()
    val deletes = mutableListOf<String>()
    val restores = mutableListOf<String>()
    val reactions = mutableListOf<Triple<String, String, ChatReactionActionV2>>()
    val pins = mutableListOf<String>()
    val unpins = mutableListOf<String>()
    val pinsRead = mutableListOf<String>()
    val draftCalls = mutableListOf<Pair<String, String?>>()
    val savedDrafts = mutableListOf<ChatDraftSnapshotV2>()
    val levels = mutableListOf<ChatNotificationLevelV2>()
    val searches = mutableListOf<String>()
    val memberQueries = mutableListOf<String?>()
    val copied = mutableListOf<String>()
    val picked = mutableListOf<Unit>()
    val uploads = mutableListOf<String>()
    val typingSends = mutableListOf<Triple<String, String?, Boolean>>()
    val typingPolls = mutableListOf<Pair<String, String?>>()
    val summaryCalls = mutableListOf<Pair<String, Int>>()
    val threadMessageCalls = mutableListOf<Pair<String, String>>()
    val threadReads = mutableListOf<Pair<String, String>>()
    val memberAdds = mutableListOf<List<String>>()
    val memberRemoves = mutableListOf<String>()
    val flagReasonCalls = mutableListOf<Unit>()
    val flags = mutableListOf<Triple<String, Int, String?>>()
    val bookmarkCalls = mutableListOf<String>()
    val unbookmarkCalls = mutableListOf<Triple<String, String, String?>>()

    override suspend fun channel(channelId: String): Result<ChatChannelHeaderV2?> {
        channelCalls += channelId
        return channelResult
    }

    override suspend fun messages(
        channelId: String,
        direction: ChatMessageDirectionV2?,
        targetMessageId: String?,
        fetchFromLastRead: Boolean,
    ): Result<ChatMessageWindowV2> {
        windowCalls += WindowCall(channelId, direction, targetMessageId, fetchFromLastRead)
        return window
    }

    override suspend fun sendMessage(
        channelId: String,
        text: String,
        threadId: String?,
        uploadIds: List<String>,
    ): Result<String> {
        sent += SendCall(channelId, text, threadId, uploadIds)
        return sendResult
    }

    override suspend fun editMessage(
        channelId: String,
        messageId: String,
        text: String,
        uploadIds: List<String>,
    ): Result<Unit> {
        edits += EditCall(channelId, messageId, text, uploadIds)
        return editResult
    }

    override suspend fun pickAttachment(): PostAttachment? {
        picked += Unit
        return pickResult
    }

    override suspend fun uploadAttachment(
        channelId: String,
        attachment: PostAttachment,
        onProgress: (UploadProgress) -> Unit,
    ): Result<ChatUploadV2> {
        uploads += attachment.fileName
        onProgress(UploadProgress(attachment.bytes.size.toLong(), attachment.bytes.size.toLong()))
        return uploadResult
    }

    override suspend fun sendTyping(
        channelId: String,
        threadId: String?,
        typing: Boolean,
    ): Result<Unit> {
        typingSends += Triple(channelId, threadId, typing)
        return Result.success(Unit)
    }

    override suspend fun typingUsers(
        channelId: String,
        threadId: String?,
    ): Result<List<String>> {
        typingPolls += channelId to threadId
        return typingResult
    }

    override suspend fun summarizeChannel(
        channelId: String,
        sinceHours: Int,
    ): Result<String> {
        summaryCalls += channelId to sinceHours
        return summaryResult
    }

    override suspend fun deleteMessage(
        channelId: String,
        messageId: String,
    ): Result<Unit> {
        deletes += messageId
        return deleteResult
    }

    override suspend fun restoreMessage(
        channelId: String,
        messageId: String,
    ): Result<Unit> {
        restores += messageId
        return restoreResult
    }

    override suspend fun react(
        channelId: String,
        messageId: String,
        emoji: String,
        action: ChatReactionActionV2,
    ): Result<Unit> {
        reactions += Triple(messageId, emoji, action)
        return reactResult
    }

    override suspend fun threads(channelId: String): Result<List<ChatThreadV2>> =
        threadsResult

    override suspend fun threadMessages(
        channelId: String,
        threadId: String,
    ): Result<ChatMessageWindowV2> {
        threadMessageCalls += channelId to threadId
        return threadMessageResult
    }

    override suspend fun markThreadRead(channelId: String, threadId: String): Result<Unit> {
        threadReads += channelId to threadId
        return threadReadResult
    }

    override suspend fun addMembers(
        channelId: String,
        usernames: List<String>,
    ): Result<Unit> {
        memberAdds += usernames
        return addMembersResult
    }

    override suspend fun removeMember(channelId: String, userId: String): Result<Unit> {
        memberRemoves += userId
        return removeMemberResult
    }

    val renames = mutableListOf<Pair<String, String>>()

    override suspend fun renameChannel(channelId: String, name: String): Result<Unit> {
        renames += channelId to name
        return renameChannelResult
    }

    override suspend fun flagReasons(): Result<List<ChatFlagReasonV2>> {
        flagReasonCalls += Unit
        return flagReasonsResult
    }

    override suspend fun flag(
        channelId: String,
        messageId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<Unit> {
        flags += Triple(messageId, flagTypeId, message)
        return flagResult
    }

    override suspend fun bookmark(channelId: String, messageId: String): Result<String> {
        bookmarkCalls += messageId
        return bookmarkResult
    }

    override suspend fun unbookmark(
        channelId: String,
        messageId: String,
        bookmarkId: String?,
    ): Result<Unit> {
        unbookmarkCalls += Triple(channelId, messageId, bookmarkId)
        return unbookmarkResult
    }

    override suspend fun pins(channelId: String): Result<List<ChatPinV2>> = pinsResult

    override suspend fun pin(channelId: String, messageId: String): Result<Unit> {
        pins += messageId
        return pinResult
    }

    override suspend fun unpin(channelId: String, messageId: String): Result<Unit> {
        unpins += messageId
        return pinResult
    }

    override suspend fun markPinsRead(channelId: String): Result<Unit> {
        pinsRead += channelId
        return Result.success(Unit)
    }

    override suspend fun draft(
        channelId: String,
        threadId: String?,
    ): Result<ChatDraftSnapshotV2?> {
        draftCalls += channelId to threadId
        return if (threadId == null) draftResult else threadDraftResult
    }

    override suspend fun saveDraft(
        channelId: String,
        snapshot: ChatDraftSnapshotV2,
    ): Result<Unit> {
        savedDrafts += snapshot
        return saveDraftResult
    }

    override suspend fun setNotificationLevel(
        channelId: String,
        level: ChatNotificationLevelV2,
    ): Result<Unit> {
        levels += level
        return levelResult
    }

    override suspend fun search(
        channelId: String,
        query: String,
    ): Result<List<ChatMessageV2>> {
        searches += query
        return searchResult
    }

    override suspend fun members(
        channelId: String,
        query: String?,
    ): Result<List<ChatMemberV2>> {
        memberQueries += query
        return membersResult
    }

    override fun copyText(text: String): Result<Unit> {
        copied += text
        return copyResult
    }

    fun lastWindow(): WindowCall? = windowCalls.lastOrNull()
}

data class SendCall(
    val channelId: String,
    val text: String,
    val threadId: String?,
    val uploadIds: List<String>,
)

data class EditCall(
    val channelId: String,
    val messageId: String,
    val text: String,
    val uploadIds: List<String>,
)

data class WindowCall(
    val channelId: String,
    val direction: ChatMessageDirectionV2?,
    val targetMessageId: String?,
    val fetchFromLastRead: Boolean,
)
