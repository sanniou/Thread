@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.chat.ChatChannel as DomainChatChannel
import ai.saniou.thread.domain.model.chat.ChatDraft
import ai.saniou.thread.domain.model.chat.ChatMember as DomainChatMember
import ai.saniou.thread.domain.model.chat.ChatMessage as DomainChatMessage
import ai.saniou.thread.domain.model.chat.ChatMessageDirection as DomainChatMessageDirection
import ai.saniou.thread.domain.model.chat.ChatMessagePage
import ai.saniou.thread.domain.model.chat.ChatMessageReaction
import ai.saniou.thread.domain.model.chat.ChatNotificationLevel as DomainChatNotificationLevel
import ai.saniou.thread.domain.model.chat.ChatPin as DomainChatPin
import ai.saniou.thread.domain.model.chat.ChatReactionAction as DomainChatReactionAction
import ai.saniou.thread.domain.model.chat.ChatSearchPage
import ai.saniou.thread.domain.model.chat.ChatThread as DomainChatThread
import ai.saniou.thread.domain.model.chat.ChatUpload
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostFlagReason
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.model.chat.PrivateMessageFolder
import ai.saniou.thread.domain.model.forum.Account as DomainAccount
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ChatConnector
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.PrivateMessageConnector
import ai.saniou.thread.feature.chat.ChatDraftSnapshot
import ai.saniou.thread.feature.chat.ChatMessageDirection
import ai.saniou.thread.feature.chat.ChatNotificationLevel
import ai.saniou.thread.feature.chat.ChatPmFolder
import ai.saniou.thread.feature.chat.ChatReactionAction
import ai.saniou.thread.feature.chat.CHAT_TEST_NOW_MS
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import ai.saniou.thread.domain.paging.PageAnchor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class DomainChatDependenciesTest {

    private val now: Instant = Instant.fromEpochMilliseconds(CHAT_TEST_NOW_MS)

    private fun message(
        id: String = "m1",
        username: String = "alice",
        body: String = "早上好",
        deleted: Boolean = false,
        edited: Boolean = false,
    ): DomainChatMessage = DomainChatMessage(
        id = id,
        channelId = "general",
        userId = "u-$username",
        username = username,
        name = username.replaceFirstChar { it.uppercase() },
        message = body,
        createdAt = Instant.fromEpochMilliseconds(CHAT_TEST_NOW_MS - 60_000),
        editedAt = if (edited) now else null,
        deletedAt = if (deleted) now else null,
        threadId = "t1",
        uploadIds = listOf("1"),
        reactions = listOf(ChatMessageReaction("👍", count = 2, reacted = true)),
        edited = edited,
        inReplyToId = "m0",
        pinned = true,
    )

    private fun channel(
        id: String = "general",
        title: String = "综合频道",
        direct: Boolean = false,
    ): DomainChatChannel = DomainChatChannel(
        id = id,
        title = title,
        slug = "general",
        description = "<p>随便聊聊</p>",
        unreadCount = 3,
        mentionCount = 1,
        muted = true,
        starred = true,
        isDirect = direct,
        lastMessageAt = Instant.fromEpochMilliseconds(CHAT_TEST_NOW_MS - 60_000),
        membersCount = 12,
    )

    private fun topic(id: String = "pm-1"): Topic = Topic(
        id = id,
        channelId = "pm",
        channelName = "私信",
        title = "关于置顶消息",
        content = "<p>正文内容</p>",
        summary = null,
        author = Author(id = "u-bob", name = "bob"),
        createdAt = Instant.fromEpochMilliseconds(CHAT_TEST_NOW_MS - 7_200_000),
        commentCount = 3,
        sourceId = "discourse",
        sourceName = "Discourse",
        sourceUrl = "https://forum.example/t/$id",
        lastReplyAt = CHAT_TEST_NOW_MS - 60_000,
    )

    private fun dependencies(
        chat: ChatConnector? = RecordingChatConnector(),
        pm: PrivateMessageConnector? = RecordingPrivateMessageConnector(),
        account: AccountRepository? = ChatOnlyAccountRepository(),
    ): DomainChatDependencies = DomainChatDependencies(
        sourceId = "discourse",
        sourceRepository = ChatOnlySourceRepository,
        registry = DefaultConnectorRegistry(
            sources = emptySet(),
            chatConnectors = setOfNotNull(chat),
            privateMessageConnectors = setOfNotNull(pm),
        ),
        accountRepository = account,
        nowMs = { CHAT_TEST_NOW_MS },
    )

    @Test
    fun loadChannelsMapsTrackingAndRelativeActivity() = runTest {
        val connector = RecordingChatConnector(
            channels = listOf(channel(), channel(id = "dm", title = "akari", direct = true)),
        )
        val result = dependencies(chat = connector).loadChannels().getOrThrow()

        assertEquals(listOf("general", "dm"), result.map { it.id })
        val first = result.first()
        assertEquals("综合频道", first.title)
        assertEquals("随便聊聊", first.description)
        assertEquals(3, first.unreadCount)
        assertEquals(1, first.mentionCount)
        assertTrue(first.muted)
        assertTrue(first.starred)
        assertEquals(12, first.membersCount)
        assertEquals("1 分钟前", first.lastActivityLabel)
        assertTrue(result.last().direct)
    }

    @Test
    fun browsePassesTheServerFilter() = runTest {
        val connector = RecordingChatConnector()
        val result = dependencies(chat = connector).browseChannels("akari").getOrThrow()

        assertEquals(listOf<String?>("akari"), connector.browseCalls)
        assertEquals(listOf("频道 akari"), result.map { it.title })
    }

    @Test
    fun messagesMapOwnReactionsDeletedAndPagingFlags() = runTest {
        val connector = RecordingChatConnector(
            page = ChatMessagePage(
                messages = listOf(
                    message(id = "m1"),
                    message(id = "m2", username = "bob", deleted = true, edited = true),
                ),
                canLoadMore = true,
                lastReadMessageId = "m2",
                canLoadMorePast = true,
                canLoadMoreFuture = true,
            ),
        )
        val window = dependencies(chat = connector).messages(
            channelId = "general",
            direction = ChatMessageDirection.Past,
            targetMessageId = "m0",
            fetchFromLastRead = false,
        ).getOrThrow()

        assertEquals(listOf("m1", "m2"), window.messages.map { it.id })
        assertTrue(window.canLoadPast)
        assertTrue(window.canLoadFuture)
        assertEquals("m2", window.lastReadMessageId)

        val own = window.messages.first()
        assertTrue(own.own)
        assertEquals("Alice", own.authorName)
        assertEquals("1 分钟前", own.timeLabel)
        assertEquals(listOf("👍"), own.reactions.map { it.emoji })
        assertTrue(own.reactions.single().reacted)
        assertEquals("t1", own.threadId)
        assertEquals("m0", own.replyToId)
        assertTrue(own.pinned)

        val other = window.messages.last()
        assertFalse(other.own)
        assertTrue(other.deleted)
        assertTrue(other.edited)

        assertEquals(DomainChatMessageDirection.Past, connector.messageCalls.last().direction)
        assertEquals("m0", connector.messageCalls.last().targetMessageId)
    }

    @Test
    fun messagesRespectDirectionalFlagsWithoutInventingPages() = runTest {
        val connector = RecordingChatConnector(
            page = ChatMessagePage(messages = listOf(message()), canLoadMore = true),
        )
        val window = dependencies(chat = connector).messages(
            channelId = "general",
            direction = null,
            targetMessageId = null,
            fetchFromLastRead = false,
        ).getOrThrow()

        // The generic can_load_more flag names no direction, so neither side is
        // advertised as pageable.
        assertFalse(window.canLoadPast)
        assertFalse(window.canLoadFuture)
    }

    @Test
    fun sendEditDeleteRestoreAndReactForwardRealArguments() = runTest {
        val connector = RecordingChatConnector()
        val deps = dependencies(chat = connector)

        assertEquals("m-new", deps.sendMessage("general", "你好", "t1").getOrThrow())
        assertEquals(
            SendCall("general", "你好", "t1", emptyList()),
            connector.sendCalls.single(),
        )

        deps.editMessage("general", "m1", "改好了").getOrThrow()
        assertEquals(listOf(Triple("general", "m1", "改好了")), connector.editCalls)

        deps.deleteMessage("general", "m1").getOrThrow()
        deps.restoreMessage("general", "m1").getOrThrow()
        assertEquals(listOf("m1"), connector.deleted)
        assertEquals(listOf("m1"), connector.restored)

        deps.react("general", "m1", "❤️", ChatReactionAction.Remove).getOrThrow()
        assertEquals(
            listOf(ReactCall("general", "m1", "❤️", DomainChatReactionAction.Remove)),
            connector.reactCalls,
        )
    }

    @Test
    fun threadsAndPinsMapMetadata() = runTest {
        val connector = RecordingChatConnector(
            threads = listOf(
                DomainChatThread(
                    id = "t1",
                    channelId = "general",
                    title = "发布清单",
                    replyCount = 4,
                    lastReplyAt = Instant.fromEpochMilliseconds(CHAT_TEST_NOW_MS - 300_000),
                    originalMessageId = "m2",
                    participantUsernames = listOf("alice", "bob"),
                ),
            ),
            pins = listOf(
                DomainChatPin(
                    message = message(id = "m1"),
                    pinnedAt = Instant.fromEpochMilliseconds(CHAT_TEST_NOW_MS - 3_600_000),
                    pinnedByUsername = "bob",
                    excerpt = "置顶摘要",
                ),
            ),
        )
        val deps = dependencies(chat = connector)

        val thread = deps.threads("general").getOrThrow().single()
        assertEquals("发布清单", thread.title)
        assertEquals(4, thread.replyCount)
        assertEquals("m2", thread.originalMessageId)
        assertEquals(listOf("alice", "bob"), thread.participants)
        assertEquals("5 分钟前", thread.lastReplyLabel)

        val pin = deps.pins("general").getOrThrow().single()
        assertEquals("m1", pin.message.id)
        assertEquals("bob", pin.pinnedBy)
        assertEquals("置顶摘要", pin.excerpt)
        assertTrue(pin.message.pinned)
        assertEquals("1 小时前", pin.pinnedAtLabel)
    }

    @Test
    fun privateMessagesMapFolderPageAndReplyCount() = runTest {
        val pm = RecordingPrivateMessageConnector(
            result = Result.success(
                PagedResult(
                    data = listOf(topic()),
                    nextCursor = "2",
                ),
            ),
        )
        val deps = dependencies(pm = pm)
        val anchor = PageAnchor.After(chatPmTokens("discourse", ChatPmFolder.Sent).encode(2))
        val page = deps.loadPrivateMessages(ChatPmFolder.Sent, anchor).getOrThrow()

        assertEquals(listOf(PrivateMessageFolder.Sent to 2), pm.listCalls)
        assertEquals(1, page.items.size)
        assertTrue(page.hasMore)
        val item = page.items.single()
        assertEquals("pm-1", item.topicId)
        assertEquals("关于置顶消息", item.title)
        assertEquals("正文内容", item.excerpt)
        assertEquals("bob", item.authorName)
        assertEquals(3, item.replyCount)
        assertEquals(ThreadSource.Discourse, item.accent)
    }

    @Test
    fun composeAndArchiveForwardTheUserIntent() = runTest {
        val pm = RecordingPrivateMessageConnector()
        val deps = dependencies(pm = pm)

        assertEquals(
            "pm-new",
            deps.composePrivateMessage(
                listOf("alice"),
                "提醒",
                "正文",
                draftKey = "new_private_message_1",
            ).getOrThrow(),
        )
        assertEquals(
            PmComposeCall(listOf("alice"), "提醒", "正文", "new_private_message_1"),
            pm.composeCalls.single(),
        )
        assertEquals("alice", deps.currentUsername())

        deps.archivePrivateMessage("pm-1", archive = true).getOrThrow()
        assertEquals(listOf("pm-1" to true), pm.archiveCalls)
    }

    @Test
    fun draftRoundTripsTheComposerSnapshot() = runTest {
        val connector = RecordingChatConnector()
        val deps = dependencies(chat = connector)

        val snapshot = deps.draft("general", "t1").getOrThrow()
        assertEquals("草稿内容", snapshot?.message)
        assertEquals("t1", snapshot?.threadId)
        assertEquals("m0", snapshot?.replyToMessageId)

        deps.saveDraft(
            "general",
            ChatDraftSnapshot(message = "新草稿", threadId = "t1"),
        ).getOrThrow()
        val saved = connector.drafts.single()
        assertEquals("general", saved.channelId)
        assertEquals("新草稿", saved.message)
        assertEquals("t1", saved.threadId)
    }

    @Test
    fun threadReadMembersFlagAndBookmarkForwardRealCalls() = runTest {
        val connector = RecordingChatConnector(
            threadPage = ChatMessagePage(messages = listOf(message(id = "m-thread"))),
        )
        val deps = dependencies(chat = connector)

        val threadWindow = deps.threadMessages("general", "t1").getOrThrow()
        deps.markThreadRead("general", "t1").getOrThrow()
        deps.addMembers("general", listOf("bob", "akari")).getOrThrow()
        deps.removeMember("general", "u2").getOrThrow()
        deps.renameChannel("general", "新名字").getOrThrow()
        assertEquals(listOf("general" to "新名字"), connector.renames)
        assertEquals("901", deps.createDirectMessageChannel(listOf("bob", "akari"), "周末").getOrThrow())
        assertEquals(
            listOf<Pair<List<String>, String?>>(listOf("bob", "akari") to "周末"),
            connector.createdDirectChannels,
        )
        val reasons = deps.flagReasons().getOrThrow()
        deps.flag("general", "m1", flagTypeId = 4, message = "spam").getOrThrow()
        val bookmarkId = deps.bookmark("general", "m1").getOrThrow()
        deps.unbookmark("general", "m1", bookmarkId).getOrThrow()

        assertEquals("m-thread", threadWindow.messages.single().id)
        assertEquals(listOf("general/t1"), connector.threadMessageCalls)
        assertEquals(listOf("general/t1"), connector.threadReads)
        assertEquals(listOf(listOf("bob", "akari")), connector.memberAdds)
        assertEquals(listOf("u2"), connector.memberRemoves)
        assertEquals(listOf("off_topic", "inappropriate"), reasons.map { it.nameKey })
        assertEquals(
            listOf<Triple<String, Int, String?>>(Triple("m1", 4, "spam")),
            connector.flags,
        )
        assertEquals("b501", bookmarkId)
        assertEquals(listOf("m1"), connector.bookmarks)
        assertEquals(
            listOf<Triple<String, String, String?>>(Triple("general", "m1", "b501")),
            connector.unbookmarks,
        )
    }

    @Test
    fun notificationLevelsMapEveryPresentationValue() = runTest {
        val connector = RecordingChatConnector()
        val deps = dependencies(chat = connector)

        ChatNotificationLevel.entries.forEach { level ->
            deps.setNotificationLevel("general", level).getOrThrow()
        }

        assertEquals(
            listOf(
                DomainChatNotificationLevel.Normal,
                DomainChatNotificationLevel.Mention,
                DomainChatNotificationLevel.Always,
                DomainChatNotificationLevel.Muted,
            ),
            connector.levels,
        )
    }

    @Test
    fun searchAndMembersMapAndForwardTheQuery() = runTest {
        val connector = RecordingChatConnector(
            searchPage = ChatSearchPage(messages = listOf(message(id = "m7")), hasMore = true),
            members = listOf(
                DomainChatMember(
                    userId = "u1",
                    username = "alice",
                    name = "Alice",
                    following = true,
                    muted = true,
                ),
            ),
        )
        val deps = dependencies(chat = connector)

        val hits = deps.search("general", "清单").getOrThrow()
        assertEquals("m7", hits.single().id)
        assertEquals(listOf("清单"), connector.searchCalls.map { it.second })

        val members = deps.members("general", "ali").getOrThrow()
        assertEquals("Alice", members.single().displayName)
        assertTrue(members.single().following)
        assertTrue(members.single().muted)
        assertEquals(listOf<String?>("ali"), connector.memberQueries)
    }

    @Test
    fun channelHeaderFallsBackToBrowseAndIsCached() = runTest {
        val connector = RecordingChatConnector(
            channels = emptyList(),
            browse = listOf(channel(id = "akari", title = "Akari 频道")),
        )
        val deps = dependencies(chat = connector)

        val first = deps.channel("akari").getOrThrow()
        val second = deps.channel("akari").getOrThrow()

        assertEquals("Akari 频道", first?.title)
        assertEquals(ThreadSource.Discourse, first?.accent)
        assertEquals("discourse", first?.sourceName)
        assertEquals(1, connector.browseCalls.size)
        assertEquals(first, second)
    }

    @Test
    fun missingConnectorsFailLoudlyInsteadOfFabricating() = runTest {
        val deps = dependencies(chat = null, pm = null)

        val chatError = deps.loadChannels().exceptionOrNull()
        assertTrue(chatError is UnsupportedOperationException)
        assertTrue(chatError!!.message!!.contains("未接入聊天"))

        val pmError = deps.loadPrivateMessages(
            ChatPmFolder.Inbox,
            PageAnchor.Start,
        ).exceptionOrNull()
        assertTrue(pmError is UnsupportedOperationException)
        assertTrue(pmError!!.message!!.contains("未接入站内信"))
    }

    @Test
    fun unknownChannelHeaderIsNullNotInvented() = runTest {
        val deps = dependencies(
            chat = RecordingChatConnector(channels = emptyList(), browse = emptyList()),
        )
        assertNull(deps.channel("missing").getOrThrow())
    }

    @Test
    fun chatUploadsAndTypingMapToThePortAndFilterTheCurrentUser() = runTest {
        val connector = RecordingChatConnector()
        val deps = DomainChatDependencies(
            sourceId = "discourse",
            sourceRepository = ChatOnlySourceRepository,
            registry = DefaultConnectorRegistry(
                sources = emptySet(),
                chatConnectors = setOf(connector),
                privateMessageConnectors = emptySet(),
            ),
            accountRepository = ChatOnlyAccountRepository(),
            attachmentPicker = { null },
        )
        val progress = mutableListOf<UploadProgress>()

        val upload = deps.uploadAttachment(
            channelId = "general",
            attachment = PostAttachment("photo.png", ByteArray(16) { 1 }, "image/png"),
            onProgress = progress::add,
        ).getOrThrow()
        deps.sendMessage("general", "", null, uploadIds = listOf(upload.id)).getOrThrow()
        deps.editMessage("general", "m1", "看图", uploadIds = listOf(upload.id)).getOrThrow()
        val typing = deps.typingUsers("general", null).getOrThrow()

        assertTrue(deps.supportsAttachments)
        assertTrue(deps.supportsTypingPresence)
        assertEquals("77", upload.id)
        assertEquals("/uploads/chat.png", upload.url)
        assertEquals(listOf("photo.png"), connector.uploads)
        assertEquals(listOf("77"), connector.sendCalls.last().uploadIds)
        assertEquals(listOf("16"), progress.map { "${it.uploadedBytes}" })
        assertEquals(listOf("bob"), typing)
        assertEquals(listOf("77"), connector.editUploadIds.last())
    }

    @Test
    fun supportsAttachmentsNeedsAPlatformPickerAsWellAsTheConnector() {
        val deps = dependencies()

        assertFalse(deps.supportsAttachments, "no picker means no attach control")
        assertTrue(deps.supportsTypingPresence)
    }

    @Test
    fun initialStateCarriesSourceScopeAndCapabilities() {
        val state = dependencies().initialState()

        assertEquals("discourse", state.sourceId)
        assertEquals("discourse", state.sourceName)
        assertEquals(ThreadSource.Discourse, state.accent)
        assertTrue(state.privateMessagesSupported)
    }
}

/* ------------------------------------------------------------------------- */
/* Fakes                                                                      */
/* ------------------------------------------------------------------------- */

private data class SendCall(
    val channelId: String,
    val text: String,
    val threadId: String?,
    val uploadIds: List<String>,
)
private data class ReactCall(
    val channelId: String,
    val messageId: String,
    val emoji: String,
    val action: DomainChatReactionAction,
)
private data class MessageCall(
    val channelId: String,
    val direction: DomainChatMessageDirection?,
    val targetMessageId: String?,
    val fetchFromLastRead: Boolean,
)
private data class PmComposeCall(
    val recipients: List<String>,
    val title: String,
    val body: String,
    val draftKey: String?,
)

private class RecordingChatConnector(
    override val sourceId: String = "discourse",
    var channels: List<DomainChatChannel> = listOf(
        DomainChatChannel(id = "general", title = "综合频道", slug = "general", membersCount = 4),
    ),
    var browse: List<DomainChatChannel> = listOf(
        DomainChatChannel(id = "akari", title = "频道 akari", slug = "akari"),
    ),
    var page: ChatMessagePage = ChatMessagePage(),
    var threads: List<DomainChatThread> = emptyList(),
    var pins: List<DomainChatPin> = emptyList(),
    var searchPage: ChatSearchPage = ChatSearchPage(),
    var members: List<DomainChatMember> = emptyList(),
    var threadPage: ChatMessagePage = ChatMessagePage(),
    var flagReasonList: List<PostFlagReason> = listOf(
        PostFlagReason(id = 3, name = "off_topic", nameKey = "off_topic"),
        PostFlagReason(id = 4, name = "inappropriate", nameKey = "inappropriate"),
    ),
) : ChatConnector {
    override val supportsAttachments: Boolean = true
    override val supportsTypingPresence: Boolean = true

    val browseCalls = mutableListOf<String?>()
    val messageCalls = mutableListOf<MessageCall>()
    val sendCalls = mutableListOf<SendCall>()
    val editCalls = mutableListOf<Triple<String, String, String>>()
    val editUploadIds = mutableListOf<List<String>>()
    val uploads = mutableListOf<String>()
    val typingSends = mutableListOf<Triple<String, String?, Boolean>>()
    val deleted = mutableListOf<String>()
    val restored = mutableListOf<String>()
    val reactCalls = mutableListOf<ReactCall>()
    val drafts = mutableListOf<ChatDraft>()
    val levels = mutableListOf<DomainChatNotificationLevel>()
    val searchCalls = mutableListOf<Pair<String, String>>()
    val memberQueries = mutableListOf<String?>()
    val joined = mutableListOf<String>()
    val left = mutableListOf<String>()
    val createdDirectChannels = mutableListOf<Pair<List<String>, String?>>()
    val threadReads = mutableListOf<String>()
    val threadMessageCalls = mutableListOf<String>()
    val memberAdds = mutableListOf<List<String>>()
    val memberRemoves = mutableListOf<String>()
    val flagReasonsCalls = mutableListOf<Unit>()
    val flags = mutableListOf<Triple<String, Int, String?>>()
    val bookmarks = mutableListOf<String>()
    val unbookmarks = mutableListOf<Triple<String, String, String?>>()

    override suspend fun getChannels(): Result<List<DomainChatChannel>> = Result.success(channels)

    override suspend fun browseChannels(
        filter: String?,
        offset: Int,
        limit: Int,
    ): Result<List<DomainChatChannel>> {
        browseCalls += filter
        return Result.success(browse)
    }

    override suspend fun getMessages(
        channelId: String,
        direction: DomainChatMessageDirection?,
        targetMessageId: String?,
        fetchFromLastRead: Boolean,
    ): Result<ChatMessagePage> {
        messageCalls += MessageCall(channelId, direction, targetMessageId, fetchFromLastRead)
        return Result.success(page)
    }

    override suspend fun sendMessage(
        channelId: String,
        message: String,
        threadId: String?,
        uploadIds: List<String>,
    ): Result<String> {
        sendCalls += SendCall(channelId, message, threadId, uploadIds)
        return Result.success("m-new")
    }

    override suspend fun editMessage(
        channelId: String,
        messageId: String,
        message: String,
        uploadIds: List<String>,
    ): Result<Unit> {
        editCalls += Triple(channelId, messageId, message)
        editUploadIds += uploadIds
        return Result.success(Unit)
    }

    override suspend fun deleteMessage(channelId: String, messageId: String): Result<Unit> {
        deleted += messageId
        return Result.success(Unit)
    }

    override suspend fun restoreMessage(channelId: String, messageId: String): Result<Unit> {
        restored += messageId
        return Result.success(Unit)
    }

    override suspend fun react(
        channelId: String,
        messageId: String,
        emoji: String,
        action: DomainChatReactionAction,
    ): Result<Unit> {
        reactCalls += ReactCall(channelId, messageId, emoji, action)
        return Result.success(Unit)
    }

    override suspend fun getThreads(channelId: String): Result<List<DomainChatThread>> =
        Result.success(threads)

    override suspend fun getThreadMessages(
        channelId: String,
        threadId: String,
        direction: DomainChatMessageDirection?,
        targetMessageId: String?,
        fetchFromLastRead: Boolean,
    ): Result<ChatMessagePage> {
        threadMessageCalls += "$channelId/$threadId"
        return Result.success(threadPage)
    }

    override suspend fun markThreadRead(channelId: String, threadId: String): Result<Unit> {
        threadReads += "$channelId/$threadId"
        return Result.success(Unit)
    }

    override suspend fun addMembers(
        channelId: String,
        usernames: List<String>,
    ): Result<Unit> {
        memberAdds += usernames
        return Result.success(Unit)
    }

    override suspend fun removeMember(channelId: String, userId: String): Result<Unit> {
        memberRemoves += userId
        return Result.success(Unit)
    }

    val renames = mutableListOf<Pair<String, String>>()

    override suspend fun createDirectMessageChannel(
        usernames: List<String>,
        name: String?,
    ): Result<String> {
        createdDirectChannels += usernames to name
        return Result.success("901")
    }

    override suspend fun renameChannel(channelId: String, name: String): Result<Unit> {
        renames += channelId to name
        return Result.success(Unit)
    }

    override suspend fun flagReasons(): Result<List<PostFlagReason>> {
        flagReasonsCalls += Unit
        return Result.success(flagReasonList)
    }

    override suspend fun flag(
        channelId: String,
        messageId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<Unit> {
        flags += Triple(messageId, flagTypeId, message)
        return Result.success(Unit)
    }

    override suspend fun bookmarkMessage(channelId: String, messageId: String): Result<String> {
        bookmarks += messageId
        return Result.success("b501")
    }

    override suspend fun unbookmarkMessage(
        channelId: String,
        messageId: String,
        bookmarkId: String?,
    ): Result<Unit> {
        unbookmarks += Triple(channelId, messageId, bookmarkId)
        return Result.success(Unit)
    }

    override suspend fun getPins(channelId: String): Result<List<DomainChatPin>> =
        Result.success(pins)

    override suspend fun pin(channelId: String, messageId: String): Result<Unit> =
        Result.success(Unit)

    override suspend fun unpin(channelId: String, messageId: String): Result<Unit> =
        Result.success(Unit)

    override suspend fun markPinsRead(channelId: String): Result<Unit> = Result.success(Unit)

    override suspend fun getDraft(
        channelId: String,
        threadId: String?,
    ): Result<ChatDraft?> = Result.success(
        ChatDraft(
            channelId = channelId,
            threadId = threadId,
            message = "草稿内容",
            replyToMessageId = "m0",
        ),
    )

    override suspend fun saveDraft(draft: ChatDraft): Result<Unit> {
        drafts += draft
        return Result.success(Unit)
    }

    override suspend fun setNotificationLevel(
        channelId: String,
        level: DomainChatNotificationLevel,
    ): Result<Unit> {
        levels += level
        return Result.success(Unit)
    }

    override suspend fun search(
        query: String,
        channelId: String?,
        offset: Int,
        limit: Int,
    ): Result<ChatSearchPage> {
        searchCalls += (channelId.orEmpty() to query)
        return Result.success(searchPage)
    }

    override suspend fun getMembers(
        channelId: String,
        offset: Int,
        limit: Int,
        username: String?,
    ): Result<List<DomainChatMember>> {
        memberQueries += username
        return Result.success(members)
    }

    override suspend fun join(channelId: String): Result<Unit> {
        joined += channelId
        return Result.success(Unit)
    }

    override suspend fun leave(channelId: String): Result<Unit> {
        left += channelId
        return Result.success(Unit)
    }

    override suspend fun uploadAttachment(
        channelId: String,
        attachment: PostAttachment,
        onProgress: (UploadProgress) -> Unit,
    ): Result<ChatUpload> {
        uploads += attachment.fileName
        onProgress(UploadProgress(attachment.bytes.size.toLong(), attachment.bytes.size.toLong()))
        return Result.success(
            ChatUpload(
                id = "77",
                url = "/uploads/chat.png",
                shortUrl = "upload://chat",
                fileName = attachment.fileName,
            ),
        )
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
    ): Result<List<String>> = Result.success(listOf("alice", "bob", "u-alice"))
}

private class RecordingPrivateMessageConnector(
    override val sourceId: String = "discourse",
    var result: Result<PagedResult<Topic>> = Result.success(
        PagedResult(data = emptyList(), nextCursor = null),
    ),
) : PrivateMessageConnector {
    val listCalls = mutableListOf<Pair<PrivateMessageFolder, Int>>()
    val composeCalls = mutableListOf<PmComposeCall>()
    val archiveCalls = mutableListOf<Pair<String, Boolean>>()

    override suspend fun list(
        folder: PrivateMessageFolder,
        page: Int,
    ): Result<PagedResult<Topic>> {
        listCalls += folder to page
        return result
    }

    override suspend fun compose(
        targetRecipients: List<String>,
        title: String,
        body: String,
        draftKey: String?,
    ): Result<PostResult> {
        composeCalls += PmComposeCall(targetRecipients, title, body, draftKey)
        return Result.success(PostResult("discourse", postId = "p1", topicId = "pm-new"))
    }

    override suspend fun currentUsername(): Result<String?> = Result.success("alice")

    override suspend fun archive(topicId: String, archive: Boolean): Result<Unit> {
        archiveCalls += topicId to archive
        return Result.success(Unit)
    }
}

private object ChatOnlySourceRepository : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> =
        Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = emptyList()

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(emptyList())

    override fun getSource(sourceId: String): Source? = null
}

private class ChatOnlyAccountRepository : AccountRepository {
    private val current = DomainAccount(
        id = "discourse:1",
        sourceId = "discourse",
        alias = "alice",
        value = "api-key",
        uid = "u-alice",
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = Clock.System.now(),
        createdAt = Clock.System.now(),
    )

    override fun getCurrentAccounts(): Flow<List<DomainAccount>> = flowOf(listOf(current))

    override fun getAccounts(sourceId: String): Flow<List<DomainAccount>> =
        flowOf(if (sourceId == "discourse") listOf(current) else emptyList())

    override fun getCurrentAccount(sourceId: String): Flow<DomainAccount?> =
        flowOf(if (sourceId == "discourse") current else null)

    override suspend fun addAccount(account: DomainAccount) = Unit

    override suspend fun updateAccount(account: DomainAccount) = Unit

    override suspend fun deleteAccount(id: String) = Unit

    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
