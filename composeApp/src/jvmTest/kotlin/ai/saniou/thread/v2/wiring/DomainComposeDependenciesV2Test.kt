package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.search.MentionCheck
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.compose.ComposeDraftV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Adapter mapping with fake repositories. Asserts the real capability gate, the
 * channel snapshot/refresh behaviour and that every `PostResult` field survives.
 */
class DomainComposeDependenciesV2Test {

    @Test
    fun sourcesExposeOnlyConnectorsThatCanCreateTopics() = runTest {
        val dependencies = DomainComposeDependenciesV2(
            sourceRepository = FakeComposeSourceRepository(
                listOf(
                    fakeComposeSource("tieba", capabilities = posting(requiresTitle = false)),
                    fakeComposeSource("discourse", capabilities = posting(requiresTitle = true)),
                    fakeComposeSource("reader", capabilities = SourceCapabilities()),
                ),
            ),
            postRepository = FakePostRepository(),
        )

        val sources = dependencies.sources()

        assertEquals(listOf("tieba", "discourse"), sources.map { it.id })
        assertTrue(sources.all { it.supportsTopicCreation })
        assertFalse(sources.first { it.id == "tieba" }.requiresTitle)
        assertTrue(sources.first { it.id == "discourse" }.requiresTitle)
    }

    @Test
    fun channelsFlattenTheRealTreeIntoGroupsAndKeepTheReadOnlyFlag() = runTest {
        val repository = FakeComposeSourceRepository(
            listOf(
                fakeComposeSource(
                    "discourse",
                    capabilities = posting(requiresTitle = true),
                    channels = listOf(
                        composeChannel(
                            id = "5",
                            name = "公告",
                            groupName = "站点",
                            displayName = "公告与规则",
                            children = listOf(composeChannel(id = "5-1", name = "子版", groupName = "站点")),
                        ),
                    ),
                ),
            ),
        )

        val groups = DomainComposeDependenciesV2(repository, FakePostRepository())
            .channels("discourse")
            .getOrThrow()

        assertEquals(1, groups.size)
        assertEquals("站点", groups.single().name)
        assertEquals(listOf("5", "5-1"), groups.single().channels.map { it.id })
        assertEquals("公告与规则", groups.single().channels.first().name)
    }

    @Test
    fun anEmptySnapshotTriggersExactlyOneRealFetch() = runTest {
        val source = fakeComposeSource(
            "tieba",
            capabilities = posting(requiresTitle = false),
            channels = emptyList(),
        )
        val repository = FakeComposeSourceRepository(listOf(source))

        val groups = DomainComposeDependenciesV2(repository, FakePostRepository())
            .channels("tieba")
            .getOrThrow()

        assertEquals(1, source.fetchCount)
        assertTrue(groups.isEmpty())
    }

    @Test
    fun aWarmSnapshotDoesNotFetch() = runTest {
        val source = fakeComposeSource(
            "tieba",
            capabilities = posting(requiresTitle = false),
            channels = listOf(composeChannel(id = "1", name = "综合版")),
        )

        DomainComposeDependenciesV2(
            FakeComposeSourceRepository(listOf(source)),
            FakePostRepository(),
        ).channels("tieba").getOrThrow()

        assertEquals(0, source.fetchCount)
    }

    @Test
    fun submitForwardsTheDraftAndMapsEveryPostResultField() = runTest {
        val postRepository = FakePostRepository(
            result = PostResult(
                sourceId = "tieba",
                postId = "p42",
                topicId = "t42",
                message = "已发布",
            ),
        )
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))),
            ),
            postRepository,
        )

        val result = dependencies.submit(
            sourceId = "tieba",
            channelId = "1",
            title = " 标题 ",
            body = " 正文 ",
        ).getOrThrow()

        assertEquals("t42", result.topicId)
        assertEquals("p42", result.postId)
        assertEquals("已发布", result.message)
        assertEquals("tieba", result.sourceId)

        val call = postRepository.calls.single()
        assertEquals("tieba", call.sourceId)
        assertEquals("1", call.channelId)
        assertEquals("正文", call.draft.content)
        assertEquals("标题", call.draft.title)
    }

    @Test
    fun aBlankTitleIsSentAsNullSoConnectorsDecide() = runTest {
        val postRepository = FakePostRepository()
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))),
            ),
            postRepository,
        )

        dependencies.submit("tieba", "1", "   ", "正文").getOrThrow()

        assertNull(postRepository.calls.single().draft.title)
    }

    @Test
    fun aBlankTopicIdFromTheConnectorBecomesNull() = runTest {
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))),
            ),
            FakePostRepository(result = PostResult(sourceId = "tieba", postId = "p1", topicId = " ")),
        )

        val result = dependencies.submit("tieba", "1", "", "正文").getOrThrow()

        assertNull(result.topicId)
        assertEquals("p1", result.postId)
    }

    @Test
    fun aConnectorFailureBecomesAResultFailureWithItsMessage() = runTest {
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("discourse", capabilities = posting(requiresTitle = true))),
            ),
            FakePostRepository(failure = IllegalArgumentException("Discourse topics require a title")),
        )

        val result = dependencies.submit("discourse", "5", "标题", "正文")

        assertTrue(result.isFailure)
        assertEquals(
            "Discourse topics require a title",
            result.exceptionOrNull()?.message,
        )
    }

    @Test
    fun aNonPostingSourceIsRejectedBeforeTheRepositoryIsCalled() = runTest {
        val postRepository = FakePostRepository()
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("reader", capabilities = SourceCapabilities())),
            ),
            postRepository,
        )

        val result = dependencies.submit("reader", "1", "", "正文")

        assertTrue(result.isFailure)
        assertTrue(postRepository.calls.isEmpty())
    }

    @Test
    fun unknownSourcesAndBlankChannelsFailHonestly() = runTest {
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))),
            ),
            FakePostRepository(),
        )

        assertTrue(dependencies.submit("gone", "1", "", "正文").isFailure)
        assertTrue(dependencies.submit("tieba", " ", "", "正文").isFailure)
        assertTrue(dependencies.channels("gone").isFailure)
        assertTrue(dependencies.refreshChannels("gone").isFailure)
    }

    @Test
    fun refreshChannelsCallsTheSourceFetch() = runTest {
        val source = fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))

        val result = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(listOf(source)),
            FakePostRepository(),
        ).refreshChannels("tieba")

        assertTrue(result.isSuccess)
        assertEquals(1, source.fetchCount)
    }

    @Test
    fun draftsRoundTripUnderTheChannelKeyAndDiscardRemovesThem() = runTest {
        val store = FakePostDraftStoreV2()
        val attachment = PostAttachment("photo.png", byteArrayOf(1, 2), "image/png")
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(emptyList()),
            FakePostRepository(),
            draftRepository = store,
            nowMs = { 42L },
        )

        dependencies.saveDraft(
            "tieba",
            "1",
            ComposeDraftV2(title = "标题", body = "正文", attachments = listOf(attachment)),
        )

        val saved = store.stored.values.single()
        assertEquals(PostDraftKey("tieba", PostDraftTargetKind.CHANNEL, "1"), saved.key)
        assertEquals(42L, saved.updatedAtEpochMillis)
        assertEquals("正文", saved.draft.content)
        assertEquals("标题", saved.draft.title)

        val loaded = dependencies.loadDraft("tieba", "1")
        assertEquals("标题", loaded?.title)
        assertEquals("正文", loaded?.body)
        assertEquals(listOf(attachment), loaded?.attachments)

        dependencies.discardDraft("tieba", "1")
        assertNull(dependencies.loadDraft("tieba", "1"))
        assertEquals(PostDraftKey("tieba", PostDraftTargetKind.CHANNEL, "1"), store.discarded.single())
    }

    @Test
    fun withoutADraftRepositoryDraftsStayHonestlyEmpty() = runTest {
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(emptyList()),
            FakePostRepository(),
        )

        assertNull(dependencies.loadDraft("tieba", "1"))
        dependencies.saveDraft("tieba", "1", ComposeDraftV2(body = "正文"))
        dependencies.discardDraft("tieba", "1")
    }

    @Test
    fun submitPassesEveryAttachmentIntoTheConnectorDraft() = runTest {
        val postRepository = FakePostRepository()
        val first = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val second = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))),
            ),
            postRepository,
        )

        dependencies.submit("tieba", "1", "", "正文", listOf(first, second)).getOrThrow()

        val draft = postRepository.calls.single().draft
        assertEquals(listOf(first, second), draft.resolvedAttachments)
        // Two files never masquerade as the legacy single field.
        assertNull(draft.attachment)
    }

    @Test
    fun oneAttachmentIsAlsoMirroredIntoTheLegacySingleField() = runTest {
        val postRepository = FakePostRepository()
        val attachment = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))),
            ),
            postRepository,
        )

        dependencies.submit("tieba", "1", "", "正文", listOf(attachment)).getOrThrow()

        assertEquals(attachment, postRepository.calls.single().draft.attachment)
    }

    @Test
    fun pollCreationCapabilityIsMappedAndThePollReachesTheDraft() = runTest {
        val postRepository = FakePostRepository()
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(
                    fakeComposeSource(
                        "discourse",
                        capabilities = posting(requiresTitle = true, supportsPollCreation = true),
                    ),
                ),
            ),
            postRepository,
        )

        assertTrue(dependencies.sources().single().supportsPollCreation)

        val poll = PostPollDraft("Q", listOf("A", "B"), multiple = true, durationDays = 7)
        dependencies.submit("discourse", "5", "标题", "正文", poll = poll).getOrThrow()

        assertEquals(poll, postRepository.calls.single().draft.poll)
    }

    @Test
    fun aPollOnASourceWithoutTheCapabilityFailsBeforeTheRepository() = runTest {
        val postRepository = FakePostRepository()
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))),
            ),
            postRepository,
        )

        val result = dependencies.submit(
            "tieba",
            "1",
            "",
            "正文",
            poll = PostPollDraft("Q", listOf("A", "B")),
        )

        assertTrue(result.isFailure)
        assertTrue(postRepository.calls.isEmpty())
    }

    @Test
    fun uploadProgressIsForwardedThroughTheProgressRepositoryOverload() = runTest {
        val events = mutableListOf<UploadProgress>()
        val postRepository = FakePostRepository(
            progress = listOf(UploadProgress(0, 100), UploadProgress(100, 100)),
        )
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))),
            ),
            postRepository,
        )

        dependencies.submitWithProgress(
            sourceId = "tieba",
            channelId = "1",
            title = "",
            body = "正文",
            attachments = listOf(PostAttachment("a.png", byteArrayOf(1), "image/png")),
            onUploadProgress = events::add,
        ).getOrThrow()

        assertEquals(listOf(UploadProgress(0, 100), UploadProgress(100, 100)), events)
        assertEquals(1, postRepository.progressCalls)
    }

    @Test
    fun thePlainSubmitPathNeverTouchesTheProgressOverload() = runTest {
        val postRepository = FakePostRepository()
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(
                listOf(fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))),
            ),
            postRepository,
        )

        dependencies.submit("tieba", "1", "", "正文").getOrThrow()

        assertEquals(0, postRepository.progressCalls)
    }

    @Test
    fun pickAttachmentDelegatesToThePlatformPicker() = runTest {
        val attachment = PostAttachment("photo.png", byteArrayOf(1), "image/png")
        val picker = AttachmentPicker { attachment }
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(emptyList()),
            FakePostRepository(),
            attachmentPicker = picker,
        )

        assertEquals(attachment, dependencies.pickAttachment())
        assertNull(
            DomainComposeDependenciesV2(
                FakeComposeSourceRepository(emptyList()),
                FakePostRepository(),
            ).pickAttachment(),
        )
    }

    @Test
    fun mentionValidationIsOnlyAskedOfASourceThatDeclaresIt() = runTest {
        val tieba = fakeComposeSource("tieba", capabilities = posting(requiresTitle = false))
        val discourse = fakeComposeSource(
            "discourse",
            capabilities = posting(requiresTitle = true).copy(
                search = SearchCapabilities(remote = true, mentionValidation = true),
            ),
        )
        val connector = FakeMentionConnector(
            sourceId = "discourse",
            result = Result.success(MentionCheck(valid = listOf("sam"), invalid = listOf("nobody"))),
        )
        val dependencies = DomainComposeDependenciesV2(
            sourceRepository = FakeComposeSourceRepository(listOf(tieba, discourse)),
            postRepository = FakePostRepository(),
            searchConnectorRegistry = FakeSearchRegistry(listOf(connector)),
        )

        val unsupported = dependencies.validateMentions("tieba", "你好 @sam")
        val checked = dependencies.validateMentions("discourse", "你好 @sam 再说一遍 @sam 还有 @nobody")

        assertFalse(unsupported.getOrThrow().supported)
        assertTrue(checked.getOrThrow().supported)
        assertEquals(listOf("nobody"), checked.getOrThrow().invalid)
        // Duplicates collapse before the request: one handle is validated once.
        assertEquals(listOf("sam", "nobody"), connector.checkedNames)
        assertTrue(connector.calls == 1)
    }

    @Test
    fun aDeclaredMentionCapabilityWithoutAConnectorFailsInsteadOfPretending() = runTest {
        val discourse = fakeComposeSource(
            "discourse",
            capabilities = posting(requiresTitle = true).copy(
                search = SearchCapabilities(remote = true, mentionValidation = true),
            ),
        )
        val dependencies = DomainComposeDependenciesV2(
            sourceRepository = FakeComposeSourceRepository(listOf(discourse)),
            postRepository = FakePostRepository(),
            searchConnectorRegistry = FakeSearchRegistry(emptyList()),
        )

        val error = dependencies.validateMentions("discourse", "@sam").exceptionOrNull()

        assertNotNull(error)
        assertTrue(error.message.orEmpty().contains("没有搜索连接器"))
    }
}

private fun posting(
    requiresTitle: Boolean,
    supportsPollCreation: Boolean = false,
): SourceCapabilities = SourceCapabilities(
    supportsTopicCreation = true,
    supportsReplies = true,
    // The adapter's default title policy reads this capability, matching Discourse.
    supportsTopicWindow = requiresTitle,
    supportsPollCreation = supportsPollCreation,
)

private fun composeChannel(
    id: String,
    name: String,
    displayName: String? = null,
    groupName: String = "综合",
    canCreateTopic: Boolean? = null,
    children: List<Channel> = emptyList(),
): Channel = Channel(
    id = id,
    name = name,
    displayName = displayName,
    description = "",
    descriptionText = null,
    groupId = groupName,
    groupName = groupName,
    sourceName = "测试",
    sort = null,
    topicCount = 0,
    postCount = 0,
    autoDelete = null,
    canCreateTopic = canCreateTopic,
    children = children,
)

private fun fakeComposeSource(
    id: String,
    capabilities: SourceCapabilities,
    channels: List<Channel> = emptyList(),
) = FakeComposeSource(id, capabilities, channels)

private class FakeComposeSource(
    override val id: String,
    override val capabilities: SourceCapabilities,
    initialChannels: List<Channel>,
) : Source {
    override val name: String = id
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "登录")

    private val channels = MutableStateFlow(initialChannels)
    var fetchCount: Int = 0
        private set

    override fun observeChannels(): Flow<List<Channel>> = channels

    override suspend fun fetchChannels(): Result<Unit> {
        fetchCount += 1
        return Result.success(Unit)
    }

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not used"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

private class FakeComposeSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> =
        Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? =
        sources.firstOrNull { it.id == sourceId }
}

private data class PostCall(
    val sourceId: String,
    val channelId: String,
    val draft: PostDraft,
)

private class FakePostRepository(
    private val result: PostResult = PostResult(sourceId = "tieba", postId = "p1", topicId = "t1"),
    private val failure: Throwable? = null,
    private val progress: List<UploadProgress> = emptyList(),
) : PostRepository {
    val calls: MutableList<PostCall> = mutableListOf()
    var progressCalls: Int = 0
        private set

    override suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): PostResult {
        calls += PostCall(sourceId, channelId, draft)
        failure?.let { throw it }
        return result
    }

    override suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult {
        progressCalls += 1
        calls += PostCall(sourceId, channelId, draft)
        progress.forEach(onUploadProgress)
        failure?.let { throw it }
        return result
    }

    override suspend fun createReply(
        sourceId: String,
        topicId: String,
        draft: PostDraft,
    ): PostResult = PostResult(sourceId = sourceId)
}


/** Only `checkMentions` matters here; every other search method stays at its default. */
private class FakeMentionConnector(
    override val sourceId: String,
    private val result: Result<MentionCheck>,
) : ai.saniou.thread.domain.source.ForumSearchConnector {
    var calls: Int = 0
        private set
    var checkedNames: List<String> = emptyList()
        private set

    override fun searchTopics(
        query: String,
    ): kotlinx.coroutines.flow.Flow<androidx.paging.PagingData<Topic>> =
        flowOf(androidx.paging.PagingData.empty())

    override fun searchComments(
        query: String,
    ): kotlinx.coroutines.flow.Flow<androidx.paging.PagingData<Comment>> =
        flowOf(androidx.paging.PagingData.empty())

    override suspend fun checkMentions(names: List<String>): Result<MentionCheck> {
        calls += 1
        checkedNames = names
        return result
    }
}

private class FakeSearchRegistry(
    searchConnectors: List<ai.saniou.thread.domain.source.ForumSearchConnector>,
) : ai.saniou.thread.domain.source.ConnectorRegistry by
    ai.saniou.thread.domain.source.DefaultConnectorRegistry(
        sources = emptySet(),
        searchConnectors = searchConnectors.toSet(),
    )
