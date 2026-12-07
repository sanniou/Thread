package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.MentionCheck
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.repository.PostDraftRepository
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
 * The compose adapter's picker, capability, mention, directory and draft-manager rules.
 *
 * Split from `DomainComposeDependenciesV2Test` (catalog, channels, submit mapping) so each
 * suite stays a readable unit; both drive the same adapter and the shared fakes.
 */
class DomainComposeDependenciesV2ComposerTest {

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

    @Test
    fun theSourceRowCarriesEveryComposerCapabilityTheButtonsRead() = runTest {
        val source = fakeComposeSource(
            "discourse",
            capabilities = posting(requiresTitle = true).copy(
                supportsWatermark = true,
                supportsAnonymousAuthor = true,
                supportsMediaAttachments = true,
                supportsDice = true,
                supportsEmoticonTokens = true,
                composerMarkup = ai.saniou.thread.domain.model.ComposerMarkup.Markdown,
                requiresPostWarning = true,
                minPostLength = 2,
                maxPostLength = 500,
                search = SearchCapabilities(
                    remote = true,
                    mentionValidation = true,
                    tagAutocomplete = true,
                ),
            ),
        )

        val row = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(listOf(source)),
            FakePostRepository(),
        ).sources().single()

        assertTrue(row.supportsWatermark)
        assertTrue(row.supportsAnonymousAuthor)
        assertTrue(row.supportsMedia)
        assertTrue(row.supportsDice)
        assertTrue(row.supportsEmoticonTokens)
        assertEquals(ai.saniou.thread.domain.model.ComposerMarkup.Markdown, row.markup)
        assertTrue(row.requiresPostWarning)
        assertTrue(row.supportsMentions)
        assertTrue(row.supportsHashtags)
        assertEquals(2, row.minPostLength)
        assertEquals(500, row.maxPostLength)
    }

    @Test
    fun submitCarriesWaterAuthorPollAndTheOrderedAttachments() = runTest {
        val postRepository = FakePostRepository()
        val source = fakeComposeSource(
            "discourse",
            capabilities = posting(requiresTitle = true, supportsPollCreation = true).copy(
                supportsMultipleAttachments = true,
                maxAttachmentsPerPost = 3,
                supportsWatermark = true,
                supportsAnonymousAuthor = true,
            ),
        )
        val first = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val second = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val poll = PostPollDraft("Q", listOf("A", "B"))

        DomainComposeDependenciesV2(
            FakeComposeSourceRepository(listOf(source)),
            postRepository,
        ).submit(
            sourceId = "discourse",
            channelId = "5",
            title = "标题",
            body = "正文",
            attachments = listOf(first, second),
            poll = poll,
            water = true,
            authorName = " 路人甲 ",
        ).getOrThrow()

        val draft = postRepository.calls.single().draft
        assertEquals(listOf(first, second), draft.resolvedAttachments)
        assertEquals(poll, draft.poll)
        assertTrue(draft.water)
        assertEquals("路人甲", draft.name)
    }

    @Test
    fun mediaAndImagePickingReachTheirOwnPickerMethod() = runTest {
        val image = PostAttachment("photo.png", byteArrayOf(1), "image/png")
        val video = PostAttachment("clip.mp4", byteArrayOf(2), "video/mp4")
        val picker = object : AttachmentPicker {
            override suspend fun pickImage(): PostAttachment? = image

            override suspend fun pickMedia(): PostAttachment? = video
        }
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(emptyList()),
            FakePostRepository(),
            attachmentPicker = picker,
        )

        assertEquals(image, dependencies.pickAttachment())
        assertEquals(video, dependencies.pickMedia())
    }

    @Test
    fun theDraftManagerListsOnlyChannelDraftsNewestFirstAndDeletesTheChosenKey() = runTest {
        val repository = FakeDraftRepository(
            listOf(
                SavedPostDraft(
                    key = PostDraftKey("discourse", PostDraftTargetKind.TOPIC, "42"),
                    draft = PostDraft(content = "回复草稿"),
                    updatedAtEpochMillis = 3_000,
                ),
                SavedPostDraft(
                    key = PostDraftKey("discourse", PostDraftTargetKind.CHANNEL, "5"),
                    draft = PostDraft(
                        title = "旧标题",
                        content = "旧正文",
                        name = "路人甲",
                        water = true,
                    ),
                    updatedAtEpochMillis = 1_000,
                ),
                SavedPostDraft(
                    key = PostDraftKey("discourse", PostDraftTargetKind.CHANNEL, "6"),
                    draft = PostDraft(title = "新标题", content = "新正文"),
                    updatedAtEpochMillis = 2_000,
                ),
            ),
        )
        val source = fakeComposeSource(
            "discourse",
            capabilities = posting(requiresTitle = true),
            channels = listOf(composeChannel(id = "5", name = "公告", displayName = "公告与规则")),
        )
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(listOf(source)),
            FakePostRepository(),
            draftRepository = repository,
            nowMs = { 10_000 },
        )

        val records = dependencies.drafts()

        assertEquals(listOf("6", "5"), records.map { it.channelId })
        assertEquals("公告与规则", records.last().channelName)
        assertEquals("discourse", records.first().sourceName)
        assertEquals("新标题", records.first().draft.title)
        assertTrue(records.last().draft.water)
        assertEquals("路人甲", records.last().draft.authorName)
        assertTrue(records.all { it.updatedAtLabel.isNotBlank() })

        dependencies.deleteDraftRecord("discourse", "5")
        assertEquals(
            listOf(PostDraftKey("discourse", PostDraftTargetKind.CHANNEL, "5")),
            repository.discarded,
        )
    }

    @Test
    fun theDirectoryAsksGroupedSearchForUsersAndTheTagEndpointForTags() = runTest {
        val connector = FakeDirectoryConnector(
            sourceId = "discourse",
            users = listOf(
                Author(id = "1", name = "alice"),
                Author(id = "2", name = "Alice"),
                Author(id = "3", name = "bob"),
            ),
            tags = listOf("kotlin", "Kotlin", "compose"),
        )
        val dependencies = DomainComposeDependenciesV2(
            FakeComposeSourceRepository(emptyList()),
            FakePostRepository(),
            searchConnectorRegistry = FakeSearchRegistry(listOf(connector)),
        )

        val people = dependencies.directory.people("discourse", "al", limit = 10).getOrThrow()
        val tags = dependencies.directory.tags("discourse", "ko", limit = 10).getOrThrow()

        assertEquals(listOf("alice", "bob"), people.map { it.username })
        assertEquals(SearchTypeFilter.USER, connector.lastRequest?.typeFilter)
        assertEquals(listOf("kotlin", "compose"), tags)
        assertEquals("ko", connector.lastTagQuery)
    }
}
